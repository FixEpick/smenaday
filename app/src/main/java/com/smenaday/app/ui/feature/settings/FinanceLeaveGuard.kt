package com.smenaday.app.ui.feature.settings

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * Защита от выхода с экрана «Финансы и оплата» при несохранённых правках.
 * Живёт на уровне MainScreen: системный «Назад», стрелка в шапке
 * и нижняя навигация спрашивают подтверждение через этот объект.
 */
class FinanceLeaveGuard {

    /** Есть ли правки, которые пользователь ещё не сохранил. */
    var isDirty: Boolean by mutableStateOf(false)

    /** Действие «Сохранить» текущего состояния экрана (пока он в композиции). */
    var saveAction: (() -> Unit)? by mutableStateOf(null)
}
