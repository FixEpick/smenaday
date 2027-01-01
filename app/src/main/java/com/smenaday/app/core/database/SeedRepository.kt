package com.smenaday.app.core.database

import com.smenaday.app.core.database.entity.ProfileEntity
import com.smenaday.app.core.database.entity.ProfileSettingsEntity
import com.smenaday.app.core.database.entity.ShiftPatternEntity
import com.smenaday.app.core.database.entity.ShiftTypeEntity
import com.smenaday.app.core.domain.DateTimeConverters
import com.smenaday.app.core.model.HourPrecision
import com.smenaday.app.core.model.NightBonusType
import com.smenaday.app.core.model.PayMethod
import com.smenaday.app.core.model.ShiftCategory
import com.smenaday.app.core.model.TaxDisplayMode
import java.time.LocalDate

/**
 * Первичное заполнение БД (онбординг). Создаёт профиль, настройки,
 * типы смен и паттерн по выбранному пользователем циклу.
 */
class SeedRepository(private val db: AppDatabase) {

    /**
     * Создает новый пустой профиль с дефолтными настройками, типами смен и дефолтным циклом 2/2.
     */
    suspend fun seedNewProfile(profileName: String): Long {
        val profileId = db.profileDao().insert(
            ProfileEntity(
                externalId = "local-profile-${System.currentTimeMillis()}",
                name = profileName.ifBlank { "New Profile" },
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
                sequence = "${ShiftCategory.DAY.name},${ShiftCategory.DAY.name},${ShiftCategory.OFF.name},${ShiftCategory.OFF.name}",
                startDateUtc = 0L
            )
        )
        return profileId
    }

    /**
     * Сидирование (вызывается только при пустой БД — после онбординга).
     * @param cycleStartIndex индекс дня цикла, который является «сегодня» (0-based).
     * Якорь сдвигается в прошлое: anchor = опорная дата - cycleStartIndex,
     * где опорная дата = startDateUtc (если задана) или сегодня.
     */
    suspend fun seed(
        profileName: String,
        cycle: List<ShiftCategory>,
        cycleStartIndex: Int = 0,
        startDateUtc: Long = 0
    ) {
        val profileId = db.profileDao().insert(
            ProfileEntity(
                externalId = "local-profile",
                name = profileName.ifBlank { "My schedule" },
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
        val referenceDate = if (startDateUtc > 0) {
            DateTimeConverters.utcMillisToLocalDate(startDateUtc)
        } else {
            LocalDate.now()
        }
        db.shiftPatternDao().insert(
            ShiftPatternEntity(
                profileId = profileId,
                anchorDateUtc = DateTimeConverters.localDateToUtcMillis(
                    referenceDate.minusDays(cycleStartIndex.coerceAtLeast(0).toLong())
                ),
                cycleLength = cycle.size,
                sequence = cycle.joinToString(",") { it.name },
                startDateUtc = startDateUtc
            )
        )
    }

    private suspend fun seedShiftTypes(profileId: Long) {
        data class Seed(
            val category: ShiftCategory,
            val colorHex: String,
            val start: String?,
            val end: String?,
            val payMethod: PayMethod,
            val payAmount: Double?,
            val nightBonusType: NightBonusType = NightBonusType.NONE,
            val nightBonusValue: Double? = null,
            val isPaid: Boolean = false,
            val isFullNightShift: Boolean = false
        )
        val seeds = listOf(
            Seed(ShiftCategory.DAY, "#2196F3", "08:00", "20:00", PayMethod.HOURLY, 500.0),
            Seed(ShiftCategory.NIGHT, "#9C27B0", "20:00", "08:00", PayMethod.HOURLY, 600.0,
                NightBonusType.PERCENT, 20.0, isFullNightShift = true),
            Seed(ShiftCategory.PART_TIME, "#00BCD4", "10:00", "14:00", PayMethod.HOURLY, 300.0),
            Seed(ShiftCategory.OFF, "#9E9E9E", null, null, PayMethod.NONE, null, isPaid = true),
            Seed(ShiftCategory.VACATION, "#4CAF50", null, null, PayMethod.NONE, null, isPaid = true),
            Seed(ShiftCategory.SICK, "#FF9800", null, null, PayMethod.NONE, null, isPaid = true),
            Seed(ShiftCategory.STUDY, "#3F51B5", null, null, PayMethod.NONE, null),
            Seed(ShiftCategory.MATERNITY, "#E91E63", null, null, PayMethod.NONE, null, isPaid = true),
            Seed(ShiftCategory.TIME_OFF, "#795548", null, null, PayMethod.NONE, null)
        )
        seeds.forEach { s ->
            db.shiftTypeDao().insert(
                ShiftTypeEntity(
                    profileId = profileId,
                    category = s.category,
                    displayName = "",
                    color = s.colorHex,
                    defaultStartTime = s.start,
                    defaultEndTime = s.end,
                    payMethod = s.payMethod,
                    payAmount = s.payAmount,
                    salaryNormHoursMonth = null,
                    nightBonusType = s.nightBonusType,
                    nightBonusValue = s.nightBonusValue,
                    alarmMinutesBefore = 60,
                    isPaid = s.isPaid,
                    paidFixedPerDay = false,
                    isFullNightShift = s.isFullNightShift
                )
            )
        }
    }
}
