package com.smenaday.app.ui.util

import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController

/**
 * Тап в любом месте контейнера снимает фокус с активного поля ввода
 * и скрывает клавиатуру.
 *
 * Вешается на корневой контейнер экрана, шторки (ModalBottomSheet)
 * и диалога (AlertDialog): они живут в отдельных окнах, поэтому одного
 * обработчика в Activity для них недостаточно.
 *
 * Не мешает кликам по кнопкам: дочерние элементы получают событие
 * в главном проходе раньше родителя и сами его потребляют.
 */
@Composable
fun Modifier.clearFocusOnTap(): Modifier {
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    return pointerInput(Unit) {
        detectTapGestures(
            onTap = {
                focusManager.clearFocus()
                keyboard?.hide()
            }
        )
    }
}
