package com.smenaday.app.core.updater

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/**
 * Скачивание APK-обновления с прогрессом, скоростью и отменой.
 * Файл сохраняется в cacheDir/updates/smenaday_update.apk.
 */
object ApkDownloader {

    sealed class DownloadState {
        data object Idle : DownloadState()
        data class Downloading(
            val progress: Float,
            val downloadedBytes: Long,
            val totalBytes: Long,
            val speedBytesPerSec: Long
        ) : DownloadState()
        data class ReadyToInstall(val apkFile: File) : DownloadState()
        data class Error(val message: String) : DownloadState()
    }

    private const val DIR = "updates"
    private const val FILE_NAME = "smenaday_update.apk"
    private const val BUFFER_SIZE = 64 * 1024
    private const val SPEED_UPDATE_MS = 400L

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val _state = MutableStateFlow<DownloadState>(DownloadState.Idle)
    val state: StateFlow<DownloadState> = _state

    private var job: Job? = null

    fun apkFile(context: Context): File =
        File(File(context.cacheDir, DIR), FILE_NAME)

    /** Запускает скачивание; повторный вызов отменяет предыдущую загрузку. */
    fun download(context: Context, url: String, expectedSize: Long = 0L) {
        cancel()
        val appContext = context.applicationContext
        job = scope.launch {
            _state.value = DownloadState.Downloading(0f, 0L, expectedSize, 0L)
            try {
                val file = withContext(Dispatchers.IO) {
                    downloadToFile(appContext, url, expectedSize)
                }
                _state.value = DownloadState.ReadyToInstall(file)
            } catch (t: Throwable) {
                if (t is kotlinx.coroutines.CancellationException) throw t
                android.util.Log.w("ApkDownloader", "download failed", t)
                _state.value = DownloadState.Error(t.message ?: "download error")
            }
        }
    }

    fun cancel() {
        job?.cancel()
        job = null
        _state.value = DownloadState.Idle
    }

    /** Системный установщик через FileProvider. Требует разрешения на установку APK. */
    fun install(context: Context, apkFile: File) {
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            apkFile
        )
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(intent)
    }

    // ---------- internals ----------

    private suspend fun downloadToFile(
        context: Context,
        url: String,
        expectedSize: Long
    ): File {
        // Чистим папку обновлений перед новой загрузкой
        val dir = File(context.cacheDir, DIR).apply {
            deleteRecursively()
            mkdirs()
        }
        val target = File(dir, FILE_NAME)
        val tmp = File(dir, "$FILE_NAME.part")

        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 10000
            readTimeout = 15000
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", "SmenadayApp")
        }
        try {
            val code = conn.responseCode
            if (code !in 200..299) {
                throw java.io.IOException("HTTP $code")
            }
            val total = conn.contentLengthLong
                .takeIf { it > 0 } ?: expectedSize

            conn.inputStream.use { input ->
                tmp.outputStream().use { output ->
                    val buffer = ByteArray(BUFFER_SIZE)
                    var downloaded = 0L
                    var lastEmit = 0L
                    var lastBytes = 0L
                    var lastTime = System.currentTimeMillis()

                    while (true) {
                        ensureActive()
                        val read = input.read(buffer)
                        if (read == -1) break
                        output.write(buffer, 0, read)
                        downloaded += read

                        val now = System.currentTimeMillis()
                        if (now - lastEmit >= SPEED_UPDATE_MS) {
                            val elapsed = (now - lastTime).coerceAtLeast(1L)
                            val speed = ((downloaded - lastBytes) * 1000L / elapsed)
                            val progress = if (total > 0) {
                                (downloaded.toFloat() / total).coerceIn(0f, 1f)
                            } else 0f
                            _state.value = DownloadState.Downloading(
                                progress = progress,
                                downloadedBytes = downloaded,
                                totalBytes = total,
                                speedBytesPerSec = speed
                            )
                            lastEmit = now
                            lastBytes = downloaded
                            lastTime = now
                        }
                    }
                    output.flush()
                }
            }

            if (!tmp.renameTo(target)) {
                tmp.copyTo(target, overwrite = true)
                tmp.delete()
            }
            return target
        } finally {
            conn.disconnect()
        }
    }

    private suspend fun ensureActive() {
        if (!kotlinx.coroutines.currentCoroutineContext().isActive) {
            throw kotlinx.coroutines.CancellationException("download cancelled")
        }
    }
}
