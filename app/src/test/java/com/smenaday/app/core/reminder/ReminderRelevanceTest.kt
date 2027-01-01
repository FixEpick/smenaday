package com.smenaday.app.core.reminder

import com.smenaday.app.core.database.entity.ReminderEntity
import com.smenaday.app.core.domain.DateTimeConverters
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime

/** Актуальность напоминания перед показом уведомления (ReminderWorker). */
class ReminderRelevanceTest {

    private val date = LocalDate.of(2026, 3, 10)
    private val dateUtc = DateTimeConverters.localDateToUtcMillis(date)
    private val now = LocalDateTime.of(2026, 3, 10, 9, 0)

    private fun reminder(
        profileId: Long = 1,
        time: String = "09:00",
        message: String = "Подъём",
        enabled: Boolean = true
    ) = ReminderEntity(
        id = 1,
        profileId = profileId,
        dateUtc = dateUtc,
        timeOfDay = time,
        message = message,
        isEnabled = enabled
    )

    @Test
    fun `active enabled reminder at its time is shown`() {
        assertTrue(isReminderRelevant(reminder(), "Подъём", 1L, now))
    }

    @Test
    fun `deleted reminder is not shown`() {
        assertFalse(isReminderRelevant(null, "Подъём", 1L, now))
    }

    @Test
    fun `disabled reminder is not shown`() {
        assertFalse(isReminderRelevant(reminder(enabled = false), "Подъём", 1L, now))
    }

    @Test
    fun `reminder with changed message is not shown by stale task`() {
        assertFalse(isReminderRelevant(reminder(), "Старый текст", 1L, now))
    }

    @Test
    fun `reminder of another profile is not shown`() {
        assertFalse(isReminderRelevant(reminder(profileId = 2), "Подъём", 1L, now))
    }

    @Test
    fun `reminder without active profile is not shown`() {
        assertFalse(isReminderRelevant(reminder(), "Подъём", null, now))
    }

    @Test
    fun `reminder moved to the future is not shown`() {
        assertFalse(isReminderRelevant(reminder(time = "10:00"), "Подъём", 1L, now))
    }

    @Test
    fun `reminder fired slightly before its time is shown`() {
        // Задержка WorkManager может сработать на секунды раньше расписания
        val slightlyBefore = LocalDateTime.of(2026, 3, 10, 8, 59, 10)
        assertTrue(isReminderRelevant(reminder(), "Подъём", 1L, slightlyBefore))
    }

    @Test
    fun `reminder with broken time is not shown`() {
        assertFalse(isReminderRelevant(reminder(time = "25:99"), "Подъём", 1L, now))
    }
}
