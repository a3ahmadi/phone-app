package com.example.phone_app

import android.Manifest
import android.app.role.RoleManager
import android.content.pm.PackageManager
import android.os.Build
import android.telephony.SubscriptionManager
import io.flutter.embedding.android.FlutterActivity
import io.flutter.embedding.engine.FlutterEngine
import io.flutter.plugin.common.MethodChannel
import androidx.core.content.ContextCompat
import com.example.phone_app.data.*
import com.example.phone_app.telecom.IranianPhoneNumber
import java.util.concurrent.Executors

class MainActivity : FlutterActivity() {
    private val io = Executors.newSingleThreadExecutor()
    private val channelName = "com.example.phone_app/call_manager"

    override fun configureFlutterEngine(flutterEngine: FlutterEngine) {
        super.configureFlutterEngine(flutterEngine)
        MethodChannel(flutterEngine.dartExecutor.binaryMessenger, channelName).setMethodCallHandler { call, result ->
            when (call.method) {
                "requestRole" -> {
                    if (Build.VERSION.SDK_INT >= 29) {
                        val roles = getSystemService(RoleManager::class.java)
                        if (roles.isRoleAvailable(RoleManager.ROLE_CALL_SCREENING)) startActivityForResult(roles.createRequestRoleIntent(RoleManager.ROLE_CALL_SCREENING), 41)
                    }
                    result.success(null)
                }
                "requestContacts" -> { requestPermissions(arrayOf(Manifest.permission.READ_CONTACTS), 42); result.success(null) }
                "requestSmsPermission" -> { requestPermissions(arrayOf(Manifest.permission.SEND_SMS), 43); result.success(null) }
                "requestPhoneState" -> { requestPermissions(arrayOf(Manifest.permission.READ_PHONE_STATE), 44); result.success(null) }
                "requestNotifications" -> {
                    if (Build.VERSION.SDK_INT >= 33) requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 45)
                    result.success(null)
                }
                "getState" -> io.execute {
                    runCatching {
                        val dao = CallManagerDatabase.get(this).dao()
                        val settings = dao.getSettingsOrDefault()
                        val role = Build.VERSION.SDK_INT >= 29 && getSystemService(RoleManager::class.java).isRoleHeld(RoleManager.ROLE_CALL_SCREENING)
                        val sims = if (ContextCompat.checkSelfPermission(this, Manifest.permission.READ_PHONE_STATE) == PackageManager.PERMISSION_GRANTED) {
                            getSystemService(SubscriptionManager::class.java).activeSubscriptionInfoList.orEmpty().map {
                                mapOf("id" to it.subscriptionId, "label" to (it.displayName?.toString() ?: "SIM ${it.simSlotIndex + 1}"))
                            }
                        } else emptyList()
                        mapOf("settings" to settings.asMap(), "roleHeld" to role,
                            "contactsGranted" to (ContextCompat.checkSelfPermission(this, Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED),
                            "smsGranted" to (ContextCompat.checkSelfPermission(this, Manifest.permission.SEND_SMS) == PackageManager.PERMISSION_GRANTED),
                            "phoneStateGranted" to (ContextCompat.checkSelfPermission(this, Manifest.permission.READ_PHONE_STATE) == PackageManager.PERMISSION_GRANTED),
                            "numbers" to dao.allNumbers().map { it.asMap() }, "history" to dao.recentHistory().map { it.asMap() }, "subscriptions" to sims)
                    }.onSuccess { runOnUiThread { result.success(it) } }.onFailure { runOnUiThread { result.error("STORAGE", it.message, null) } }
                }
                "setSettings" -> io.execute {
                    runCatching {
                        val old = CallManagerDatabase.get(this).dao().getSettingsOrDefault()
                        val args = call.arguments as Map<*, *>
                        val mode = args["selectedMode"] as? String ?: old.selectedMode
                        CallManagerDatabase.get(this).dao().saveSettings(old.copy(
                            screeningEnabled = args["screeningEnabled"] as? Boolean ?: old.screeningEnabled,
                            selectedMode = mode,
                            autoReplyEnabled = args["autoReplyEnabled"] as? Boolean ?: old.autoReplyEnabled,
                            autoReplyText = args["autoReplyText"] as? String ?: old.autoReplyText,
                            selectedSmsSubscriptionId = (args["selectedSmsSubscriptionId"] as? Number)?.toInt(),
                            callHistoryEnabled = args["callHistoryEnabled"] as? Boolean ?: old.callHistoryEnabled,
                            notificationsEnabled = args["notificationsEnabled"] as? Boolean ?: old.notificationsEnabled))
                    }.onSuccess { runOnUiThread { result.success(null) } }.onFailure { runOnUiThread { result.error("STORAGE", it.message, null) } }
                }
                "addNumber" -> io.execute {
                    runCatching {
                        val args = call.arguments as Map<*, *>
                        val original = args["number"] as String
                        val normalized = IranianPhoneNumber.normalize(original) ?: error("Enter a valid Iranian mobile number")
                        CallManagerDatabase.get(this).dao().addNumber(AllowedNumber(displayName = args["name"] as? String ?: "", originalNumber = original, normalizedNumber = normalized))
                    }.onSuccess { runOnUiThread { result.success(null) } }.onFailure { runOnUiThread { result.error("INVALID_NUMBER", it.message, null) } }
                }
                "deleteNumber" -> io.execute {
                    CallManagerDatabase.get(this).dao().deleteNumber((call.arguments as Number).toLong())
                    runOnUiThread { result.success(null) }
                }
                "setNumberEnabled" -> io.execute {
                    runCatching {
                        val args = call.arguments as Map<*, *>
                        val dao = CallManagerDatabase.get(this).dao()
                        val number = dao.allNumbers().first { it.id == (args["id"] as Number).toLong() }
                        dao.updateNumber(number.copy(enabled = args["enabled"] as Boolean))
                    }.onSuccess { runOnUiThread { result.success(null) } }.onFailure { runOnUiThread { result.error("STORAGE", it.message, null) } }
                }
                "editNumber" -> io.execute {
                    runCatching {
                        val args = call.arguments as Map<*, *>
                        val dao = CallManagerDatabase.get(this).dao()
                        val id = (args["id"] as Number).toLong()
                        val old = dao.allNumbers().first { it.id == id }
                        val original = args["number"] as String
                        val normalized = IranianPhoneNumber.normalize(original) ?: error("Enter a valid Iranian mobile number")
                        dao.updateNumber(old.copy(displayName = args["name"] as? String ?: "", originalNumber = original, normalizedNumber = normalized))
                    }.onSuccess { runOnUiThread { result.success(null) } }.onFailure { runOnUiThread { result.error("INVALID_NUMBER", it.message, null) } }
                }
                else -> result.notImplemented()
            }
        }
    }

    override fun onDestroy() { io.shutdown(); super.onDestroy() }
}

private fun AppSettings.asMap() = mapOf("screeningEnabled" to screeningEnabled, "selectedMode" to selectedMode,
    "autoReplyEnabled" to autoReplyEnabled, "autoReplyText" to autoReplyText, "selectedSmsSubscriptionId" to selectedSmsSubscriptionId,
    "callHistoryEnabled" to callHistoryEnabled, "notificationsEnabled" to notificationsEnabled)
private fun AllowedNumber.asMap() = mapOf("id" to id, "displayName" to displayName, "originalNumber" to originalNumber,
    "normalizedNumber" to normalizedNumber, "enabled" to enabled)
private fun CallHistory.asMap() = mapOf("id" to id, "phoneNumber" to phoneNumber, "timestamp" to timestamp,
    "selectedMode" to selectedMode, "decision" to decision, "reason" to reason, "smsResult" to smsResult)
