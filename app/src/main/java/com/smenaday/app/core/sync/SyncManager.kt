package com.smenaday.app.core.sync

import android.content.Context
import fi.iki.elonen.NanoHTTPD
import com.smenaday.app.core.export.ProfileTransfer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.URL
import kotlin.random.Random

/** Активная сессия отправки профиля по Wi-Fi. */
data class SyncSession(
    val url: String,
    val pin: String,
    private val server: NanoHTTPD
) {
    fun stop() {
        runCatching { server.stop() }
    }
}

/**
 * P2P-синхронизация профиля по локальному Wi-Fi (без интернета).
 * - [startServer]: поднимает HTTP-сервер на :8080, отдаёт JSON профиля
 *   по URL http://<localIp>:8080/<PIN> один раз и останавливается.
 * - [fetchProfile]: HTTP GET по URL из QR -> JSON профиля.
 */
object SyncManager {

    private const val PORT = 8080
    private const val TIMEOUT_MS = 10_000

    private var activeSession: SyncSession? = null

    fun stopActiveServer() {
        activeSession?.stop()
        activeSession = null
    }

    // ---------- Server (отправка) ----------

    /**
     * Запускает сервер и возвращает сессию с URL для QR.
     * [onSent] вызывается после успешной отдачи JSON клиенту.
     * null — не удалось определить локальный IP или занять порт.
     */
    suspend fun startServer(
        context: Context,
        onSent: () -> Unit
    ): SyncSession? = withContext(Dispatchers.IO) {
        stopActiveServer()
        val ip = localIpAddress() ?: return@withContext null
        // 6-значный PIN: 4 цифры перебирались по LAN за секунды.
        val pin = Random.nextInt(100_000, 1_000_000).toString()
        val appContext = context.applicationContext
        // Защита от перебора PIN: после N неверных попыток сервер гаснет.
        val attempts = java.util.concurrent.atomic.AtomicInteger(0)
        val maxAttempts = 20

        val server = object : NanoHTTPD(PORT) {
            override fun serve(session: IHTTPSession): Response {
                val pathPin = session.uri.trim('/').substringBefore('?')
                return if (session.method == Method.GET && pathPin == pin) {
                    val body = runCatching {
                        kotlinx.coroutines.runBlocking {
                            ProfileTransfer.exportJson(appContext)
                        }
                    }.getOrElse {
                        return newFixedLengthResponse(
                            Response.Status.INTERNAL_ERROR, "text/plain", "export failed"
                        )
                    }
                    // Останавливаем сервер с задержкой — нельзя stop() из serve-потока.
                    Thread {
                        Thread.sleep(500)
                        runCatching { stop() }
                    }.start()
                    onSent()
                    newFixedLengthResponse(Response.Status.OK, "application/json", body)
                } else {
                    if (session.method == Method.GET &&
                        attempts.incrementAndGet() >= maxAttempts
                    ) {
                        Thread {
                            Thread.sleep(500)
                            runCatching { stop() }
                        }.start()
                    }
                    newFixedLengthResponse(Response.Status.NOT_FOUND, "text/plain", "not found")
                }
            }
        }

        return@withContext try {
            server.start(5000, false)
            SyncSession("http://$ip:$PORT/$pin", pin, server).also {
                activeSession = it
            }
        } catch (t: Throwable) {
            null
        }
    }

    // ---------- Client (получение) ----------

    /** GET-запрос профиля по URL из QR. null — сеть/HTTP/пустой ответ. */
    suspend fun fetchProfile(url: String): String? = withContext(Dispatchers.IO) {
        runCatching {
            val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                connectTimeout = TIMEOUT_MS
                readTimeout = TIMEOUT_MS
                requestMethod = "GET"
            }
            try {
                val code = conn.responseCode
                if (code != HttpURLConnection.HTTP_OK) return@runCatching null
                conn.inputStream.bufferedReader().use { it.readText() }
            } finally {
                conn.disconnect()
            }
        }.getOrNull()
    }

    // ---------- Helpers ----------

    /** Локальный IPv4 адрес (предпочтительно wlan0/eth0, site-local). */
    fun localIpAddress(): String? {
        return runCatching {
            val interfaces = NetworkInterface.getNetworkInterfaces() ?: return null
            val candidates = mutableListOf<Pair<String, String>>()
            for (ni in interfaces.toList()) {
                if (!ni.isUp || ni.isLoopback) continue
                for (addr in ni.inetAddresses.toList()) {
                    if (addr is Inet4Address && !addr.isLoopbackAddress &&
                        addr.isSiteLocalAddress
                    ) {
                        candidates.add(ni.name to addr.hostAddress)
                    }
                }
            }
            // Предпочитаем wifi-интерфейсы
            candidates.firstOrNull { (name, _) ->
                name.contains("wlan") || name.contains("eth") || name.contains("ap")
            }?.second ?: candidates.firstOrNull()?.second
        }.getOrNull()
    }
}
