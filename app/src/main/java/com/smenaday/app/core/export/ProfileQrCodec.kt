package com.smenaday.app.core.export

import com.smenaday.app.core.model.HourPrecision
import com.smenaday.app.core.model.NightBonusType
import com.smenaday.app.core.model.PayMethod
import com.smenaday.app.core.model.PayMode
import com.smenaday.app.core.model.ShiftCategory
import com.smenaday.app.core.model.TaxDisplayMode
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.Base64
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream

/**
 * Компактный кодек QR-кода профиля.
 *
 * В QR попадают только настройки, типы смен, параметры цикла и ручные
 * переопределения дней (исключения из цикла) — без сгенерированных дней
 * календаря, служебных timestamp'ов и id устройства.
 *
 * Пайплайн: ProfileExport -> короткий JSON (короткие имена полей)
 * -> GZIP -> Base64. Декодер понимает и старый формат (Base64+GZIP от
 * полного JSON профиля), и вовсе несжатый JSON.
 */
object ProfileQrCodec {

    /** Технический предел QR-кода (версия 40, коррекция L) в символах payload. */
    const val QR_PAYLOAD_LIMIT = 2953

    /** Компактная сериализация: значения по умолчанию не пишем — меньше байт. */
    private val qrJson = Json {
        encodeDefaults = false
        ignoreUnknownKeys = true
    }

    private val legacyJson = Json {
        ignoreUnknownKeys = true
    }

    /** ProfileExport -> Base64(GZIP(компактный JSON)). null — не влезает в QR. */
    fun encode(transfer: ProfileExport): String? {
        val text = qrJson.encodeToString(QrProfilePayload.serializer(), transfer.toQr())
        val compressed = gzip(text.toByteArray(Charsets.UTF_8))
        val payload = Base64.getEncoder().encodeToString(compressed)
        return payload.takeIf { it.length <= QR_PAYLOAD_LIMIT }
    }

    /**
     * Payload из QR -> JSON-строка [ProfileExport] (её ждёт импорт профиля).
     * Поддерживает сжатый компактный формат, сжатый полный JSON (старые коды)
     * и несжатый JSON. null — payload не распознан.
     */
    fun decode(payload: String): String? {
        val trimmed = payload.trim()
        return if (trimmed.startsWith("{")) {
            trimmed
        } else {
            val text = gunzipBase64(trimmed)?.trim()
            when {
                text == null -> null
                isProfileExport(text) -> text
                else -> decodeCompact(text)
            }
        }
    }

    // ---------- internals ----------

    private fun isProfileExport(text: String): Boolean =
        runCatching { legacyJson.decodeFromString(ProfileExport.serializer(), text) }.isSuccess

    private fun decodeCompact(text: String): String? = runCatching {
        val compact = qrJson.decodeFromString(QrProfilePayload.serializer(), text)
        qrJson.encodeToString(ProfileExport.serializer(), compact.toProfileExport())
    }.getOrNull()

    private fun gzip(raw: ByteArray): ByteArray =
        ByteArrayOutputStream().use { bos ->
            GZIPOutputStream(bos).use { it.write(raw) }
            bos.toByteArray()
        }

    private fun gunzipBase64(payload: String): String? = runCatching {
        val compressed = Base64.getDecoder().decode(payload)
        val raw = GZIPInputStream(ByteArrayInputStream(compressed)).use { it.readBytes() }
        String(raw, Charsets.UTF_8)
    }.getOrNull()
}

// ---------- Компактные DTO (короткие имена полей — меньше байт в QR) ----------

@Serializable
internal data class QrProfilePayload(
    val v: Int = 1,
    /** externalId профиля — нужен для обнаружения конфликта при импорте. */
    val id: String,
    /** Имя профиля. */
    val n: String,
    val s: QrSettings? = null,
    val pat: QrPattern? = null,
    val st: List<QrShiftType> = emptyList(),
    val ov: List<QrOverride> = emptyList()
)

@Serializable
internal data class QrSettings(
    val cur: String = "₽",
    val tax: Double = 13.0,
    val tdm: TaxDisplayMode = TaxDisplayMode.NET,
    val hp: HourPrecision = HourPrecision.MIN,
    val ns: String = "22:00",
    val ne: String = "06:00",
    val pm: PayMode = PayMode.BY_SHIFT,
    val ms: Double = 0.0,
    val sc: List<ShiftCategory> = emptyList()
)

@Serializable
internal data class QrPattern(
    val a: Long,
    val len: Int,
    val seq: String,
    val sd: Long = 0
)

@Serializable
internal data class QrShiftType(
    val c: ShiftCategory,
    val n: String = "",
    val col: String = "",
    val s: String? = null,
    val e: String? = null,
    val pm: PayMethod = PayMethod.NONE,
    val pa: Double? = null,
    val nh: Int? = null,
    val nbt: NightBonusType = NightBonusType.NONE,
    val nbv: Double? = null,
    val al: Int = 60,
    val ip: Boolean = false,
    val pf: Boolean = false,
    val fn: Boolean = false,
    val sd: Boolean = false
)

@Serializable
internal data class QrOverride(
    val d: Long,
    val t: Int? = null,
    val s: String? = null,
    val e: String? = null,
    val al: String? = null,
    val p: Double? = null,
    val b: Int? = null,
    val so: Int = 0
)
