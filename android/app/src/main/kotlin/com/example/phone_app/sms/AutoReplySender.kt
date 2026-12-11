package com.example.phone_app.sms

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.telephony.SmsManager
import android.telephony.SubscriptionManager
import androidx.core.content.ContextCompat

object AutoReplySender {
    @Suppress("DEPRECATION")
    fun send(context: Context, number: String, text: String, subscriptionId: Int?): String {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.SEND_SMS) != PackageManager.PERMISSION_GRANTED) return "permission_missing"
        return try {
            val selectedSubscriptionId = subscriptionId
                ?: SmsManager.getDefaultSmsSubscriptionId().takeIf { it != SubscriptionManager.INVALID_SUBSCRIPTION_ID }
            if (selectedSubscriptionId == null || selectedSubscriptionId == SubscriptionManager.INVALID_SUBSCRIPTION_ID) {
                return "subscription_required"
            }
            val manager = if (Build.VERSION.SDK_INT >= 31) {
                context.getSystemService(SmsManager::class.java).createForSubscriptionId(selectedSubscriptionId)
            } else {
                SmsManager.getSmsManagerForSubscriptionId(selectedSubscriptionId)
            }
            if (text.isBlank()) return "failed"
            val parts = manager.divideMessage(text)
            if (parts.size > 1) manager.sendMultipartTextMessage(number, null, parts, null, null)
            else manager.sendTextMessage(number, null, text, null, null)
            "submitted"
        } catch (_: Exception) { "failed" }
    }
}
