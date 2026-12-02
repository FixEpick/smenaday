package com.smenaday.app.ui.feature.calendar

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.smenaday.app.core.database.AppDatabase
import com.smenaday.app.core.database.entity.DayOverrideEntity
import com.smenaday.app.core.database.entity.NoteEntity
import com.smenaday.app.core.database.entity.ProfileEntity
import com.smenaday.app.core.database.entity.ProfileSettingsEntity
import com.smenaday.app.core.database.entity.ShiftPatternEntity
import com.smenaday.app.core.database.entity.ShiftTypeEntity
import com.smenaday.app.core.domain.CurrentShiftResolver
import com.smenaday.app.core.domain.DateTimeConverters
import com.smenaday.app.core.domain.EffectiveDay
import com.smenaday.app.core.domain.ShiftCalculator
import com.smenaday.app.core.model.HourPrecision
import com.smenaday.app.core.model.NightBonusType
import com.smenaday.app.core.model.PayMethod
import com.smenaday.app.core.model.ShiftCategory
import com.smenaday.app.core.model.TaxDisplayMode
import com.smenaday.app.core.model.domain.DayOverride
import com.smenaday.app.core.model.domain.Note
import com.smenaday.app.core.model.domain.Profile
import com.smenaday.app.core.model.domain.ProfileSettings
import com.smenaday.app.core.model.domain.ShiftPattern
import com.smenaday.app.core.model.domain.ShiftType
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.YearMonth
import java.time.format.TextStyle
import java.util.Locale

data class CalendarUiState(
    val isLoading: Boolean = true,
    val monthTitle: String = "",
    val todayInfo: String = "",
    val nextInfo: String = ""
)

/** Кэш доменных данных для построения сетки месяца. */
data class CalendarCache(
    val profile: Profile,
    val pattern: ShiftPattern,
    val shiftTypes: List<ShiftType>,
    val overrides: List<DayOverride>,
    val notes: Map<LocalDate, List<Note>> = emptyMap()
)

data class DayCell(
    val date: LocalDate,
    val dayOfMonth: Int,
    val effective: EffectiveDay?,
    val isToday: Boolean,
    val isWeekend: Boolean,
    val inCurrentMonth: Boolean,
    val hasNotes: Boolean = false
)

/** Состояние нижнего меню для выбранного дня. */
data class DaySheetState(
    val date: LocalDate,
    val effective: EffectiveDay?,
    val override: DayOverride?,
    val notes: List<Note>
)

class CalendarViewModel(application: Application) : AndroidViewModel(application) {

    private val db = AppDatabase.getInstance(application)

    private val profileFlow = db.profileDao().getAll().map { it.firstOrNull() }

    private val patternFlow = profileFlow.flatMapLatest { p ->
        if (p == null) flowOf(null)
        else db.shiftPatternDao().getByProfileId(p.id)
    }

    private val shiftTypesFlow = profileFlow.flatMapLatest { p ->
        if (p == null) flowOf(emptyList())
        else db.shiftTypeDao().getShiftTypes(p.id)
    }

    private val overridesFlow = profileFlow.flatMapLatest { p ->
        if (p == null) flowOf(emptyList())
        else db.dayOverrideDao().getOverridesForMonth(p.id, 0L, Long.MAX_VALUE)
    }

    private val currentMonthRef = MutableStateFlow(YearMonth.now())

    /** Заметки по всем датам текущего отображаемого месяца: Map<LocalDate, List<Note>>. */
    private val notesMapFlow = combine(currentMonthRef, profileFlow) { _, p -> p }
        .flatMapLatest { p ->
            if (p == null) {
                flowOf(emptyMap())
            } else {
                val dates = monthDates(currentMonthRef.value)
                val flows = dates.map { date ->
                    db.noteDao().getNotes(p.id, DateTimeConverters.localDateToUtcMillis(date))
                        .map { list -> date to list.map { it.toDomain() } }
                }
                if (flows.isEmpty()) {
                    flowOf(emptyMap())
                } else {
                    combine(flows) { arr ->
                        arr.filterIsInstance<Pair<LocalDate, List<Note>>>()
                            .filter { it.second.isNotEmpty() }
                            .toMap()
                    }
                }
            }
        }

    val cache: StateFlow<CalendarCache?> = combine(
        profileFlow, patternFlow, shiftTypesFlow, overridesFlow, notesMapFlow
    ) { profile, pattern, types, overrides, notes ->
        if (profile == null || pattern == null) {
            null
        } else {
            CalendarCache(
                profile = profile.toDomain(),
                pattern = pattern.toDomain(),
                shiftTypes = types.map { it.toDomain() },
                overrides = overrides.map { it.toDomain() },
                notes = notes
            )
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    private val currentMonth = currentMonthRef

    /** Выбранный для Bottom Sheet день (null — sheet закрыт). */
    private val selectedDay = MutableStateFlow<LocalDate?>(null)

    val daySheetState: StateFlow<DaySheetState?> = combine(selectedDay, cache) { date, c ->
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
            DaySheetState(
                date = date,
                effective = effective,
                override = c.overrides.firstOrNull {
                    it.dateUtc == DateTimeConverters.localDateToUtcMillis(date)
                },
                notes = c.notes[date].orEmpty()
            )
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    val uiState: StateFlow<CalendarUiState> = combine(currentMonth, cache) { month, c ->
        buildUiState(month, c)
    }.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        CalendarUiState(isLoading = true)
    )

    init {
        viewModelScope.launch { seedIfEmpty() }
    }

    fun setCurrentMonth(yearMonth: YearMonth) {
        currentMonth.value = yearMonth
    }

    fun selectToday() {
        currentMonth.value = YearMonth.now()
    }

    // ---------- Bottom Sheet: выбор дня и обработчики ----------

    fun onDayClick(date: LocalDate) {
        selectedDay.value = date
    }

    fun onSheetDismiss() {
        selectedDay.value = null
    }

    /** Все даты отображаемого месяца (для загрузки заметок). */
    private fun monthDates(month: YearMonth): List<LocalDate> {
        return (1..month.lengthOfMonth()).map { month.atDay(it) }
    }

    private suspend fun upsertOverride(
        date: LocalDate,
        shiftTypeId: Long,
        customStartTime: String?,
        customEndTime: String?,
        manualAlarmTime: String?
    ) {
        val c = cache.value ?: return
        val dateUtc = DateTimeConverters.localDateToUtcMillis(date)
        val existing = c.overrides.firstOrNull { it.dateUtc == dateUtc }
        if (existing != null) {
            db.dayOverrideDao().update(
                DayOverrideEntity(
                    id = existing.id,
                    profileId = c.profile.id,
                    dateUtc = dateUtc,
                    shiftTypeId = shiftTypeId,
                    customStartTime = customStartTime,
                    customEndTime = customEndTime,
                    manualAlarmTime = manualAlarmTime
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
                    manualAlarmTime = manualAlarmTime
                )
            )
        }
    }

    /** Смена типа дня. Если override уже есть — обновляем, иначе создаём. */
    fun onShiftSelected(date: LocalDate, category: ShiftCategory) {
        viewModelScope.launch {
            val c = cache.value ?: return@launch
            val shiftType = c.shiftTypes.firstOrNull { it.category == category } ?: return@launch
            val dateUtc = DateTimeConverters.localDateToUtcMillis(date)
            val existing = c.overrides.firstOrNull { it.dateUtc == dateUtc }
            // При смене категории сбрасываем кастомное время, будильник сохраняем
            upsertOverride(
                date = date,
                shiftTypeId = shiftType.id,
                customStartTime = null,
                customEndTime = null,
                manualAlarmTime = existing?.manualAlarmTime
            )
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
            upsertOverride(
                date = date,
                shiftTypeId = shiftTypeId,
                customStartTime = start,
                customEndTime = end,
                manualAlarmTime = existing?.manualAlarmTime
            )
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
            upsertOverride(
                date = date,
                shiftTypeId = shiftTypeId,
                customStartTime = existing?.customStartTime,
                customEndTime = existing?.customEndTime,
                manualAlarmTime = time
            )
        }
    }

    fun onNoteAdded(date: LocalDate, text: String) {
        viewModelScope.launch {
            val c = cache.value ?: return@launch
            val existing = c.notes[date].orEmpty()
            if (existing.size >= 3 || text.isBlank()) return@launch
            db.noteDao().insert(
                NoteEntity(
                    profileId = c.profile.id,
                    dateUtc = DateTimeConverters.localDateToUtcMillis(date),
                    position = existing.size,
                    text = text
                )
            )
        }
    }

    fun onNoteTextChanged(note: Note, text: String) {
        viewModelScope.launch {
            val c = cache.value ?: return@launch
            db.noteDao().update(
                NoteEntity(
                    id = note.id,
                    profileId = c.profile.id,
                    dateUtc = note.dateUtc,
                    position = note.position,
                    text = text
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
                    text = note.text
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
                    manualAlarmTime = existing.manualAlarmTime
                )
            )
        }
    }

    /** Строит ячейки сетки для месяца (6 недель x 7 дней, понедельник — первый). */
    fun buildMonthDays(yearMonth: YearMonth, c: CalendarCache): List<DayCell> {
        val firstOfMonth = yearMonth.atDay(1)
        // Смещение первого дня: понедельник = 0
        val leadingBlanks = (firstOfMonth.dayOfWeek.value - 1).mod(7)
        val daysInMonth = yearMonth.lengthOfMonth()
        val today = LocalDate.now()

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
            cells += DayCell(
                date = date,
                dayOfMonth = d,
                effective = effective,
                isToday = date == today,
                isWeekend = date.dayOfWeek.value >= 6,
                inCurrentMonth = true,
                hasNotes = !c.notes[date].isNullOrEmpty()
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

    private fun buildUiState(month: YearMonth, c: CalendarCache?): CalendarUiState {
        if (c == null) return CalendarUiState(isLoading = true)
        val title = "${monthNameRu(month.month)} ${month.year}"

        val now = LocalDateTime.now()
        val (current, next) = CurrentShiftResolver.getCurrentAndNext(
            now = now,
            profileId = c.profile.id,
            pattern = c.pattern,
            overrides = c.overrides,
            shiftTypes = c.shiftTypes
        )
        return CalendarUiState(
            isLoading = false,
            monthTitle = title,
            todayInfo = formatShiftInfo("Сегодня", current),
            nextInfo = formatShiftInfo("Далее", next)
        )
    }

    private fun monthNameRu(month: java.time.Month): String = when (month) {
        java.time.Month.JANUARY -> "Январь"
        java.time.Month.FEBRUARY -> "Февраль"
        java.time.Month.MARCH -> "Март"
        java.time.Month.APRIL -> "Апрель"
        java.time.Month.MAY -> "Май"
        java.time.Month.JUNE -> "Июнь"
        java.time.Month.JULY -> "Июль"
        java.time.Month.AUGUST -> "Август"
        java.time.Month.SEPTEMBER -> "Сентябрь"
        java.time.Month.OCTOBER -> "Октябрь"
        java.time.Month.NOVEMBER -> "Ноябрь"
        java.time.Month.DECEMBER -> "Декабрь"
    }

    private fun formatShiftInfo(prefix: String, eff: EffectiveDay?): String {
        if (eff == null || !eff.isWorking) return "$prefix: нет смены"
        val start = eff.startTime?.let(DateTimeConverters::formatTime) ?: "--:--"
        val end = eff.endTime?.let(DateTimeConverters::formatTime) ?: "--:--"
        return "$prefix: ${categoryLabel(eff.category)} ($start - $end)"
    }

    private fun categoryLabel(category: ShiftCategory): String = when (category) {
        ShiftCategory.DAY -> "День"
        ShiftCategory.NIGHT -> "Ночь"
        ShiftCategory.PART_TIME -> "Подработка"
        ShiftCategory.OFF -> "Выходной"
        ShiftCategory.VACATION -> "Отпуск"
        ShiftCategory.SICK -> "Больничный"
        ShiftCategory.STUDY -> "Учёба"
        ShiftCategory.MATERNITY -> "Декрет"
        ShiftCategory.TIME_OFF -> "Отгул"
    }

    // ---------- Seed ----------

    private suspend fun seedIfEmpty() {
        val existing = db.profileDao().getAll().first().firstOrNull()
        if (existing != null) return

        val profileId = db.profileDao().insert(
            ProfileEntity(
                externalId = "local-profile",
                name = "Мой график",
                isOwn = true,
                color = "#2196F3",
                createdAt = System.currentTimeMillis(),
                updatedAt = System.currentTimeMillis(),
                deviceId = "local"
            )
        )
        db.profileSettingsDao().insert(
            ProfileSettingsEntity(
                profileId = profileId,
                currencySymbol = "₽",
                taxPercent = 13.0,
                taxDisplayMode = TaxDisplayMode.NET,
                hourPrecision = HourPrecision.MIN,
                nightIntervalStart = "22:00",
                nightIntervalEnd = "06:00"
            )
        )

        seedShiftTypes(profileId)

        db.shiftPatternDao().insert(
            ShiftPatternEntity(
                profileId = profileId,
                anchorDateUtc = DateTimeConverters.localDateToUtcMillis(LocalDate.now()),
                cycleLength = 4,
                sequence = "DAY,DAY,NIGHT,NIGHT"
            )
        )
    }

    private suspend fun seedShiftTypes(profileId: Long) {
        data class Seed(
            val category: ShiftCategory,
            val start: String?,
            val end: String?,
            val payMethod: PayMethod,
            val payAmount: Double?,
            val nightBonusType: NightBonusType = NightBonusType.NONE,
            val nightBonusValue: Double? = null,
            val isPaid: Boolean = false
        )
        val seeds = listOf(
            Seed(ShiftCategory.DAY, "08:00", "20:00", PayMethod.HOURLY, 500.0),
            Seed(ShiftCategory.NIGHT, "20:00", "08:00", PayMethod.HOURLY, 600.0,
                NightBonusType.PERCENT, 20.0),
            Seed(ShiftCategory.PART_TIME, "10:00", "14:00", PayMethod.HOURLY, 300.0),
            Seed(ShiftCategory.OFF, null, null, PayMethod.NONE, null, isPaid = true),
            Seed(ShiftCategory.VACATION, null, null, PayMethod.NONE, null, isPaid = true),
            Seed(ShiftCategory.SICK, null, null, PayMethod.NONE, null, isPaid = true),
            Seed(ShiftCategory.STUDY, null, null, PayMethod.NONE, null),
            Seed(ShiftCategory.MATERNITY, null, null, PayMethod.NONE, null, isPaid = true),
            Seed(ShiftCategory.TIME_OFF, null, null, PayMethod.NONE, null)
        )
        seeds.forEach { s ->
            db.shiftTypeDao().insert(
                ShiftTypeEntity(
                    profileId = profileId,
                    category = s.category,
                    displayName = categoryLabel(s.category),
                    color = "#FFFFFF",
                    defaultStartTime = s.start,
                    defaultEndTime = s.end,
                    payMethod = s.payMethod,
                    payAmount = s.payAmount,
                    salaryNormHoursMonth = null,
                    nightBonusType = s.nightBonusType,
                    nightBonusValue = s.nightBonusValue,
                    alarmMinutesBefore = 60,
                    isPaid = s.isPaid,
                    paidFixedPerDay = false
                )
            )
        }
    }

    // ---------- Mappers entity -> domain ----------

    private fun ProfileEntity.toDomain() = Profile(
        id = id, externalId = externalId, name = name, isOwn = isOwn,
        color = color, createdAt = createdAt, updatedAt = updatedAt, deviceId = deviceId
    )

    private fun ShiftPatternEntity.toDomain() = ShiftPattern(
        id = id, profileId = profileId, anchorDateUtc = anchorDateUtc,
        cycleLength = cycleLength, sequence = sequence
    )

    private fun ShiftTypeEntity.toDomain() = ShiftType(
        id = id, profileId = profileId, category = category,
        displayName = displayName, color = color,
        defaultStartTime = defaultStartTime, defaultEndTime = defaultEndTime,
        payMethod = payMethod, payAmount = payAmount,
        salaryNormHoursMonth = salaryNormHoursMonth,
        nightBonusType = nightBonusType, nightBonusValue = nightBonusValue,
        alarmMinutesBefore = alarmMinutesBefore, isPaid = isPaid,
        paidFixedPerDay = paidFixedPerDay
    )

    private fun DayOverrideEntity.toDomain() = DayOverride(
        id = id, profileId = profileId, dateUtc = dateUtc, shiftTypeId = shiftTypeId,
        customStartTime = customStartTime, customEndTime = customEndTime,
        manualAlarmTime = manualAlarmTime
    )

    private fun NoteEntity.toDomain() = Note(
        id = id, profileId = profileId, dateUtc = dateUtc,
        position = position, text = text
    )
}
