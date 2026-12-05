package com.smenaday.app.core.database.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.smenaday.app.core.model.HourPrecision
import com.smenaday.app.core.model.PayMode
import com.smenaday.app.core.model.TaxDisplayMode

@Entity(
    tableName = "profiles",
    indices = [Index(value = ["externalId"], unique = true)]
)
data class ProfileEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val externalId: String,
    val name: String,
    val isOwn: Boolean,
    val color: String,
    val createdAt: Long,
    val updatedAt: Long,
    val deviceId: String
)

@Entity(
    tableName = "profile_settings",
    foreignKeys = [
        androidx.room.ForeignKey(
            entity = ProfileEntity::class,
            parentColumns = ["id"],
            childColumns = ["profileId"],
            onDelete = androidx.room.ForeignKey.CASCADE
        )
    ]
)
data class ProfileSettingsEntity(
    @PrimaryKey
    val profileId: Long,
    val currencySymbol: String,
    val taxPercent: Double,
    val taxDisplayMode: TaxDisplayMode,
    val hourPrecision: HourPrecision,
    val nightIntervalStart: String,
    val nightIntervalEnd: String,
    /** Режим расчёта оплаты: по ставкам смен или фиксированный оклад за месяц. */
    val payMode: PayMode = PayMode.BY_SHIFT,
    /** Сумма месячного оклада (используется при payMode = MONTHLY_FIXED). */
    val monthlySalary: Double = 0.0,
    /** ID типов смен через запятую, входящих в расчёт оклада. */
    val salaryShiftTypeIds: String = ""
)
