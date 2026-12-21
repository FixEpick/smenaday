package com.smenaday.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance

private val SuccessGreenLight = Color(0xFF2E7D32)
private val SuccessGreenDark = Color(0xFF81C784)

/** Граница яркости поверхности: ниже — тёмная тема. */
private const val DARK_SURFACE_LUMINANCE = 0.5f

/**
 * Тёмная ли сейчас тема приложения — определяем по фактической поверхности,
 * а не по системной настройке (пользователь может выбрать тему вручную).
 */
@Composable
fun isDarkUi(): Boolean = MaterialTheme.colorScheme.surface.luminance() < DARK_SURFACE_LUMINANCE

/** Контрастный зелёный «успех» для текущей светлой/тёмной темы. */
@Composable
fun successColor(): Color = if (isDarkUi()) SuccessGreenDark else SuccessGreenLight
