package com.smenaday.app.core.domain

import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

/**
 * Конвертеры между Long (UTC-миллисекунды начала локального дня) и java.time типами.
 * Вся доменная логика оперирует LocalDate/LocalTime; Long используется только на границе с БД.
 */
object DateTimeConverters {

    private val TIME_FORMAT = DateTimeFormatter.ofPattern("H:mm")

    /** UTC-миллисекунды начала дня -> локальная дата (UTC-день, как хранится в БД). */
    fun utcMillisToLocalDate(millis: Long): LocalDate {
        return Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDate()
    }

    /** Локальная дата -> UTC-миллисекунды начала дня (00:00 UTC). */
    fun localDateToUtcMillis(date: LocalDate): Long {
        return date.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
    }

    /** Парсит "HH:mm"/"H:mm" в LocalTime. Невалидное значение -> null. */
    fun parseTime(value: String?): LocalTime? {
        if (value.isNullOrBlank()) return null
        return runCatching { LocalTime.parse(value.trim(), TIME_FORMAT) }.getOrNull()
    }

    fun formatTime(time: LocalTime): String = time.format(TIME_FORMAT)
}
