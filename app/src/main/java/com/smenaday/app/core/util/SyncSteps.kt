package com.smenaday.app.core.util

/**
 * Последовательно выполняет шаги синхронизации, изолируя их сбои:
 * исключение на одном шаге не прерывает остальные.
 *
 * @param onError вызывается для каждого упавшего шага (имя шага + ошибка).
 * @return имена шагов, завершившихся ошибкой, в порядке выполнения.
 */
@Suppress("TooGenericExceptionCaught")
internal suspend fun runSyncSteps(
    steps: List<Pair<String, suspend () -> Unit>>,
    onError: (String, Throwable) -> Unit
): List<String> {
    val failed = mutableListOf<String>()
    steps.forEach { (name, block) ->
        try {
            block()
        } catch (t: Throwable) {
            failed += name
            onError(name, t)
        }
    }
    return failed
}
