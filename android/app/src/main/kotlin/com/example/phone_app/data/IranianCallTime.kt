package com.example.phone_app.data

import android.icu.text.SimpleDateFormat
import android.icu.util.Calendar
import android.icu.util.TimeZone
import android.icu.util.ULocale
import java.util.Date

/** Persian calendar and Tehran civil time, independent of the device language/time zone. */
class IranianCallTime(private val now: Long = System.currentTimeMillis()) {
    private val zone = TimeZone.getTimeZone("Asia/Tehran")
    private val locale = ULocale("fa_IR@calendar=persian")
    private fun format(pattern: String, timestamp: Long) = SimpleDateFormat(pattern, locale)
        .apply { timeZone = zone }.format(Date(timestamp))

    fun dateKey(timestamp: Long) = format("yyyy/MM/dd", timestamp)
    fun timeLabel(timestamp: Long) = format("HH:mm", timestamp)
    fun fullDate(timestamp: Long) = format("EEEE d MMMM yyyy، HH:mm", timestamp)
    fun dateLabel(timestamp: Long): String {
        val day = dateKey(timestamp)
        val yesterday = Calendar.getInstance(zone, locale).apply {
            timeInMillis = now
            add(Calendar.DATE, -1)
        }.timeInMillis
        return when (day) {
            dateKey(now) -> "امروز · $day"
            dateKey(yesterday) -> "دیروز · $day"
            else -> format("EEEE d MMMM yyyy", timestamp)
        }
    }
}
