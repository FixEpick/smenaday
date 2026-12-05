package com.smenaday.app.ui.navigation

import androidx.compose.animation.Crossfade
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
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
import androidx.compose.ui.res.stringResource
import java.time.LocalDate
import com.smenaday.app.R
import com.smenaday.app.ui.feature.calendar.CalendarScreen
import com.smenaday.app.ui.feature.calendar.CalendarViewModel
import com.smenaday.app.ui.feature.onboarding.OnboardingScreen
import com.smenaday.app.ui.feature.onboarding.OnboardingViewModel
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
    var pendingFinance by remember { mutableStateOf(false) }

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

    // Ярлыки приложения: переключаем вкладку по SHORTCUT_TARGET (calendar/stats/settings).
    LaunchedEffect(shortcutTarget) {
        shortcutTarget?.let { (target, _) ->
            selectedTab = when (target) {
                "stats" -> TAB_STATS
                "settings" -> TAB_SETTINGS
                else -> TAB_CALENDAR
            }
        }
    }

    Scaffold(
        bottomBar = {
            NavigationBar {
                NavigationBarItem(
                    selected = selectedTab == TAB_CALENDAR,
                    onClick = { selectedTab = TAB_CALENDAR },
                    icon = { Icon(Icons.Default.DateRange, contentDescription = "Календарь") },
                    label = { Text(stringResource(R.string.tab_calendar)) }
                )
                NavigationBarItem(
                    selected = selectedTab == TAB_STATS,
                    onClick = { selectedTab = TAB_STATS },
                    icon = { Icon(Icons.Default.List, contentDescription = "Статистика") },
                    label = { Text(stringResource(R.string.tab_stats)) }
                )
                NavigationBarItem(
                    selected = selectedTab == TAB_SETTINGS,
                    onClick = { selectedTab = TAB_SETTINGS },
                    icon = { Icon(Icons.Default.Settings, contentDescription = "Настройки") },
                    label = { Text(stringResource(R.string.tab_settings)) }
                )
            }
        }
    ) { innerPadding ->
        Box(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
            Crossfade(targetState = selectedTab, label = "tabFade") { tab ->
                when (tab) {
                    TAB_CALENDAR -> CalendarScreen(viewModel, openDate = openDate)
                    TAB_STATS -> StatsScreen()
                    TAB_SETTINGS -> SettingsScreen(
                        initialPage = if (pendingFinance) SettingsPage.FINANCE else null,
                        onExit = {
                            pendingFinance = false
                            selectedTab = TAB_CALENDAR
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun StubScreen(title: String) {
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Text("$title — в разработке")
    }
}
