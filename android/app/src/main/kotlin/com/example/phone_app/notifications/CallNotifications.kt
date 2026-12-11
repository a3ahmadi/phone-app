package com.example.phone_app.notifications

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager
import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.phone_app.R
import com.example.phone_app.MainActivity
import com.example.phone_app.data.PhoneHistory

object CallNotifications {
    fun rejected(context: Context, number: String?) {
        if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        val manager = context.getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= 26) manager.createNotificationChannel(NotificationChannel("screened_calls", "تماس‌های ردشده", NotificationManager.IMPORTANCE_DEFAULT))
        manager.notify(System.currentTimeMillis().toInt(), NotificationCompat.Builder(context, "screened_calls")
            .setSmallIcon(R.drawable.ic_notification).setContentTitle("تماس ورودی رد شد")
            .setContentText(PhoneHistory.displayNumber(number))
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setContentIntent(PendingIntent.getActivity(context, 0, Intent(context, MainActivity::class.java), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE))
            .setAutoCancel(true).build())
    }
}
