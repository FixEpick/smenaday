package com.smenaday.app.ui.feature.calendar

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.smenaday.app.core.alarm.AlarmScheduler
import com.smenaday.app.core.database.AppDatabase
import com.smenaday.app.core.database.entity.ActiveSessionEntity
import com.smenaday.app.core.database.entity.DayEntryEntity
import com.smenaday.app.core.database.entity.NoteEntity
import com.smenaday.app.core.database.entity.ProfileEntity
import com.smenaday.app.core.database.entity.ProfileSettingsEntity
import com.smenaday.app.core.database.entity.ReminderEntity
import com.smenaday.app.core.database.entity.ShiftPatternEntity
import com.smenaday.app.R
import com.smenaday.app.core.database.entity.ShiftTypeEntity
import com.smenaday.app.core.datastore.CalendarViewMode
import com.smenaday.app.core.datastore.UiSettingsRepository
import com.smenaday.app.core.datastore.activeProfileFlow
import com.smenaday.app.core.domain.CurrentShiftResolver
import com.smenaday.app.core.domain.CopyDayTarget
import com.smenaday.app.core.domain.DayCopyHelper
import com.smenaday.app.core.domain.StatsCalculator
import com.smenaday.app.core.domain.StatsPeriod
import com.smenaday.app.core.domain.DateTimeConverters
import com.smenaday.app.core.domain.DayPlan
import com.smenaday.app.core.domain.EffectiveDay
import com.smenaday.app.core.domain.ShiftCalculator
import com.smenaday.app.core.domain.WORKING_CATEGORIES
import com.smenaday.app.core.export.MonthPdfExporter
import com.smenaday.app.core.export.PdfDayCell
import com.smenaday.app.core.export.PdfLegendItem
import com.smenaday.app.core.model.ShiftCategory
import com.smenaday.app.ui.theme.ShiftColors
import com.smenaday.app.ui.util.monthTitle
import androidx.compose.ui.graphics.toArgb
import androidx.core.graphics.toColorInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import com.smenaday.app.core.model.domain.DayEntry
import com.smenaday.app.core.model.domain.Note
import com.smenaday.app.core.model.domain.Profile
import com.smenaday.app.core.model.domain.ProfileSettings
import com.smenaday.app.core.model.domain.Reminder
import com.smenaday.app.core.model.domain.ShiftPattern
import com.smenaday.app.core.model.domain.ShiftType
import com.smenaday.app.core.reminder.ReminderScheduler
import com.smenaday.app.core.timer.SessionStopResult
import com.smenaday.app.core.timer.TimeTrackRepository
import com.smenaday.app.widget.WidgetScheduler
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.YearMonth
import java.time.ZoneId
import kotlin.time.Duration.Companion.milliseconds

/** Минимальная пауза до перезапуска ожидания полуночи (защита от busy-loop). */
private const val MIDNIGHT_MIN_DELAY_MS = 1_000L

/** Интервал сверки системной даты: ручная смена даты/пояса не шлёт ON_RESUME. */
private const val DATE_WATCH_INTERVAL_MS = 30_000L

class CalendarViewModel(application: Application) : AndroidViewModel(application) {

    private val db = AppDatabase.getInstance(application)
    private val uiSettingsRepository = UiSettingsRepository(application)
    private val dayEntryStore = DayEntryStore(db)

    // ---------- Текущая дата ----------

    private val _today = MutableStateFlow(LocalDate.now())

    /**
     * «Сегодня» как состояние: от него зависят подсветка дня, смены на сегодня
     * и сетка месяцев. Обновляется в полночь и при возврате на экран — иначе
     * процесс, проживший ночь, продолжает показывать вчерашнее число.
     */
    val today: StateFlow<LocalDate> = _today

    /**
     * Тик пересчёта: инкрементится при каждом [refreshToday]. Нужен, чтобы
     * uiState переэмитился (статус смены «идёт / запланирована», таймеры),
     * даже когда календарная дата не изменилась.
     */
    private val _refreshTick = MutableStateFlow(System.currentTimeMillis())

    /**
     * Кэш ячеек месяцев (LRU ~12): скролл туда-обратно не пересчитывает
     * сетку. Ключ включает CalendarCache и today — при изменении данных кэш
     * «протухает» сам; дополнительно очищается в [refreshToday].
     */
    private val monthCellsCache = object :
        LinkedHashMap<MonthCellsKey, List<DayCell>>(16, 0.75f, true) {
        override fun removeEldestEntry(
            eldest: MutableMap.MutableEntry<MonthCellsKey, List<DayCell>>?
        ): Boolean = size > 12
    }

    /**
     * Перечитывает системную дату (выход из фона, возврат на вкладку «Календарь»,
     * ручная смена даты/пояса), сбрасывает кэш сеток месяцев и заставляет
     * uiState переэмититься.
     */
    fun refreshToday() {
        val now = LocalDate.now()
        if (_today.value != now) _today.value = now
        monthCellsCache.clear()
        _refreshTick.update { maxOf(System.currentTimeMillis(), it + 1) }
    }

    private fun scheduleMidnightRefresh() {
        viewModelScope.launch {
            while (true) {
                val nextMidnight = LocalDate.now().plusDays(1)
                    .atStartOfDay(ZoneId.systemDefault())
                    .toInstant()
                    .toEpochMilli()
                val delayMs = (nextMidnight - System.currentTimeMillis())
                    .coerceAtLeast(MIDNIGHT_MIN_DELAY_MS)
                delay(delayMs.milliseconds)
                refreshToday()
            }
        }
    }

    /**
     * Сверка системной даты раз в 30 секунд: если пользователь вручную поменял
     * дату/часовой пояс (или таймер полуночи сработал неточно), календарь
     * переключится на новую дату без ухода с экрана и без ON_RESUME.
     */
    private fun watchSystemDate() {
        viewModelScope.launch {
            while (true) {
                delay(DATE_WATCH_INTERVAL_MS.milliseconds)
                if (LocalDate.now() != _today.value) refreshToday()
            }
        }
    }

    private val profileFlow = activeProfileFlow(db.profileDao(), uiSettingsRepository)

    /** Переключить активный профиль. */
    fun setActiveProfile(profileId: Long) {
        onSelectionDone()
        viewModelScope.launch {
            uiSettingsRepository.setActiveProfileId(profileId)
        }
    }

    /** Все профили (свой + импортированные) — для шторки «Профили». */
    val profiles: StateFlow<List<Profile>> = db.profileDao().getAll()
        .map { list -> list.map { it.toDomain() } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // ---------- Overlay (второй профиль поверх календаря) ----------

    /**
     * id профиля-оверлея; null — наложение выключено.
     * Единственный источник — DataStore: после восстановления бэкапа или
     * другого изменения настроек значение обновляется без перезапуска.
     *
     * Подписка Eagerly (а не WhileSubscribed): DataStore остаётся источником
     * истины даже когда UI временно не собирает состояние, поэтому после
     * восстановления в фоне StateFlow не хранит устаревший профиль.
     */
    val overlayProfileId: StateFlow<Long?> = uiSettingsRepository.settings
        .map { it.overlayProfileId }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    fun setOverlayProfile(profileId: Long?) {
        viewModelScope.launch {
            uiSettingsRepository.setOverlayProfileId(profileId)
        }
    }

    private val overlayProfileFlow = overlayProfileId.flatMapLatest { id ->
        if (id == null) flowOf(null) else db.profileDao().getById(id)
    }

    private val overlayPatternFlow = overlayProfileId.flatMapLatest { id ->
        if (id == null) flowOf(null)
        else db.shiftPatternDao().getByProfileId(id)
    }

    private val overlayTypesFlow = overlayProfileId.flatMapLatest { id ->
        if (id == null) flowOf(emptyList())
        else db.shiftTypeDao().getShiftTypes(id)
    }

    private val overlayOverridesFlow = overlayProfileId.flatMapLatest { id ->
        if (id == null) flowOf(emptyList())
        else db.dayEntryDao().getEntriesForMonth(id, 0L, Long.MAX_VALUE)
    }

    /** Кэш данных профиля-оверлея (null — оверлей выключен или нет паттерна). */
    val overlayCache: StateFlow<CalendarCache?> = combine(
        overlayProfileFlow, overlayPatternFlow, overlayTypesFlow, overlayOverridesFlow
    ) { p, pattern, types, overrides ->
        if (p == null || pattern == null) {
            null
        } else {
            CalendarCache(
                profile = p.toDomain(),
                pattern = pattern.toDomain(),
                shiftTypes = types.map { it.toDomain() },
                overrides = overrides.map { it.toDomain() }
            )
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    init {
        scheduleMidnightRefresh()
        watchSystemDate()
    }

    private val patternFlow = profileFlow.flatMapLatest { p ->
        if (p == null) flowOf(null)
        else db.shiftPatternDao().getByProfileId(p.id)
    }

    private val shiftTypesFlow = profileFlow.flatMapLatest { p ->
        if (p == null) flowOf(emptyList())
        else db.shiftTypeDao().getShiftTypes(p.id)
    }

    private val settingsFlow = profileFlow.flatMapLatest { p ->
        if (p == null) flowOf(null)
        else db.profileSettingsDao().getByProfileId(p.id)
    }

    private val overridesFlow = profileFlow.flatMapLatest { p ->
        if (p == null) flowOf(emptyList())
        else db.dayEntryDao().getEntriesForMonth(p.id, 0L, Long.MAX_VALUE)
    }

    private val currentMonthRef = MutableStateFlow(YearMonth.now())

    /** Выбранный режим календаря (месяц/неделя) из DataStore. */
    val viewMode: StateFlow<CalendarViewMode> = uiSettingsRepository.settings
        .map { it.viewMode }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), CalendarViewMode.MONTH)

    /** Начало (понедельник) текущей отображаемой недели. */
    private val _currentWeekStart = MutableStateFlow(weekStartOf(LocalDate.now()))
    val currentWeekStart: StateFlow<LocalDate> = _currentWeekStart

    private val remindersFlow = profileFlow.flatMapLatest { p ->
        if (p == null) flowOf(emptyList())
        else db.reminderDao().getByProfileId(p.id)
    }

    /** Диапазон дат, покрывающий все отображаемые месяцы (-36…+18 от текущего). */
    private val notesRangeStart = YearMonth.now().minusMonths(36).atDay(1)
    private val notesRangeEnd = YearMonth.now().plusMonths(18).atEndOfMonth()

    /**
     * Заметки и даты включённых напоминаний за весь отображаемый диапазон.
     * Один range-запрос вместо ~30 запросов на каждый месяц.
     */
    private val notesRemindersFlow =
        combine(profileFlow, remindersFlow) { p, reminders -> p to reminders }
            .flatMapLatest { (p, reminders) ->
                if (p == null) {
                    flowOf(emptyMap<LocalDate, List<Note>>() to emptySet())
                } else {
                    val start = DateTimeConverters.localDateToUtcMillis(notesRangeStart)
                    val end = DateTimeConverters.localDateToUtcMillis(notesRangeEnd)
                    db.noteDao().getNotesInRangeOrRecurring(p.id, start, end).map { entities ->
                        val byDate = mutableMapOf<LocalDate, MutableList<Note>>()
                        entities.forEach { entity ->
                            val note = entity.toDomain()
                            val date = DateTimeConverters.utcMillisToLocalDate(entity.dateUtc)
                            if (!entity.isYearlyRecurring) {
                                if (date in notesRangeStart..notesRangeEnd) {
                                    byDate.getOrPut(date) { mutableListOf() }.add(note)
                                }
                            } else {
                                // Ежегодная заметка: раскладываем по всем годам диапазона
                                for (year in notesRangeStart.year..notesRangeEnd.year) {
                                    val recurring = runCatching {
                                        LocalDate.of(year, date.month, date.dayOfMonth)
                                    }.getOrNull() ?: continue
                                    if (recurring in notesRangeStart..notesRangeEnd) {
                                        byDate.getOrPut(recurring) { mutableListOf() }.add(note)
                                    }
                                }
                            }
                        }
                        val reminderDates = reminders
                            .filter { it.isEnabled }
                            .map { DateTimeConverters.utcMillisToLocalDate(it.dateUtc) }
                            .toSet()
                        byDate.mapValues { (_, list) -> list.toList() } to reminderDates
                    }
                }
            }

    val cache: StateFlow<CalendarCache?> = combine(
        profileFlow, patternFlow, shiftTypesFlow, overridesFlow, notesRemindersFlow
    ) { profile, pattern, types, overrides, nr ->
        if (profile == null || pattern == null) {
            null
        } else {
            CalendarCache(
                profile = profile.toDomain(),
                pattern = pattern.toDomain(),
                shiftTypes = types.map { it.toDomain() },
                overrides = overrides.map { it.toDomain() },
                notes = nr.first,
                reminderDates = nr.second
            )
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    private val currentMonth = currentMonthRef

    /** Выбранный для Bottom Sheet день (null — sheet закрыт). */
    private val selectedDay = MutableStateFlow<LocalDate?>(null)

    // ---------- Мультивыбор дней (long-press по ячейке) ----------

    /** Активен ли режим мультивыбора (нижняя панель с действиями). */
    private val _multiSelect = MutableStateFlow(false)
    val multiSelect: StateFlow<Boolean> = _multiSelect

    /** Даты, выбранные в режиме мультивыбора. */
    private val _selectedDates = MutableStateFlow<Set<LocalDate>>(emptySet())
    val selectedDates: StateFlow<Set<LocalDate>> = _selectedDates

    val daySheetState: StateFlow<DaySheetState?> = combine(
        selectedDay, cache, remindersFlow, settingsFlow
    ) { date, c, reminders, settings ->
        if (date == null || c == null) {
            null
        } else {
            val dateUtc = DateTimeConverters.localDateToUtcMillis(date)
            val plan = ShiftCalculator.getDayPlan(
                profileId = c.profile.id,
                date = date,
                pattern = c.pattern,
                overrides = c.overrides,
                shiftTypes = c.shiftTypes
            )
            val rawEntries = c.overrides
                .filter { it.dateUtc == dateUtc }
                .sortedWith(compareBy({ it.sortOrder }, { it.id }))
            val entriesById = rawEntries.associateBy { it.id }
            val slots = plan.entries.map { effective ->
                DaySlot(
                    effective = effective,
                    entry = effective.entryId?.let { entriesById[it] }
                )
            }
            DaySheetState(
                date = date,
                plan = plan,
                slots = slots,
                notes = c.notes[date].orEmpty(),
                reminders = reminders
                    .filter { it.dateUtc == dateUtc }
                    .map { it.toDomain() },
                cycleCategory = c.pattern?.let {
                    ShiftCalculator.cycleCategory(date, it)
                },
                currencySymbol = settings?.currencySymbol ?: "₽"
            )
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    val uiState: StateFlow<CalendarUiState> = combine(
        currentMonth, cache, overlayCache, today, _refreshTick
    ) { month, c, overlay, _, _ ->
        buildUiState(month, c, overlay)
    }.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        CalendarUiState(isLoading = true)
    )

    fun setCurrentMonth(yearMonth: YearMonth) {
        currentMonth.value = yearMonth
    }

    /** Переключение «Месяц | Неделя»: сохраняем в DataStore и выходим из мультивыбора. */
    fun setViewMode(mode: CalendarViewMode) {
        if (viewMode.value == mode) return
        onSelectionDone()
        if (mode == CalendarViewMode.WEEK) _currentWeekStart.value = weekStartOf(_today.value)
        viewModelScope.launch { uiSettingsRepository.setViewMode(mode) }
    }

    /** Пейджер недель сообщает свою неделю, чтобы «Сегодня» могла вернуть назад. */
    fun setCurrentWeek(weekStart: LocalDate) {
        val normalized = weekStartOf(weekStart)
        if (_currentWeekStart.value != normalized) _currentWeekStart.value = normalized
    }

    // ---------- Таймер смены (clock-in / пауза / clock-out) ----------

    private val timeTrackRepository = TimeTrackRepository(application)

    /** Активная сессия таймера; null — смена не идёт. */
    val activeSession: StateFlow<ActiveSessionEntity?> = timeTrackRepository
        .observeActiveSession()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    /** Итог завершённой смены для snackbar (сбрасывается через [consumeSessionSummary]). */
    private val _sessionSummary = MutableStateFlow<SessionStopResult?>(null)
    val sessionSummary: StateFlow<SessionStopResult?> = _sessionSummary

    fun onSessionStart() {
        viewModelScope.launch { timeTrackRepository.start() }
    }

    fun onSessionPause() {
        viewModelScope.launch { timeTrackRepository.pause() }
    }

    fun onSessionResume() {
        viewModelScope.launch { timeTrackRepository.resume() }
    }

    fun onSessionStop() {
        viewModelScope.launch {
            val result = timeTrackRepository.stop() ?: return@launch
            _sessionSummary.value = result
            // В day_override попали фактические время и перерыв — обновляем календарь
            refreshToday()
        }
    }

    fun consumeSessionSummary() {
        _sessionSummary.value = null
    }

    fun selectToday() {
        refreshToday()
        val now = LocalDate.now()
        currentMonth.value = YearMonth.now()
        _currentWeekStart.value = weekStartOf(now)
    }

    /** Позиция скролла списка месяцев (восстановление при возврате на экран). */
    var savedScrollPosition: Pair<Int, Int>? = null
        private set

    fun saveScrollPosition(index: Int, offset: Int) {
        savedScrollPosition = index to offset
    }

    // ---------- Bottom Sheet: выбор дня и обработчики ----------

    /** Тап по дню: в режиме мультивыбора — переключить выбор, иначе открыть шторку. */
    fun onDayClick(date: LocalDate) {
        if (_multiSelect.value) toggleSelectedDate(date) else selectedDay.value = date
    }

    /** Долгое нажатие по ячейке: вход в режим мультивыбора и выбор этого дня. */
    fun onDayLongClick(date: LocalDate) {
        _multiSelect.value = true
        _selectedDates.update { it + date }
    }

    /** Явное открытие шторки дня (выходит из режима мультивыбора, если он активен). */
    fun openDaySheet(date: LocalDate) {
        if (_multiSelect.value) onSelectionDone()
        selectedDay.value = date
    }

    fun onSheetDismiss() {
        selectedDay.value = null
    }

    private fun toggleSelectedDate(date: LocalDate) {
        _selectedDates.update { selected ->
            if (date in selected) selected - date else selected + date
        }
    }

    /** «Готово»: выход из режима мультивыбора. */
    fun onSelectionDone() {
        _multiSelect.value = false
        _selectedDates.value = emptySet()
    }

    /** «Применить тип»: на каждую выбранную дату — один слот этого типа (время по умолчанию). */
    fun onApplyTypeToSelection(shiftTypeId: Long) {
        val dates = _selectedDates.value
        if (dates.isEmpty()) return
        viewModelScope.launch {
            val c = cache.value ?: return@launch
            val dateUtcs = dates.map { DateTimeConverters.localDateToUtcMillis(it) }
            dayEntryStore.applyShiftType(c.profile.id, dateUtcs, shiftTypeId)
            rescheduleAlarms()
        }
    }

    /** «Очистить»: удалить записи на выбранных датах — дни вернутся к циклу. */
    fun onClearSelectedEntries() {
        val dates = _selectedDates.value
        if (dates.isEmpty()) return
        viewModelScope.launch {
            val c = cache.value ?: return@launch
            val dateUtcs = dates.map { DateTimeConverters.localDateToUtcMillis(it) }
            dayEntryStore.clearDates(c.profile.id, dateUtcs)
            rescheduleAlarms()
        }
    }

    /**
     * «Копировать на…»: все слоты дня [date] (записи day_entries либо
     * материализованный цикл) переносятся на даты по режиму [target].
     * Записи на целевых датах заменяются в одной транзакции.
     */
    fun onCopyDay(
        date: LocalDate,
        target: CopyDayTarget,
        from: LocalDate? = null,
        to: LocalDate? = null
    ) {
        viewModelScope.launch {
            val c = cache.value ?: return@launch
            val targets = DayCopyHelper.targetDates(date, target, from, to)
            if (targets.isEmpty()) return@launch
            val dateUtc = DateTimeConverters.localDateToUtcMillis(date)
            val sourceEntries = c.overrides.filter { it.dateUtc == dateUtc }
            val slots = DayCopyHelper.slotsToCopy(
                profileId = c.profile.id,
                sourceEntries = sourceEntries,
                plan = dayPlan(c, date),
                shiftTypes = c.shiftTypes
            )
            if (slots.isEmpty()) return@launch
            val entriesByDate = targets.associate { targetDate ->
                DateTimeConverters.localDateToUtcMillis(targetDate) to
                    DayCopyHelper.materialize(slots, targetDate).map { it.toNewEntity() }
            }
            dayEntryStore.replaceDates(c.profile.id, entriesByDate)
            selectedDay.value = null
            rescheduleAlarms()
        }
    }

    // ---------- Deep link из виджета ----------

    /** Запрос на открытие BottomSheet для конкретной даты (из виджета). */
    private val _openDateRequest = MutableStateFlow<LocalDate?>(null)
    val openDateRequest: StateFlow<LocalDate?> = _openDateRequest

    fun requestOpenDate(date: LocalDate) {
        _openDateRequest.value = date
    }

    fun consumeOpenDateRequest() {
        _openDateRequest.value = null
    }

    private fun dayPlan(c: CalendarCache, date: LocalDate): DayPlan =
        ShiftCalculator.getDayPlan(
            c.profile.id, date, c.pattern, c.overrides, c.shiftTypes
        )

    private fun fallbackSlotShiftTypeId(c: CalendarCache, date: LocalDate): Long? =
        dayPlan(c, date).primary?.shiftTypeId

    /**
     * Если день ещё не имеет записей, но в цикле есть рабочий слот —
     * материализуем его, чтобы «+ Добавить смену» не потеряла слот цикла.
     */
    private suspend fun materializeCycleSlot(c: CalendarCache, date: LocalDate) {
        val dateUtc = DateTimeConverters.localDateToUtcMillis(date)
        val hasEntries = c.overrides.any { it.dateUtc == dateUtc }
        val primary = if (hasEntries) null else dayPlan(c, date).primary
        val typeId = primary?.takeIf { it.isWorking }?.shiftTypeId
        if (typeId != null) {
            dayEntryStore.addEntry(c.profile.id, dateUtc, typeId)
        }
    }

    private fun isSameAsCycleSlot(plan: DayPlan, category: ShiftCategory, typeId: Long): Boolean {
        val primary = plan.primary ?: return false
        return primary.category == category && primary.shiftTypeId == typeId
    }

    /** «+ Добавить смену»: добавляет новый слот в конец дня. */
    fun onAddSlot(date: LocalDate) {
        viewModelScope.launch {
            val c = cache.value ?: return@launch
            val dateUtc = DateTimeConverters.localDateToUtcMillis(date)
            materializeCycleSlot(c, date)
            val defaultType = c.shiftTypes.firstOrNull {
                it.category in WORKING_CATEGORIES
            } ?: c.shiftTypes.firstOrNull() ?: return@launch
            dayEntryStore.addEntry(c.profile.id, dateUtc, defaultType.id)
            rescheduleAlarms()
        }
    }

    /** Удаляет один слот; если слотов не осталось — день вернётся к циклу. */
    fun onDeleteSlot(entryId: Long) {
        viewModelScope.launch {
            dayEntryStore.deleteEntry(entryId)
            rescheduleAlarms()
        }
    }

    /** Смена типа конкретного слота (entryId = null — редактирование слота цикла). */
    fun onSlotShiftSelected(date: LocalDate, entryId: Long?, category: ShiftCategory) {
        viewModelScope.launch {
            val c = cache.value ?: return@launch
            val shiftType = c.shiftTypes.firstOrNull { it.category == category } ?: return@launch
            val dateUtc = DateTimeConverters.localDateToUtcMillis(date)
            val plan = dayPlan(c, date)
            if (entryId == null && isSameAsCycleSlot(plan, category, shiftType.id)) {
                return@launch
            }
            val fallback = fallbackSlotShiftTypeId(c, date) ?: shiftType.id
            dayEntryStore.mutate(
                entryId = entryId,
                profileId = c.profile.id,
                dateUtc = dateUtc,
                fallbackShiftTypeId = fallback,
                createIfMissing = true
            ) { entry ->
                // При смене категории сбрасываем кастомное время, остальное сохраняем
                if (entry.shiftTypeId != shiftType.id) {
                    entry.copy(
                        shiftTypeId = shiftType.id,
                        customStartTime = null,
                        customEndTime = null
                    )
                } else {
                    entry.copy(shiftTypeId = shiftType.id)
                }
            }
            rescheduleAlarms()
        }
    }

    fun onSlotTimeCustomized(
        date: LocalDate,
        entryId: Long?,
        start: String?,
        end: String?
    ) {
        viewModelScope.launch {
            val c = cache.value ?: return@launch
            val dateUtc = DateTimeConverters.localDateToUtcMillis(date)
            val hasEntries = c.overrides.any { it.dateUtc == dateUtc }
            val hasCustomRange = start != null || end != null
            if (entryId == null && !hasEntries && !hasCustomRange) return@launch
            val fallback = fallbackSlotShiftTypeId(c, date)
            dayEntryStore.mutate(
                entryId = entryId,
                profileId = c.profile.id,
                dateUtc = dateUtc,
                fallbackShiftTypeId = fallback,
                createIfMissing = start != null || end != null
            ) { entry -> entry.copy(customStartTime = start, customEndTime = end) }
            rescheduleAlarms()
        }
    }

    fun onSlotBreakMinutesSet(date: LocalDate, entryId: Long?, breakMinutes: Int?) {
        viewModelScope.launch {
            val c = cache.value ?: return@launch
            val dateUtc = DateTimeConverters.localDateToUtcMillis(date)
            val value = breakMinutes?.takeIf { it >= 0 }
            val hasEntries = c.overrides.any { it.dateUtc == dateUtc }
            if (entryId == null && value == null && !hasEntries) return@launch
            dayEntryStore.mutate(
                entryId = entryId,
                profileId = c.profile.id,
                dateUtc = dateUtc,
                fallbackShiftTypeId = fallbackSlotShiftTypeId(c, date),
                createIfMissing = value != null
            ) { entry -> entry.copy(breakMinutes = value) }
            rescheduleAlarms()
        }
    }

    fun onSlotCustomPaySet(date: LocalDate, entryId: Long?, amount: Double?) {
        viewModelScope.launch {
            val c = cache.value ?: return@launch
            val dateUtc = DateTimeConverters.localDateToUtcMillis(date)
            val value = amount?.takeIf { it > 0.0 }
            val hasEntries = c.overrides.any { it.dateUtc == dateUtc }
            if (entryId == null && value == null && !hasEntries) return@launch
            dayEntryStore.mutate(
                entryId = entryId,
                profileId = c.profile.id,
                dateUtc = dateUtc,
                fallbackShiftTypeId = fallbackSlotShiftTypeId(c, date),
                createIfMissing = value != null
            ) { entry -> entry.copy(customPayAmount = value) }
            rescheduleAlarms()
        }
    }

    fun onSlotAlarmSet(date: LocalDate, entryId: Long?, time: String?) {
        viewModelScope.launch {
            val c = cache.value ?: return@launch
            val dateUtc = DateTimeConverters.localDateToUtcMillis(date)
            val hasEntries = c.overrides.any { it.dateUtc == dateUtc }
            if (entryId == null && time == null && !hasEntries) return@launch
            dayEntryStore.mutate(
                entryId = entryId,
                profileId = c.profile.id,
                dateUtc = dateUtc,
                fallbackShiftTypeId = fallbackSlotShiftTypeId(c, date),
                createIfMissing = time != null
            ) { entry -> entry.copy(manualAlarmTime = time) }
            rescheduleAlarms()
        }
    }

    /** Пересчёт будильника и напоминаний после изменения дня. */
    private fun rescheduleAlarms() {
        val app = getApplication<Application>()
        viewModelScope.launch {
            AlarmScheduler.scheduleNextAlarm(app)
            ReminderScheduler.scheduleAll(app)
            WidgetScheduler.scheduleNow(app)
        }
    }

    fun onNoteAdded(date: LocalDate, text: String, isYearlyRecurring: Boolean = false) {
        viewModelScope.launch {
            val c = cache.value ?: return@launch
            val existing = c.notes[date].orEmpty()
            if (existing.size >= 3 || text.isBlank()) return@launch
            db.noteDao().insert(
                NoteEntity(
                    profileId = c.profile.id,
                    dateUtc = DateTimeConverters.localDateToUtcMillis(date),
                    position = existing.size,
                    text = text,
                    isYearlyRecurring = isYearlyRecurring
                )
            )
        }
    }

    fun onNoteDeleted(note: Note) {
        viewModelScope.launch {
            val c = cache.value ?: return@launch
            db.noteDao().delete(
                NoteEntity(
                    id = note.id,
                    profileId = c.profile.id,
                    dateUtc = note.dateUtc,
                    position = note.position,
                    text = note.text,
                    isYearlyRecurring = note.isYearlyRecurring
                )
            )
        }
    }

    /** Удаляет все слоты дня — день возвращается к паттерну цикла. */
    fun onResetToCycleClicked(date: LocalDate) {
        viewModelScope.launch {
            val c = cache.value ?: return@launch
            val dateUtc = DateTimeConverters.localDateToUtcMillis(date)
            dayEntryStore.deleteDate(c.profile.id, dateUtc)
            rescheduleAlarms()
        }
    }

    // ---------- Напоминания ----------

    fun onReminderAdded(date: LocalDate, time: String, message: String) {
        viewModelScope.launch {
            val c = cache.value ?: return@launch
            if (message.isBlank()) return@launch
            db.reminderDao().insert(
                ReminderEntity(
                    profileId = c.profile.id,
                    dateUtc = DateTimeConverters.localDateToUtcMillis(date),
                    timeOfDay = time,
                    message = message.trim(),
                    isEnabled = true
                )
            )
            ReminderScheduler.scheduleAll(getApplication())
        }
    }

    fun onReminderDeleted(reminder: Reminder) {
        viewModelScope.launch {
            val c = cache.value ?: return@launch
            db.reminderDao().delete(
                ReminderEntity(
                    id = reminder.id,
                    profileId = c.profile.id,
                    dateUtc = reminder.dateUtc,
                    timeOfDay = reminder.timeOfDay,
                    message = reminder.message,
                    isEnabled = reminder.isEnabled
                )
            )
            ReminderScheduler.cancel(getApplication(), reminder.id)
        }
    }

    fun onReminderToggled(reminder: Reminder, enabled: Boolean) {
        viewModelScope.launch {
            val c = cache.value ?: return@launch
            db.reminderDao().update(
                ReminderEntity(
                    id = reminder.id,
                    profileId = c.profile.id,
                    dateUtc = reminder.dateUtc,
                    timeOfDay = reminder.timeOfDay,
                    message = reminder.message,
                    isEnabled = enabled
                )
            )
            ReminderScheduler.scheduleAll(getApplication())
        }
    }

    fun buildMonthDaysCached(
        yearMonth: YearMonth,
        c: CalendarCache,
        overlay: CalendarCache? = null,
        today: LocalDate = _today.value
    ): List<DayCell> =
        monthCellsCache.getOrPut(MonthCellsKey(c, overlay, yearMonth, today)) {
            buildMonthDays(yearMonth, c, overlay, today)
        }

    /** Строит ячейки сетки для месяца (6 недель x 7 дней, понедельник — первый). */
    fun buildMonthDays(
        yearMonth: YearMonth,
        c: CalendarCache,
        overlay: CalendarCache? = null,
        today: LocalDate = LocalDate.now()
    ): List<DayCell> {
        val firstOfMonth = yearMonth.atDay(1)
        // Смещение первого дня: понедельник = 0
        val leadingBlanks = (firstOfMonth.dayOfWeek.value - 1).mod(7)
        val daysInMonth = yearMonth.lengthOfMonth()

        val cells = mutableListOf<DayCell>()
        for (i in 0 until leadingBlanks) {
            cells += DayCell(
                date = firstOfMonth.minusDays((leadingBlanks - i).toLong()),
                dayOfMonth = firstOfMonth.minusDays((leadingBlanks - i).toLong()).dayOfMonth,
                effective = null,
                isToday = false,
                isWeekend = false,
                inCurrentMonth = false,
                hasNotes = false
            )
        }
        for (d in 1..daysInMonth) {
            val date = yearMonth.atDay(d)
            val plan = ShiftCalculator.getDayPlan(
                profileId = c.profile.id,
                date = date,
                pattern = c.pattern,
                overrides = c.overrides,
                shiftTypes = c.shiftTypes
            )
            val effective = plan.primary
            val typeColor = effective?.shiftTypeId?.let { id ->
                c.shiftTypes.firstOrNull { it.id == id }?.color
            }
            // Смена профиля-оверлея на ту же дату (если включён)
            val overlayPlan = overlay?.let {
                ShiftCalculator.getDayPlan(
                    profileId = it.profile.id,
                    date = date,
                    pattern = it.pattern,
                    overrides = it.overrides,
                    shiftTypes = it.shiftTypes
                )
            }
            cells += DayCell(
                date = date,
                dayOfMonth = d,
                effective = effective,
                isToday = date == today,
                isWeekend = date.dayOfWeek.value >= 6,
                inCurrentMonth = true,
                hasNotes = !c.notes[date].isNullOrEmpty(),
                hasReminders = date in c.reminderDates,
                colorHex = typeColor,
                overlayColorHex = overlayColorHex(
                    overlayPlan?.primary,
                    overlay?.shiftTypes.orEmpty()
                ),
                slotCount = plan.workingSlotCount
            )
        }
        // Хвост до кратного 7
        val remainder = cells.size.mod(7)
        if (remainder != 0) {
            val lastDate = yearMonth.atDay(daysInMonth)
            for (i in 1..(7 - remainder)) {
                val date = lastDate.plusDays(i.toLong())
                cells += DayCell(
                    date = date,
                    dayOfMonth = date.dayOfMonth,
                    effective = null,
                    isToday = false,
                    isWeekend = false,
                    inCurrentMonth = false,
                    hasNotes = false
                )
            }
        }
        return cells
    }

    /** Цвет полоски оверлея: цвет типа смены, иначе цвет категории. */
    private fun overlayColorHex(eff: EffectiveDay?, types: List<ShiftType>): String? {
        if (eff == null || !eff.isWorking) return null
        eff.shiftTypeId?.let { id ->
            types.firstOrNull { it.id == id }?.color
        }?.let { return it }
        val argb = ShiftColors.forCategory(eff.category).toArgb()
        return String.format("#%06X", 0xFFFFFF and argb)
    }

    private fun buildUiState(
        month: YearMonth,
        c: CalendarCache?,
        overlay: CalendarCache? = null
    ): CalendarUiState {
        if (c == null) return CalendarUiState(isLoading = true)

        val now = LocalDateTime.now()
        val status = CurrentShiftResolver.getTodayStatus(
            now = now,
            profileId = c.profile.id,
            pattern = c.pattern,
            overrides = c.overrides,
            shiftTypes = c.shiftTypes
        )
        var overlayCurrent: EffectiveDay? = null
        var overlayNext: EffectiveDay? = null
        var overlayRunning = false
        if (overlay != null) {
            val os = CurrentShiftResolver.getTodayStatus(
                now = now,
                profileId = overlay.profile.id,
                pattern = overlay.pattern,
                overrides = overlay.overrides,
                shiftTypes = overlay.shiftTypes
            )
            overlayCurrent = os.todayShift
            overlayNext = os.nextShift
            overlayRunning = os.isRunning
        }
        return CalendarUiState(
            isLoading = false,
            month = month,
            currentShift = status.todayShift,
            currentShiftRunning = status.isRunning,
            nextShift = status.nextShift,
            overlayName = overlay?.profile?.name,
            overlayCurrentShift = overlayCurrent,
            overlayCurrentShiftRunning = overlayRunning,
            overlayNextShift = overlayNext
        )
    }

    // ---------- PDF-экспорт месяца ----------

    /**
     * Собирает PDF календаря за указанный месяц.
     * Возвращает байты PDF или null, если нет профиля/паттерна.
     */
    suspend fun exportMonthPdf(month: YearMonth): ByteArray? {
        val profileEntity = activeProfileFlow(db.profileDao(), uiSettingsRepository).first() ?: return null
        val patternEntity = db.shiftPatternDao()
            .getByProfileId(profileEntity.id).first() ?: return null
        val types = db.shiftTypeDao().getShiftTypes(profileEntity.id).first()
            .map { it.toDomain() }
        val overrides = db.dayEntryDao()
            .getEntriesForMonth(profileEntity.id, 0L, Long.MAX_VALUE).first()
            .map { it.toDomain() }
        val settings = db.profileSettingsDao()
            .getByProfileId(profileEntity.id).first()?.toDomain()

        val profile = profileEntity.toDomain()
        val pattern = patternEntity.toDomain()
        val cache = CalendarCache(
            profile = profile,
            pattern = pattern,
            shiftTypes = types,
            overrides = overrides
        )
        val cells = buildMonthDays(month, cache)

        val stats = StatsCalculator.calculateStats(
            period = StatsPeriod(month.atDay(1), month.plusMonths(1).atDay(1)),
            profile = profile,
            shiftTypes = types,
            pattern = pattern,
            overrides = overrides,
            settings = settings
        )
        val app = getApplication<Application>()
        val statsLine = app.getString(
            R.string.pdf_stats_line,
            "%.1f".format(stats.totalHours),
            formatPdfMoney(stats.netPay, settings?.currencySymbol ?: "₽")
        )

        val pdfDays = cells.map { cell ->
            val colorInt = cell.colorHex?.let {
                runCatching { it.toColorInt() }.getOrNull()
            } ?: cell.effective?.let {
                ShiftColors.forCategory(it.category).toArgb()
            }
            PdfDayCell(
                dayOfMonth = cell.dayOfMonth,
                inMonth = cell.inCurrentMonth,
                isToday = cell.isToday,
                isWeekend = cell.isWeekend,
                shiftColor = if (cell.effective?.category == ShiftCategory.OFF) null else colorInt,
                isOff = cell.effective?.category == ShiftCategory.OFF,
                slotCount = cell.slotCount
            )
        }
        val legend = types.map { t ->
            PdfLegendItem(
                color = runCatching { t.color.toColorInt() }
                    .getOrNull() ?: ShiftColors.forCategory(t.category).toArgb(),
                name = t.displayName.ifBlank { t.category.name }
            )
        }
        val weekdayLabels = (1..7).map { day ->
            java.time.DayOfWeek.of(day)
                .getDisplayName(java.time.format.TextStyle.SHORT, java.util.Locale.getDefault())
        }

        return MonthPdfExporter.buildPdf(
            monthTitle = monthTitle(month, java.util.Locale.getDefault()),
            profileName = profile.name,
            weekdayLabels = weekdayLabels,
            days = pdfDays,
            legend = legend,
            statsLine = statsLine,
            appName = "SmenaDay"
        )
    }

    private fun formatPdfMoney(value: Double, currency: String): String {
        val rounded = kotlin.math.round(value).toLong()
        val formatted = String.format(java.util.Locale.getDefault(), "%,d", rounded)
            .replace(',', ' ')
        return "$formatted $currency"
    }

    // ---------- Mappers entity -> domain ----------

    private fun ProfileSettingsEntity.toDomain() = ProfileSettings(
        currencySymbol = currencySymbol,
        taxPercent = taxPercent,
        taxDisplayMode = taxDisplayMode,
        hourPrecision = hourPrecision,
        nightIntervalStart = nightIntervalStart,
        nightIntervalEnd = nightIntervalEnd,
        payMode = payMode,
        monthlySalary = monthlySalary,
        salaryShiftTypeIds = salaryShiftTypeIds
    )

    private fun ProfileEntity.toDomain() = Profile(
        id = id, externalId = externalId, name = name, isOwn = isOwn,
        color = color, createdAt = createdAt, updatedAt = updatedAt, deviceId = deviceId
    )

    private fun ShiftPatternEntity.toDomain() = ShiftPattern(
        id = id, profileId = profileId, anchorDateUtc = anchorDateUtc,
        cycleLength = cycleLength, sequence = sequence, startDateUtc = startDateUtc
    )

    private fun ShiftTypeEntity.toDomain() = ShiftType(
        id = id, profileId = profileId, category = category,
        displayName = displayName, color = color,
        defaultStartTime = defaultStartTime, defaultEndTime = defaultEndTime,
        payMethod = payMethod, payAmount = payAmount,
        salaryNormHoursMonth = salaryNormHoursMonth,
        nightBonusType = nightBonusType, nightBonusValue = nightBonusValue,
        alarmMinutesBefore = alarmMinutesBefore, isPaid = isPaid,
        paidFixedPerDay = paidFixedPerDay,
        isFullNightShift = isFullNightShift,
        isSalaryDerived = isSalaryDerived,
        defaultBreakMinutes = defaultBreakMinutes
    )

    private fun DayEntryEntity.toDomain() = DayEntry(
        id = id, profileId = profileId, dateUtc = dateUtc, sortOrder = sortOrder,
        shiftTypeId = shiftTypeId, customStartTime = customStartTime,
        customEndTime = customEndTime, manualAlarmTime = manualAlarmTime,
        customPayAmount = customPayAmount, breakMinutes = breakMinutes
    )

    private fun NoteEntity.toDomain() = Note(
        id = id, profileId = profileId, dateUtc = dateUtc,
        position = position, text = text,
        isYearlyRecurring = isYearlyRecurring
    )

    private fun ReminderEntity.toDomain() = Reminder(
        id = id, profileId = profileId, dateUtc = dateUtc,
        timeOfDay = timeOfDay, message = message, isEnabled = isEnabled
    )
}
