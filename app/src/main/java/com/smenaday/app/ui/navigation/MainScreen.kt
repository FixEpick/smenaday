package com.smenaday.app.ui.navigation

import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import java.time.LocalDate
import com.smenaday.app.R
import com.smenaday.app.core.util.DurationFormatter
import com.smenaday.app.ui.feature.calendar.CalendarScreen
import com.smenaday.app.ui.feature.calendar.CalendarViewModel
import com.smenaday.app.ui.feature.onboarding.OnboardingScreen
import com.smenaday.app.ui.feature.onboarding.OnboardingViewModel
import com.smenaday.app.ui.feature.settings.FinanceLeaveGuard
import com.smenaday.app.ui.feature.settings.SettingsPage
import com.smenaday.app.ui.feature.settings.SettingsScreen
import com.smenaday.app.ui.feature.stats.StatsScreen
import androidx.lifecycle.viewmodel.compose.viewModel

private const val TAB_CALENDAR = 0
private const val TAB_STATS = 1
private const val TAB_SETTINGS = 2

@Composable
fun MainScreen(
    viewModel: CalendarViewModel = viewModel(),
    onboardingViewModel: OnboardingViewModel = viewModel(),
    openDate: LocalDate? = null,
    shortcutTarget: Pair<String, Int>? = null
) {
    val hasProfile by onboardingViewModel.hasProfile.collectAsState()
    // После онбординга — сразу экран «Финансы и оплата»
    var pendingFinance by rememberSaveable { mutableStateOf(false) }

    if (hasProfile == false) {
        OnboardingScreen(
            viewModel = onboardingViewModel,
            onFinished = { pendingFinance = true }
        )
        return
    }
    if (hasProfile == null) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
        return
    }

    var selectedTab by rememberSaveable {
        mutableIntStateOf(if (pendingFinance) TAB_SETTINGS else TAB_CALENDAR)
    }
    // Вложенная страница настроек — поднята сюда, чтобы «Назад» возвращал в меню настроек
    var settingsPage by rememberSaveable {
        mutableStateOf(if (pendingFinance) SettingsPage.FINANCE else SettingsPage.MAIN)
    }
    var showExitDialog by remember { mutableStateOf(false) }
    // Защита от выхода с несохранённых правок экрана «Финансы и оплата»
    val financeGuard = remember { FinanceLeaveGuard() }
    var pendingLeave by remember { mutableStateOf<(() -> Unit)?>(null) }

    // Итог завершённой смены из таймера на карточке «Сегодня»
    val snackbarHostState = remember { SnackbarHostState() }
    val sessionSummary by viewModel.sessionSummary.collectAsState()
    sessionSummary?.let { summary ->
        val context = LocalContext.current
        val message = stringResource(
            R.string.session_stop_summary,
            DurationFormatter.formatShort(context, summary.workedMinutes),
            DurationFormatter.formatShort(context, summary.breakMinutes.toLong())
        )
        LaunchedEffect(summary) {
            snackbarHostState.showSnackbar(message)
            viewModel.consumeSessionSummary()
        }
    }

    // Выход с экрана настроек: с несохранёнными правками — через диалог
    fun leaveSettings(action: () -> Unit) {
        if (financeGuard.isDirty) pendingLeave = action else action()
    }

    // Переход между подэкранами настроек (назад в меню — через защиту от выхода)
    fun changeSettingsPage(page: SettingsPage) {
        if (page == SettingsPage.MAIN) {
            leaveSettings { settingsPage = SettingsPage.MAIN }
        } else {
            settingsPage = page
        }
    }

    LaunchedEffect(pendingFinance) {
        if (!pendingFinance) {
            selectedTab = TAB_CALENDAR
        }
    }

    // Переход на вкладку «Календарь»: дата могла смениться, пока экран не был виден
    LaunchedEffect(selectedTab) {
        if (selectedTab == TAB_CALENDAR) viewModel.refreshToday()
    }

    // Ярлыки приложения: переключаем вкладку по SHORTCUT_TARGET (calendar/stats/settings).
    LaunchedEffect(shortcutTarget) {
        shortcutTarget?.let { (target, _) ->
            settingsPage = SettingsPage.MAIN
            selectedTab = tabForShortcut(target)
        }
    }

    // Логика «Назад»:
    //  - открыт подэкран настроек → возврат в меню настроек;
    //  - открыта вкладка Статистика/Настройки → переключение на Календарь;
    //  - открыт Календарь → подтверждение выхода из приложения.
    MainBackHandler(
        selectedTab = selectedTab,
        settingsPage = settingsPage,
        onLeaveSettingsPage = { leaveSettings { settingsPage = SettingsPage.MAIN } },
        onBackToCalendar = { selectedTab = TAB_CALENDAR },
        onExit = { showExitDialog = true }
    )

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        bottomBar = {
            MainBottomBar(
                selectedTab = selectedTab,
                onSelectTab = { tab ->
                    leaveSettings {
                        settingsPage = SettingsPage.MAIN
                        selectedTab = tab
                    }
                }
            )
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .background(MaterialTheme.colorScheme.background)
        ) {
            Crossfade(targetState = selectedTab, label = "tabFade") { tab ->
                MainTabContent(
                    tab = tab,
                    calendarViewModel = viewModel,
                    openDate = openDate,
                    settingsPage = settingsPage,
                    onSettingsPageChange = { changeSettingsPage(it) },
                    financeGuard = financeGuard,
                    firstRun = pendingFinance,
                    onExitSettings = {
                        pendingFinance = false
                        settingsPage = SettingsPage.MAIN
                        selectedTab = TAB_CALENDAR
                    }
                )
            }
        }
    }

    if (showExitDialog) {
        ExitConfirmDialog(onDismiss = { showExitDialog = false })
    }

    // Подтверждение выхода с несохранёнными изменениями («Финансы и оплата»)
    UnsavedChangesHost(
        pendingLeave = pendingLeave,
        financeGuard = financeGuard,
        onClearPending = { pendingLeave = null }
    )
}

/** Обработка системного «Назад» на главном экране. */
@Composable
private fun MainBackHandler(
    selectedTab: Int,
    settingsPage: SettingsPage,
    onLeaveSettingsPage: () -> Unit,
    onBackToCalendar: () -> Unit,
    onExit: () -> Unit
) {
    BackHandler {
        when {
            selectedTab == TAB_SETTINGS && settingsPage != SettingsPage.MAIN ->
                onLeaveSettingsPage()
            selectedTab != TAB_CALENDAR -> onBackToCalendar()
            else -> onExit()
        }
    }
}

/** Показывает диалог подтверждения выхода, если есть отложенное действие ухода. */
@Composable
private fun UnsavedChangesHost(
    pendingLeave: (() -> Unit)?,
    financeGuard: FinanceLeaveGuard,
    onClearPending: () -> Unit
) {
    val leaveAction = pendingLeave ?: return
    UnsavedChangesDialog(
        onSave = {
            onClearPending()
            financeGuard.isDirty = false
            financeGuard.saveAction?.invoke()
            leaveAction()
        },
        onDiscard = {
            onClearPending()
            financeGuard.isDirty = false
            leaveAction()
        },
        onDismiss = onClearPending
    )
}

/** Диалог подтверждения выхода с несохранёнными изменениями. */
@Composable
private fun UnsavedChangesDialog(
    onSave: () -> Unit,
    onDiscard: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.unsaved_changes_message)) },
        confirmButton = {
            TextButton(onClick = onSave) { Text(stringResource(R.string.save)) }
        },
        dismissButton = {
            TextButton(onClick = onDiscard) {
                Text(stringResource(R.string.exit_without_saving))
            }
        }
    )
}

/** Содержимое активной вкладки. */
@Composable
private fun MainTabContent(
    tab: Int,
    calendarViewModel: CalendarViewModel,
    openDate: LocalDate?,
    settingsPage: SettingsPage,
    onSettingsPageChange: (SettingsPage) -> Unit,
    financeGuard: FinanceLeaveGuard,
    firstRun: Boolean,
    onExitSettings: () -> Unit
) {
    when (tab) {
        TAB_CALENDAR -> CalendarScreen(calendarViewModel, openDate = openDate)
        TAB_STATS -> StatsScreen()
        TAB_SETTINGS -> SettingsScreen(
            page = settingsPage,
            onPageChange = onSettingsPageChange,
            firstRun = firstRun,
            onExit = onExitSettings,
            financeGuard = financeGuard
        )
    }
}

/** Вкладка по имени ярлыка приложения. */
private fun tabForShortcut(target: String): Int = when (target) {
    "stats" -> TAB_STATS
    "settings" -> TAB_SETTINGS
    else -> TAB_CALENDAR
}

@Composable
private fun MainBottomBar(selectedTab: Int, onSelectTab: (Int) -> Unit) {
    NavigationBar {
        BottomBarItem(
            tab = TAB_CALENDAR,
            selectedTab = selectedTab,
            icon = Icons.Default.DateRange,
            labelRes = R.string.tab_calendar,
            tag = "tab_calendar_button",
            onSelectTab = onSelectTab
        )
        BottomBarItem(
            tab = TAB_STATS,
            selectedTab = selectedTab,
            icon = Icons.AutoMirrored.Filled.List,
            labelRes = R.string.tab_stats,
            tag = "tab_stats_button",
            onSelectTab = onSelectTab
        )
        BottomBarItem(
            tab = TAB_SETTINGS,
            selectedTab = selectedTab,
            icon = Icons.Default.Settings,
            labelRes = R.string.tab_settings,
            tag = "tab_settings_button",
            onSelectTab = onSelectTab
        )
    }
}

@Composable
private fun androidx.compose.foundation.layout.RowScope.BottomBarItem(
    tab: Int,
    selectedTab: Int,
    icon: ImageVector,
    labelRes: Int,
    tag: String,
    onSelectTab: (Int) -> Unit
) {
    val label = stringResource(labelRes)
    NavigationBarItem(
        selected = selectedTab == tab,
        onClick = { onSelectTab(tab) },
        icon = { Icon(icon, contentDescription = label) },
        label = {
            Text(
                text = label,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
        },
        modifier = Modifier.testTag(tag)
    )
}

/** Диалог подтверждения выхода из приложения (кнопка «Назад» на вкладке Календарь). */
@Composable
private fun ExitConfirmDialog(onDismiss: () -> Unit) {
    val activity = LocalActivity.current
    AlertDialog(
        onDismissRequest = onDismiss,
        text = { Text(stringResource(R.string.exit_confirm_message)) },
        confirmButton = {
            TextButton(onClick = {
                onDismiss()
                activity?.finishAffinity()
            }) { Text(stringResource(R.string.exit_confirm_yes)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.cancel))
            }
        }
    )
}
