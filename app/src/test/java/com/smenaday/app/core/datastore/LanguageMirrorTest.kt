package com.smenaday.app.core.datastore

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LanguageMirrorTest {

    private class FakeStorage(
        var raw: String? = null,
        var writeResult: Boolean = true,
        private val readError: RuntimeException? = null,
        private val writeError: RuntimeException? = null
    ) : LanguageMirrorStorage {
        var writeCalls = 0

        override fun readRaw(): String? {
            readError?.let { throw it }
            return raw
        }

        override fun writeRaw(value: String): Boolean {
            writeCalls++
            writeError?.let { throw it }
            if (writeResult) raw = value
            return writeResult
        }
    }

    @Test
    fun `codec encodes all language values`() {
        assertEquals("SYSTEM", LanguageMirrorCodec.encode(AppLanguage.SYSTEM))
        assertEquals("RU", LanguageMirrorCodec.encode(AppLanguage.RU))
        assertEquals("EN", LanguageMirrorCodec.encode(AppLanguage.EN))
    }

    @Test
    fun `codec decodes valid language values`() {
        assertEquals(AppLanguage.SYSTEM, LanguageMirrorCodec.decode("SYSTEM"))
        assertEquals(AppLanguage.RU, LanguageMirrorCodec.decode("RU"))
        assertEquals(AppLanguage.EN, LanguageMirrorCodec.decode("EN"))
    }

    @Test
    fun `codec returns SYSTEM for missing value`() {
        assertEquals(AppLanguage.SYSTEM, LanguageMirrorCodec.decode(null))
    }

    @Test
    fun `codec returns SYSTEM for invalid value`() {
        assertEquals(AppLanguage.SYSTEM, LanguageMirrorCodec.decode(""))
        assertEquals(AppLanguage.SYSTEM, LanguageMirrorCodec.decode("ru"))
        assertEquals(AppLanguage.SYSTEM, LanguageMirrorCodec.decode("FR"))
        assertEquals(AppLanguage.SYSTEM, LanguageMirrorCodec.decode(" RU "))
    }

    @Test
    fun `mirror reads missing value as SYSTEM`() {
        val mirror = LanguageMirror(FakeStorage(raw = null))
        assertEquals(AppLanguage.SYSTEM, mirror.read())
    }

    @Test
    fun `mirror reads invalid value as SYSTEM`() {
        val mirror = LanguageMirror(FakeStorage(raw = "BROKEN"))
        assertEquals(AppLanguage.SYSTEM, mirror.read())
    }

    @Test
    fun `mirror reads error as SYSTEM`() {
        val mirror = LanguageMirror(FakeStorage(readError = ClassCastException("wrong type")))
        assertEquals(AppLanguage.SYSTEM, mirror.read())
    }

    @Test
    fun `mirror reads RU and EN`() {
        assertEquals(AppLanguage.RU, LanguageMirror(FakeStorage(raw = "RU")).read())
        assertEquals(AppLanguage.EN, LanguageMirror(FakeStorage(raw = "EN")).read())
    }

    @Test
    fun `mirror writes and reads language back`() {
        val storage = FakeStorage()
        val mirror = LanguageMirror(storage)

        assertTrue(mirror.write(AppLanguage.RU))
        assertEquals("RU", storage.raw)
        assertEquals(AppLanguage.RU, mirror.read())
    }

    @Test
    fun `mirror returns false when storage rejects write`() {
        val storage = FakeStorage(raw = "SYSTEM", writeResult = false)
        val mirror = LanguageMirror(storage)

        assertFalse(mirror.write(AppLanguage.EN))
        assertEquals(AppLanguage.SYSTEM, mirror.read())
    }

    @Test
    fun `mirror returns false when storage throws on write`() {
        val storage = FakeStorage(writeError = IllegalStateException("disk"))
        val mirror = LanguageMirror(storage)

        assertFalse(mirror.write(AppLanguage.EN))
        assertEquals(1, storage.writeCalls)
    }

    @Test
    fun `matches accepts only canonical value`() {
        assertTrue(LanguageMirror(FakeStorage(raw = "RU")).matches(AppLanguage.RU))
        assertFalse(LanguageMirror(FakeStorage(raw = "ru")).matches(AppLanguage.RU))
        assertFalse(LanguageMirror(FakeStorage(raw = null)).matches(AppLanguage.SYSTEM))
        assertFalse(LanguageMirror(FakeStorage(raw = "BROKEN")).matches(AppLanguage.SYSTEM))
        assertFalse(
            LanguageMirror(FakeStorage(readError = ClassCastException("type")))
                .matches(AppLanguage.SYSTEM)
        )
    }
}
