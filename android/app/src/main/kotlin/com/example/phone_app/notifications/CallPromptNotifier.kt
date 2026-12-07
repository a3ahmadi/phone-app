package com.example.phone_app.notifications

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.phone_app.R
import com.example.phone_app.telecom.CallDecisionActivity

/**
 * Full-screen "answer this call?" notification.
 *
 * A screening service is not reliably allowed to start an activity from the background:
 * Android 15+ blocks background activity launches even for the call screening role, and
 * the service is killed shortly after `respondToCall` anyway. A full-screen intent is the
 * one launch path the platform explicitly permits, so the prompt is posted here as well.
 * If the intent never reaches the screen, the activity is also started directly (older
 * versions, and OEM builds that still honour it); whichever lands first wins.
 */
object CallPromptNotifier {
    private const val CHANNEL_ID = "incoming_call_prompt"
    private const val NOTIFICATION_ID = 7301

    fun show(context: Context, number: String?, windowMs: Long) {
        if (!canNotify(context)) return
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        if (Build.VERSION.SDK_INT >= 26) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                context.getString(R.string.decision_channel_name),
                NotificationManager.IMPORTANCE_HIGH,
            ).apply {
                setSound(null, null)
                enableVibration(false)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            }
            manager.createNotificationChannel(channel)
        }

        val intent = Intent(context, CallDecisionActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            .putExtra(CallDecisionActivity.EXTRA_NUMBER, number)
            .putExtra(CallDecisionActivity.EXTRA_WINDOW_MS, windowMs)
        val pending = PendingIntent.getActivity(
            context,
            NOTIFICATION_ID,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val notification: Notification = if (Build.VERSION.SDK_INT >= 31) {
            Notification.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle(context.getString(R.string.decision_caption))
                .setContentText(number ?: context.getString(R.string.decision_unknown_caller))
                .setCategory(Notification.CATEGORY_CALL)
                .setOngoing(true)
                .setAutoCancel(false)
                .setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE)
                .setFullScreenIntent(pending, true)
                .setContentIntent(pending)
                .setStyle(
                    Notification.CallStyle.forIncomingCall(
                        android.app.Person.Builder().setName(number ?: context.getString(R.string.decision_unknown_caller)).build(),
                        pending,
                        pending,
                    ),
                )
                .build()
        } else {
            NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle(context.getString(R.string.decision_caption))
                .setContentText(number ?: context.getString(R.string.decision_unknown_caller))
                .setPriority(NotificationCompat.PRIORITY_MAX)
                .setCategory(NotificationCompat.CATEGORY_CALL)
                .setOngoing(true)
                .setAutoCancel(false)
                .setFullScreenIntent(pending, true)
                .setContentIntent(pending)
                .build()
        }
        runCatching { manager.notify(NOTIFICATION_ID, notification) }
    }

    fun cancel(context: Context) {
        runCatching { context.getSystemService(NotificationManager::class.java)?.cancel(NOTIFICATION_ID) }
    }

    fun canShowFullScreen(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < 34) return true
        val manager = context.getSystemService(NotificationManager::class.java) ?: return false
        return manager.canUseFullScreenIntent()
    }

    private fun canNotify(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < 33) return true
        return ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED
    }
}