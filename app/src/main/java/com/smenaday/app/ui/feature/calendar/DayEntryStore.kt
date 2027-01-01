package com.smenaday.app.ui.feature.calendar

import com.smenaday.app.core.database.dao.DayEntryDao
import com.smenaday.app.core.database.entity.DayEntryEntity

/**
 * Операции над слотами дня (day_entries). Вынесены из CalendarViewModel,
 * чтобы не раздувать ViewModel и держать мутации в одном месте.
 */
internal class DayEntryStore(private val dao: DayEntryDao) {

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
}
