package com.smenaday.app.core.export

import com.smenaday.app.core.domain.DateTimeConverters
import com.smenaday.app.core.model.PayMethod
import com.smenaday.app.core.model.ShiftCategory
import com.smenaday.app.core.model.domain.DayOverride
import com.smenaday.app.core.model.domain.Profile
import com.smenaday.app.core.model.domain.ShiftPattern
import com.smenaday.app.core.model.domain.ShiftType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.YearMonth

class IcsExporterTest {

    private val profile = Profile(
        id = 1, externalId = "p1", name = "Test", isOwn = true,
        color = "#fff", createdAt = 0, updatedAt = 0, deviceId = "d"
    )

    private fun shiftType(id: Long, category: ShiftCategory, start: String?, end: String?) =
        ShiftType(
            id = id, profileId = 1, category = category, displayName = "T$id",
            color = "#fff", defaultStartTime = start, defaultEndTime = end,
            payMethod = PayMethod.HOURLY, payAmount = null,
            salaryNormHoursMonth = null, nightBonusType = com.smenaday.app.core.model.NightBonusType.NONE,
            nightBonusValue = null, alarmMinutesBefore = 60, isPaid = true,
            paidFixedPerDay = false
        )

    @Test
    fun `day shift produces single-day event`() {
        // Цикл: DAY,OFF начиная с 2026-12-01
        val anchor = DateTimeConverters.localDateToUtcMillis(java.time.LocalDate.of(2026, 12, 1))
        val pattern = ShiftPattern(
            id = 1, profileId = 1, anchorDateUtc = anchor,
            cycleLength = 2, sequence = "DAY,OFF"
        )
        val types = listOf(
            shiftType(10, ShiftCategory.DAY, "08:00", "20:00"),
            shiftType(11, ShiftCategory.OFF, null, null)
        )
        val ics = IcsExporter.exportMonthToIcs(
            profile, types, pattern, emptyList(), YearMonth.of(2026, 12)
        )
        assertTrue(ics.contains("BEGIN:VCALENDAR"))
        assertTrue(ics.contains("END:VCALENDAR"))
        // 1,3,5... декабря — рабочие дни (16 событий)
        assertEquals(16, ics.split("BEGIN:VEVENT").size - 1)
        // Первый рабочий день 1 декабря 08:00-20:00
        assertTrue(ics.contains("DTSTART:20261201T080000"))
        assertTrue(ics.contains("DTEND:20261201T200000"))
        assertTrue(ics.contains("SUMMARY:T10 (08:00-20:00)"))
    }

    @Test
    fun `night shift end moves to next day`() {
        val anchor = DateTimeConverters.localDateToUtcMillis(java.time.LocalDate.of(2026, 12, 1))
        val pattern = ShiftPattern(
            id = 1, profileId = 1, anchorDateUtc = anchor,
            cycleLength = 1, sequence = "NIGHT"
        )
        val types = listOf(shiftType(20, ShiftCategory.NIGHT, "20:00", "08:00"))
        val ics = IcsExporter.exportMonthToIcs(
            profile, types, pattern, emptyList(), YearMonth.of(2026, 12)
        )
        assertTrue(ics.contains("DTSTART:20261201T200000"))
        assertTrue(ics.contains("DTEND:20261202T080000"))
    }

    @Test
    fun `override replaces cycle day`() {
        val anchor = DateTimeConverters.localDateToUtcMillis(java.time.LocalDate.of(2026, 12, 1))
        val pattern = ShiftPattern(
            id = 1, profileId = 1, anchorDateUtc = anchor,
            cycleLength = 1, sequence = "OFF"
        )
        val types = listOf(shiftType(30, ShiftCategory.DAY, "09:00", "18:00"))
        val overrides = listOf(
            DayOverride(
                id = 1, profileId = 1,
                dateUtc = DateTimeConverters.localDateToUtcMillis(java.time.LocalDate.of(2026, 12, 5)),
                shiftTypeId = 30, customStartTime = null, customEndTime = null,
                manualAlarmTime = null
            )
        )
        val ics = IcsExporter.exportMonthToIcs(
            profile, types, pattern, overrides, YearMonth.of(2026, 12)
        )
        assertEquals(1, ics.split("BEGIN:VEVENT").size - 1)
        assertTrue(ics.contains("DTSTART:20261205T090000"))
    }

    @Test
    fun `two slots in one day produce two events with unique uids`() {
        val anchor = DateTimeConverters.localDateToUtcMillis(java.time.LocalDate.of(2026, 12, 1))
        val pattern = ShiftPattern(
            id = 1, profileId = 1, anchorDateUtc = anchor,
            cycleLength = 1, sequence = "OFF"
        )
        val types = listOf(
            shiftType(30, ShiftCategory.DAY, "08:00", "12:00"),
            shiftType(31, ShiftCategory.PART_TIME, "14:00", "18:00")
        )
        val dateUtc = DateTimeConverters.localDateToUtcMillis(java.time.LocalDate.of(2026, 12, 5))
        val overrides = listOf(
            DayOverride(
                id = 1, profileId = 1, dateUtc = dateUtc, sortOrder = 0,
                shiftTypeId = 30, customStartTime = null, customEndTime = null,
                manualAlarmTime = null
            ),
            DayOverride(
                id = 2, profileId = 1, dateUtc = dateUtc, sortOrder = 1,
                shiftTypeId = 31, customStartTime = null, customEndTime = null,
                manualAlarmTime = null
            )
        )

        val ics = IcsExporter.exportMonthToIcs(
            profile, types, pattern, overrides, YearMonth.of(2026, 12)
        )

        assertEquals(2, ics.split("BEGIN:VEVENT").size - 1)
        assertTrue(ics.contains("DTSTART:20261205T080000"))
        assertTrue(ics.contains("DTSTART:20261205T140000"))
        val uids = ics.split("\r\n").filter { it.startsWith("UID:") }
        assertEquals(2, uids.distinct().size)
    }
}
