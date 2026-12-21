package com.smenaday.app.ui.theme

import androidx.compose.ui.graphics.Color
import com.smenaday.app.core.model.ShiftCategory

/**
 * ARGB-значения цветов категорий смен (0xAARRGGBB).
 * Хранятся отдельно от Compose-[Color], чтобы их можно было использовать
 * в чистых расчётах и обычных unit-тестах без Android-рантайма.
 */
object ShiftColorArgb {
    val DAY: Int = 0xFF2196F3.toInt()        // синий
    val NIGHT: Int = 0xFF9C27B0.toInt()      // фиолетовый
    val PART_TIME: Int = 0xFF00BCD4.toInt()  // бирюзовый
    val OFF: Int = 0xFF9E9E9E.toInt()        // серый
    val VACATION: Int = 0xFF4CAF50.toInt()   // зелёный
    val SICK: Int = 0xFFFF9800.toInt()       // оранжевый
    val STUDY: Int = 0xFF3F51B5.toInt()      // индиго
    val MATERNITY: Int = 0xFFE91E63.toInt()  // розовый
    val TIME_OFF: Int = 0xFF795548.toInt()   // коричневый

    /** Явный fallback-цвет для каждой из 9 категорий смен. */
    fun forCategory(category: ShiftCategory): Int = when (category) {
        ShiftCategory.DAY -> DAY
        ShiftCategory.NIGHT -> NIGHT
        ShiftCategory.PART_TIME -> PART_TIME
        ShiftCategory.OFF -> OFF
        ShiftCategory.VACATION -> VACATION
        ShiftCategory.SICK -> SICK
        ShiftCategory.STUDY -> STUDY
        ShiftCategory.MATERNITY -> MATERNITY
        ShiftCategory.TIME_OFF -> TIME_OFF
    }
}

/** Цвета категорий смен. Позже вынесем в настройки пользователя. */
object ShiftColors {
    val DAY = Color(ShiftColorArgb.DAY)
    val NIGHT = Color(ShiftColorArgb.NIGHT)
    val PART_TIME = Color(ShiftColorArgb.PART_TIME)
    val OFF = Color(ShiftColorArgb.OFF)
    val VACATION = Color(ShiftColorArgb.VACATION)
    val SICK = Color(ShiftColorArgb.SICK)
    val STUDY = Color(ShiftColorArgb.STUDY)
    val MATERNITY = Color(ShiftColorArgb.MATERNITY)
    val TIME_OFF = Color(ShiftColorArgb.TIME_OFF)

    fun forCategory(category: ShiftCategory): Color = Color(ShiftColorArgb.forCategory(category))
}
