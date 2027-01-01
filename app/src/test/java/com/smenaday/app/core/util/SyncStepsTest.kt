package com.smenaday.app.core.util

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

/** Изоляция шагов синхронизации: сбой одного не прерывает остальные. */
class SyncStepsTest {

    @Test
    fun `all steps run in declared order`() = runBlocking {
        val order = mutableListOf<String>()
        val failed = runSyncSteps(
            listOf(
                "first" to { order += "first" },
                "second" to { order += "second" },
                "third" to { order += "third" }
            )
        ) { _, _ -> }

        assertEquals(listOf("first", "second", "third"), order)
        assertEquals(emptyList<String>(), failed)
    }

    @Test
    fun `failure of one step does not stop the rest`() = runBlocking {
        val executed = mutableListOf<String>()
        val errors = mutableListOf<String>()
        val failed = runSyncSteps(
            listOf(
                "start" to { executed += "start" },
                "broken" to {
                    executed += "broken"
                    error("сбой шага")
                },
                "finish" to { executed += "finish" }
            )
        ) { name, _ -> errors += name }

        assertEquals(listOf("start", "broken", "finish"), executed)
        assertEquals(listOf("broken"), failed)
        assertEquals(listOf("broken"), errors)
    }

    @Test
    fun `all failures are collected`() = runBlocking {
        val executed = mutableListOf<String>()
        val failed = runSyncSteps(
            listOf(
                "a" to { error("a") },
                "ok" to { executed += "ok" },
                "b" to { error("b") }
            )
        ) { _, _ -> }

        assertEquals(listOf("ok"), executed)
        assertEquals(listOf("a", "b"), failed)
    }
}
