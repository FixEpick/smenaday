package com.smenaday.app.core.database.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import com.smenaday.app.core.model.NightBonusType
import com.smenaday.app.core.model.PayMethod
import com.smenaday.app.core.model.ShiftCategory

@Entity(
    tableName = "shift_types",
    indices = [
        Index(value = ["profileId", "category"], unique = true)
    ],
    foreignKeys = [
        ForeignKey(
            entity = ProfileEntity::class,
            parentColumns = ["id"],
            childColumns = ["profileId"],
            onDelete = ForeignKey.CASCADE
        )
    ]
)
data class ShiftTypeEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val profileId: Long,
    val category: ShiftCategory,
    val displayName: String,
    val color: String,
    val defaultStartTime: String?,
    val defaultEndTime: String?,
    val payMethod: PayMethod,
    val payAmount: Double?,
    val salaryNormHoursMonth: Int?,
    val nightBonusType: NightBonusType,
    val nightBonusValue: Double?,
    val alarmMinutesBefore: Int,
    val isPaid: Boolean,
    val paidFixedPerDay: Boolean,
    /** Считать всю смену ночной (все часы идут в ночные). */
    val isFullNightShift: Boolean = false,
    /** Цена смены считается от оклада за месяц (оклад / кол-во основных смен). */
    val isSalaryDerived: Boolean = false,
    /** Перерыв по умолчанию для данного типа смены, в минутах. */
    val defaultBreakMinutes: Int = 0
)

@Entity(
    tableName = "shift_patterns",
    indices = [
        Index(value = ["profileId"], unique = true)
    ],
    foreignKeys = [
        ForeignKey(
            entity = ProfileEntity::class,
            parentColumns = ["id"],
            childColumns = ["profileId"],
            onDelete = ForeignKey.CASCADE
        )
    ]
)
data class ShiftPatternEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val profileId: Long,
    val anchorDateUtc: Long,
    val cycleLength: Int,
    val sequence: String,
    /** Дата начала графика (UTC millis). 0 — без ограничения (легаси). */
    val startDateUtc: Long = 0
)
