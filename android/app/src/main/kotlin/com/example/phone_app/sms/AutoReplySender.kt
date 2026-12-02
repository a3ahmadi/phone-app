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
            val manager = if (subscriptionId != null && subscriptionId != SubscriptionManager.INVALID_SUBSCRIPTION_ID) {
                if (Build.VERSION.SDK_INT >= 31) context.getSystemService(SmsManager::class.java).createForSubscriptionId(subscriptionId)
                else SmsManager.getSmsManagerForSubscriptionId(subscriptionId)
            } else SmsManager.getDefault()
            manager.sendTextMessage(number, null, text, null, null)
            "submitted"
        } catch (_: Exception) { "failed" }
    }
}
