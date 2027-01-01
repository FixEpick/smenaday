package com.smenaday.app.ui.feature.onboarding

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.rounded.DateRange
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.smenaday.app.R
import com.smenaday.app.core.datastore.AppLanguage
import com.smenaday.app.core.datastore.ThemeMode
import com.smenaday.app.core.domain.DateTimeConverters
import com.smenaday.app.core.model.ShiftCategory
import com.smenaday.app.ui.components.CycleBuilder
import com.smenaday.app.ui.theme.ShiftColors
import com.smenaday.app.ui.util.categoryLabel
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

private const val PAGE_COUNT = 6

// ---------- Фирменная сине-индиговая палитра онбординга ----------

private val BrandBlue = Color(0xFF2563EB)
private val BrandBlueDark = Color(0xFF3B82F6)
private val BrandBlueDeep = Color(0xFF1D4ED8)
private val BrandSelectedLight = Color(0xFFDBEAFE)
private val BrandSelectedTextLight = Color(0xFF1E3A8A)
private val BrandAccentBorderDark = Color(0xFF60A5FA)
private val BrandAccentBorderLight = Color(0xFF2563EB)
private val BrandCardDark = Color(0xFF1E293B).copy(alpha = 0.85f)
private val BrandCardLight = Color.White.copy(alpha = 0.85f)
private val BrandBorderDark = Color(0xFF475569)
private val BrandBorderLight = Color(0xFFCBD5E1)

/** Тёмная тема онбординга: учитывает и системную, и выбранную пользователем. */
private val LocalObDark = compositionLocalOf { false }

@Composable
private fun obDark() = LocalObDark.current

@Composable
private fun obTitleColor() = if (obDark()) Color(0xFFF8FAFC) else Color(0xFF0F172A)

@Composable
private fun obSubColor() = if (obDark()) Color(0xFFCBD5E1) else Color(0xFF334155)

@Composable
private fun obAccentColor() = if (obDark()) BrandBlueDark else BrandBlue

@Composable
private fun obCardContainer(selected: Boolean) = when {
    selected -> if (obDark()) BrandBlueDeep else BrandSelectedLight
    obDark() -> BrandCardDark
    else -> BrandCardLight
}

@Composable
private fun obCardBorderColor(selected: Boolean) = when {
    selected -> if (obDark()) BrandAccentBorderDark else BrandAccentBorderLight
    obDark() -> BrandBorderDark
    else -> BrandBorderLight
}

@Composable
private fun obCardBorder(selected: Boolean) = BorderStroke(
    width = if (selected) 2.dp else 1.dp,
    color = obCardBorderColor(selected)
)

@Composable
private fun obCardContentColor(selected: Boolean) = when {
    selected -> if (obDark()) Color.White else BrandSelectedTextLight
    obDark() -> Color(0xFFF8FAFC)
    else -> Color(0xFF0F172A)
}

@Composable
private fun obCardSubColor(selected: Boolean) = if (selected) {
    obCardContentColor(true).copy(alpha = 0.75f)
} else {
    obSubColor()
}

@Composable
private fun obBackgroundBrush() = Brush.verticalGradient(
    colors = if (obDark()) {
        listOf(Color(0xFF0F172A), Color(0xFF13203C), Color(0xFF1E293B))
    } else {
        listOf(Color(0xFFEFF6FF), Color(0xFFDBEAFE))
    }
)

@Composable
fun OnboardingScreen(
    viewModel: OnboardingViewModel = viewModel(),
    onFinished: () -> Unit = {}
) {
    val state by viewModel.uiState.collectAsState()
    val uiSettings by viewModel.uiSettings.collectAsState()
    val pagerState = rememberPagerState(pageCount = { PAGE_COUNT })
    val scope = rememberCoroutineScope()
    val dark = when (uiSettings.themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }

    fun goTo(page: Int) {
        scope.launch { pagerState.animateScrollToPage(page) }
    }

    CompositionLocalProvider(LocalObDark provides dark) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(obBackgroundBrush())
            // Контент под системными барами не должен перекрывать их:
            // иначе «Пропустить»/«Назад» наезжают на статус-бар
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        // Верхняя панель: «Назад» (слайды 2–6) и «Пропустить» (слайды 1–2)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp, vertical = 2.dp)
        ) {
            if (pagerState.currentPage > 0) {
                IconButton(onClick = { goTo(pagerState.currentPage - 1) }) {
                    Icon(
                        Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = stringResource(R.string.ob_back)
                    )
                }
            }
            if (pagerState.currentPage <= 1) {
                TextButton(
                    onClick = { goTo(2) },
                    modifier = Modifier.align(Alignment.CenterEnd)
                ) {
                    Text(stringResource(R.string.ob_skip))
                }
            }
        }

        HorizontalPager(
            state = pagerState,
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
        ) { page ->
            when (page) {
                0 -> InfoSlide(
                    icon = {
                        Icon(
                            Icons.Rounded.Lock,
                            contentDescription = null,
                            modifier = Modifier.size(44.dp),
                            tint = Color.White
                        )
                    },
                    title = stringResource(R.string.ob_privacy_title),
                    subtitle = stringResource(R.string.ob_privacy_sub)
                )
                1 -> InfoSlide(
                    icon = {
                        Icon(
                            Icons.Rounded.DateRange,
                            contentDescription = null,
                            modifier = Modifier.size(44.dp),
                            tint = Color.White
                        )
                    },
                    title = stringResource(R.string.ob_features_title),
                    subtitle = stringResource(R.string.ob_features_sub)
                )
                2 -> NameSlide(
                    viewModel = viewModel,
                    name = state.profileName,
                    onNameChange = viewModel::setProfileName,
                    onNext = { goTo(3) }
                )
                3 -> ScheduleSlide(state = state, viewModel = viewModel)
                4 -> TodaySlide(state = state, viewModel = viewModel)
                else -> StartDateSlide(state = state, viewModel = viewModel)
            }
        }

        // Точки-индикатор: активная вытянута в капсулу
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 10.dp),
            horizontalArrangement = Arrangement.Center
        ) {
            repeat(PAGE_COUNT) { index ->
                val active = pagerState.currentPage == index
                Box(
                    modifier = Modifier
                        .padding(horizontal = 4.dp)
                        .height(8.dp)
                        .width(if (active) 22.dp else 8.dp)
                        .clip(CircleShape)
                        .background(
                            if (active) {
                                obAccentColor()
                            } else {
                                obSubColor().copy(alpha = 0.4f)
                            }
                        )
                )
            }
        }

        // Нижняя кнопка: «Далее» / «Начать»
        Button(
            onClick = {
                if (pagerState.currentPage == PAGE_COUNT - 1) {
                    viewModel.finish()
                    onFinished()
                } else {
                    goTo(pagerState.currentPage + 1)
                }
            },
            enabled = !state.isSaving && state.effectiveCycle.isNotEmpty(),
            shape = CircleShape,
            colors = ButtonDefaults.buttonColors(
                containerColor = obAccentColor(),
                contentColor = Color.White
            ),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp)
                .padding(bottom = 20.dp)
        ) {
            if (state.isSaving) {
                CircularProgressIndicator(
                    modifier = Modifier.padding(end = 8.dp),
                    strokeWidth = 2.dp
                )
            }
            Text(
                stringResource(
                    if (pagerState.currentPage == PAGE_COUNT - 1) {
                        R.string.start_button
                    } else {
                        R.string.ob_next
                    }
                )
            )
        }
    }
    }
}

// ---------- Слайды 1–2: информационные ----------

@Composable
private fun InfoSlide(
    icon: @Composable () -> Unit,
    title: String,
    subtitle: String
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Box(
            modifier = Modifier
                .size(96.dp)
                .clip(CircleShape)
                .background(obAccentColor()),
            contentAlignment = Alignment.Center
        ) {
            icon()
        }
        Text(
            text = title,
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            color = obTitleColor(),
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 24.dp)
        )
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodyLarge,
            color = obSubColor(),
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 12.dp)
        )
    }
}

// ---------- Слайд 3: имя профиля ----------

@Composable
private fun NameSlide(
    viewModel: OnboardingViewModel,
    name: String,
    onNameChange: (String) -> Unit,
    onNext: () -> Unit
) {
    val keyboard = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current
    val uiSettings by viewModel.uiSettings.collectAsState()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Box(
            modifier = Modifier
                .size(88.dp)
                .clip(CircleShape)
                .background(obAccentColor()),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                Icons.Rounded.Person,
                contentDescription = null,
                modifier = Modifier.size(44.dp),
                tint = Color.White
            )
        }
        Text(
            text = stringResource(R.string.ob_welcome_title),
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            color = obTitleColor(),
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 20.dp)
        )
        Text(
            text = stringResource(R.string.ob_welcome_sub),
            style = MaterialTheme.typography.bodyLarge,
            color = obSubColor(),
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 8.dp, bottom = 24.dp)
        )
        OutlinedTextField(
            value = name,
            onValueChange = onNameChange,
            label = { Text(stringResource(R.string.profile_name)) },
            placeholder = { Text(stringResource(R.string.ob_name_placeholder)) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(
                onDone = {
                    focusManager.clearFocus()
                    keyboard?.hide()
                    onNext()
                }
            ),
            modifier = Modifier.fillMaxWidth()
        )

        // Оформление: язык и тема применяются сразу
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = stringResource(R.string.language),
                style = MaterialTheme.typography.labelLarge,
                color = obSubColor()
            )
            val langOrder = listOf(AppLanguage.SYSTEM, AppLanguage.RU, AppLanguage.EN)
            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                langOrder.forEachIndexed { index, lang ->
                    SegmentedButton(
                        selected = uiSettings.language == lang,
                        onClick = { viewModel.setLanguage(lang) },
                        shape = SegmentedButtonDefaults.itemShape(
                            index = index,
                            count = langOrder.size
                        )
                    ) {
                        Text(
                            when (lang) {
                                AppLanguage.SYSTEM -> stringResource(R.string.lang_system)
                                AppLanguage.RU -> stringResource(R.string.lang_ru)
                                AppLanguage.EN -> stringResource(R.string.lang_en)
                            },
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            Text(
                text = stringResource(R.string.theme),
                style = MaterialTheme.typography.labelLarge,
                color = obSubColor()
            )
            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                ThemeMode.entries.forEachIndexed { index, mode ->
                    SegmentedButton(
                        selected = uiSettings.themeMode == mode,
                        onClick = { viewModel.setThemeMode(mode) },
                        shape = SegmentedButtonDefaults.itemShape(
                            index = index,
                            count = ThemeMode.entries.size
                        )
                    ) {
                        Text(
                            when (mode) {
                                ThemeMode.SYSTEM -> stringResource(R.string.theme_system)
                                ThemeMode.LIGHT -> stringResource(R.string.theme_light)
                                ThemeMode.DARK -> stringResource(R.string.theme_dark)
                            },
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

// ---------- Слайд 4: выбор графика ----------

@Composable
private fun ScheduleSlide(
    state: OnboardingUiState,
    viewModel: OnboardingViewModel
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = stringResource(R.string.choose_schedule),
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            color = obTitleColor(),
            modifier = Modifier.padding(top = 8.dp)
        )
        Text(
            text = stringResource(R.string.ob_schedule_sub),
            style = MaterialTheme.typography.bodyMedium,
            color = obSubColor()
        )

        SchedulePreset.entries.chunked(2).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                row.forEach { preset ->
                    PresetCard(
                        preset = preset,
                        selected = state.preset == preset,
                        onClick = { viewModel.selectPreset(preset) },
                        modifier = Modifier.weight(1f)
                    )
                }
                if (row.size == 1) Box(modifier = Modifier.weight(1f))
            }
        }

        AnimatedVisibility(visible = state.preset == SchedulePreset.CUSTOM) {
            Column {
                Text(
                    text = stringResource(R.string.custom_cycle_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = obSubColor()
                )
                CycleBuilder(
                    days = state.customCycle,
                    onDaysChange = viewModel::setCustomCycle
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PresetCard(
    preset: SchedulePreset,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Card(
        onClick = onClick,
        colors = CardDefaults.cardColors(
            containerColor = obCardContainer(selected),
            contentColor = obCardContentColor(selected)
        ),
        border = obCardBorder(selected),
        shape = RoundedCornerShape(16.dp),
        modifier = modifier
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Text(
                text = presetLabel(preset),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = cycleSummary(preset.cycle),
                style = MaterialTheme.typography.bodySmall,
                color = obCardSubColor(selected),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

// ---------- Слайд 5: какой сегодня день цикла ----------

@Composable
private fun TodaySlide(
    state: OnboardingUiState,
    viewModel: OnboardingViewModel
) {
    val cycle = state.effectiveCycle
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = stringResource(R.string.ob_today_title),
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            color = obTitleColor(),
            modifier = Modifier.padding(top = 8.dp)
        )
        Text(
            text = stringResource(R.string.ob_today_sub),
            style = MaterialTheme.typography.bodyMedium,
            color = obSubColor()
        )

        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            cycle.forEachIndexed { index, category ->
                val selected = state.cycleStartIndex == index
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(obCardContainer(selected))
                        .border(
                            width = if (selected) 2.dp else 1.dp,
                            color = obCardBorderColor(selected),
                            shape = RoundedCornerShape(12.dp)
                        )
                        .clickable { viewModel.setCycleStartIndex(index) }
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(12.dp)
                            .clip(CircleShape)
                            .background(ShiftColors.forCategory(category))
                    )
                    Text(
                        text = "${index + 1}: ${categoryLabel(category)}",
                        style = MaterialTheme.typography.bodyLarge,
                        color = obCardContentColor(selected),
                        modifier = Modifier
                            .weight(1f)
                            .padding(start = 12.dp)
                    )
                    RadioButton(
                        selected = selected,
                        onClick = { viewModel.setCycleStartIndex(index) }
                    )
                }
            }
        }
    }
}

// ---------- Слайд 6: с какой даты начать ----------

private enum class StartOption { TODAY, MONTH_START, YEAR_START, CUSTOM }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun StartDateSlide(
    state: OnboardingUiState,
    viewModel: OnboardingViewModel
) {
    val today = LocalDate.now()
    fun utcOf(d: LocalDate) = DateTimeConverters.localDateToUtcMillis(d)

    val initialOption = when {
        state.startDateUtc <= 0L -> StartOption.TODAY
        state.startDateUtc == utcOf(today) -> StartOption.TODAY
        state.startDateUtc == utcOf(today.withDayOfMonth(1)) -> StartOption.MONTH_START
        state.startDateUtc == utcOf(today.withDayOfYear(1)) -> StartOption.YEAR_START
        else -> StartOption.CUSTOM
    }
    var option by remember { mutableStateOf(initialOption) }
    var customDate by remember {
        mutableStateOf(
            if (state.startDateUtc > 0) {
                DateTimeConverters.utcMillisToLocalDate(state.startDateUtc)
            } else {
                today
            }
        )
    }
    var showPicker by remember { mutableStateOf(false) }

    fun resolve(): Long = when (option) {
        StartOption.TODAY -> utcOf(today)
        StartOption.MONTH_START -> utcOf(today.withDayOfMonth(1))
        StartOption.YEAR_START -> utcOf(today.withDayOfYear(1))
        StartOption.CUSTOM -> utcOf(customDate)
    }

    fun select(opt: StartOption) {
        option = opt
        viewModel.setStartDate(resolve())
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = stringResource(R.string.section_schedule_start),
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            color = obTitleColor(),
            modifier = Modifier.padding(top = 8.dp)
        )
        Text(
            text = stringResource(R.string.ob_start_sub),
            style = MaterialTheme.typography.bodyMedium,
            color = obSubColor()
        )

        listOf(
            StartOption.TODAY to R.string.start_date_today,
            StartOption.MONTH_START to R.string.start_date_month,
            StartOption.YEAR_START to R.string.start_date_year,
            StartOption.CUSTOM to R.string.start_date_custom
        ).forEach { (opt, labelRes) ->
            val selected = option == opt
            Card(
                onClick = { select(opt) },
                colors = CardDefaults.cardColors(
                    containerColor = obCardContainer(selected),
                    contentColor = obCardContentColor(selected)
                ),
                border = obCardBorder(selected),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(labelRes),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        if (opt == StartOption.CUSTOM) {
                            Text(
                                text = stringResource(
                                    R.string.start_date_pick,
                                    customDate.dayOfMonth,
                                    customDate.monthValue,
                                    customDate.year
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = obCardSubColor(selected)
                            )
                        }
                    }
                    RadioButton(selected = selected, onClick = { select(opt) })
                    if (opt == StartOption.CUSTOM) {
                        TextButton(onClick = { showPicker = true }) {
                            Text(stringResource(R.string.ob_pick_date))
                        }
                    }
                }
            }
        }
    }

    if (showPicker) {
        val pickerState = rememberDatePickerState(
            initialSelectedDateMillis = customDate
                .atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        )
        DatePickerDialog(
            onDismissRequest = { showPicker = false },
            confirmButton = {
                TextButton(onClick = {
                    pickerState.selectedDateMillis?.let {
                        customDate = Instant.ofEpochMilli(it)
                            .atZone(ZoneOffset.UTC).toLocalDate()
                        viewModel.setStartDate(resolve())
                    }
                    showPicker = false
                }) { Text(stringResource(R.string.save)) }
            },
            dismissButton = {
                TextButton(onClick = { showPicker = false }) {
                    Text(stringResource(R.string.cancel))
                }
            }
        ) {
            DatePicker(state = pickerState)
        }
    }
}

// ---------- Утилиты ----------

@Composable
private fun cycleSummary(cycle: List<ShiftCategory>): String {
    if (cycle.isEmpty()) return ""
    // Сжимаем подряд идущие одинаковые дни: «День ×4» вместо «День · День · День · День».
    val parts = mutableListOf<String>()
    var start = 0
    while (start < cycle.size) {
        var end = start
        while (end < cycle.size && cycle[end] == cycle[start]) end++
        val label = categoryLabel(cycle[start])
        val count = end - start
        parts.add(if (count > 1) "$label ×$count" else label)
        start = end
    }
    return parts.joinToString(" · ")
}

@Composable
private fun presetLabel(preset: SchedulePreset): String = when (preset) {
    SchedulePreset.ONE_ON_THREE_OFF -> stringResource(R.string.preset_1_3)
    SchedulePreset.TWO_ON_TWO_OFF -> stringResource(R.string.preset_2_2)
    SchedulePreset.THREE_ON_THREE_OFF -> stringResource(R.string.preset_3_3)
    SchedulePreset.DAY_NIGHT_TWO_OFF -> stringResource(R.string.preset_day_night)
    SchedulePreset.FIVE_ON_TWO_OFF -> stringResource(R.string.preset_5_2)
    SchedulePreset.SIX_ON_ONE_OFF -> stringResource(R.string.preset_6_1)
    SchedulePreset.TWO_TWO_THREE_OFF -> stringResource(R.string.preset_2_2_3)
    SchedulePreset.PITMAN_TWO_TWO_FOUR -> stringResource(R.string.preset_pitman)
    SchedulePreset.DUPONT_28 -> stringResource(R.string.preset_dupont)
    SchedulePreset.CUSTOM -> stringResource(R.string.preset_custom)
}
