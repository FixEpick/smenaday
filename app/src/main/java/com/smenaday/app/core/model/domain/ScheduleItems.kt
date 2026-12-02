package com.smenaday.app.core.model.domain

data class DayOverride(
    val id: Long = 0,
    val profileId: Long,
    val dateUtc: Long,
    val shiftTypeId: Long,
    val customStartTime: String?,
    val customEndTime: String?,
    val manualAlarmTime: String?
)

data class Note(
    val id: Long = 0,
    val profileId: Long,
    val dateUtc: Long,
    val position: Int,
    val text: String
)

data class Reminder(
    val id: Long = 0,
    val profileId: Long,
    val dateUtc: Long,
    val timeOfDay: String,
    val message: String,
    val isEnabled: Boolean
)
