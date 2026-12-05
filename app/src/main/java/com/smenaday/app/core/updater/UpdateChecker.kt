package com.smenaday.app.core.updater

import android.content.Context
import com.smenaday.app.BuildConfig
import org.json.JSONObject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL

/** Информация о доступном обновлении. */
data class UpdateInfo(
    val version: String,
    val url: String,
    val sha256: String?,
    val apkUrl: String,
    val apkSizeBytes: Long,
    val releaseNotes: String?
)

/** Результат проверки обновлений. */
sealed class UpdateCheckResult {
    data class Available(val info: UpdateInfo) : UpdateCheckResult()
    object UpToDate : UpdateCheckResult()
    data class Error(val message: String) : UpdateCheckResult()
}

/**
 * Проверка обновлений через GitHub Releases.
 * Результат кэшируется в SharedPreferences на 24 часа,
 * чтобы не спамить API при каждом запуске.
 */
object UpdateChecker {

    private const val REPO = "FixEpick/smenaday"
    private const val API_URL = "https://api.github.com/repos/$REPO/releases/latest"
    private const val CACHE_PREFS = "update_cache"
    private const val KEY_TIMESTAMP = "check_timestamp"
    private const val KEY_VERSION = "version"
    private const val KEY_URL = "url"
    private const val KEY_SHA256 = "sha256"
    private const val KEY_APK_URL = "apk_url"
    private const val KEY_APK_SIZE = "apk_size"
    private const val KEY_NOTES = "notes"
    private const val CACHE_TTL_MS = 24L * 60 * 60 * 1000

    /**
     * Проверяет обновления (не чаще раза в 24ч по кэшу).
     * При [force] = true кэш игнорируется — всегда живой запрос к API
     * (ручная проверка пользователем). Кэш 24ч — только для фоновых проверок.
     * Возвращает [UpdateCheckResult]: доступное обновление, «актуально» или ошибку.
     */
    suspend fun check(context: Context, force: Boolean = false): UpdateCheckResult {
        val appContext = context.applicationContext
        val prefs = appContext.getSharedPreferences(CACHE_PREFS, Context.MODE_PRIVATE)
        val now = System.currentTimeMillis()

        // Свежий кэш — не ходим в сеть (кроме ручной проверки с force)
        if (!force && now - prefs.getLong(KEY_TIMESTAMP, 0L) < CACHE_TTL_MS) {
            val cached = cached(appContext)
            return if (cached != null) UpdateCheckResult.Available(cached)
            else UpdateCheckResult.UpToDate
        }

        val info = try {
            fetchLatest()
        } catch (t: Throwable) {
            android.util.Log.w("UpdateChecker", "fetch failed", t)
            return UpdateCheckResult.Error(t.message ?: "network error")
        }

        // Кэшируем только успешный ответ — иначе ошибка «отравляет» кэш на 24ч
        prefs.edit()
            .putLong(KEY_TIMESTAMP, now)
            .putString(KEY_VERSION, info.version)
            .putString(KEY_URL, info.url)
            .putString(KEY_SHA256, info.sha256)
            .putString(KEY_APK_URL, info.apkUrl)
            .putLong(KEY_APK_SIZE, info.apkSizeBytes)
            .putString(KEY_NOTES, info.releaseNotes)
            .apply()

        return if (isNewer(info.version, BuildConfig.VERSION_NAME)) {
            UpdateCheckResult.Available(info)
        } else {
            UpdateCheckResult.UpToDate
        }
    }

    /**
     * Разрешено ли приложению устанавливать APK (Android 8.0+).
     * На API < 26 установка из неизвестных источников не требует разрешения.
     */
    fun canInstallPackages(context: Context): Boolean {
        return if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
            context.packageManager.canRequestPackageInstalls()
        } else {
            true
        }
    }

    /** Кэшированная информация об обновлении (без сети). */
    fun cached(context: Context): UpdateInfo? {
        val prefs = context.getSharedPreferences(CACHE_PREFS, Context.MODE_PRIVATE)
        val version = prefs.getString(KEY_VERSION, null) ?: return null
        val url = prefs.getString(KEY_URL, null) ?: return null
        if (!isNewer(version, BuildConfig.VERSION_NAME)) return null
        return UpdateInfo(
            version = version,
            url = url,
            sha256 = prefs.getString(KEY_SHA256, null),
            apkUrl = prefs.getString(KEY_APK_URL, null) ?: url,
            apkSizeBytes = prefs.getLong(KEY_APK_SIZE, 0L),
            releaseNotes = prefs.getString(KEY_NOTES, null)
        )
    }

    // ---------- internals ----------

    /** Вся работа с HttpURLConnection — строго на Dispatchers.IO. */
    private suspend fun fetchLatest(): UpdateInfo = withContext(Dispatchers.IO) {
        val conn = (URL(API_URL).openConnection() as HttpURLConnection).apply {
            connectTimeout = 8000
            readTimeout = 8000
            setRequestProperty("Accept", "application/vnd.github+json")
            setRequestProperty("User-Agent", "SmenadayApp")
            setRequestProperty("Cache-Control", "no-cache")
        }
        try {
            val code = conn.responseCode
            if (code != 200) {
                throw java.io.IOException("HTTP $code")
            }
            val body = conn.inputStream.bufferedReader().readText()
            val json = JSONObject(body)
            val tag = json.optString("tag_name").removePrefix("v")
            val url = json.optString("html_url")
            if (tag.isEmpty() || url.isEmpty()) {
                throw java.io.IOException("bad release payload")
            }
            // Ищем первый .apk в assets — прямая ссылка на скачивание
            var apkUrl = url
            var apkSize = 0L
            val assets = json.optJSONArray("assets")
            if (assets != null) {
                for (i in 0 until assets.length()) {
                    val asset = assets.optJSONObject(i) ?: continue
                    val name = asset.optString("name", "")
                    if (name.endsWith(".apk", ignoreCase = true)) {
                        apkUrl = asset.optString("browser_download_url", url)
                        apkSize = asset.optLong("size", 0L)
                        break
                    }
                }
            }
            val notes = json.optString("body", "").trim().ifEmpty { null }
            UpdateInfo(
                version = tag, url = url, sha256 = extractSha256(json),
                apkUrl = apkUrl, apkSizeBytes = apkSize, releaseNotes = notes
            )
        } finally {
            conn.disconnect()
        }
    }

    /** Ищет SHA-256 в теле релиза или в именах ассетов. */
    private fun extractSha256(json: JSONObject): String? {
        val body = json.optString("body", "")
        Regex("""(?i)sha-?256[:\s]+([a-f0-9]{64})""").find(body)?.let {
            return it.groupValues[1]
        }
        val assets = json.optJSONArray("assets") ?: return null
        for (i in 0 until assets.length()) {
            val name = assets.getJSONObject(i).optString("name", "")
            Regex("""([a-f0-9]{64})""").find(name)?.let { return it.groupValues[1] }
        }
        return null
    }

    /** Сравнение версий "1.2.3" > "1.2.0"; суффиксы (-beta) игнорируются. */
    fun isNewer(remote: String, current: String): Boolean {
        fun parse(v: String): List<Int> = v.substringBefore('-')
            .split('.')
            .map { it.toIntOrNull() ?: 0 }
        val r = parse(remote)
        val c = parse(current)
        for (i in 0 until maxOf(r.size, c.size)) {
            val rv = r.getOrElse(i) { 0 }
            val cv = c.getOrElse(i) { 0 }
            if (rv != cv) return rv > cv
        }
        return false
    }
}
