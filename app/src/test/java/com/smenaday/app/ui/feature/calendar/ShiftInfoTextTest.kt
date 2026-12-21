package com.smenaday.app.ui.feature.calendar

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Тексты колонки «Сегодня / Далее»: первая строка — «Подпись — Имя»,
 * вторая — «Время · Таймер» (или ничего, если смены нет).
 */
class ShiftInfoTextTest {

    @Test
    fun `title joins label and shift name`() {
        val parts = ShiftInfoText.titleParts(
            label = "Сегодня",
            name = "Ночь",
            separator = " — "
        )
        assertEquals("Сегодня", parts.label)
        assertEquals(" — ", parts.separator)
        assertEquals("Ночь", parts.name)
    }

    @Test
    fun `title keeps dated next label`() {
        val parts = ShiftInfoText.titleParts(
            label = "Далее (22 дек.)",
            name = "День",
            separator = " — "
        )
        assertEquals("Далее (22 дек.) — День", parts.label + parts.separator + parts.name)
    }

    @Test
    fun `meta line joins time and timer`() {
        assertEquals(
            "20:00–8:00 · через 8ч 48м",
            ShiftInfoText.metaLine(
                time = "20:00–8:00",
                remaining = "через 8ч 48м",
                separator = " · "
            )
        )
    }

    @Test
    fun `meta line without timer shows time only`() {
        assertEquals(
            "20:00–8:00",
            ShiftInfoText.metaLine(time = "20:00–8:00", remaining = null, separator = " · ")
        )
    }

    @Test
    fun `meta line without time shows timer only`() {
        assertEquals(
            "через 8ч 48м",
            ShiftInfoText.metaLine(time = null, remaining = "через 8ч 48м", separator = " · ")
        )
    }

    @Test
    fun `meta line is null when there is no shift`() {
        assertNull(ShiftInfoText.metaLine(time = null, remaining = null, separator = " · "))
        assertNull(ShiftInfoText.metaLine(time = " ", remaining = "", separator = " · "))
    }
}
