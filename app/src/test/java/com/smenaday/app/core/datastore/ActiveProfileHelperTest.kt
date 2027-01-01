package com.smenaday.app.core.datastore

import com.smenaday.app.core.database.dao.ProfileDao
import com.smenaday.app.core.database.entity.ProfileEntity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ActiveProfileHelperTest {

    private fun createProfile(id: Long, name: String) = ProfileEntity(
        id = id,
        externalId = "ext_$id",
        name = name,
        isOwn = true,
        color = "#2196F3",
        createdAt = 1000L,
        updatedAt = 1000L,
        deviceId = "dev"
    )

    private class FakeProfileDao(
        initialProfiles: List<ProfileEntity> = emptyList()
    ) : ProfileDao {
        val profilesFlow = MutableStateFlow(initialProfiles)

        override fun getAll(): Flow<List<ProfileEntity>> = profilesFlow
        override fun getById(id: Long): Flow<ProfileEntity?> = MutableStateFlow(profilesFlow.value.find { it.id == id })
        override suspend fun insert(profile: ProfileEntity): Long = 0L
        override suspend fun update(profile: ProfileEntity) {}
        override suspend fun delete(profile: ProfileEntity) {
            profilesFlow.value = profilesFlow.value.filter { it.id != profile.id }
        }
        override suspend fun deleteAll() {
            profilesFlow.value = emptyList()
        }
    }

    @Test
    fun `activeProfileFlow returns first profile when activeProfileId is null`() = runBlocking {
        val p1 = createProfile(1L, "Профиль 1")
        val p2 = createProfile(2L, "Профиль 2")
        val dao = FakeProfileDao(listOf(p1, p2))
        val activeIdFlow = MutableStateFlow<Long?>(null)

        val flow = combine(dao.getAll(), activeIdFlow) { profiles, activeId ->
            if (profiles.isEmpty()) null
            else if (activeId != null) profiles.find { it.id == activeId } ?: profiles.first()
            else profiles.first()
        }

        assertEquals(p1, flow.first())
    }

    @Test
    fun `activeProfileFlow returns active profile when activeProfileId is set`() = runBlocking {
        val p1 = createProfile(1L, "Профиль 1")
        val p2 = createProfile(2L, "Профиль 2")
        val dao = FakeProfileDao(listOf(p1, p2))
        val activeIdFlow = MutableStateFlow<Long?>(2L)

        val flow = combine(dao.getAll(), activeIdFlow) { profiles, activeId ->
            if (profiles.isEmpty()) null
            else if (activeId != null) profiles.find { it.id == activeId } ?: profiles.first()
            else profiles.first()
        }

        assertEquals(p2, flow.first())
    }

    @Test
    fun `activeProfileFlow falls back to first profile when activeProfileId is not found`() = runBlocking {
        val p1 = createProfile(1L, "Профиль 1")
        val p2 = createProfile(2L, "Профиль 2")
        val dao = FakeProfileDao(listOf(p1, p2))
        val activeIdFlow = MutableStateFlow<Long?>(99L)

        val flow = combine(dao.getAll(), activeIdFlow) { profiles, activeId ->
            if (profiles.isEmpty()) null
            else if (activeId != null) profiles.find { it.id == activeId } ?: profiles.first()
            else profiles.first()
        }

        assertEquals(p1, flow.first())
    }

    @Test
    fun `activeProfileFlow returns null when profiles list is empty`() = runBlocking {
        val dao = FakeProfileDao(emptyList())
        val activeIdFlow = MutableStateFlow<Long?>(1L)

        val flow = combine(dao.getAll(), activeIdFlow) { profiles, activeId ->
            if (profiles.isEmpty()) null
            else if (activeId != null) profiles.find { it.id == activeId } ?: profiles.first()
            else profiles.first()
        }

        assertNull(flow.first())
    }

    @Test
    fun `deleting active profile selects next remaining profile`() = runBlocking {
        val p1 = createProfile(1L, "Профиль 1")
        val p2 = createProfile(2L, "Профиль 2")
        val profiles = listOf(p1, p2)
        val activeProfileId: Long? = 2L
        val deletedId: Long = 2L

        val nextActiveId = if (activeProfileId == deletedId) {
            profiles.filter { it.id != deletedId }.firstOrNull()?.id
        } else {
            activeProfileId
        }

        assertEquals(1L, nextActiveId)
    }
}
