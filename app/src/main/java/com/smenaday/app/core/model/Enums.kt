package com.smenaday.app.core.model

enum class ShiftCategory {
    DAY,
    NIGHT,
    PART_TIME,
    OFF,
    VACATION,
    SICK,
    STUDY,
    MATERNITY,
    TIME_OFF
}

enum class PayMethod {
    HOURLY,
    SALARY,
    FIXED_PER_SHIFT,
    NONE
}

enum class NightBonusType {
    NONE,
    PERCENT,
    PER_HOUR
}

enum class HourPrecision {
    MIN,
    MIN_15,
    MIN_30
}

enum class TaxDisplayMode {
    BEFORE,
    NET,
    BOTH
}
