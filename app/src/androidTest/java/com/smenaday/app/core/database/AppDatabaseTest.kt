package com.smenaday.app.core.database

import android.database.sqlite.SQLiteConstraintException
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.smenaday.app.core.database.entity.DayOverrideEntity
import com.smenaday.app.core.database.entity.NoteEntity
import com.smenaday.app.core.database.entity.ProfileEntity
import com.smenaday.app.core.database.entity.ProfileSettingsEntity
import com.smenaday.app.core.database.entity.ReminderEntity
import com.smenaday.app.core.database.entity.ShiftPatternEntity
import com.smenaday.app.core.database.entity.ShiftTypeEntity
import com.smenaday.app.core.model.HourPrecision
import com.smenaday.app.core.model.NightBonusType
import com.smenaday.app.core.model.PayMethod
import com.smenaday.app.core.model.ShiftCategory
import com.smenaday.app.core.model.TaxDisplayMode
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AppDatabaseTest {

    private lateinit var db: AppDatabase

    @Before
    fun createDb() {
        db = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext(),
            AppDatabase::class.java
        ).allowMainThreadQueries().build()
    }

    @After
    fun closeDb() {
        db.close()
    }

    private fun profile(externalId: String = "ext-1") = ProfileEntity(
        externalId = externalId,
        name = "Test",
        isOwn = true,
        color = "#FF0000",
        createdAt = 1000L,
        updatedAt = 2000L,
        deviceId = "device-1"
    )

    private fun shiftType(profileId: Long, category: ShiftCategory) = ShiftTypeEntity(
        profileId = profileId,
        category = category,
        displayName = category.name,
        color = "#00FF00",
        defaultStartTime = "08:00",
        defaultEndTime = "20:00",
        payMethod = PayMethod.HOURLY,
        payAmount = 500.0,
        salaryNormHoursMonth = null,
        nightBonusType = NightBonusType.PERCENT,
        nightBonusValue = 20.0,
        alarmMinutesBefore = 30,
        isPaid = true,
        paidFixedPerDay = false
    )

    @Test
    fun fullRoundTrip_andCascadeDelete() = runBlocking {
        val profileId = db.profileDao().insert(profile())

        db.profileSettingsDao().insert(
            ProfileSettingsEntity(
                profileId = profileId,
                currencySymbol = "₽",
                taxPercent = 13.0,
                taxDisplayMode = TaxDisplayMode.BOTH,
                hourPrecision = HourPrecision.MIN_15,
                nightIntervalStart = "22:00",
                nightIntervalEnd = "06:00"
            )
        )

        val categories = ShiftCategory.entries
        val shiftTypeIds = categories.map { cat ->
            db.shiftTypeDao().insert(shiftType(profileId, cat))
        }

        db.shiftPatternDao().insert(
            ShiftPatternEntity(
                profileId = profileId,
                anchorDateUtc = 1700000000000L,
                cycleLength = 4,
                sequence = "DDNN"
            )
        )

        val dateUtc = 1700000000000L
        db.dayOverrideDao().insert(
            DayOverrideEntity(
                profileId = profileId,
                dateUtc = dateUtc,
                shiftTypeId = shiftTypeIds.first(),
                customStartTime = "09:00",
                customEndTime = "21:00",
                manualAlarmTime = "08:30"
            )
        )
        db.dayOverrideDao().insert(
            DayOverrideEntity(
                profileId = profileId,
                dateUtc = dateUtc + 86_400_000L,
                shiftTypeId = shiftTypeIds[1],
                customStartTime = null,
                customEndTime = null,
                manualAlarmTime = null
            )
        )

        repeat(3) { pos ->
            db.noteDao().insert(
                NoteEntity(
                    profileId = profileId,
                    dateUtc = dateUtc,
                    position = pos,
                    text = "note $pos"
                )
            )
        }

        db.reminderDao().insert(
            ReminderEntity(
                profileId = profileId,
                dateUtc = dateUtc,
                timeOfDay = "08:00",
                message = "Wake up",
                isEnabled = true
            )
        )

        // Read back and verify
        val readProfile = db.profileDao().getById(profileId).first()!!
        assertEquals("ext-1", readProfile.externalId)
        assertEquals("Test", readProfile.name)
        assertTrue(readProfile.isOwn)
        assertEquals("#FF0000", readProfile.color)
        assertEquals(1000L, readProfile.createdAt)
        assertEquals(2000L, readProfile.updatedAt)
        assertEquals("device-1", readProfile.deviceId)

        val settings = db.profileSettingsDao().getByProfileId(profileId).first()!!
        assertEquals("₽", settings.currencySymbol)
        assertEquals(13.0, settings.taxPercent, 0.001)
        assertEquals(TaxDisplayMode.BOTH, settings.taxDisplayMode)
        assertEquals(HourPrecision.MIN_15, settings.hourPrecision)
        assertEquals("22:00", settings.nightIntervalStart)
        assertEquals("06:00", settings.nightIntervalEnd)

        val types = db.shiftTypeDao().getShiftTypes(profileId).first()
        assertEquals(ShiftCategory.entries.size, types.size)
        val day = types.first { it.category == ShiftCategory.DAY }
        assertEquals("DAY", day.displayName)
        assertEquals("08:00", day.defaultStartTime)
        assertEquals(PayMethod.HOURLY, day.payMethod)
        assertEquals(500.0, day.payAmount!!, 0.001)
        assertEquals(NightBonusType.PERCENT, day.nightBonusType)
        assertEquals(20.0, day.nightBonusValue!!, 0.001)
        assertEquals(30, day.alarmMinutesBefore)
        assertTrue(day.isPaid)
        assertTrue(!day.paidFixedPerDay)

        val pattern = db.shiftPatternDao().getByProfileId(profileId).first()!!
        assertEquals(1700000000000L, pattern.anchorDateUtc)
        assertEquals(4, pattern.cycleLength)
        assertEquals("DDNN", pattern.sequence)

        val overrides = db.dayOverrideDao()
            .getOverridesForMonth(profileId, dateUtc - 1000, dateUtc + 200_000_000L)
            .first()
        assertEquals(2, overrides.size)
        assertEquals("09:00", overrides[0].customStartTime)
        assertEquals("08:30", overrides[0].manualAlarmTime)
        assertEquals(null, overrides[1].customStartTime)

        val notes = db.noteDao().getNotes(profileId, dateUtc).first()
        assertEquals(3, notes.size)
        assertEquals("note 0", notes[0].text)
        assertEquals(0, notes[0].position)
        assertEquals("note 2", notes[2].text)

        val reminders = db.reminderDao().getByProfileId(profileId).first()
        assertEquals(1, reminders.size)
        assertEquals("Wake up", reminders[0].message)
        assertEquals("08:00", reminders[0].timeOfDay)
        assertTrue(reminders[0].isEnabled)

        // Cascade delete
        db.profileDao().delete(readProfile)

        assertTrue(db.profileDao().getAll().first().isEmpty())
        assertTrue(db.profileSettingsDao().getByProfileId(profileId).first() == null)
        assertTrue(db.shiftTypeDao().getShiftTypes(profileId).first().isEmpty())
        assertTrue(db.shiftPatternDao().getByProfileId(profileId).first() == null)
        assertTrue(
            db.dayOverrideDao()
                .getOverridesForMonth(profileId, 0, Long.MAX_VALUE)
                .first()
                .isEmpty()
        )
        assertTrue(db.noteDao().getNotes(profileId, dateUtc).first().isEmpty())
        assertTrue(db.reminderDao().getByProfileId(profileId).first().isEmpty())
    }

    @Test
    fun duplicateShiftTypeThrows() = runBlocking {
        val profileId = db.profileDao().insert(profile())
        db.shiftTypeDao().insert(shiftType(profileId, ShiftCategory.DAY))

        var thrown = false
        try {
            db.shiftTypeDao().insert(shiftType(profileId, ShiftCategory.DAY))
        } catch (e: SQLiteConstraintException) {
            thrown = true
        }
        assertTrue("Expected SQLiteConstraintException", thrown)
    }

    @Test
    fun duplicateNoteThrows() = runBlocking {
        val profileId = db.profileDao().insert(profile())
        val dateUtc = 1700000000000L
        db.noteDao().insert(
            NoteEntity(profileId = profileId, dateUtc = dateUtc, position = 0, text = "a")
        )

        var thrown = false
        try {
            db.noteDao().insert(
                NoteEntity(profileId = profileId, dateUtc = dateUtc, position = 0, text = "b")
            )
        } catch (e: SQLiteConstraintException) {
            thrown = true
        }
        assertTrue("Expected SQLiteConstraintException", thrown)
    }
}
