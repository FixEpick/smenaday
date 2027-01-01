package com.smenaday.app.core.datastore

import com.smenaday.app.core.database.dao.ProfileDao
import com.smenaday.app.core.database.entity.ProfileEntity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

/**
 * Хелпер для получения реактивного потока активного профиля.
 * Если activeProfileId задан в DataStore и соответствующий профиль существует в БД,
 * возвращается он. Иначе возвращается первый существующий профиль из profileDao.getAll().
 */
fun activeProfileFlow(
    profileDao: ProfileDao,
    uiSettingsRepository: UiSettingsRepository
): Flow<ProfileEntity?> {
    return combine(
        profileDao.getAll(),
        uiSettingsRepository.settings.map { it.activeProfileId }.distinctUntilChanged()
    ) { profiles, activeId ->
        if (profiles.isEmpty()) {
            null
        } else if (activeId != null) {
            profiles.find { it.id == activeId } ?: profiles.first()
        } else {
            profiles.first()
        }
    }
}

/**
 * Обрабатывает удаление профиля: если удаляется активный профиль,
 * сбрасывает activeProfileId в DataStore на другой существующий профиль (или null).
 */
suspend fun onProfileDeleted(
    deletedProfileId: Long,
    profileDao: ProfileDao,
    uiSettingsRepository: UiSettingsRepository
) {
    val currentSettings = uiSettingsRepository.settings.first()
    if (currentSettings.activeProfileId == deletedProfileId) {
        val remaining = profileDao.getAll().first().filter { it.id != deletedProfileId }
        val nextId = remaining.firstOrNull()?.id
        uiSettingsRepository.setActiveProfileId(nextId)
    }
}
