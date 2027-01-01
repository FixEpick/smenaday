package com.smenaday.app.core.database.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * История завершённых сессий таймера смены.
 *
 * Нужна для сравнения «план / факт» в статистике: [plannedMinutes] фиксируется
 * до перезаписи слота `day_entries` фактическим временем, а [workedMinutes] —
 * фактически отработанное время с учётом пауз/перерыва.
 */
@Entity(
    tableName = "session_history",
    indices = [Index(value = ["profileId", "dateUtc"])],
    foreignKeys = [
        ForeignKey(
            entity = ProfileEntity::class,
            parentColumns = ["id"],
            childColumns = ["profileId"],
            onDelete = ForeignKey.CASCADE
        )
    ]
)
data class SessionHistoryEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val profileId: Long,
    /** Дата рабочего дня (UTC-миллисекунды начала локального дня). */
    val dateUtc: Long,
    val shiftTypeId: Long?,
    /** Слот day_entries, к которому относилась сессия (null — новый слот). */
    val entryId: Long?,
    val startedAt: Long,
    val endedAt: Long,
    val pausedTotalMs: Long,
    /** Применённый к слоту перерыв (минуты). */
    val breakMinutes: Int,
    /** Плановые часы слота до перезаписи фактическими (минуты). */
    val plannedMinutes: Int,
    /** Фактически отработанные минуты (интервал минус перерыв/паузы). */
    val workedMinutes: Int
)
