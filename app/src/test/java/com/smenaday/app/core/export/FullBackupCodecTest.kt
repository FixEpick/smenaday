package com.smenaday.app.core.export

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * JVM-тесты формата полного бэкапа: сериализация, обратная совместимость
 * со старыми файлами (без sessionHistory) и валидация до удаления данных.
 */
class FullBackupCodecTest {

    private fun profile(id: Long = 1, externalId: String = "ext-$id") = BackupProfileDto(
        id = id,
        externalId = externalId,
        name = "Профиль $id",
        isOwn = true,
        color = "#FF0000",
        createdAt = 1000L,
        updatedAt = 2000L,
        deviceId = "dev-1"
    )

    private fun session(
        id: Long = 10,
        profileId: Long = 1,
        entryId: Long? = 7,
        shiftTypeId: Long? = 5
    ) = BackupSessionDto(
        id = id,
        profileId = profileId,
        dateUtc = 1700000000000L,
        shiftTypeId = shiftTypeId,
        entryId = entryId,
        startedAt = 1700000000000L,
        endedAt = 1700003600000L,
        pausedTotalMs = 600_000L,
        breakMinutes = 30,
        plannedMinutes = 480,
        workedMinutes = 510
    )

    private fun backup(
        version: Int = FullBackupCodec.SUPPORTED_VERSION,
        profiles: List<BackupProfileDto> = listOf(profile()),
        sessions: List<BackupSessionDto> = emptyList()
    ) = FullBackupDto(
        version = version,
        exportedAt = 1700000000000L,
        profiles = profiles,
        sessionHistory = sessions
    )

    private fun decodeOk(jsonText: String): FullBackupDto {
        val decoded = FullBackupCodec.decode(jsonText)
        assertTrue("Ожидался успешный разбор", decoded is FullBackupDecode.Success)
        return (decoded as FullBackupDecode.Success).backup
    }

    @Test
    fun `encode decode keeps session history values`() {
        val source = backup(sessions = listOf(session(), session(id = 11, entryId = null)))

        val restored = decodeOk(FullBackupCodec.encode(source))

        assertEquals(1, restored.version)
        assertEquals(2, restored.sessionHistory.size)
        val first = restored.sessionHistory.first { it.id == 10L }
        assertEquals(1L, first.profileId)
        assertEquals(1700000000000L, first.dateUtc)
        assertEquals(5L, first.shiftTypeId)
        assertEquals(7L, first.entryId)
        assertEquals(1700000000000L, first.startedAt)
        assertEquals(1700003600000L, first.endedAt)
        assertEquals(600_000L, first.pausedTotalMs)
        assertEquals(30, first.breakMinutes)
        assertEquals(480, first.plannedMinutes)
        assertEquals(510, first.workedMinutes)
        assertNull(restored.sessionHistory.first { it.id == 11L }.entryId)
    }

    @Test
    fun `decode legacy version 1 backup without session history field`() {
        val legacyJson = """
            {
              "version": 1,
              "exportedAt": 1700000000000,
              "profiles": [
                {
                  "id": 3,
                  "externalId": "legacy-ext",
                  "name": "Legacy",
                  "isOwn": true,
                  "color": "#112233",
                  "createdAt": 1000,
                  "updatedAt": 2000,
                  "deviceId": "dev-legacy"
                }
              ]
            }
        """.trimIndent()

        val restored = decodeOk(legacyJson)

        assertEquals(1, restored.version)
        assertEquals(1, restored.profiles.size)
        assertEquals(3L, restored.profiles.first().id)
        assertTrue("Старый бэкап должен давать пустую историю", restored.sessionHistory.isEmpty())
        assertNull(FullBackupCodec.validate(restored))
    }

    @Test
    fun `decode broken json returns failure`() {
        val decoded = FullBackupCodec.decode("{not json")
        assertTrue(decoded is FullBackupDecode.Failure)
    }

    @Test
    fun `decode json without required fields returns failure`() {
        val decoded = FullBackupCodec.decode("""{"version":1,"exportedAt":1,"profiles":[]}""")
        // Профилей нет — разбор проходит, но валидация обязана отклонить такой файл
        if (decoded is FullBackupDecode.Success) {
            assertNotNull(FullBackupCodec.validate(decoded.backup))
        } else {
            assertTrue(decoded is FullBackupDecode.Failure)
        }
    }

    @Test
    fun `validate accepts only supported version`() {
        assertNull(FullBackupCodec.validate(backup(version = 1)))
        assertNotNull(FullBackupCodec.validate(backup(version = 0)))
        assertNotNull(FullBackupCodec.validate(backup(version = 2)))
        assertNotNull(FullBackupCodec.validate(backup(version = -1)))
        assertNotNull(FullBackupCodec.validate(backup(version = 99)))
    }

    @Test
    fun `validate rejects backup without profiles`() {
        val error = FullBackupCodec.validate(backup(profiles = emptyList()))
        assertNotNull(error)
    }

    @Test
    fun `validate rejects invalid or duplicate profile fields`() {
        assertNotNull(FullBackupCodec.validate(backup(profiles = listOf(profile(id = 0)))))
        assertNotNull(
            FullBackupCodec.validate(backup(profiles = listOf(profile(id = 1, externalId = " "))))
        )
        assertNotNull(
            FullBackupCodec.validate(
                backup(profiles = listOf(profile(id = 1), profile(id = 1, externalId = "other")))
            )
        )
        assertNotNull(
            FullBackupCodec.validate(
                backup(
                    profiles = listOf(
                        profile(id = 1, externalId = "same"),
                        profile(id = 2, externalId = "same")
                    )
                )
            )
        )
    }

    @Test
    fun `validate rejects history of unknown profile`() {
        val error = FullBackupCodec.validate(
            backup(profiles = listOf(profile(id = 1)), sessions = listOf(session(profileId = 2)))
        )
        assertNotNull(error)
    }

    @Test
    fun `validate rejects duplicate session id across different profiles`() {
        val error = FullBackupCodec.validate(
            backup(
                profiles = listOf(profile(id = 1), profile(id = 2)),
                sessions = listOf(
                    session(id = 10, profileId = 1),
                    session(id = 10, profileId = 2)
                )
            )
        )
        assertNotNull(error)
        assertTrue(error!!.contains("Duplicate session id"))
    }

    @Test
    fun `validate accepts sessions with zero id and empty history`() {
        val zeroIds = backup(
            profiles = listOf(profile(id = 1), profile(id = 2)),
            sessions = listOf(
                session(id = 0, profileId = 1),
                session(id = 0, profileId = 2)
            )
        )
        assertNull(FullBackupCodec.validate(zeroIds))
        assertNull(FullBackupCodec.validate(backup(sessions = emptyList())))
    }

    @Test
    fun `validate accepts missing shift type and entry ids in history`() {
        val result = backup(
            sessions = listOf(
                session(entryId = 999, shiftTypeId = 777),
                session(id = 11, entryId = null, shiftTypeId = null)
            )
        )
        assertNull(FullBackupCodec.validate(result))
    }
}
