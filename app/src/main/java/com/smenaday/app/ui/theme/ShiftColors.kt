package com.smenaday.app.ui.theme

import androidx.compose.ui.graphics.Color
import com.smenaday.app.core.model.ShiftCategory

/** Цвета категорий смен. Позже вынесем в настройки пользователя. */
object ShiftColors {
    val DAY = Color(0xFF2196F3)        // синий
    val NIGHT = Color(0xFF9C27B0)      // фиолетовый
    val PART_TIME = Color(0xFF00BCD4)  // бирюзовый
    val OFF = Color(0xFF9E9E9E)        // серый
    val VACATION = Color(0xFF4CAF50)   // зелёный
    val SICK = Color(0xFFFF9800)       // оранжевый
    val STUDY = Color(0xFF3F51B5)      // индиго
    val MATERNITY = Color(0xFFE91E63)  // розовый
    val TIME_OFF = Color(0xFF795548)   // коричневый

    fun forCategory(category: ShiftCategory): Color = when (category) {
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
