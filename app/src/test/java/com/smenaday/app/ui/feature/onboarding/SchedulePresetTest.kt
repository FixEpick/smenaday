package com.smenaday.app.ui.feature.onboarding

import com.smenaday.app.core.model.ShiftCategory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Проверки шаблонов циклов (SchedulePreset):
 * - длина последовательности совпадает с заявленной длиной цикла;
 * - используются только допустимые категории DAY/NIGHT/OFF;
 * - старые пресеты (2/2, 5/2 и т.д.) не изменились;
 * - среди пресетов нет дубликатов последовательностей
 *   (иначе в настройках подсвечивались бы две карточки сразу).
 */
class SchedulePresetTest {

    private val allowed = setOf(ShiftCategory.DAY, ShiftCategory.NIGHT, ShiftCategory.OFF)

    @Test
    fun `all presets use only allowed categories and are not empty`() {
        SchedulePreset.entries
            .filter { it != SchedulePreset.CUSTOM }
            .forEach { preset ->
                assertTrue("${preset.name}: пустая последовательность", preset.cycle.isNotEmpty())
                assertTrue(
                    "${preset.name}: недопустимые категории в ${preset.cycle}",
                    preset.cycle.all { it in allowed }
                )
            }
    }

    @Test
    fun `custom preset has empty cycle`() {
        assertTrue(SchedulePreset.CUSTOM.cycle.isEmpty())
    }

    @Test
    fun `cycle lengths match documented values`() {
        assertEquals(4, SchedulePreset.ONE_ON_THREE_OFF.cycle.size)   // сутки/трое
        assertEquals(4, SchedulePreset.TWO_ON_TWO_OFF.cycle.size)     // 2/2
        assertEquals(4, SchedulePreset.DAY_NIGHT_TWO_OFF.cycle.size)  // день-ночь-2вых
        assertEquals(6, SchedulePreset.THREE_ON_THREE_OFF.cycle.size) // 3/3
        assertEquals(7, SchedulePreset.FIVE_ON_TWO_OFF.cycle.size)    // 5/2
        assertEquals(7, SchedulePreset.SIX_ON_ONE_OFF.cycle.size)     // 6/1
        assertEquals(7, SchedulePreset.TWO_TWO_THREE_OFF.cycle.size)  // 2-2-3
        assertEquals(8, SchedulePreset.PITMAN_TWO_TWO_FOUR.cycle.size) // 2-2-4 (Pitman)
        assertEquals(28, SchedulePreset.DUPONT_28.cycle.size)         // DuPont 28
    }

    @Test
    fun `existing presets keep their sequences`() {
        assertEquals(
            listOf(ShiftCategory.DAY, ShiftCategory.OFF, ShiftCategory.OFF, ShiftCategory.OFF),
            SchedulePreset.ONE_ON_THREE_OFF.cycle
        )
        assertEquals(
            listOf(
                ShiftCategory.DAY, ShiftCategory.DAY,
                ShiftCategory.OFF, ShiftCategory.OFF
            ),
            SchedulePreset.TWO_ON_TWO_OFF.cycle
        )
        assertEquals(
            listOf(
                ShiftCategory.DAY, ShiftCategory.NIGHT,
                ShiftCategory.OFF, ShiftCategory.OFF
            ),
            SchedulePreset.DAY_NIGHT_TWO_OFF.cycle
        )
        assertEquals(
            listOf(
                ShiftCategory.DAY, ShiftCategory.DAY, ShiftCategory.DAY,
                ShiftCategory.OFF, ShiftCategory.OFF, ShiftCategory.OFF
            ),
            SchedulePreset.THREE_ON_THREE_OFF.cycle
        )
        assertEquals(
            listOf(
                ShiftCategory.DAY, ShiftCategory.DAY, ShiftCategory.DAY,
                ShiftCategory.DAY, ShiftCategory.DAY,
                ShiftCategory.OFF, ShiftCategory.OFF
            ),
            SchedulePreset.FIVE_ON_TWO_OFF.cycle
        )
    }

    @Test
    fun `six on one off sequence`() {
        assertEquals(
            listOf(
                ShiftCategory.DAY, ShiftCategory.DAY, ShiftCategory.DAY,
                ShiftCategory.DAY, ShiftCategory.DAY, ShiftCategory.DAY,
                ShiftCategory.OFF
            ),
            SchedulePreset.SIX_ON_ONE_OFF.cycle
        )
    }

    @Test
    fun `two two three sequence is 2 day 2 night 3 off`() {
        assertEquals(
            listOf(
                ShiftCategory.DAY, ShiftCategory.DAY,
                ShiftCategory.NIGHT, ShiftCategory.NIGHT,
                ShiftCategory.OFF, ShiftCategory.OFF, ShiftCategory.OFF
            ),
            SchedulePreset.TWO_TWO_THREE_OFF.cycle
        )
    }

    @Test
    fun `pitman sequence is 2 day 2 night 4 off`() {
        assertEquals(
            listOf(
                ShiftCategory.DAY, ShiftCategory.DAY,
                ShiftCategory.NIGHT, ShiftCategory.NIGHT,
                ShiftCategory.OFF, ShiftCategory.OFF, ShiftCategory.OFF, ShiftCategory.OFF
            ),
            SchedulePreset.PITMAN_TWO_TWO_FOUR.cycle
        )
    }

    @Test
    fun `dupont 28 has 14 shifts and 14 days off`() {
        val cycle = SchedulePreset.DUPONT_28.cycle
        val work = cycle.count { it != ShiftCategory.OFF }
        val off = cycle.count { it == ShiftCategory.OFF }
        val nights = cycle.count { it == ShiftCategory.NIGHT }

        assertEquals(28, cycle.size)
        assertEquals(14, work)
        assertEquals(14, off)
        assertEquals(8, nights)
        assertEquals(6, work - nights)
    }

    @Test
    fun `no duplicate cycles among presets`() {
        val duplicates = SchedulePreset.entries
            .filter { it != SchedulePreset.CUSTOM }
            .groupBy { it.cycle }
            .filter { it.value.size > 1 }

        assertTrue("Дубликаты последовательностей: ${duplicates.keys}", duplicates.isEmpty())
    }
}
