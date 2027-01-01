package com.smenaday.app.ui.feature.calendar

import androidx.room.withTransaction
import com.smenaday.app.core.database.AppDatabase
import com.smenaday.app.core.database.dao.DayEntryDao
import com.smenaday.app.core.database.entity.DayEntryEntity
import com.smenaday.app.core.model.domain.DayEntry

/** SQLite не любит больше 999 параметров в одном запросе — режем батчи. */
private const val SQLITE_BIND_CHUNK = 500

/**
 * Операции над слотами дня (day_entries). Вынесены из CalendarViewModel,
 * чтобы не раздувать ViewModel и держать мутации в одном месте.
 * Все батч-операции выполняются в одной транзакции Room.
 */
internal class DayEntryStore(private val db: AppDatabase) {

    private val dao: DayEntryDao = db.dayEntryDao()

    /** Добавляет новый слот в конец дня. Возвращает id записи. */
    suspend fun addEntry(profileId: Long, dateUtc: Long, shiftTypeId: Long): Long {
        val entries = dao.getByDate(profileId, dateUtc)
        val sortOrder = (entries.maxOfOrNull { it.sortOrder } ?: -1) + 1
        return dao.insert(
            DayEntryEntity(
                profileId = profileId,
                dateUtc = dateUtc,
                sortOrder = sortOrder,
                shiftTypeId = shiftTypeId,
                customStartTime = null,
                customEndTime = null,
                manualAlarmTime = null,
                customPayAmount = null,
                breakMinutes = null
            )
        )
    }

    /**
     * Обновляет существующий слот либо создаёт новый (если [entryId] == null
     * или слот уже удалён) при [createIfMissing]. [fallbackShiftTypeId] нужен
     * для материализации слота из цикла при первом редактировании.
     */
    suspend fun mutate(
        entryId: Long?,
        profileId: Long,
        dateUtc: Long,
        fallbackShiftTypeId: Long?,
        createIfMissing: Boolean,
        transform: (DayEntryEntity) -> DayEntryEntity
    ) {
        val existing = entryId?.let { dao.getById(it) }
        when {
            existing != null -> dao.update(transform(existing))
            !createIfMissing || fallbackShiftTypeId == null -> Unit
            else -> {
                val entries = dao.getByDate(profileId, dateUtc)
                val sortOrder = (entries.maxOfOrNull { it.sortOrder } ?: -1) + 1
                val base = DayEntryEntity(
                    profileId = profileId,
                    dateUtc = dateUtc,
                    sortOrder = sortOrder,
                    shiftTypeId = fallbackShiftTypeId,
                    customStartTime = null,
                    customEndTime = null,
                    manualAlarmTime = null,
                    customPayAmount = null,
                    breakMinutes = null
                )
                dao.insert(transform(base))
            }
        }
    }

    suspend fun deleteEntry(entryId: Long) {
        dao.getById(entryId)?.let { dao.delete(it) }
    }

    suspend fun deleteDate(profileId: Long, dateUtc: Long) {
        dao.deleteByDate(profileId, dateUtc)
    }

    /**
     * Заменяет слоты на нескольких датах одной транзакцией: старые записи
     * целевых дат удаляются, затем вставляются новые (копирование дня).
     * Возвращает количество вставленных слотов.
     */
    suspend fun replaceDates(
        profileId: Long,
        entriesByDate: Map<Long, List<DayEntryEntity>>
    ): Int = db.withTransaction {
        if (entriesByDate.isEmpty()) return@withTransaction 0
        val dates = entriesByDate.keys.toList()
        dates.chunked(SQLITE_BIND_CHUNK).forEach { chunk ->
            dao.deleteByDates(profileId, chunk)
        }
        val rows = entriesByDate.values.flatten()
            .map { it.copy(id = 0, profileId = profileId) }
        rows.chunked(SQLITE_BIND_CHUNK).forEach { chunk ->
            dao.insertAll(chunk)
        }
        rows.size
    }

    /**
     * Массово ставит на каждую дату один слот типа [shiftTypeId]
     * (время/перерыв/оплата — по умолчанию типа смены).
     * Существующие записи на этих датах заменяются. Возвращает число дат.
     */
    suspend fun applyShiftType(
        profileId: Long,
        dateUtcs: List<Long>,
        shiftTypeId: Long
    ): Int = db.withTransaction {
        val dates = dateUtcs.distinct()
        if (dates.isEmpty()) return@withTransaction 0
        dates.chunked(SQLITE_BIND_CHUNK).forEach { chunk ->
            dao.deleteByDates(profileId, chunk)
        }
        val rows = dates.map { dateUtc ->
            DayEntryEntity(
                profileId = profileId,
                dateUtc = dateUtc,
                sortOrder = 0,
                shiftTypeId = shiftTypeId,
                customStartTime = null,
                customEndTime = null,
                manualAlarmTime = null,
                customPayAmount = null,
                breakMinutes = null
            )
        }
        rows.chunked(SQLITE_BIND_CHUNK).forEach { chunk ->
            dao.insertAll(chunk)
        }
        rows.size
    }

    /** Сбрасывает все слоты на выбранных датах — дни возвращаются к циклу. */
    suspend fun clearDates(profileId: Long, dateUtcs: List<Long>): Int =
        db.withTransaction {
            val dates = dateUtcs.distinct()
            if (dates.isEmpty()) return@withTransaction 0
            dates.chunked(SQLITE_BIND_CHUNK).forEach { chunk ->
                dao.deleteByDates(profileId, chunk)
            }
            dates.size
        }
}

/** Доменная запись слота -> новая сущность Room (id всегда новый). */
internal fun DayEntry.toNewEntity() = DayEntryEntity(
    id = 0,
    profileId = profileId,
    dateUtc = dateUtc,
    sortOrder = sortOrder,
    shiftTypeId = shiftTypeId,
    customStartTime = customStartTime,
    customEndTime = customEndTime,
    manualAlarmTime = manualAlarmTime,
    customPayAmount = customPayAmount,
    breakMinutes = breakMinutes
)
