package com.example.phone_app.data

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

enum class OperatingMode { NORMAL, ALLOWLIST, BLOCKLIST, DO_NOT_DISTURB }

/**
 * How a blocked call is terminated.
 *
 * The network tears down mobile data for a non-VoLTE incoming call before screening even
 * runs, so the app cannot prevent the initial blip. It can only choose how fast the call
 * ends (data comes back sooner) versus how natural it sounds to the caller.
 */
enum class BlockStyle {
    /** Disallow + reject now. Shortest data outage; the caller may hear a quick busy/end tone. */
    IMMEDIATE,

    /**
     * Never reject: the call simply never rings here and the caller hears ordinary ringback
     * until they or the network give up. No telltale tone, but data stays down for the ring.
     */
    SILENT,
}

@Entity(tableName = "allowed_numbers")
data class AllowedNumber(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val displayName: String,
    val originalNumber: String,
    val normalizedNumber: String,
    val enabled: Boolean = true,
    @ColumnInfo(defaultValue = "'ALLOWLIST'") val listType: String = "ALLOWLIST",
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
    /** Show a short "answer this call?" prompt before the phone starts ringing. */
    @ColumnInfo(defaultValue = "0")
    val confirmBeforeRing: Boolean = false,
    @ColumnInfo(defaultValue = "'IMMEDIATE'")
    val blockStyle: String = BlockStyle.IMMEDIATE.name,
)
