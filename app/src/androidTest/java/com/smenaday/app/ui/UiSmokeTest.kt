package com.smenaday.app.ui

import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.semantics.SemanticsActions
import androidx.test.core.app.ActivityScenario
import androidx.test.espresso.Espresso.pressBack
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.smenaday.app.MainActivity
import com.smenaday.app.R
import com.smenaday.app.core.database.AppDatabase
import kotlinx.coroutines.runBlocking
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Сквозной UI smoke-тест: онбординг (все 6 слайдов) → финансы и оплата →
 * главный экран «Календарь» (дни, шторка смены, профили, PDF-экспорт) →
 * экран «Статистика» (месяц/год, смены/деньги, переработка) →
 * хаб «Настройки» и все вложенные разделы.
 */
@RunWith(AndroidJUnit4::class)
class UiSmokeTest {

    @get:Rule
    val composeTestRule = createEmptyComposeRule()

    @Before
    fun clearAppDataAndLaunch() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        // Чистим таблицы через синглтон: удаление файла БД из-под
        // открытого соединения Room ломает последующие запросы.
        runBlocking {
            val db = AppDatabase.getInstance(context)
            db.dayOverrideDao().deleteAll()
            db.noteDao().deleteAll()
            db.reminderDao().deleteAll()
            db.shiftTypeDao().deleteAll()
            db.shiftPatternDao().deleteAll()
            db.profileSettingsDao().deleteAll()
            db.profileDao().deleteAll()
        }
        context.filesDir.parentFile?.resolve("datastore")?.deleteRecursively()
        context.filesDir.resolve("datastore").deleteRecursively()
        Thread.sleep(500)
        ActivityScenario.launch(MainActivity::class.java)
    }

    private fun waitForText(text: String, substring: Boolean = true, timeoutMs: Long = 10000) {
        val startTime = System.currentTimeMillis()
        while (System.currentTimeMillis() - startTime < timeoutMs) {
            try {
                val nodes = composeTestRule.onAllNodes(hasText(text, substring = substring), useUnmergedTree = true)
                if (nodes.fetchSemanticsNodes().isNotEmpty()) {
                    return
                }
            } catch (_: Throwable) {
                Thread.sleep(300)
            }
        }
        val nodes = composeTestRule.onAllNodes(hasText(text, substring = substring), useUnmergedTree = true)
        nodes[0].assertExists()
    }

    private fun waitForTag(tag: String, timeoutMs: Long = 10000) {
        val startTime = System.currentTimeMillis()
        while (System.currentTimeMillis() - startTime < timeoutMs) {
            try {
                val node = composeTestRule.onNodeWithTag(tag, useUnmergedTree = true)
                if (runCatching { node.fetchSemanticsNode() }.getOrNull() != null) return
            } catch (_: Throwable) {
                Thread.sleep(300)
            }
        }
        composeTestRule.onNodeWithTag(tag, useUnmergedTree = true).assertExists()
    }

    private fun clickText(text: String, substring: Boolean = true) {
        waitForText(text, substring)
        // В merged-дереве у кликабельной строки есть действие OnClick —
        // это отсекает одноимённые заголовки секций («Данные» vs «Данные и система»).
        val merged = composeTestRule.onAllNodes(hasText(text, substring = substring))
        val mergedNodes = runCatching { merged.fetchSemanticsNodes() }.getOrDefault(emptyList())
        val clickableIndex = mergedNodes.indexOfFirst {
            it.config.contains(SemanticsActions.OnClick)
        }
        val target = if (clickableIndex >= 0) {
            merged[clickableIndex]
        } else {
            composeTestRule.onAllNodes(hasText(text, substring = substring), useUnmergedTree = true)[0]
        }
        runCatching { target.performScrollTo() }
        target.performTouchInput { click() }
    }

    private fun clickContentDescription(desc: String) {
        val startTime = System.currentTimeMillis()
        while (System.currentTimeMillis() - startTime < 3000) {
            try {
                val nodes1 = composeTestRule.onAllNodes(hasContentDescription(desc), useUnmergedTree = true)
                if (nodes1.fetchSemanticsNodes().isNotEmpty()) {
                    nodes1[0].performClick()
                    return
                }
                val nodes2 = composeTestRule.onAllNodes(hasContentDescription(desc))
                if (nodes2.fetchSemanticsNodes().isNotEmpty()) {
                    nodes2[0].performClick()
                    return
                }
            } catch (_: Throwable) {
                Thread.sleep(300)
            }
        }
        runCatching {
            composeTestRule.onNodeWithContentDescription(desc).performClick()
        }
    }

    @Test
    fun fullSmokeTest() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext

        // ===== 1. Onboarding (All 6 slides) =====
        // Slide 1: Privacy
        waitForText(context.getString(R.string.ob_privacy_title))
        clickText(context.getString(R.string.ob_next))

        // Slide 2: Features
        waitForText(context.getString(R.string.ob_features_title))
        clickText(context.getString(R.string.ob_next))

        // Slide 3: Name & Theme
        waitForText(context.getString(R.string.ob_welcome_title))
        composeTestRule.onNode(hasSetTextAction()).performTextInput("SmenaDay Smoke")
        clickText(context.getString(R.string.theme_dark))
        clickText(context.getString(R.string.theme_light))
        clickText(context.getString(R.string.theme_system))
        clickText(context.getString(R.string.ob_next))

        // Slide 4: Schedule template & custom cycle
        waitForText(context.getString(R.string.choose_schedule))
        clickText(context.getString(R.string.preset_day_night))
        clickText(context.getString(R.string.preset_custom))
        clickText(context.getString(R.string.ob_next))

        // Slide 5: Cycle start day
        waitForText(context.getString(R.string.ob_today_title))
        clickText("1: ")
        clickText(context.getString(R.string.ob_next))

        // Slide 6: Schedule start date -> Start
        waitForText(context.getString(R.string.section_schedule_start))
        clickText(context.getString(R.string.start_date_month))
        clickText(context.getString(R.string.start_button))

        // ===== 2. Initial Finance & Pay screen =====
        waitForText(context.getString(R.string.pay_mode_title))
        clickText(context.getString(R.string.pay_mode_monthly))
        runCatching {
            composeTestRule.onNodeWithText(context.getString(R.string.save)).performScrollTo()
        }
        clickText(context.getString(R.string.save))

        // ===== 3. Main screen "Calendar" =====
        Thread.sleep(1500)
        clickText(context.getString(R.string.today))
        waitForTag("today_shift_card")
        composeTestRule.onNodeWithTag("today_shift_card").performClick()
        waitForText(context.getString(R.string.day_type))
        // Switch shift type to Part-time ("Подработка")
        clickText(context.getString(R.string.cat_part_time))
        // Verify "Reset to cycle" ("Сбросить к циклу") button is present
        waitForText(context.getString(R.string.reset_to_cycle))
        clickText(context.getString(R.string.done))

        // Profile switcher icon
        clickContentDescription(context.getString(R.string.profiles_title))
        waitForText(context.getString(R.string.profiles_title))
        clickContentDescription(context.getString(R.string.cancel)) // close profiles sheet

        // PDF export icon
        clickContentDescription(context.getString(R.string.export_pdf))
        waitForText(context.getString(R.string.share_pdf))
        waitForText(context.getString(R.string.save_pdf))
        runCatching { pressBack() } // dismiss PDF menu

        // ===== 4. Screen "Statistics" =====
        clickContentDescription(context.getString(R.string.tab_stats))
        Thread.sleep(1000)
        waitForText(context.getString(R.string.net_pay))
        // Toggle chart modes
        clickText(context.getString(R.string.chart_mode_money))
        clickText(context.getString(R.string.chart_mode_shifts))
        // Click Overtime tile -> explanation dialog
        clickText(context.getString(R.string.overtime))
        waitForText(context.getString(R.string.done))
        clickText(context.getString(R.string.done))

        // ===== 5. Hub "Settings" and all nested screens =====
        clickContentDescription(context.getString(R.string.tab_settings))
        waitForText(context.getString(R.string.settings_title))

        // --- Profile name ---
        clickText(context.getString(R.string.profile_name))
        waitForText(context.getString(R.string.save))
        clickText(context.getString(R.string.cancel))

        // --- Shift types ---
        clickText(context.getString(R.string.shift_types_title))
        waitForText(context.getString(R.string.cat_day))
        clickText(context.getString(R.string.cat_day))
        waitForText(context.getString(R.string.edit_shift_type))
        clickText(context.getString(R.string.cancel))
        clickContentDescription(context.getString(R.string.back))

        // --- Schedule settings ---
        clickText(context.getString(R.string.schedule_settings))
        waitForText(context.getString(R.string.section_choose_template))
        runCatching { composeTestRule.onNodeWithText(context.getString(R.string.save)).performScrollTo() }
        clickText(context.getString(R.string.save))

        // --- Finance & pay ---
        clickText(context.getString(R.string.finance_title))
        waitForText(context.getString(R.string.pay_mode_title))
        runCatching { composeTestRule.onNodeWithText(context.getString(R.string.save)).performScrollTo() }
        clickText(context.getString(R.string.save))

        // --- Data ---
        clickText(context.getString(R.string.data_title))
        waitForText(context.getString(R.string.section_backups))
        clickContentDescription(context.getString(R.string.back))

        // --- Permissions ---
        clickText(context.getString(R.string.permissions_title))
        waitForText(context.getString(R.string.perm_exact_alarms))
        clickContentDescription(context.getString(R.string.back))

        // --- Help ---
        clickText(context.getString(R.string.help_title))
        clickContentDescription(context.getString(R.string.back))

        // --- About app ---
        clickText(context.getString(R.string.about_title))
        waitForText(context.getString(R.string.about_check_updates))
        clickText(context.getString(R.string.about_check_updates))
        Thread.sleep(1500)
        clickContentDescription(context.getString(R.string.back))

        // Re-enter About -> Privacy policy
        clickText(context.getString(R.string.about_title))
        clickText(context.getString(R.string.about_privacy))
        waitForText(context.getString(R.string.about_privacy_text))
        clickText(context.getString(R.string.got_it))
        Thread.sleep(500)
        clickContentDescription(context.getString(R.string.back))
    }
}
