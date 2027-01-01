package com.smenaday.app.core.datastore

import android.app.Application
import android.content.Context
import android.content.res.Resources
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.smenaday.app.MainActivity
import com.smenaday.app.R
import com.smenaday.app.ui.feature.onboarding.OnboardingViewModel
import com.smenaday.app.ui.feature.settings.SettingsViewModel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * E-09: загрузочное зеркало языка, сверка с DataStore, восстановление после
 * повреждения DataStore и смена языка из Settings/Onboarding.
 */
@RunWith(AndroidJUnit4::class)
class AppLanguageStartupTest {

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context: Context = instrumentation.targetContext
    private val app: Application = context.applicationContext as Application
    private val mirrorPrefs by lazy {
        context.getSharedPreferences(LanguageMirror.FILE_NAME, Context.MODE_PRIVATE)
    }
    private var scenario: ActivityScenario<MainActivity>? = null

    @Before
    fun setUp() {
        closeScenario()
        LocaleReloader.onLanguageChanged = null
        setApplicationLocalesEmpty()
        resetStorage()
    }

    @After
    fun tearDown() {
        closeScenario()
        setApplicationLocalesEmpty()
        LocaleReloader.onLanguageChanged = null
        resetStorage()
    }

    @Test
    fun firstLaunch_withoutMirrorAndStoredLanguage_usesSystemLocale() {
        val scenario = launch()
        waitForLanguage(scenario, systemLanguage())
        waitForMirrorRaw("SYSTEM")
        assertEquals(AppLanguage.SYSTEM, storedLanguage())
        assertEquals(AppLanguage.SYSTEM, LanguageMirror(context).read())
    }

    @Test
    fun firstLaunch_afterUpgrade_reconcilesMirrorFromDataStore() {
        writeDataStoreLanguage(AppLanguage.RU)
        assertTrue(mirrorRaw() == null)

        val scenario = launch()

        waitForLanguage(scenario, "ru", timeoutMs = 8000)
        waitForLanguageString(scenario, "Язык")
        assertEquals("RU", mirrorRaw())
        assertEquals(AppLanguage.RU, storedLanguage())
    }

    @Test
    fun launch_withRuMirror_appliesRuLocale() {
        writeDataStoreLanguage(AppLanguage.RU)
        writeMirrorRaw("RU")

        val scenario = launch()

        waitForLanguage(scenario, "ru")
        waitForLanguageString(scenario, "Язык")
        assertEquals(AppLanguage.RU, storedLanguage())
        assertEquals("RU", mirrorRaw())
    }

    @Test
    fun launch_withEnMirror_appliesEnLocale() {
        writeDataStoreLanguage(AppLanguage.EN)
        writeMirrorRaw("EN")

        val scenario = launch()

        waitForLanguage(scenario, "en")
        waitForLanguageString(scenario, "Language")
        assertEquals(AppLanguage.EN, storedLanguage())
        assertEquals("EN", mirrorRaw())
    }

    @Test
    fun invalidMirrorValue_isRepairedFromDataStoreAfterStart() {
        writeDataStoreLanguage(AppLanguage.RU)
        writeMirrorRaw("NOT_A_LANGUAGE")

        val scenario = launch()

        waitForLanguage(scenario, "ru", timeoutMs = 8000)
        assertEquals("RU", mirrorRaw())
        assertEquals(AppLanguage.RU, storedLanguage())
    }

    @Test
    fun invalidMirrorValue_withSystemLanguage_isCanonicalized() {
        writeDataStoreLanguage(AppLanguage.SYSTEM)
        writeMirrorRaw("BROKEN")

        val scenario = launch()

        waitForLanguage(scenario, systemLanguage(), timeoutMs = 8000)
        waitForMirrorRaw("SYSTEM")
        assertEquals(AppLanguage.SYSTEM, storedLanguage())
    }

    @Test
    fun corruptedDataStore_recoversAndAllowsSubsequentWrites() {
        writeMirrorRaw("RU")
        writeCorruptedDataStoreFile()

        val scenario = launch()

        waitForLanguage(scenario, systemLanguage(), timeoutMs = 8000)
        waitForMirrorRaw("SYSTEM")
        assertEquals(UiSettings(), readSettings())

        // После восстановления DataStore доступен для записи.
        runBlocking { UiSettingsRepository(context).setThemeMode(ThemeMode.LIGHT) }
        assertEquals(ThemeMode.LIGHT, readSettings().themeMode)

        val failures = mutableListOf<String>()
        val controller = AppLanguageController(
            store = UiSettingsRepository(context),
            mirror = LanguageMirror(context),
            applyToApp = {},
            onFailure = { message, _ -> failures.add(message) }
        )
        val result = runBlocking { controller.setLanguage(AppLanguage.EN) }
        assertEquals(LanguageWriteResult.SUCCESS, result)
        assertTrue(failures.isEmpty())
        assertEquals(AppLanguage.EN, storedLanguage())
        assertEquals("EN", mirrorRaw())
    }

    @Test
    fun languageChangeFromSettings_updatesStoresAndActivity() {
        val scenario = launch()
        waitForLanguage(scenario, systemLanguage())

        lateinit var viewModel: SettingsViewModel
        instrumentation.runOnMainSync { viewModel = SettingsViewModel(app) }
        instrumentation.runOnMainSync { viewModel.setLanguage(AppLanguage.RU) }

        waitForLanguage(scenario, "ru", timeoutMs = 8000)
        waitForMirrorRaw("RU")
        assertEquals(AppLanguage.RU, storedLanguage())
    }

    @Test
    fun languageChangeFromOnboarding_updatesStoresAndActivity() {
        val scenario = launch()
        waitForLanguage(scenario, systemLanguage())

        lateinit var viewModel: OnboardingViewModel
        instrumentation.runOnMainSync { viewModel = OnboardingViewModel(app) }
        instrumentation.runOnMainSync { viewModel.setLanguage(AppLanguage.EN) }

        waitForLanguage(scenario, "en", timeoutMs = 8000)
        waitForMirrorRaw("EN")
        assertEquals(AppLanguage.EN, storedLanguage())
    }

    @Test
    fun restartAfterLanguageChange_usesPersistedMirror() {
        val firstScenario = launch()
        waitForLanguage(firstScenario, systemLanguage())

        lateinit var viewModel: SettingsViewModel
        instrumentation.runOnMainSync { viewModel = SettingsViewModel(app) }
        instrumentation.runOnMainSync { viewModel.setLanguage(AppLanguage.RU) }
        waitForLanguage(firstScenario, "ru", timeoutMs = 8000)
        waitForMirrorRaw("RU")
        closeScenario()

        // Убираем сохранённые AppCompat-локали, чтобы первый кадр после
        // перезапуска зависел именно от загрузочного зеркала.
        setApplicationLocalesEmpty()

        val secondScenario = launch()
        waitForLanguage(secondScenario, "ru")
        waitForLanguageString(secondScenario, "Язык")
        assertEquals(AppLanguage.RU, storedLanguage())
        assertEquals("RU", mirrorRaw())
    }

    // ---------- helpers ----------

    private fun launch(): ActivityScenario<MainActivity> {
        val launched = ActivityScenario.launch(MainActivity::class.java)
        scenario = launched
        return launched
    }

    private fun closeScenario() {
        val current = scenario
        scenario = null
        if (current != null) {
            try {
                current.close()
            } catch (_: Throwable) {
                // Activity могла быть уже закрыта после recreate/ошибки теста.
            }
        }
    }

    private fun resetStorage() {
        runBlocking { UiSettingsDataStore.resetForTests() }
        deleteUiSettingsFile()
        mirrorPrefs.edit().clear().commit()
    }

    private fun deleteUiSettingsFile() {
        val dir = File(context.filesDir, "datastore")
        File(dir, "ui_settings.preferences_pb").delete()
        File(dir, "ui_settings.preferences_pb.tmp").delete()
    }

    private fun writeCorruptedDataStoreFile() {
        val dir = File(context.filesDir, "datastore")
        dir.mkdirs()
        val file = File(dir, "ui_settings.preferences_pb")
        file.writeBytes(byteArrayOf(0x0A, 0x7F, 0x01))
    }

    private fun setApplicationLocalesEmpty() {
        instrumentation.runOnMainSync {
            AppCompatDelegate.setApplicationLocales(LocaleListCompat.getEmptyLocaleList())
        }
    }

    private fun writeDataStoreLanguage(language: AppLanguage) {
        runBlocking { UiSettingsRepository(context).setLanguage(language) }
    }

    private fun writeMirrorRaw(raw: String?) {
        val editor = mirrorPrefs.edit()
        if (raw == null) editor.remove(LanguageMirror.KEY_LANGUAGE)
        else editor.putString(LanguageMirror.KEY_LANGUAGE, raw)
        editor.commit()
    }

    private fun mirrorRaw(): String? = mirrorPrefs.getString(LanguageMirror.KEY_LANGUAGE, null)

    private fun storedLanguage(): AppLanguage = runBlocking {
        UiSettingsRepository(context).settings.first().language
    }

    private fun readSettings(): UiSettings = runBlocking {
        UiSettingsRepository(context).settings.first()
    }

    private fun systemLanguage(): String =
        Resources.getSystem().configuration.locales[0].language

    private fun waitForLanguage(
        scenario: ActivityScenario<MainActivity>,
        expected: String,
        timeoutMs: Long = 5000
    ) {
        waitUntil("Ожидался язык Activity '$expected'", timeoutMs) {
            var actual = ""
            scenario.onActivity { activity ->
                actual = activity.resources.configuration.locales[0].language
            }
            actual == expected
        }
    }

    private fun waitForLanguageString(
        scenario: ActivityScenario<MainActivity>,
        expected: String
    ) {
        waitUntil("Ожидалась локализованная строка '$expected'") {
            var actual = ""
            scenario.onActivity { activity ->
                actual = activity.getString(R.string.language)
            }
            actual == expected
        }
    }

    private fun waitForMirrorRaw(expected: String, timeoutMs: Long = 5000) {
        waitUntil("Ожидалось значение зеркала '$expected'", timeoutMs) {
            mirrorRaw() == expected
        }
    }

    private fun waitUntil(
        description: String,
        timeoutMs: Long = 5000,
        condition: () -> Boolean
    ) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            if (runCatching(condition).getOrDefault(false)) return
            Thread.sleep(50)
        }
        assertTrue(description, runCatching(condition).getOrDefault(false))
    }
}
