package com.smenaday.app.core.datastore

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

class AppLanguageControllerTest {

    private class FakeLanguageStore(
        initial: AppLanguage = AppLanguage.SYSTEM,
        var writeFailure: IOException? = null,
        var readFailure: IOException? = null,
        private val onWrite: (AppLanguage) -> Unit = {}
    ) : LanguageStore {
        private val state = MutableStateFlow(initial)
        var writeCalls = 0

        override val language: Flow<AppLanguage>
            get() {
                val failure = readFailure
                return if (failure == null) state else flow { throw failure }
            }

        override suspend fun setLanguage(language: AppLanguage) {
            writeCalls++
            onWrite(language)
            writeFailure?.let { throw it }
            state.value = language
        }
    }

    private class RecordingStorage(
        var raw: String? = null,
        var writeResult: Boolean = true,
        private val events: MutableList<String>? = null
    ) : LanguageMirrorStorage {
        var writeCalls = 0

        override fun readRaw(): String? = raw

        override fun writeRaw(value: String): Boolean {
            writeCalls++
            events?.add("mirror:$value")
            if (writeResult) raw = value
            return writeResult
        }
    }

    private fun controller(
        store: LanguageStore,
        mirror: LanguageMirror,
        events: MutableList<String> = mutableListOf(),
        failures: MutableList<String> = mutableListOf()
    ) = AppLanguageController(
        store = store,
        mirror = mirror,
        applyToApp = { events.add("apply:${it.name}") },
        onFailure = { message, _ -> failures.add(message) },
        ioDispatcher = Dispatchers.Unconfined
    )

    @Test
    fun `setLanguage writes DataStore then mirror then applies locale`() = runBlocking {
        val events = mutableListOf<String>()
        val store = FakeLanguageStore(onWrite = { events.add("datastore:${it.name}") })
        val storage = RecordingStorage(events = events)
        val controller = controller(store, LanguageMirror(storage), events)

        val result = controller.setLanguage(AppLanguage.RU)

        assertEquals(LanguageWriteResult.SUCCESS, result)
        assertEquals(listOf("datastore:RU", "mirror:RU", "apply:RU"), events)
        assertEquals(AppLanguage.RU, store.language.first())
        assertEquals(AppLanguage.RU, LanguageMirror(storage).read())
    }

    @Test
    fun `setLanguage with SYSTEM writes canonical mirror and applies locale`() = runBlocking {
        val events = mutableListOf<String>()
        val store = FakeLanguageStore(
            initial = AppLanguage.RU,
            onWrite = { events.add("datastore:${it.name}") }
        )
        val storage = RecordingStorage(raw = "RU", events = events)
        val controller = controller(store, LanguageMirror(storage), events)

        val result = controller.setLanguage(AppLanguage.SYSTEM)

        assertEquals(LanguageWriteResult.SUCCESS, result)
        assertEquals(
            listOf("datastore:SYSTEM", "mirror:SYSTEM", "apply:SYSTEM"),
            events
        )
        assertEquals(AppLanguage.SYSTEM, store.language.first())
        assertEquals("SYSTEM", storage.raw)
    }

    @Test
    fun `setLanguage with DataStore failure does not touch mirror or apply locale`() = runBlocking {
        val events = mutableListOf<String>()
        val failures = mutableListOf<String>()
        val raw = "SYSTEM"
        val store = FakeLanguageStore(
            writeFailure = IOException("disk full"),
            onWrite = { events.add("datastore:${it.name}") }
        )
        val storage = RecordingStorage(raw = raw, events = events)
        val controller = controller(store, LanguageMirror(storage), events, failures)

        val result = controller.setLanguage(AppLanguage.RU)

        assertEquals(LanguageWriteResult.DATA_STORE_FAILED, result)
        assertEquals(listOf("datastore:RU"), events)
        assertEquals(raw, storage.raw)
        assertEquals(0, storage.writeCalls)
        assertEquals(1, failures.size)
    }

    @Test
    fun `setLanguage with mirror failure keeps DataStore truth and does not apply locale`() = runBlocking {
        val events = mutableListOf<String>()
        val failures = mutableListOf<String>()
        val store = FakeLanguageStore(onWrite = { events.add("datastore:${it.name}") })
        val storage = RecordingStorage(raw = "SYSTEM", writeResult = false, events = events)
        val controller = controller(store, LanguageMirror(storage), events, failures)

        val result = controller.setLanguage(AppLanguage.EN)

        assertEquals(LanguageWriteResult.MIRROR_FAILED, result)
        assertEquals(listOf("datastore:EN", "mirror:EN"), events)
        assertEquals(AppLanguage.EN, store.language.first())
        assertEquals(AppLanguage.SYSTEM, LanguageMirror(storage).read())
        assertEquals(1, failures.size)
    }

    @Test
    fun `reconcile repairs stale mirror from DataStore and applies locale`() = runBlocking {
        val events = mutableListOf<String>()
        val store = FakeLanguageStore(initial = AppLanguage.RU)
        val storage = RecordingStorage(raw = "SYSTEM")
        val controller = controller(store, LanguageMirror(storage), events)

        val changed = controller.reconcile(appliedLanguage = AppLanguage.SYSTEM)

        assertTrue(changed)
        assertEquals("RU", storage.raw)
        assertEquals(listOf("apply:RU"), events)
        assertEquals(0, store.writeCalls)
    }

    @Test
    fun `reconcile repairs mirror without reapplying when Activity already uses stored language`() = runBlocking {
        val events = mutableListOf<String>()
        val store = FakeLanguageStore(initial = AppLanguage.RU)
        val storage = RecordingStorage(raw = "BROKEN")
        val controller = controller(store, LanguageMirror(storage), events)

        val changed = controller.reconcile(appliedLanguage = AppLanguage.RU)

        assertFalse(changed)
        assertEquals("RU", storage.raw)
        assertTrue(events.isEmpty())
        assertEquals(0, store.writeCalls)
    }

    @Test
    fun `reconcile does not apply language when mirror write fails`() = runBlocking {
        val events = mutableListOf<String>()
        val failures = mutableListOf<String>()
        val store = FakeLanguageStore(initial = AppLanguage.RU)
        val storage = RecordingStorage(raw = "SYSTEM", writeResult = false, events = events)
        val controller = controller(store, LanguageMirror(storage), events, failures)

        val changed = controller.reconcile(appliedLanguage = AppLanguage.SYSTEM)

        assertFalse(changed)
        assertEquals("SYSTEM", storage.raw)
        assertTrue(events.none { it.startsWith("apply:") })
        assertEquals(1, failures.size)
    }

    @Test
    fun `reconcile skips update when DataStore read fails`() = runBlocking {
        val events = mutableListOf<String>()
        val failures = mutableListOf<String>()
        val store = FakeLanguageStore(
            initial = AppLanguage.SYSTEM,
            readFailure = IOException("read failed")
        )
        val storage = RecordingStorage(raw = "RU")
        val controller = controller(store, LanguageMirror(storage), events, failures)

        val changed = controller.reconcile(appliedLanguage = AppLanguage.SYSTEM)

        assertFalse(changed)
        assertEquals("RU", storage.raw)
        assertTrue(events.isEmpty())
        assertEquals(1, failures.size)
        assertEquals(0, store.writeCalls)
    }

    @Test
    fun `repeated reconcile converges and never writes DataStore`() = runBlocking {
        val events = mutableListOf<String>()
        val store = FakeLanguageStore(initial = AppLanguage.RU)
        val storage = RecordingStorage(raw = "SYSTEM", events = events)
        val controller = controller(store, LanguageMirror(storage), events)

        assertTrue(controller.reconcile(appliedLanguage = AppLanguage.SYSTEM))
        assertFalse(controller.reconcile(appliedLanguage = AppLanguage.RU))

        assertEquals(listOf("mirror:RU", "apply:RU"), events)
        assertEquals(1, storage.writeCalls)
        assertEquals(0, store.writeCalls)
    }
}
