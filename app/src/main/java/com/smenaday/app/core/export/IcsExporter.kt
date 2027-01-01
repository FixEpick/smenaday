package com.smenaday.app.core.export

import com.smenaday.app.core.domain.EffectiveDay
import com.smenaday.app.core.domain.ShiftCalculator
import com.smenaday.app.core.model.domain.DayOverride
import com.smenaday.app.core.model.domain.Profile
import com.smenaday.app.core.model.domain.ShiftPattern
import com.smenaday.app.core.model.domain.ShiftType
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth
import java.time.format.DateTimeFormatter

/**
 * Экспорт графика смен в iCalendar (.ics) — без сторонних библиотек.
 * Время пишется как «плавающее» локальное (без Z): Google Calendar
 * и другие клиенты отображают его в часовом поясе устройства.
 */
object IcsExporter {

    private val ICS_DT = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss")

    /**
     * Генерирует ICS-календарь со сменами указанного месяца.
     * Ночные смены: DTEND переносится на следующие сутки (isOvernight).
     */
    fun exportMonthToIcs(
        profile: Profile,
        shiftTypes: List<ShiftType>,
        pattern: ShiftPattern,
        overrides: List<DayOverride>,
        yearMonth: YearMonth
    ): String {
        val sb = StringBuilder()
        sb.append("BEGIN:VCALENDAR\r\n")
        sb.append("VERSION:2.0\r\n")
        sb.append("PRODID:-//Smenaday//Shift Export//RU\r\n")
        sb.append("CALSCALE:GREGORIAN\r\n")
        sb.append("METHOD:PUBLISH\r\n")

        val first = yearMonth.atDay(1)
        val last = yearMonth.atEndOfMonth()
        var date = first
        while (!date.isAfter(last)) {
            val plan = ShiftCalculator.getDayPlan(
                profileId = profile.id,
                date = date,
                pattern = pattern,
                overrides = overrides,
                shiftTypes = shiftTypes
            )
            plan.workingEntries.forEach { slot ->
                appendEvent(sb, profile, slot, shiftTypes)
            }
            date = date.plusDays(1)
        }

        sb.append("END:VCALENDAR\r\n")
        return sb.toString()
    }

    private fun appendEvent(
        sb: StringBuilder,
        profile: Profile,
        day: EffectiveDay,
        shiftTypes: List<ShiftType>
    ) {
        val start = day.startDateTime() ?: return
        val end = day.endDateTime() ?: return
        val shiftType = shiftTypes.firstOrNull { it.id == day.shiftTypeId }
        val summary = buildSummary(shiftType, day)

        sb.append("BEGIN:VEVENT\r\n")
        val slotKey = day.entryId ?: day.sortOrder
        sb.append(
            "UID:smenaday-${profile.id}-${day.date}-" +
                "${day.shiftTypeId ?: day.category}-$slotKey@smenaday\r\n"
        )
        sb.append("DTSTAMP:").append(ICS_DT.format(LocalDateTime.now())).append("\r\n")
        sb.append("DTSTART:").append(ICS_DT.format(start)).append("\r\n")
        sb.append("DTEND:").append(ICS_DT.format(end)).append("\r\n")
        sb.append("SUMMARY:").append(escapeText(summary)).append("\r\n")
        sb.append("END:VEVENT\r\n")
    }

    private fun buildSummary(shiftType: ShiftType?, day: EffectiveDay): String {
        val name = shiftType?.displayName?.takeIf { it.isNotBlank() }
            ?: day.category.name
        val times = listOfNotNull(day.startTime, day.endTime)
            .joinToString("-") { it.toString().take(5) }
        return if (times.isNotEmpty()) "$name ($times)" else name
    }

    /** Экранирование текста по RFC 5545: \ ; , и переносы строк. */
    private fun escapeText(text: String): String {
        return text
            .replace("\\", "\\\\")
            .replace(";", "\\;")
            .replace(",", "\\,")
            .replace("\r\n", "\\n")
            .replace("\n", "\\n")
            .replace("\r", "\\n")
    }
}
