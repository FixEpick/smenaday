package com.smenaday.app.core.database.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Активная сессия таймера смены (clock-in / pause / resume / clock-out).
 *
 * Таблица всегда содержит не больше одной строки — singleton с фиксированным
 * [SINGLETON_ID]. Сессия эфемерна: после clock-out строка удаляется, а фактические
 * время и перерыв записываются в один слот `day_entries` (см. TimeTrackRepository).
 */
@Entity(
    tableName = "active_session",
    indices = [Index(value = ["profileId"])],
    foreignKeys = [
        ForeignKey(
            entity = ProfileEntity::class,
            parentColumns = ["id"],
            childColumns = ["profileId"],
            onDelete = ForeignKey.CASCADE
        )
    ]
)
data class ActiveSessionEntity(
    @PrimaryKey
    val id: Long = SINGLETON_ID,
    val profileId: Long,
    /** Тип смены, к которому относится сессия (null — тип не определён). */
    val shiftTypeId: Long? = null,
    /** Конкретный слот day_entries, если старт был в его контексте. */
    val entryId: Long? = null,
    /** Дата рабочего дня (UTC-миллисекунды начала локального дня) — для day_override. */
    val dateUtc: Long,
    /** Фактическое начало смены (epoch ms). */
    val startedAt: Long,
    /** Момент постановки на паузу (epoch ms); null — смена идёт. */
    val pausedAt: Long? = null,
    /** Суммарное время всех завершённых пауз (мс). */
    val pausedTotalMs: Long = 0L,
    /** Плановый конец смены (epoch ms); null — план неизвестен (выходной день). */
    val plannedEndAt: Long? = null
) {
    companion object {
        /** Единственная допустимая строка таблицы. */
        const val SINGLETON_ID = 1L
    }
}
