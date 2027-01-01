package com.smenaday.app.ui.feature.settings

import android.app.Application
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.smenaday.app.BuildConfig
import com.smenaday.app.core.datastore.AppLanguage
import com.smenaday.app.core.datastore.LocaleReloader
import com.smenaday.app.core.datastore.ThemeMode
import com.smenaday.app.core.datastore.UiSettings
import com.smenaday.app.core.datastore.UiSettingsRepository
import com.smenaday.app.core.datastore.activeProfileFlow
import com.smenaday.app.core.datastore.onProfileDeleted
import com.smenaday.app.core.backup.BackupManager
import com.smenaday.app.core.backup.BackupSettings
import com.smenaday.app.core.alarm.AlarmScheduler
import com.smenaday.app.widget.WidgetDataLoader
import com.smenaday.app.core.database.AppDatabase
import com.smenaday.app.core.database.SeedRepository
import com.smenaday.app.core.database.entity.DayEntryEntity
import com.smenaday.app.core.database.entity.ProfileEntity
import com.smenaday.app.core.database.entity.ProfileSettingsEntity
import com.smenaday.app.core.database.entity.ShiftPatternEntity
import com.smenaday.app.core.database.entity.ShiftTypeEntity
import com.smenaday.app.core.domain.DateTimeConverters
import com.smenaday.app.core.export.IcsExporter
import com.smenaday.app.core.export.ImportMode
import com.smenaday.app.core.export.ImportResult
import com.smenaday.app.core.export.ProfileTransfer
import com.smenaday.app.core.model.domain.DayEntry
import com.smenaday.app.core.model.domain.Profile
import com.smenaday.app.core.model.domain.ProfileSettings
import com.smenaday.app.core.model.domain.ShiftPattern
import com.smenaday.app.core.model.domain.ShiftType
import com.smenaday.app.core.updater.UpdateCheckResult
import com.smenaday.app.core.updater.UpdateChecker
import com.smenaday.app.core.updater.UpdateInfo
import com.smenaday.app.core.domain.ShiftCalculator
import com.smenaday.app.core.model.PayMode
import com.smenaday.app.core.model.ShiftCategory
import com.smenaday.app.core.domain.StatsCalculator
import com.smenaday.app.core.domain.StatsPeriod
import com.smenaday.app.core.reminder.ReminderScheduler
import com.smenaday.app.widget.WidgetScheduler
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
import java.time.YearMonth
import java.time.temporal.ChronoUnit

data class SettingsUiState(
    val isLoading: Boolean = true,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val dynamicColor: Boolean = false,
    val language: AppLanguage = AppLanguage.SYSTEM,
    val profileName: String = "",
    val currencySymbol: String = "₽",
    val taxPercent: String = "13",
    val payMode: PayMode = PayMode.BY_SHIFT,
    val monthlySalary: String = "",
    val salaryShiftTypeIds: Set<Long> = emptySet(),
    val versionName: String = BuildConfig.VERSION_NAME,
    val shiftTypes: List<ShiftTypeEntity> = emptyList(),
    /** Динамическая цена смены от оклада за текущий месяц (для диалога типа смены). */
    val derivedSalaryPrice: DerivedSalaryPrice? = null,
    val cycleDays: List<ShiftCategory> = emptyList(),
    /** Индекс дня цикла, который является «сегодня» (0-based). */
    val cycleStartIndex: Int = 0,
    /** Дата начала графика (UTC millis). 0 — без ограничения. */
    val scheduleStartDateUtc: Long = 0
)

/** Превью динамической цены смены: оклад / кол-во основных смен в месяце. */
data class DerivedSalaryPrice(
    val costPerShift: Double,
    val shifts: Int,
    val currency: String
)

/** Событие для UI после импорта профиля. */
data class ImportEvent(val result: ImportResult)

/** Доступность QR-кода профиля для текущего размера данных. */
enum class QrPayloadState { UNKNOWN, READY, TOO_LARGE }

class SettingsViewModel(application: Application) : AndroidViewModel(application) {

    private val db = AppDatabase.getInstance(application)
    private val uiSettingsRepository = UiSettingsRepository(application)

    private val profileFlow = activeProfileFlow(db.profileDao(), uiSettingsRepository)

    private val settingsFlow = profileFlow.flatMapLatest { p ->
        if (p == null) flowOf(null)
        else db.profileSettingsDao().getByProfileId(p.id)
    }

    private val shiftTypesFlow = profileFlow.flatMapLatest { p ->
        if (p == null) flowOf(emptyList())
        else db.shiftTypeDao().getShiftTypes(p.id)
    }

    private val patternFlow = profileFlow.flatMapLatest { p ->
        if (p == null) flowOf(null)
        else db.shiftPatternDao().getByProfileId(p.id)
    }

    private val uiSettingsFlow = uiSettingsRepository.settings

    val profiles: StateFlow<List<Profile>> = db.profileDao().getAll()
        .map { list -> list.map { it.toDomain() } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val activeProfileId: StateFlow<Long?> = uiSettingsFlow
        .map { it.activeProfileId }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    fun setActiveProfile(profileId: Long) {
        viewModelScope.launch {
            uiSettingsRepository.setActiveProfileId(profileId)
            refreshSchedulers()
        }
    }

    fun createEmptyProfile(name: String) {
        viewModelScope.launch {
            val seedRepo = SeedRepository(db)
            val newId = seedRepo.seedNewProfile(name)
            uiSettingsRepository.setActiveProfileId(newId)
            refreshSchedulers()
        }
    }

    fun deleteProfile(profileId: Long) {
        viewModelScope.launch {
            val allProfiles = db.profileDao().getAll().first()
            if (allProfiles.size <= 1) return@launch
            onProfileDeleted(profileId, db.profileDao(), uiSettingsRepository)
            val target = allProfiles.find { it.id == profileId }
            if (target != null) {
                db.profileDao().delete(target)
                refreshSchedulers()
            }
        }
    }

    private suspend fun refreshSchedulers() {
        val app = getApplication<Application>()
        AlarmScheduler.scheduleNextAlarm(app)
        ReminderScheduler.scheduleAll(app)
        runCatching { WidgetDataLoader.refreshStatsCache(app) }
    }

    val uiState: StateFlow<SettingsUiState> = combine(
        uiSettingsFlow, profileFlow, settingsFlow, shiftTypesFlow, patternFlow
    ) { ui, profile, settings, types, pattern ->
        SettingsUiState(
            isLoading = false,
            themeMode = ui.themeMode,
            dynamicColor = ui.dynamicColor,
            language = ui.language,
            profileName = profile?.name ?: "",
            currencySymbol = settings?.currencySymbol ?: "₽",
            taxPercent = settings?.taxPercent?.toInt()?.toString() ?: "13",
            payMode = settings?.payMode ?: PayMode.BY_SHIFT,
            monthlySalary = settings?.monthlySalary?.let {
                if (it > 0) it.toLong().toString() else ""
            } ?: "",
            salaryShiftTypeIds = settings?.salaryShiftTypeIds
                ?.split(',')
                ?.mapNotNull { it.trim().toLongOrNull() }
                ?.toSet() ?: emptySet(),
            versionName = BuildConfig.VERSION_NAME,
            shiftTypes = types,
            derivedSalaryPrice = buildDerivedPrice(profile, settings, types, pattern),
            cycleDays = pattern?.let { ShiftCalculator.parseSequence(it.sequence) }.orEmpty(),
            cycleStartIndex = pattern?.let { p ->
                val anchor = DateTimeConverters.utcMillisToLocalDate(p.anchorDateUtc)
                val days = ChronoUnit.DAYS.between(anchor, LocalDate.now())
                val len = p.cycleLength.coerceAtLeast(1)
                ((days % len) + len) % len
            }?.toInt() ?: 0,
            scheduleStartDateUtc = pattern?.startDateUtc ?: 0
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), SettingsUiState())

    // ---------- Backup ----------

    /** Настройки локального бэкапа (авто-бэкап, дата последнего). */
    val backupSettings: StateFlow<BackupSettings> =
        BackupManager.observe(getApplication()).stateIn(
            viewModelScope, SharingStarted.WhileSubscribed(5000), BackupSettings()
        )

    fun setAutoBackup(enabled: Boolean) {
        viewModelScope.launch {
            BackupManager.setAutoEnabled(getApplication(), enabled)
        }
    }

    /** «Сделать бэкап сейчас» — разовая задача WorkManager. */
    fun backupNow() {
        BackupManager.runNow(getApplication())
    }

    // ---------- Export / Import / QR ----------

    /** JSON профиля для сохранения в файл. */
    suspend fun exportJson(): String = ProfileTransfer.exportJson(getApplication())

    /** Сжатый Base64-payload для QR; null — профиль слишком большой для QR. */
    suspend fun qrPayload(): String? = ProfileTransfer.exportQrPayload(getApplication())

    /** Доступность QR-кода: пересчитывается при входе в раздел «Данные». */
    private val _qrState = MutableStateFlow(QrPayloadState.UNKNOWN)
    val qrState: StateFlow<QrPayloadState> = _qrState

    fun refreshQrState() {
        viewModelScope.launch {
            val payload = runCatching { qrPayload() }.getOrNull()
            _qrState.value = if (payload != null) {
                QrPayloadState.READY
            } else {
                QrPayloadState.TOO_LARGE
            }
        }
    }

    /**
     * ICS-экспорт смен указанного месяца.
     * null — нет профиля/паттерна в БД.
     */
    suspend fun exportIcs(yearMonth: YearMonth): String? {
        val profileEntity = profileFlow.first() ?: return null
        val patternEntity = patternFlow.first() ?: return null
        val types = shiftTypesFlow.first().map { it.toDomain() }
        val overrides = db.dayEntryDao()
            .getEntriesForMonth(profileEntity.id, 0L, Long.MAX_VALUE).first()
            .map { it.toDomain() }
        return IcsExporter.exportMonthToIcs(
            profile = profileEntity.toDomain(),
            shiftTypes = types,
            pattern = patternEntity.toDomain(),
            overrides = overrides,
            yearMonth = yearMonth
        )
    }

    private var pendingImport: Pair<String, String>? = null // json to conflictName

    /** Имя существующего профиля при конфликте, иначе null. */
    private val _importConflict = MutableStateFlow<String?>(null)
    val importConflict: StateFlow<String?> = _importConflict

    /** Результат последнего импорта (для snackbar/диалога). */
    private val _importEvent = MutableStateFlow<ImportEvent?>(null)
    val importEvent: StateFlow<ImportEvent?> = _importEvent

    fun onImportText(text: String) {
        viewModelScope.launch {
            val app = getApplication<Application>()
            val conflictName = ProfileTransfer.findConflict(app, text)
            if (conflictName != null) {
                pendingImport = text to conflictName
                _importConflict.value = conflictName
            } else {
                performImport(text, ImportMode.ADD_AS_NEW)
            }
        }
    }

    fun resolveImportConflict(mode: ImportMode) {
        val pending = pendingImport ?: return
        pendingImport = null
        _importConflict.value = null
        performImport(pending.first, mode)
    }

    fun cancelImportConflict() {
        pendingImport = null
        _importConflict.value = null
    }

    fun consumeImportEvent() {
        _importEvent.value = null
    }

    // ---------- Restore (полный бэкап) ----------

    /** Результат восстановления полного бэкапа. */
    private val _restoreEvent = MutableStateFlow<ImportResult?>(null)
    val restoreEvent: StateFlow<ImportResult?> = _restoreEvent

    fun onRestoreText(text: String) {
        viewModelScope.launch {
            val result = ProfileTransfer.importFullDatabaseBackup(getApplication(), text)
            if (result is ImportResult.Success) {
                rescheduleAlarms()
            }
            _restoreEvent.value = result
        }
    }

    fun consumeRestoreEvent() {
        _restoreEvent.value = null
    }

    private fun performImport(text: String, mode: ImportMode) {
        viewModelScope.launch {
            val result = ProfileTransfer.importProfile(getApplication(), text, mode)
            if (result is ImportResult.Success) {
                rescheduleAlarms()
            }
            _importEvent.value = ImportEvent(result)
        }
    }

    // ---------- Mappers entity -> domain ----------

    /** Цена смены от оклада для текущего месяца (null — нет оклада/смен). */
    private fun buildDerivedPrice(
        profile: ProfileEntity?,
        settings: ProfileSettingsEntity?,
        types: List<ShiftTypeEntity>,
        pattern: ShiftPatternEntity?
    ): DerivedSalaryPrice? {
        val salary = settings?.monthlySalary ?: 0.0
        return when {
            profile == null || settings == null || pattern == null -> null
            salary <= 0.0 -> null
            else -> {
                val ym = YearMonth.now()
                val period = StatsPeriod(ym.atDay(1), ym.plusMonths(1).atDay(1))
                val count = StatsCalculator.mainShiftCount(
                    period = period,
                    profile = profile.toDomain(),
                    shiftTypes = types.map { it.toDomain() },
                    pattern = pattern.toDomain(),
                    settings = settings.toDomain()
                )
                if (count > 0) {
                    DerivedSalaryPrice(
                        costPerShift = salary / count,
                        shifts = count,
                        currency = settings.currencySymbol.ifBlank { "₽" }
                    )
                } else null
            }
        }
    }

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

    // ---------- Updates ----------

    private val _updateInfo = MutableStateFlow<UpdateInfo?>(null)
    val updateInfo: StateFlow<UpdateInfo?> = _updateInfo

    init {
        checkForUpdates()
    }

    fun checkForUpdates() {
        viewModelScope.launch {
            _updateInfo.value = when (val r = UpdateChecker.check(getApplication())) {
                is UpdateCheckResult.Available -> r.info
                else -> null
            }
        }
    }

    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch { uiSettingsRepository.setThemeMode(mode) }
    }

    fun setDynamicColor(enabled: Boolean) {
        viewModelScope.launch { uiSettingsRepository.setDynamicColor(enabled) }
    }

    fun setLanguage(language: AppLanguage) {
        viewModelScope.launch {
            uiSettingsRepository.setLanguage(language)
            val locales = when (language) {
                AppLanguage.SYSTEM -> LocaleListCompat.getEmptyLocaleList()
                AppLanguage.RU -> LocaleListCompat.forLanguageTags("ru")
                AppLanguage.EN -> LocaleListCompat.forLanguageTags("en")
            }
            AppCompatDelegate.setApplicationLocales(locales)
            // Страховка: если система не пересоздала Activity — пересоздаём вручную.
            LocaleReloader.onLanguageChanged?.invoke()
        }
    }

    fun updateProfileName(name: String) {
        viewModelScope.launch {
            val profile = profileFlow.first() ?: return@launch
            if (name.isBlank()) return@launch
            db.profileDao().update(profile.copy(name = name.trim()))
        }
    }

    fun updateProfileName(profileId: Long, name: String) {
        viewModelScope.launch {
            if (name.isBlank()) return@launch
            val profile = db.profileDao().getById(profileId).first() ?: return@launch
            db.profileDao().update(profile.copy(name = name.trim()))
        }
    }

    fun updateCurrencySymbol(symbol: String) {
        viewModelScope.launch {
            val profile = profileFlow.first() ?: return@launch
            val settings = settingsFlow.first() ?: return@launch
            db.profileSettingsDao().update(
                settings.copy(currencySymbol = symbol.ifBlank { "₽" })
            )
        }
    }

    fun updateTaxPercent(percent: String) {
        viewModelScope.launch {
            val profile = profileFlow.first() ?: return@launch
            val settings = settingsFlow.first() ?: return@launch
            val value = percent.toDoubleOrNull() ?: return@launch
            db.profileSettingsDao().update(settings.copy(taxPercent = value.coerceIn(0.0, 100.0)))
        }
    }

    fun updatePayMode(mode: PayMode) {
        viewModelScope.launch {
            val settings = settingsFlow.first() ?: return@launch
            db.profileSettingsDao().update(settings.copy(payMode = mode))
        }
    }

    fun updateMonthlySalary(text: String) {
        viewModelScope.launch {
            val settings = settingsFlow.first() ?: return@launch
            val value = text.filter { it.isDigit() }.toDoubleOrNull() ?: 0.0
            db.profileSettingsDao().update(settings.copy(monthlySalary = value.coerceAtLeast(0.0)))
        }
    }

    fun updateSalaryShiftTypeIds(ids: Set<Long>) {
        viewModelScope.launch {
            val settings = settingsFlow.first() ?: return@launch
            db.profileSettingsDao().update(
                settings.copy(salaryShiftTypeIds = ids.joinToString(","))
            )
        }
    }

    /**
     * Сохранение всех финансовых настроек одним вызовом (кнопка «Сохранить»).
     * Обновляет profile_settings и изменённые типы смен, затем пересчитывает будильники.
     */
    fun saveFinance(
        currencySymbol: String,
        taxPercent: String,
        payMode: PayMode,
        monthlySalary: String,
        salaryShiftTypeIds: Set<Long>,
        updatedShiftTypes: List<ShiftTypeEntity>
    ) {
        viewModelScope.launch {
            val settings = settingsFlow.first()
            if (settings != null) {
                db.profileSettingsDao().update(
                    settings.copy(
                        currencySymbol = currencySymbol.ifBlank { "₽" },
                        taxPercent = (taxPercent.toDoubleOrNull() ?: 13.0).coerceIn(0.0, 100.0),
                        payMode = payMode,
                        monthlySalary = monthlySalary.filter { it.isDigit() }
                            .toDoubleOrNull() ?: 0.0,
                        salaryShiftTypeIds = salaryShiftTypeIds.joinToString(",")
                    )
                )
            }
            updatedShiftTypes.forEach { db.shiftTypeDao().update(it) }
            rescheduleAlarms()
        }
    }

    /** Превью оклада: число смен и цена одной смены в текущем месяце. */
    data class SalaryPreview(val shifts: Int, val costPerShift: Double, val salary: Double)

    /** Превью оклада по переданным (ещё не сохранённым) значениям. */
    suspend fun salaryPreview(
        monthlySalary: Double,
        salaryShiftTypeIds: Set<Long>
    ): SalaryPreview? {
        val profileEntity = profileFlow.first() ?: return null
        val patternEntity = patternFlow.first() ?: return null
        val settingsEntity = settingsFlow.first() ?: return null
        val types = shiftTypesFlow.first().map { it.toDomain() }
        val p = profileEntity.toDomain()
        val s = ProfileSettings(
            currencySymbol = settingsEntity.currencySymbol,
            taxPercent = settingsEntity.taxPercent,
            taxDisplayMode = settingsEntity.taxDisplayMode,
            hourPrecision = settingsEntity.hourPrecision,
            nightIntervalStart = settingsEntity.nightIntervalStart,
            nightIntervalEnd = settingsEntity.nightIntervalEnd,
            payMode = PayMode.MONTHLY_FIXED,
            monthlySalary = monthlySalary,
            salaryShiftTypeIds = salaryShiftTypeIds.joinToString(",")
        )
        val ym = YearMonth.now()
        val period = StatsPeriod(ym.atDay(1), ym.plusMonths(1).atDay(1))
        // Плановое количество смен (без overrides): цена смены не зависит от снятых дней
        val cost = StatsCalculator.fixedSalaryShiftCost(
            period, p, types, patternEntity.toDomain(), s
        )
        val n = if (cost > 0) (monthlySalary / cost).toInt() else 0
        return SalaryPreview(n, cost, monthlySalary)
    }

    fun updateShiftType(updated: ShiftTypeEntity) {
        viewModelScope.launch {
            db.shiftTypeDao().update(updated)
            rescheduleAlarms()
        }
    }

    private fun rescheduleAlarms() {
        val app = getApplication<Application>()
        viewModelScope.launch {
            AlarmScheduler.scheduleNextAlarm(app)
            ReminderScheduler.scheduleAll(app)
            WidgetScheduler.scheduleNow(app)
        }
    }

    /**
     * Смена цикла графика: обновляем только ShiftPattern
     * (sequence + cycleLength + anchorDateUtc + startDateUtc).
     * anchorDateUtc = опорная дата - startIndex, где опорная дата =
     * startDateUtc (если задана) или сегодня. DayOverride НЕ трогаем.
     */
    fun updateCycle(cycle: List<ShiftCategory>, startIndex: Int = 0, startDateUtc: Long = 0) {
        viewModelScope.launch {
            val profile = profileFlow.first() ?: return@launch
            val existing = patternFlow.first()
            val referenceDate = if (startDateUtc > 0) {
                DateTimeConverters.utcMillisToLocalDate(startDateUtc)
            } else {
                LocalDate.now()
            }
            val anchor = referenceDate.minusDays(startIndex.coerceAtLeast(0).toLong())
            val anchorUtc = DateTimeConverters.localDateToUtcMillis(anchor)
            if (existing != null) {
                db.shiftPatternDao().update(
                    existing.copy(
                        cycleLength = cycle.size,
                        sequence = cycle.joinToString(",") { it.name },
                        anchorDateUtc = anchorUtc,
                        startDateUtc = startDateUtc
                    )
                )
            } else {
                db.shiftPatternDao().insert(
                    ShiftPatternEntity(
                        profileId = profile.id,
                        anchorDateUtc = anchorUtc,
                        cycleLength = cycle.size,
                        sequence = cycle.joinToString(",") { it.name },
                        startDateUtc = startDateUtc
                    )
                )
            }
            rescheduleAlarms()
        }
    }
}
