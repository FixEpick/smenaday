package com.smenaday.app.core.export

import com.smenaday.app.core.model.HourPrecision
import com.smenaday.app.core.model.NightBonusType
import com.smenaday.app.core.model.PayMethod
import com.smenaday.app.core.model.PayMode
import com.smenaday.app.core.model.ShiftCategory
import com.smenaday.app.core.model.TaxDisplayMode
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.Base64
import java.util.zip.GZIPOutputStream

/** Тесты компактного QR-кодека профиля (сжатие, лимит, обратная совместимость). */
class ProfileQrCodecTest {

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private fun sampleTransfer(overrides: List<OverrideDto> = emptyList()) = ProfileExport(
        exportedAt = 1_700_000_000_000L,
        profile = ProfileDto(
            externalId = "local-profile",
            name = "Мой график",
            isOwn = true,
            color = "#2196F3",
            createdAt = 1_700_000_000_000L,
            updatedAt = 1_700_000_000_000L,
            deviceId = "device-1234567890"
        ),
        settings = SettingsDto(
            currencySymbol = "₽",
            taxPercent = 13.0,
            taxDisplayMode = TaxDisplayMode.NET,
            hourPrecision = HourPrecision.MIN,
            nightIntervalStart = "22:00",
            nightIntervalEnd = "06:00",
            payMode = PayMode.MONTHLY_FIXED,
            monthlySalary = 90000.0,
            salaryShiftCategories = listOf(ShiftCategory.DAY, ShiftCategory.NIGHT)
        ),
        pattern = PatternDto(
            anchorDateUtc = 1_700_000_000_000L,
            cycleLength = 4,
            sequence = "DAY,DAY,OFF,OFF",
            startDateUtc = 1_700_000_000_000L
        ),
        shiftTypes = listOf(
            ShiftTypeDto(
                category = ShiftCategory.DAY,
                displayName = "Дневная",
                color = "#2196F3",
                defaultStartTime = "08:00",
                defaultEndTime = "20:00",
                payMethod = PayMethod.HOURLY,
                payAmount = 500.0,
                salaryNormHoursMonth = null,
                nightBonusType = NightBonusType.NONE,
                nightBonusValue = null,
                alarmMinutesBefore = 60,
                isPaid = true,
                paidFixedPerDay = false
            ),
            offShiftType()
        ),
        overrides = overrides
    )

    private fun offShiftType() = ShiftTypeDto(
        category = ShiftCategory.OFF,
        displayName = "",
        color = "#9E9E9E",
        defaultStartTime = null,
        defaultEndTime = null,
        payMethod = PayMethod.NONE,
        payAmount = null,
        salaryNormHoursMonth = null,
        nightBonusType = NightBonusType.NONE,
        nightBonusValue = null,
        alarmMinutesBefore = 60,
        isPaid = true,
        paidFixedPerDay = false
    )

    @Test
    fun `компактный payload кодируется, распаковывается и восстанавливает данные`() {
        val original = sampleTransfer(
            overrides = listOf(
                OverrideDto(
                    dateUtc = 1_700_000_000_000L,
                    shiftTypeIndex = 1,
                    customStartTime = "09:00",
                    customEndTime = null,
                    manualAlarmTime = "08:15",
                    customPayAmount = 8250.0
                )
            )
        )

        val payload = ProfileQrCodec.encode(original)
        assertNotNull("Payload должен кодироваться", payload)
        assertTrue(
            "Payload должен укладываться в лимит QR",
            payload!!.length <= ProfileQrCodec.QR_PAYLOAD_LIMIT
        )

        val decodedText = ProfileQrCodec.decode(payload)
        assertNotNull("Payload должен декодироваться", decodedText)
        val restored = json.decodeFromString(ProfileExport.serializer(), decodedText!!)

        assertEquals(original.profile.externalId, restored.profile.externalId)
        assertEquals(original.profile.name, restored.profile.name)
        assertEquals(original.settings?.monthlySalary, restored.settings?.monthlySalary)
        assertEquals(original.settings?.currencySymbol, restored.settings?.currencySymbol)
        assertEquals(original.pattern?.sequence, restored.pattern?.sequence)
        assertEquals(original.pattern?.cycleLength, restored.pattern?.cycleLength)
        assertEquals(original.shiftTypes.size, restored.shiftTypes.size)
        assertEquals(original.shiftTypes[0].payAmount, restored.shiftTypes[0].payAmount)
        assertEquals(1, restored.overrides.size)
        assertEquals(1, restored.overrides[0].shiftTypeIndex)
        assertEquals("08:15", restored.overrides[0].manualAlarmTime)
        assertEquals(8250.0, restored.overrides[0].customPayAmount!!, 0.001)
    }

    @Test
    fun `несколько слотов одного дня сохраняют sortOrder и breakMinutes`() {
        val original = sampleTransfer(
            overrides = listOf(
                OverrideDto(
                    dateUtc = 1_700_000_000_000L,
                    shiftTypeIndex = 0,
                    customStartTime = "08:00",
                    customEndTime = "12:00",
                    manualAlarmTime = null,
                    breakMinutes = 15,
                    sortOrder = 0
                ),
                OverrideDto(
                    dateUtc = 1_700_000_000_000L,
                    shiftTypeIndex = 0,
                    customStartTime = "14:00",
                    customEndTime = "18:00",
                    manualAlarmTime = null,
                    breakMinutes = 30,
                    sortOrder = 1
                )
            )
        )

        val payload = ProfileQrCodec.encode(original)
        assertNotNull(payload)
        val restored = json.decodeFromString(
            ProfileExport.serializer(),
            ProfileQrCodec.decode(payload!!)!!
        )

        assertEquals(2, restored.overrides.size)
        assertEquals(0, restored.overrides[0].sortOrder)
        assertEquals(1, restored.overrides[1].sortOrder)
        assertEquals(15, restored.overrides[0].breakMinutes)
        assertEquals(30, restored.overrides[1].breakMinutes)
    }

    @Test
    fun `старый формат base64 gzip от полного json поддерживается`() {
        val original = sampleTransfer()
        val raw = json.encodeToString(ProfileExport.serializer(), original)
            .toByteArray(Charsets.UTF_8)
        val compressed = ByteArrayOutputStream().use { bos ->
            GZIPOutputStream(bos).use { it.write(raw) }
            bos.toByteArray()
        }
        val legacyPayload = Base64.getEncoder().encodeToString(compressed)

        val decoded = ProfileQrCodec.decode(legacyPayload)
        assertNotNull(decoded)
        val restored = json.decodeFromString(ProfileExport.serializer(), decoded!!)
        assertEquals(original.profile.name, restored.profile.name)
    }

    @Test
    fun `несжатый json принимается без распаковки`() {
        val original = sampleTransfer()
        val raw = json.encodeToString(ProfileExport.serializer(), original)

        val decoded = ProfileQrCodec.decode(raw)
        assertEquals(raw, decoded)
    }

    @Test
    fun `мусорный payload возвращает null`() {
        assertNull(ProfileQrCodec.decode("это не qr-код"))
        assertNull(ProfileQrCodec.decode("AAAA"))
    }

    @Test
    fun `слишком большой профиль не кодируется`() {
        // 400 переопределений заведомо больше лимита QR-кода
        val overrides = (0 until 400).map { i ->
            OverrideDto(
                dateUtc = 1_700_000_000_000L + i * 86_400_000L,
                shiftTypeIndex = 1,
                customStartTime = "09:00",
                customEndTime = "18:00",
                manualAlarmTime = "08:15",
                customPayAmount = 1000.0 + i
            )
        }
        val payload = ProfileQrCodec.encode(sampleTransfer(overrides = overrides))
        assertNull("Профиль больше лимита QR должен отклоняться", payload)
    }
}
