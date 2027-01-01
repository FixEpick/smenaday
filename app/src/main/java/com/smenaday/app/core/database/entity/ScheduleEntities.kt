package com.smenaday.app.core.database.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "day_entries",
    indices = [
        Index(value = ["profileId", "dateUtc"]),
        Index(value = ["shiftTypeId"])
    ],
    foreignKeys = [
        ForeignKey(
            entity = ProfileEntity::class,
            parentColumns = ["id"],
            childColumns = ["profileId"],
            onDelete = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = ShiftTypeEntity::class,
            parentColumns = ["id"],
            childColumns = ["shiftTypeId"],
            onDelete = ForeignKey.CASCADE
        )
    ]
)
data class DayEntryEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val profileId: Long,
    val dateUtc: Long,
    val sortOrder: Int = 0,
    val shiftTypeId: Long,
    val customStartTime: String?,
    val customEndTime: String?,
    val manualAlarmTime: String?,
    /** Своя оплата за этот день (null — стандартная ставка типа смены). */
    val customPayAmount: Double? = null,
    /** Перерыв на этот день в минутах (null — брать defaultBreakMinutes из типа смены). */
    val breakMinutes: Int? = null
)

@Entity(
    tableName = "notes",
    indices = [
        Index(value = ["profileId", "dateUtc", "position"], unique = true)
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
data class NoteEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val profileId: Long,
    val dateUtc: Long,
    val position: Int,
    val text: String,
    /** Повторять заметку каждый год (совпадение дня/месяца). */
    val isYearlyRecurring: Boolean = false
)

@Entity(
    tableName = "reminders",
    indices = [
        Index(value = ["profileId", "dateUtc"], unique = true)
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
data class ReminderEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val profileId: Long,
    val dateUtc: Long,
    val timeOfDay: String,
    val message: String,
    val isEnabled: Boolean
)
