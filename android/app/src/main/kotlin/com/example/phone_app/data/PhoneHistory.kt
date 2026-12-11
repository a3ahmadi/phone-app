package com.example.phone_app.data

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.CallLog.Calls
import android.provider.ContactsContract
import androidx.core.content.ContextCompat
import com.example.phone_app.telecom.IranianPhoneNumber
import kotlin.math.abs

/** Reads the device's actual history. Never writes or deletes the system call log. */
class PhoneHistory(private val context: Context) {
    private val dao = CallManagerDatabase.get(context).dao()
    private val names = mutableMapOf<String, String?>()
    private val contactsGranted get() = granted(Manifest.permission.READ_CONTACTS)
    private fun granted(permission: String) = ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED
    private val time = IranianCallTime()

    private fun contactName(number: String?): String? {
        if (number.isNullOrBlank() || !contactsGranted) return null
        return names.getOrPut(number) {
            runCatching {
                val uri = Uri.withAppendedPath(ContactsContract.PhoneLookup.CONTENT_FILTER_URI, Uri.encode(number))
                context.contentResolver.query(uri, arrayOf(ContactsContract.PhoneLookup.DISPLAY_NAME), null, null, null)?.use {
                    if (it.moveToFirst()) it.getString(0)?.takeIf(String::isNotBlank) else null
                }
            }.getOrNull()
        }
    }

    fun page(offset: Int = 0): Map<String, Any?> {
        val system = mutableListOf<MutableMap<String, Any?>>()
        var hasMore = false
        var canRead = granted(Manifest.permission.READ_CALL_LOG)
        if (canRead) try {
            context.contentResolver.query(Calls.CONTENT_URI,
                arrayOf(Calls._ID, Calls.NUMBER, Calls.DATE, Calls.TYPE, Calls.DURATION, Calls.PHONE_ACCOUNT_ID, Calls.NUMBER_PRESENTATION),
                null, null, "${Calls.DATE} DESC, ${Calls._ID} DESC")?.use { cursor ->
                if (cursor.moveToPosition(offset)) do {
                    if (system.size == PAGE_SIZE) { hasMore = true; break }
                    val number = cursor.getString(1).takeIf { cursor.getInt(6) == Calls.PRESENTATION_ALLOWED }
                    system.add(mutableMapOf("id" to "system:${cursor.getLong(0)}", "phoneNumber" to number,
                        "timestamp" to cursor.getLong(2), "callType" to cursor.getInt(3),
                        "duration" to cursor.getLong(4), "accountId" to cursor.getString(5)))
                } while (cursor.moveToNext())
            }
        } catch (_: SecurityException) {
            // Permission may be revoked between checking it and the provider query.
            canRead = false
            system.clear()
            hasMore = false
        }
        val accounts = if (granted(Manifest.permission.READ_PHONE_STATE)) runCatching {
            val telecom = context.getSystemService(android.telecom.TelecomManager::class.java)
            telecom.callCapablePhoneAccounts.associate { it.id to telecom.getPhoneAccount(it)?.label?.toString() }
        }.getOrDefault(emptyMap()) else emptyMap()
        val local = if (canRead) {
            val from = if (hasMore) (system.last()["timestamp"] as Long) else 0L
            val to = if (offset == 0) Long.MAX_VALUE else (system.firstOrNull()?.get("timestamp") as? Long ?: 0L)
            dao.historyBetween((from - MATCH_WINDOW).coerceAtLeast(0), if (to == Long.MAX_VALUE) to else to + MATCH_WINDOW)
        } else dao.historyPage(PAGE_SIZE + 1, offset).also { hasMore = it.size > PAGE_SIZE }.take(PAGE_SIZE)
        val matched = mutableSetOf<String>()
        for (entry in local) {
            val match = system.filter { row ->
                (row["id"] as String).startsWith("system:") && row["callType"] != Calls.OUTGOING_TYPE && row["id"] !in matched &&
                    abs((row["timestamp"] as Long) - entry.timestamp) <= MATCH_WINDOW &&
                    key(row["phoneNumber"] as? String) == key(entry.phoneNumber)
            }.minByOrNull { abs((it["timestamp"] as Long) - entry.timestamp) }
            if (match != null) {
                matched.add(match["id"] as String)
                match["smsResult"] = entry.smsResult
                if (entry.decision == "REJECT") match["callType"] = Calls.BLOCKED_TYPE
            } else if (!canRead) {
                system.add(mutableMapOf("id" to "app:${entry.id}", "phoneNumber" to entry.phoneNumber,
                    "timestamp" to entry.timestamp, "callType" to if (entry.decision == "REJECT") Calls.BLOCKED_TYPE else 0,
                    "duration" to 0L, "smsResult" to entry.smsResult))
            }
        }
        val saved = dao.allNumbers().associateBy { key(it.normalizedNumber) }
        val rows = system.sortedByDescending { it["timestamp"] as Long }.map { row ->
            val number = row["phoneNumber"] as? String
            val timestamp = row["timestamp"] as Long
            row.apply {
                put("displayName", contactName(number) ?: saved[key(number)]?.displayName?.takeIf(String::isNotBlank))
                put("displayNumber", displayNumber(number))
                put("accountLabel", row["accountId"]?.let { accounts[it.toString()] })
                put("dateKey", time.dateKey(timestamp))
                put("dateLabel", time.dateLabel(timestamp))
                put("timeLabel", time.timeLabel(timestamp))
                put("fullDate", time.fullDate(timestamp))
            }
        }
        return mapOf("items" to rows, "hasMore" to hasMore, "nextOffset" to offset + PAGE_SIZE)
    }

    companion object {
        private const val PAGE_SIZE = 100
        private const val MATCH_WINDOW = 5000L
        private fun key(number: String?) = number?.let { IranianPhoneNumber.normalize(it) ?: displayNumber(it) }
        fun displayNumber(number: String?): String {
            if (number.isNullOrBlank()) return "شماره خصوصی"
            IranianPhoneNumber.normalize(number)?.let { return "0" + it.removePrefix("+98") }
            val clean = number.map { char -> when (char) {
                in '۰'..'۹' -> '0' + (char - '۰')
                in '٠'..'٩' -> '0' + (char - '٠')
                else -> char
            } }.filter { it.isDigit() || it == '+' || it == '*' || it == '#' }.joinToString("")
            return when {
                clean.matches(Regex("\\+98[1-9]\\d{9}")) -> "0" + clean.drop(3)
                clean.matches(Regex("0098[1-9]\\d{9}")) -> "0" + clean.drop(4)
                clean.matches(Regex("98[1-9]\\d{9}")) -> "0" + clean.drop(2)
                else -> clean.ifBlank { "شماره نامشخص" }
            }
        }
    }
}
