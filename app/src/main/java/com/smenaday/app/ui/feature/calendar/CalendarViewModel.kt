package com.smenaday.app.ui.feature.calendar

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.smenaday.app.core.alarm.AlarmScheduler
import com.smenaday.app.core.database.AppDatabase
import com.smenaday.app.core.database.entity.ActiveSessionEntity
import com.smenaday.app.core.database.entity.DayOverrideEntity
import com.smenaday.app.core.database.entity.NoteEntity
import com.smenaday.app.core.database.entity.ProfileEntity
import com.smenaday.app.core.database.entity.ProfileSettingsEntity
import com.smenaday.app.core.database.entity.ReminderEntity
import com.smenaday.app.core.database.entity.ShiftPatternEntity
import com.smenaday.app.R
import com.smenaday.app.core.database.entity.ShiftTypeEntity
import com.smenaday.app.core.datastore.UiSettingsRepository
import com.smenaday.app.core.datastore.activeProfileFlow
import com.smenaday.app.core.domain.CurrentShiftResolver
import com.smenaday.app.core.domain.StatsCalculator
import com.smenaday.app.core.domain.StatsPeriod
import com.smenaday.app.core.domain.DateTimeConverters
import com.smenaday.app.core.domain.EffectiveDay
import com.smenaday.app.core.domain.ShiftCalculator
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
import com.smenaday.app.core.model.domain.DayOverride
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

data class CalendarUiState(
    val isLoading: Boolean = true,
    val month: YearMonth? = null,
    /** Смена на сегодня (идёт сейчас или запланирована на сегодня). */
    val currentShift: EffectiveDay? = null,
    /** Идёт ли сегодняшняя смена прямо сейчас. */
    val currentShiftRunning: Boolean = false,
    /** Следующая рабочая смена после сегодняшней. */
    val nextShift: EffectiveDay? = null,
    val overlayName: String? = null,
    val overlayCurrentShift: EffectiveDay? = null,
    val overlayCurrentShiftRunning: Boolean = false,
    val overlayNextShift: EffectiveDay? = null
)

/** Кэш доменных данных для построения сетки месяца. */
data class CalendarCache(
    val profile: Profile,
    val pattern: ShiftPattern,
    val shiftTypes: List<ShiftType>,
    val overrides: List<DayOverride>,
    val notes: Map<LocalDate, List<Note>> = emptyMap(),
    val reminderDates: Set<LocalDate> = emptySet()
)

data class DayCell(
    val date: LocalDate,
    val dayOfMonth: Int,
    val effective: EffectiveDay?,
    val isToday: Boolean,
    val isWeekend: Boolean,
    val inCurrentMonth: Boolean,
    val hasNotes: Boolean = false,
    val hasReminders: Boolean = false,
    val colorHex: String? = null,
    val overlayColorHex: String? = null
)

/** Состояние нижнего меню для выбранного дня. */
data class DaySheetState(
    val date: LocalDate,
    val effective: EffectiveDay?,
    val override: DayOverride?,
    val notes: List<Note>,
    val reminders: List<Reminder> = emptyList(),
    /** Категория по циклу паттерна (без учёта override). */
    val cycleCategory: ShiftCategory? = null,
    /** Категория, выбранная в override (null — override нет). */
    val overrideCategory: ShiftCategory? = null,
    /** Символ валюты профиля — для подсказки «По умолчанию: …» в поле оплаты. */
    val currencySymbol: String = "₽"
)

/** Ключ LRU-кэша сеток месяцев. [today] входит в ключ: иначе процесс,
 *  проживший ночь, отдаёт из кэша подсветку вчерашнего дня. */
internal data class MonthCellsKey(
    val cache: CalendarCache,
    val overlay: CalendarCache?,
    val month: YearMonth,
    val today: LocalDate
)

class CalendarViewModel(application: Application) : AndroidViewModel(application) {

    private val db = AppDatabase.getInstance(application)
    private val uiSettingsRepository = UiSettingsRepository(application)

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
        viewModelScope.launch {
            uiSettingsRepository.setActiveProfileId(profileId)
        }
    }

    /** Все профили (свой + импортированные) — для шторки «Профили». */
    val profiles: StateFlow<List<Profile>> = db.profileDao().getAll()
        .map { list -> list.map { it.toDomain() } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // ---------- Overlay (второй профиль поверх календаря) ----------

    /** id профиля-оверлея; null — наложение выключено. */
    private val overlayIdFlow = MutableStateFlow<Long?>(null)
    val overlayProfileId: StateFlow<Long?> = overlayIdFlow

    fun setOverlayProfile(profileId: Long?) {
        overlayIdFlow.value = profileId
        viewModelScope.launch {
            uiSettingsRepository.setOverlayProfileId(profileId)
        }
    }

    private val overlayProfileFlow = overlayIdFlow.flatMapLatest { id ->
        if (id == null) flowOf(null) else db.profileDao().getById(id)
    }

    private val overlayPatternFlow = overlayIdFlow.flatMapLatest { id ->
        if (id == null) flowOf(null)
        else db.shiftPatternDao().getByProfileId(id)
    }

    private val overlayTypesFlow = overlayIdFlow.flatMapLatest { id ->
        if (id == null) flowOf(emptyList())
        else db.shiftTypeDao().getShiftTypes(id)
    }

    private val overlayOverridesFlow = overlayIdFlow.flatMapLatest { id ->
        if (id == null) flowOf(emptyList())
        else db.dayOverrideDao().getOverridesForMonth(id, 0L, Long.MAX_VALUE)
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
        // Восстанавливаем сохранённый выбор оверлея из DataStore
        viewModelScope.launch {
            uiSettingsRepository.settings.first().overlayProfileId?.let {
                overlayIdFlow.value = it
            }
        }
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
        else db.dayOverrideDao().getOverridesForMonth(p.id, 0L, Long.MAX_VALUE)
    }

    private val currentMonthRef = MutableStateFlow(YearMonth.now())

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

    val daySheetState: StateFlow<DaySheetState?> = combine(
        selectedDay, cache, remindersFlow, settingsFlow
    ) { date, c, reminders, settings ->
        if (date == null || c == null) {
            null
        } else {
            val effective = ShiftCalculator.getEffectiveDay(
                profileId = c.profile.id,
                date = date,
                pattern = c.pattern,
                overrides = c.overrides,
                shiftTypes = c.shiftTypes
            )
            val dayOverride = c.overrides.firstOrNull {
                it.dateUtc == DateTimeConverters.localDateToUtcMillis(date)
            }
            DaySheetState(
                date = date,
                effective = effective,
                override = dayOverride,
                notes = c.notes[date].orEmpty(),
                reminders = reminders
                    .filter { it.dateUtc == DateTimeConverters.localDateToUtcMillis(date) }
                    .map { it.toDomain() },
                cycleCategory = c.pattern?.let {
                    ShiftCalculator.cycleCategory(date, it)
                },
                overrideCategory = dayOverride?.shiftTypeId?.let { id ->
                    c.shiftTypes.firstOrNull { it.id == id }?.category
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
        currentMonth.value = YearMonth.now()
    }

    /** Позиция скролла списка месяцев (восстановление при возврате на экран). */
    var savedScrollPosition: Pair<Int, Int>? = null
        private set

    fun saveScrollPosition(index: Int, offset: Int) {
        savedScrollPosition = index to offset
    }

    // ---------- Bottom Sheet: выбор дня и обработчики ----------

    fun onDayClick(date: LocalDate) {
        selectedDay.value = date
    }

    fun onSheetDismiss() {
        selectedDay.value = null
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

    private suspend fun upsertOverride(
        date: LocalDate,
        shiftTypeId: Long,
        customStartTime: String?,
        customEndTime: String?,
        manualAlarmTime: String?,
        customPayAmount: Double? = null,
        breakMinutes: Int? = null
    ) {
        val c = cache.value ?: return
        val dateUtc = DateTimeConverters.localDateToUtcMillis(date)
        val existing = c.overrides.firstOrNull { it.dateUtc == dateUtc }
        val resolvedBreak = breakMinutes ?: existing?.breakMinutes
        if (existing != null) {
            db.dayOverrideDao().update(
                DayOverrideEntity(
                    id = existing.id,
                    profileId = c.profile.id,
                    dateUtc = dateUtc,
                    shiftTypeId = shiftTypeId,
                    customStartTime = customStartTime,
                    customEndTime = customEndTime,
                    manualAlarmTime = manualAlarmTime,
                    customPayAmount = customPayAmount,
                    breakMinutes = resolvedBreak
                )
            )
        } else {
            db.dayOverrideDao().insert(
                DayOverrideEntity(
                    profileId = c.profile.id,
                    dateUtc = dateUtc,
                    shiftTypeId = shiftTypeId,
                    customStartTime = customStartTime,
                    customEndTime = customEndTime,
                    manualAlarmTime = manualAlarmTime,
                    customPayAmount = customPayAmount,
                    breakMinutes = resolvedBreak
                )
            )
        }
    }

    fun onBreakMinutesSet(date: LocalDate, breakMinutes: Int?) {
        viewModelScope.launch {
            val c = cache.value ?: return@launch
            val dateUtc = DateTimeConverters.localDateToUtcMillis(date)
            val existing = c.overrides.firstOrNull { it.dateUtc == dateUtc }
            val shiftTypeId = existing?.shiftTypeId
                ?: c.shiftTypes.firstOrNull {
                    it.category == ShiftCalculator.getEffectiveDay(
                        c.profile.id, date, c.pattern, c.overrides, c.shiftTypes
                    ).category
                }?.id
                ?: return@launch
            val value = breakMinutes?.takeIf { it >= 0 }
            if (value == null && existing?.breakMinutes == null) return@launch
            upsertOverride(
                date = date,
                shiftTypeId = shiftTypeId,
                customStartTime = existing?.customStartTime,
                customEndTime = existing?.customEndTime,
                manualAlarmTime = existing?.manualAlarmTime,
                customPayAmount = existing?.customPayAmount,
                breakMinutes = value
            )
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

    /** Смена типа дня. Если override уже есть — обновляем, иначе создаём. */
    fun onShiftSelected(date: LocalDate, category: ShiftCategory) {
        viewModelScope.launch {
            val c = cache.value ?: return@launch
            val shiftType = c.shiftTypes.firstOrNull { it.category == category } ?: return@launch
            val dateUtc = DateTimeConverters.localDateToUtcMillis(date)
            val existing = c.overrides.firstOrNull { it.dateUtc == dateUtc }
            // Повторный тап по типу, который уже даёт цикл, — не создаём override
            if (existing == null &&
                ShiftCalculator.getEffectiveDay(
                    c.profile.id, date, c.pattern, c.overrides, c.shiftTypes
                ).category == category
            ) {
                return@launch
            }
            // При смене категории сбрасываем кастомное время, будильник сохраняем
            upsertOverride(
                date = date,
                shiftTypeId = shiftType.id,
                customStartTime = null,
                customEndTime = null,
                manualAlarmTime = existing?.manualAlarmTime,
                customPayAmount = existing?.customPayAmount
            )
            rescheduleAlarms()
        }
    }

    /** Кастомное время смены (null — вернуться к дефолту типа). */
    fun onTimeCustomized(date: LocalDate, start: String?, end: String?) {
        viewModelScope.launch {
            val c = cache.value ?: return@launch
            val dateUtc = DateTimeConverters.localDateToUtcMillis(date)
            val existing = c.overrides.firstOrNull { it.dateUtc == dateUtc }
            val shiftTypeId = existing?.shiftTypeId
                ?: c.shiftTypes.firstOrNull {
                    it.category == ShiftCalculator.getEffectiveDay(
                        c.profile.id, date, c.pattern, c.overrides, c.shiftTypes
                    ).category
                }?.id
                ?: return@launch
            // null-время без существующего override — день и так на дефолте, override не нужен
            if (start == null && end == null && existing == null) return@launch
            upsertOverride(
                date = date,
                shiftTypeId = shiftTypeId,
                customStartTime = start,
                customEndTime = end,
                manualAlarmTime = existing?.manualAlarmTime,
                customPayAmount = existing?.customPayAmount
            )
            rescheduleAlarms()
        }
    }

    /** null — будильник по правилу (alarmMinutesBefore), иначе "HH:mm". */
    fun onAlarmSet(date: LocalDate, time: String?) {
        viewModelScope.launch {
            val c = cache.value ?: return@launch
            val dateUtc = DateTimeConverters.localDateToUtcMillis(date)
            val existing = c.overrides.firstOrNull { it.dateUtc == dateUtc }
            val shiftTypeId = existing?.shiftTypeId
                ?: c.shiftTypes.firstOrNull {
                    it.category == ShiftCalculator.getEffectiveDay(
                        c.profile.id, date, c.pattern, c.overrides, c.shiftTypes
                    ).category
                }?.id
                ?: return@launch
            // «По правилу» при отсутствии override — уже так, override не создаём
            if (time == null && existing?.manualAlarmTime == null) return@launch
            upsertOverride(
                date = date,
                shiftTypeId = shiftTypeId,
                customStartTime = existing?.customStartTime,
                customEndTime = existing?.customEndTime,
                manualAlarmTime = time,
                customPayAmount = existing?.customPayAmount
            )
            rescheduleAlarms()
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

    /** Удаляет DayOverride — день возвращается к паттерну цикла. */
    fun onResetToCycleClicked(date: LocalDate) {
        viewModelScope.launch {
            val c = cache.value ?: return@launch
            val existing = c.overrides.firstOrNull {
                it.dateUtc == DateTimeConverters.localDateToUtcMillis(date)
            } ?: return@launch
            db.dayOverrideDao().delete(
                DayOverrideEntity(
                    id = existing.id,
                    profileId = c.profile.id,
                    dateUtc = existing.dateUtc,
                    shiftTypeId = existing.shiftTypeId,
                    customStartTime = existing.customStartTime,
                    customEndTime = existing.customEndTime,
                    manualAlarmTime = existing.manualAlarmTime,
                    customPayAmount = existing.customPayAmount
                )
            )
            rescheduleAlarms()
        }
    }

    /**
     * Своя оплата за конкретный день (null/<=0 — вернуться к ставке типа смены).
     * Создаёт override при необходимости.
     */
    fun onCustomPaySet(date: LocalDate, amount: Double?) {
        viewModelScope.launch {
            val c = cache.value ?: return@launch
            val dateUtc = DateTimeConverters.localDateToUtcMillis(date)
            val existing = c.overrides.firstOrNull { it.dateUtc == dateUtc }
            val shiftTypeId = existing?.shiftTypeId
                ?: c.shiftTypes.firstOrNull {
                    it.category == ShiftCalculator.getEffectiveDay(
                        c.profile.id, date, c.pattern, c.overrides, c.shiftTypes
                    ).category
                }?.id
                ?: return@launch
            val value = amount?.takeIf { it > 0.0 }
            // Пустое значение и нет override — уже дефолт, ничего не делаем
            if (value == null && existing?.customPayAmount == null) return@launch
            upsertOverride(
                date = date,
                shiftTypeId = shiftTypeId,
                customStartTime = existing?.customStartTime,
                customEndTime = existing?.customEndTime,
                manualAlarmTime = existing?.manualAlarmTime,
                customPayAmount = value
            )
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
            val effective = ShiftCalculator.getEffectiveDay(
                profileId = c.profile.id,
                date = date,
                pattern = c.pattern,
                overrides = c.overrides,
                shiftTypes = c.shiftTypes
            )
            val typeColor = effective?.shiftTypeId?.let { id ->
                c.shiftTypes.firstOrNull { it.id == id }?.color
            }
            // Смена профиля-оверлея на ту же дату (если включён)
            val overlayEffective = overlay?.let {
                ShiftCalculator.getEffectiveDay(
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
                overlayColorHex = overlayColorHex(overlayEffective, overlay?.shiftTypes.orEmpty())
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
        val overrides = db.dayOverrideDao()
            .getOverridesForMonth(profileEntity.id, 0L, Long.MAX_VALUE).first()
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
                isOff = cell.effective?.category == ShiftCategory.OFF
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

    private fun DayOverrideEntity.toDomain() = DayOverride(
        id = id, profileId = profileId, dateUtc = dateUtc, shiftTypeId = shiftTypeId,
        customStartTime = customStartTime, customEndTime = customEndTime,
        manualAlarmTime = manualAlarmTime, customPayAmount = customPayAmount,
        breakMinutes = breakMinutes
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
