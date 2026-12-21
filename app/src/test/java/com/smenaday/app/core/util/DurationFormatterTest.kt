package com.smenaday.app.core.util

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Состав короткой записи длительности для карточки «Сегодня / Далее»:
 * не более двух старших ненулевых компонентов, иначе строка не влезает в колонку.
 */
class DurationFormatterTest {

    @Test
    fun `hours and minutes for short duration`() {
        val parts = DurationFormatter.shortParts(100)
        assertEquals(
            listOf(
                DurationFormatter.Part.HOURS to 1L,
                DurationFormatter.Part.MINUTES to 40L
            ),
            parts
        )
    }

    @Test
    fun `days and hours drop minutes`() {
        // 1856 минут = 1 день 6 часов 56 минут → в короткой записи только «1д 6ч»
        val parts = DurationFormatter.shortParts(1856)
        assertEquals(
            listOf(
                DurationFormatter.Part.DAYS to 1L,
                DurationFormatter.Part.HOURS to 6L
            ),
            parts
        )
    }

    @Test
    fun `exact day without hours gives single component`() {
        val parts = DurationFormatter.shortParts(24 * 60)
        assertEquals(listOf(DurationFormatter.Part.DAYS to 1L), parts)
    }

    @Test
    fun `exact hour without minutes gives single component`() {
        val parts = DurationFormatter.shortParts(120)
        assertEquals(listOf(DurationFormatter.Part.HOURS to 2L), parts)
    }

    @Test
    fun `less than hour gives minutes only`() {
        val parts = DurationFormatter.shortParts(45)
        assertEquals(listOf(DurationFormatter.Part.MINUTES to 45L), parts)
    }

    @Test
    fun `zero and negative durations give zero minutes`() {
        assertEquals(
            listOf(DurationFormatter.Part.MINUTES to 0L),
            DurationFormatter.shortParts(0)
        )
        assertEquals(
            listOf(DurationFormatter.Part.MINUTES to 0L),
            DurationFormatter.shortParts(-15)
        )
    }
}
