package com.smenaday.app.core.export

/** Цвет профиля по умолчанию — в QR цвет не передаём. */
private const val DEFAULT_PROFILE_COLOR = "#2196F3"

/** ProfileExport -> компактный QR-payload (только нужные для переноса данные). */
internal fun ProfileExport.toQr(): QrProfilePayload = QrProfilePayload(
    id = profile.externalId,
    n = profile.name,
    s = settings?.let { st ->
        QrSettings(
            cur = st.currencySymbol,
            tax = st.taxPercent,
            tdm = st.taxDisplayMode,
            hp = st.hourPrecision,
            ns = st.nightIntervalStart,
            ne = st.nightIntervalEnd,
            pm = st.payMode,
            ms = st.monthlySalary,
            sc = st.salaryShiftCategories
        )
    },
    pat = pattern?.let {
        QrPattern(it.anchorDateUtc, it.cycleLength, it.sequence, it.startDateUtc)
    },
    st = shiftTypes.map { t ->
        QrShiftType(
            c = t.category,
            n = t.displayName,
            col = t.color,
            s = t.defaultStartTime,
            e = t.defaultEndTime,
            pm = t.payMethod,
            pa = t.payAmount,
            nh = t.salaryNormHoursMonth,
            nbt = t.nightBonusType,
            nbv = t.nightBonusValue,
            al = t.alarmMinutesBefore,
            ip = t.isPaid,
            pf = t.paidFixedPerDay,
            fn = t.isFullNightShift,
            sd = t.isSalaryDerived
        )
    },
    ov = overrides.map { o ->
        QrOverride(
            d = o.dateUtc,
            t = o.shiftTypeIndex,
            s = o.customStartTime,
            e = o.customEndTime,
            al = o.manualAlarmTime,
            p = o.customPayAmount,
            b = o.breakMinutes,
            so = o.sortOrder
        )
    }
)

/** Компактный QR-payload -> полный ProfileExport для импорта. */
internal fun QrProfilePayload.toProfileExport(): ProfileExport {
    val now = System.currentTimeMillis()
    return ProfileExport(
        exportedAt = now,
        profile = ProfileDto(
            externalId = id,
            name = n,
            isOwn = true,
            color = DEFAULT_PROFILE_COLOR,
            createdAt = now,
            updatedAt = now,
            deviceId = ""
        ),
        settings = s?.toDto(),
        pattern = pat?.toDto(),
        shiftTypes = st.map { it.toDto() },
        overrides = ov.map { it.toDto() }
    )
}

private fun QrSettings.toDto() = SettingsDto(
    currencySymbol = cur,
    taxPercent = tax,
    taxDisplayMode = tdm,
    hourPrecision = hp,
    nightIntervalStart = ns,
    nightIntervalEnd = ne,
    payMode = pm,
    monthlySalary = ms,
    salaryShiftCategories = sc
)

private fun QrPattern.toDto() = PatternDto(
    anchorDateUtc = a,
    cycleLength = len,
    sequence = seq,
    startDateUtc = sd
)

private fun QrShiftType.toDto() = ShiftTypeDto(
    category = c,
    displayName = n,
    color = col,
    defaultStartTime = s,
    defaultEndTime = e,
    payMethod = pm,
    payAmount = pa,
    salaryNormHoursMonth = nh,
    nightBonusType = nbt,
    nightBonusValue = nbv,
    alarmMinutesBefore = al,
    isPaid = ip,
    paidFixedPerDay = pf,
    isFullNightShift = fn,
    isSalaryDerived = sd
)

private fun QrOverride.toDto() = OverrideDto(
    dateUtc = d,
    shiftTypeIndex = t,
    customStartTime = s,
    customEndTime = e,
    manualAlarmTime = al,
    customPayAmount = p,
    breakMinutes = b,
    sortOrder = so
)
