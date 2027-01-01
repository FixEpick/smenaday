package com.smenaday.app.core.export

import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

/** Результат разбора JSON полного бэкапа. */
internal sealed interface FullBackupDecode {
    data class Success(val backup: FullBackupDto) : FullBackupDecode
    data class Failure(val message: String) : FullBackupDecode
}

/**
 * Сериализация, разбор и валидация полного бэкапа БД ([FullBackupDto]).
 *
 * Вынесено из [ProfileTransfer], чтобы проверять формат без Android и Room.
 * Поддерживается только версия формата [SUPPORTED_VERSION] (не «любая <= 1»).
 * Поля с default (в том числе [FullBackupDto.sessionHistory]) позволяют читать
 * старые бэкапы, в которых истории сессий ещё не было.
 */
internal object FullBackupCodec {

    /** Единственная поддерживаемая версия формата полного бэкапа. */
    const val SUPPORTED_VERSION = 1

    private val json = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    fun encode(backup: FullBackupDto): String =
        json.encodeToString(FullBackupDto.serializer(), backup)

    /** Разбор JSON: ошибки синтаксиса/структуры превращаются в [FullBackupDecode.Failure]. */
    fun decode(jsonText: String): FullBackupDecode = try {
        FullBackupDecode.Success(json.decodeFromString(FullBackupDto.serializer(), jsonText))
    } catch (e: SerializationException) {
        FullBackupDecode.Failure("Invalid backup file: ${e.message}")
    } catch (e: IllegalArgumentException) {
        FullBackupDecode.Failure("Invalid backup file: ${e.message}")
    }

    /**
     * Проверка бэкапа до удаления старых данных. null — можно восстанавливать,
     * иначе описание проблемы.
     *
     * Проверяются: версия (строго [SUPPORTED_VERSION]), непустой список профилей,
     * корректные id/externalId без дублей, ссылки истории на профили бэкапа и
     * глобальная уникальность `session_history.id` по всему бэкапу.
     */
    fun validate(backup: FullBackupDto): String? = when {
        backup.version != SUPPORTED_VERSION ->
            "Unsupported backup version: ${backup.version}"
        backup.profiles.isEmpty() -> "Backup contains no profiles"
        else -> validateProfiles(backup.profiles) ?: validateHistory(backup)
    }

    /** id/externalId профилей: корректность значений и отсутствие дублей. */
    private fun validateProfiles(profiles: List<BackupProfileDto>): String? {
        val profileIds = HashSet<Long>(profiles.size)
        val externalIds = HashSet<String>(profiles.size)
        var error: String? = null
        for (profile in profiles) {
            error = when {
                profile.id <= 0L -> "Invalid profile id: ${profile.id}"
                profile.externalId.isBlank() -> "Profile ${profile.id} has empty externalId"
                !profileIds.add(profile.id) -> "Duplicate profile id: ${profile.id}"
                !externalIds.add(profile.externalId) ->
                    "Duplicate profile externalId: ${profile.externalId}"
                else -> null
            }
            if (error != null) break
        }
        return error
    }

    /** История: ссылки на профили бэкапа и уникальность id по всему списку. */
    private fun validateHistory(backup: FullBackupDto): String? {
        val profileIds = backup.profiles.map { it.id }.toSet()
        val unknown = backup.sessionHistory.firstOrNull { it.profileId !in profileIds }
        val seen = HashSet<Long>(backup.sessionHistory.size)
        val duplicate = backup.sessionHistory.firstOrNull { it.id > 0L && !seen.add(it.id) }
        return when {
            unknown != null ->
                "session_history references unknown profileId: ${unknown.profileId}"
            duplicate != null -> "Duplicate session id: ${duplicate.id}"
            else -> null
        }
    }
}
