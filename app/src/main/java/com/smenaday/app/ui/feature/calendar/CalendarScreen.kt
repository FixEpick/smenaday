package com.smenaday.app.ui.feature.calendar

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.smenaday.app.R
import com.smenaday.app.core.datastore.CalendarViewMode
import com.smenaday.app.core.export.PdfSharer
import com.smenaday.app.ui.feature.calendar.components.DayBottomSheet
import com.smenaday.app.ui.util.monthTitle
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalDateTime
import kotlin.time.Duration.Companion.milliseconds
import java.time.YearMonth
import java.time.format.DateTimeFormatter

/** Лимиты скролла: 36 месяцев назад, 18 вперёд. */
private const val MONTHS_PAST = 36
private const val MONTHS_FUTURE = 18
private const val MONTH_COUNT = MONTHS_PAST + MONTHS_FUTURE + 1
private const val CURRENT_INDEX = MONTHS_PAST

/** Индекс sticky-заголовка текущего месяца (пара «заголовок + сетка» на месяц). */
private const val CURRENT_HEADER_INDEX = CURRENT_INDEX * 2

/** Период обновления «сейчас» в карточке смен (таймеры «через …»). */
private const val NOW_TICK_MS = 30_000L

/** Зазор между колонками «Сегодня / Далее»: на узких экранах колонки должны помещаться. */
private val CARD_COLUMN_GAP = 8.dp

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun CalendarScreen(viewModel: CalendarViewModel, openDate: LocalDate? = null) {
    val uiState by viewModel.uiState.collectAsState()
    val cache by viewModel.cache.collectAsState()
    val overlayCache by viewModel.overlayCache.collectAsState()
    val profiles by viewModel.profiles.collectAsState()
    val overlayProfileId by viewModel.overlayProfileId.collectAsState()
    val sheetState by viewModel.daySheetState.collectAsState()
    val openDateRequest by viewModel.openDateRequest.collectAsState()
    val today by viewModel.today.collectAsState()
    val activeSession by viewModel.activeSession.collectAsState()
    val multiSelect by viewModel.multiSelect.collectAsState()
    val selectedDates by viewModel.selectedDates.collectAsState()
    val viewMode by viewModel.viewMode.collectAsState()
    val currentWeekStart by viewModel.currentWeekStart.collectAsState()
    var showProfilesSheet by remember { mutableStateOf(false) }
    var showApplyTypeDialog by remember { mutableStateOf(false) }

    // Метка «Далее» с датой смены: «Далее (6 дек)»
    val appLocale = LocalConfiguration.current.locales[0]
    val nextLabel = uiState.nextShift?.let { shift ->
        stringResource(
            R.string.next_prefix_dated,
            shift.date.format(DateTimeFormatter.ofPattern("d MMM", appLocale))
        )
    } ?: stringResource(R.string.next_prefix)

    // Возврат из фона: системная дата могла измениться (полночь, ручная смена даты/пояса)
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) viewModel.refreshToday()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val baseMonth = remember(today) { YearMonth.now() }
    // Список открывается сразу на сохранённой позиции (или на текущем месяце)
    val savedScroll = remember { viewModel.savedScrollPosition }
    val listState = rememberLazyListState(
        initialFirstVisibleItemIndex = savedScroll?.first ?: CURRENT_HEADER_INDEX,
        initialFirstVisibleItemScrollOffset = savedScroll?.second ?: 0
    )
    val coroutineScope = rememberCoroutineScope()
    val context = LocalContext.current
    var pdfExporting by remember { mutableStateOf(false) }
    var showPdfMenu by remember { mutableStateOf(false) }
    var pendingPdf by remember { mutableStateOf<Pair<String, ByteArray>?>(null) }

    // Заголовок месяца в шапке жёстко привязан к первому видимому элементу списка
    // (пара «заголовок + сетка» на месяц): не зависит от закрытия шторок и сброса состояния
    val visibleMonth by remember(baseMonth, listState) {
        derivedStateOf {
            val index = listState.firstVisibleItemIndex.coerceIn(0, MONTH_COUNT * 2 - 1)
            baseMonth.plusMonths((index / 2 - MONTHS_PAST).toLong())
        }
    }

    // Системный диалог сохранения PDF: файл генерируется заранее,
    // чтобы во время создания не было «пустого» ожидания после выбора пути
    val pdfLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/pdf")
    ) { uri ->
        val pending = pendingPdf
        pendingPdf = null
        if (uri != null && pending != null) {
            coroutineScope.launch {
                context.contentResolver.openOutputStream(uri)?.use {
                    it.write(pending.second)
                }
            }
        }
    }

    // Генерация PDF месяца: share=true — меню «Поделиться», false — сохранение в файл
    fun exportPdf(share: Boolean) {
        val month = visibleMonth
        val fileName = "smenaday-$month.pdf"
        coroutineScope.launch {
            pdfExporting = true
            val bytes = viewModel.exportMonthPdf(month)
            pdfExporting = false
            if (bytes != null) {
                if (share) {
                    PdfSharer.share(context, bytes, fileName)
                } else {
                    pendingPdf = fileName to bytes
                    pdfLauncher.launch(fileName)
                }
            }
        }
    }

    // Deep link из виджета: передаём дату во ViewModel (один раз на композицию)
    LaunchedEffect(openDate) {
        openDate?.let { viewModel.requestOpenDate(it) }
    }

    // Обработка запроса: скролл к месяцу + открытие BottomSheet
    LaunchedEffect(openDateRequest, cache) {
        val date = openDateRequest
        if (date != null && cache != null) {
            val targetMonth = YearMonth.from(date)
            val monthIndex = MONTHS_PAST +
                (targetMonth.year - baseMonth.year) * 12 +
                (targetMonth.monthValue - baseMonth.monthValue)
            val clamped = monthIndex.coerceIn(0, MONTH_COUNT - 1)
            listState.scrollToItem(clamped * 2)
            viewModel.setCurrentMonth(targetMonth)
            viewModel.setCurrentWeek(weekStartOf(date))
            viewModel.openDaySheet(date)
            viewModel.consumeOpenDateRequest()
        }
    }

    // Сохранение позиции при уходе с экрана (переход в Статистику/Настройки)
    DisposableEffect(Unit) {
        onDispose {
            viewModel.saveScrollPosition(
                listState.firstVisibleItemIndex,
                listState.firstVisibleItemScrollOffset
            )
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        // Заголовок месяца + кнопка "Сегодня"
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = if (viewMode == CalendarViewMode.MONTH) {
                    monthTitle(visibleMonth, LocalConfiguration.current.locales[0])
                } else {
                    stringResource(R.string.calendar_view_week)
                },
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                // Крупный системный шрифт: заголовок месяца ужимается,
                // а не обрезается, чтобы не отбирать место у кнопок панели
                autoSize = TextAutoSize.StepBased(
                    minFontSize = 12.sp,
                    maxFontSize = 22.sp,
                    stepSize = 1.sp
                ),
                modifier = Modifier
                    .weight(1f)
                    .padding(end = 4.dp)
            )
            TextButton(
                onClick = {
                    viewModel.selectToday()
                    if (viewMode == CalendarViewMode.MONTH) {
                        coroutineScope.launch {
                            listState.animateScrollToItem(CURRENT_HEADER_INDEX)
                        }
                    }
                },
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp)
            ) {
                Text(
                    text = stringResource(R.string.today),
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis
                )
            }
            // PDF месяца доступен в месячном виде (в недельном скрыт)
            if (viewMode == CalendarViewMode.MONTH) {
                Box {
                    IconButton(
                        onClick = { showPdfMenu = true },
                        enabled = !pdfExporting
                    ) {
                        if (pdfExporting) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                strokeWidth = 2.dp
                            )
                        } else {
                            Icon(
                                painter = androidx.compose.ui.res.painterResource(R.drawable.ic_print),
                                contentDescription = stringResource(R.string.export_pdf)
                            )
                        }
                    }
                    DropdownMenu(
                        expanded = showPdfMenu,
                        onDismissRequest = { showPdfMenu = false }
                    ) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.share_pdf)) },
                            onClick = {
                                showPdfMenu = false
                                exportPdf(share = true)
                            }
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.save_pdf)) },
                            onClick = {
                                showPdfMenu = false
                                exportPdf(share = false)
                            }
                        )
                    }
                }
            }
            IconButton(onClick = { showProfilesSheet = true }) {
                Icon(
                    imageVector = Icons.Default.AccountCircle,
                    contentDescription = stringResource(R.string.profiles_title)
                )
            }
        }

        // Переключатель «Месяц | Неделя» в шапке календаря
        CalendarViewSwitcher(
            selected = viewMode,
            onSelect = viewModel::setViewMode,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 2.dp)
        )

        // Текущая и следующая смена
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surfaceVariant
            )
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable {
                        // Шторка текущего дня, а не даты старта графика
                        viewModel.openDaySheet(today)
                    }
                    .testTag("today_shift_card")
                    .padding(horizontal = 12.dp, vertical = 10.dp)
            ) {
                // Ключ — дата: при смене дня таймеры пересчитываются заново,
                // в течение дня «сейчас» обновляется раз в 30 секунд
                val now by produceState(
                    initialValue = LocalDateTime.now(),
                    key1 = today
                ) {
                    while (true) {
                        value = LocalDateTime.now()
                        delay(NOW_TICK_MS.milliseconds)
                    }
                }
                val todayStart = uiState.currentShift?.startDateTime()
                val todayRemaining = if (uiState.currentShiftRunning) {
                    remainingText(
                        uiState.currentShift?.endDateTime(), now, R.string.widget_left
                    )
                } else {
                    remainingText(
                        todayStart?.takeIf { it.isAfter(now) }, now, R.string.widget_in
                    )
                }
                val nextRemaining = remainingText(
                    uiState.nextShift?.startDateTime(), now, R.string.widget_in
                )
                val shiftTypes = cache?.shiftTypes.orEmpty()
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(CARD_COLUMN_GAP)
                ) {
                    ShiftInfo(
                        label = stringResource(R.string.today_prefix),
                        shift = uiState.currentShift,
                        shiftTypes = shiftTypes,
                        isRunning = uiState.currentShiftRunning,
                        remaining = todayRemaining,
                        modifier = Modifier.weight(1f)
                    )
                    ShiftInfo(
                        label = nextLabel,
                        shift = uiState.nextShift,
                        shiftTypes = shiftTypes,
                        remaining = nextRemaining,
                        modifier = Modifier.weight(1f)
                    )
                }
                // Таймер смены: старт / пауза / продолжение / завершение + отработанное время
                ShiftTimerCard(
                    session = activeSession,
                    canStart = uiState.currentShift?.isWorking == true,
                    onStart = viewModel::onSessionStart,
                    onPause = viewModel::onSessionPause,
                    onResume = viewModel::onSessionResume,
                    onStop = viewModel::onSessionStop,
                    modifier = Modifier.padding(top = 6.dp)
                )
                // Смены профиля-оверлея (если наложение включено) — тот же двухстрочный формат
                uiState.overlayName?.let { name ->
                    HorizontalDivider(modifier = Modifier.padding(vertical = 6.dp))
                    val overlayTypes = overlayCache?.shiftTypes.orEmpty()
                    Text(
                        text = name,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 2.dp),
                        horizontalArrangement = Arrangement.spacedBy(CARD_COLUMN_GAP)
                    ) {
                        ShiftInfo(
                            label = stringResource(R.string.today_prefix),
                            shift = uiState.overlayCurrentShift,
                            shiftTypes = overlayTypes,
                            isRunning = uiState.overlayCurrentShiftRunning,
                            modifier = Modifier.weight(1f)
                        )
                        ShiftInfo(
                            label = nextLabel,
                            shift = uiState.overlayNextShift,
                            shiftTypes = overlayTypes,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }

        if (uiState.isLoading || cache == null) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(stringResource(R.string.loading))
            }
        } else {
            Box(modifier = Modifier.fillMaxSize()) {
                if (viewMode == CalendarViewMode.MONTH) {
                    // Вертикальный список месяцев: -36 … +18 от текущего
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize()
                    ) {
                        repeat(MONTH_COUNT) { index ->
                            val yearMonth = baseMonth.plusMonths((index - MONTHS_PAST).toLong())
                            // Стабильный ключ: год * 12 + месяц (не зависит от позиции в списке)
                            val monthKey = yearMonth.year * 12 + yearMonth.monthValue
                            stickyHeader(key = "month_header_$monthKey") {
                                MonthHeader(yearMonth)
                            }
                            item(key = "month_grid_$monthKey") {
                                MonthGrid(
                                    yearMonth = yearMonth,
                                    cache = cache!!,
                                    overlay = overlayCache,
                                    viewModel = viewModel,
                                    today = today,
                                    selectedDates = selectedDates
                                )
                            }
                        }
                    }
                } else {
                    WeekCalendarContent(
                        cache = cache!!,
                        viewModel = viewModel,
                        today = today,
                        selectedDates = selectedDates,
                        currentWeekStart = currentWeekStart,
                        modifier = Modifier.fillMaxSize()
                    )
                }
                // Нижняя панель режима мультивыбора дней (long-press по ячейке)
                if (multiSelect) {
                    DaySelectionBar(
                        selectedCount = selectedDates.size,
                        onApplyType = { showApplyTypeDialog = true },
                        onClear = viewModel::onClearSelectedEntries,
                        onDone = viewModel::onSelectionDone,
                        modifier = Modifier.align(Alignment.BottomCenter)
                    )
                }
            }
        }
    }

    // Диалог выбора типа для массового применения к выбранным дням
    if (showApplyTypeDialog) {
        cache?.let { c ->
            ShiftTypePickerDialog(
                shiftTypes = c.shiftTypes,
                selectedCount = selectedDates.size,
                onPick = { shiftTypeId ->
                    viewModel.onApplyTypeToSelection(shiftTypeId)
                    showApplyTypeDialog = false
                },
                onDismiss = { showApplyTypeDialog = false }
            )
        }
    }

    // Bottom Sheet для выбранного дня
    sheetState?.let { state ->
        cache?.let { c ->
            DayBottomSheet(
                state = state,
                shiftTypes = c.shiftTypes,
                viewModel = viewModel,
                onDismiss = { viewModel.onSheetDismiss() }
            )
        }
    }

    // Шторка «Профили»: выбор профиля-оверлея
    if (showProfilesSheet) {
        ProfilesSheet(
            profiles = profiles,
            mainProfileId = cache?.profile?.id,
            overlayProfileId = overlayProfileId,
            onToggle = { id, enabled ->
                viewModel.setOverlayProfile(if (enabled) id else null)
            },
            onDismiss = { showProfilesSheet = false }
        )
    }
}
