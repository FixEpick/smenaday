package com.smenaday.app

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Структурная проверка attachBaseContext: в нём не должно быть блокирующего
 * чтения DataStore, runBlocking и suspend-вызовов.
 */
class MainActivityAttachBaseContextTest {

    @Test
    fun `attachBaseContext uses synchronous mirror and has no blocking DataStore calls`() {
        val source = findMainActivitySource().readText()
        val methodCode = extractAttachBaseContext(source)
            .let(::stripComments)

        assertTrue(methodCode.contains("LanguageMirror"))
        assertTrue(methodCode.contains("newBase"))
        assertTrue(methodCode.contains("createConfigurationContext"))

        assertFalse(methodCode.contains("runBlocking"))
        assertFalse(methodCode.contains("DataStore"))
        assertFalse(methodCode.contains("UiSettingsRepository"))
        assertFalse(methodCode.contains("suspend"))
        assertFalse(methodCode.contains(".first("))
        assertFalse(methodCode.contains("kotlinx.coroutines"))
    }

    private fun findMainActivitySource(): File {
        var dir: File? = File(System.getProperty("user.dir") ?: ".").absoluteFile
        repeat(5) {
            val current = dir ?: return@repeat
            val fromRoot = File(current, "app/src/main/java/com/smenaday/app/MainActivity.kt")
            if (fromRoot.exists()) return fromRoot
            val fromModule = File(current, "src/main/java/com/smenaday/app/MainActivity.kt")
            if (fromModule.exists()) return fromModule
            dir = current.parentFile
        }
        error("MainActivity.kt не найден от ${System.getProperty("user.dir")}")
    }

    private fun extractAttachBaseContext(source: String): String {
        val start = source.indexOf("override fun attachBaseContext")
        assertTrue("attachBaseContext не найден", start >= 0)
        val end = source.indexOf("override fun onCreate", start)
        assertTrue("onCreate не найден после attachBaseContext", end > start)
        return source.substring(start, end)
    }

    private fun stripComments(source: String): String = source
        .replace(Regex("/\\*.*?\\*/", RegexOption.DOT_MATCHES_ALL), "")
        .replace(Regex("//[^\n]*"), "")
}
