package com.example.phone_app.data

import androidx.room.Entity
import androidx.room.PrimaryKey

enum class OperatingMode { NORMAL, ALLOWLIST, DO_NOT_DISTURB }

@Entity(tableName = "allowed_numbers")
data class AllowedNumber(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val displayName: String,
    val originalNumber: String,
    val normalizedNumber: String,
    val enabled: Boolean = true,
    val createdAt: Long = System.currentTimeMillis(),
)

@Entity(tableName = "call_history")
data class CallHistory(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val phoneNumber: String?,
    val timestamp: Long = System.currentTimeMillis(),
    val selectedMode: String,
    val decision: String,
    val reason: String,
    val smsResult: String? = null,
)

@Entity(tableName = "app_settings")
data class AppSettings(
    @PrimaryKey val id: Int = 1,
    val screeningEnabled: Boolean = false,
    val selectedMode: String = OperatingMode.NORMAL.name,
    val autoReplyEnabled: Boolean = false,
    val autoReplyText: String = "در حال حاضر امکان پاسخ‌گویی ندارم.",
    val selectedSmsSubscriptionId: Int? = null,
    val callHistoryEnabled: Boolean = true,
    val notificationsEnabled: Boolean = true,
)
