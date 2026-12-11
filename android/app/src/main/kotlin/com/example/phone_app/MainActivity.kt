package com.example.phone_app

import android.Manifest
import android.app.role.RoleManager
import android.content.Intent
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
    private lateinit var flutterChannel: MethodChannel
    private var observingHistory = false
    private val historyObserver = object : android.database.ContentObserver(android.os.Handler(android.os.Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) {
            if (::flutterChannel.isInitialized) flutterChannel.invokeMethod("historyChanged", null)
        }
    }

    // Pending system dialogs, so the Dart side waits for the real result instead
    // of guessing after a fixed delay.
    private val pendingPermissionResults = mutableMapOf<Int, MethodChannel.Result>()
    private var pendingRoleResult: MethodChannel.Result? = null

    override fun configureFlutterEngine(flutterEngine: FlutterEngine) {
        super.configureFlutterEngine(flutterEngine)
        flutterChannel = MethodChannel(flutterEngine.dartExecutor.binaryMessenger, channelName)
        flutterChannel.setMethodCallHandler { call, result ->
            when (call.method) {
                "requestRole" -> {
                    if (pendingRoleResult != null) {
                        result.error("ROLE_PENDING", "درخواست قبلی دسترسی تماس را تکمیل کنید", null)
                        return@setMethodCallHandler
                    }
                    if (Build.VERSION.SDK_INT >= 29) {
                        val roles = getSystemService(RoleManager::class.java)
                        if (roles.isRoleAvailable(RoleManager.ROLE_CALL_SCREENING)) {
                            pendingRoleResult = result
                            startActivityForResult(
                                roles.createRequestRoleIntent(RoleManager.ROLE_CALL_SCREENING),
                                ROLE_REQUEST_CODE,
                            )
                            return@setMethodCallHandler
                        }
                        result.success(false)
                    } else {
                        // Call screening role exists only on Android 10+.
                        result.success(false)
                    }
                }
                "requestContacts" -> requestPermission(Manifest.permission.READ_CONTACTS, REQ_CONTACTS, result)
                "dialNumber" -> {
                    val number = (call.arguments as? Map<*, *>)?.get("number") as? String
                    runCatching {
                        require(!number.isNullOrBlank())
                        startActivity(Intent(Intent.ACTION_DIAL, android.net.Uri.fromParts("tel", number, null)))
                    }.onSuccess { result.success(null) }.onFailure { result.error("DIAL", "برنامه تلفن در دسترس نیست", null) }
                }
                "requestCallLog" -> requestPermission(Manifest.permission.READ_CALL_LOG, REQ_CALL_LOG, result)
                "requestSmsPermission" -> requestPermission(Manifest.permission.SEND_SMS, REQ_SMS, result)
                "requestPhoneState" -> requestPermission(Manifest.permission.READ_PHONE_STATE, REQ_PHONE_STATE, result)
                "requestNotifications" -> {
                    if (Build.VERSION.SDK_INT >= 33) {
                        requestPermission(Manifest.permission.POST_NOTIFICATIONS, REQ_NOTIFICATIONS, result)
                    } else {
                        result.success(true)
                    }
                }
                "getContacts" -> io.execute {
                    runCatching {
                        val rows = mutableListOf<Map<String, String>>()
                        val phone = android.provider.ContactsContract.CommonDataKinds.Phone.CONTENT_URI
                        contentResolver.query(phone, arrayOf("display_name", "data1"), null, null, "display_name ASC")?.use { cursor ->
                            while (cursor.moveToNext()) {
                                val number = cursor.getString(1) ?: continue
                                if (IranianPhoneNumber.normalize(number) != null) rows.add(mapOf("name" to (cursor.getString(0) ?: ""), "number" to number))
                            }
                        }
                        rows.distinctBy { IranianPhoneNumber.normalize(it["number"]!!) }
                    }.onSuccess { runOnUiThread { result.success(it) } }.onFailure { runOnUiThread { result.error("CONTACTS", it.message, null) } }
                }
                "getState" -> io.execute {
                    runCatching {
                        val dao = CallManagerDatabase.get(this).dao()
                        val settings = dao.getSettingsOrDefault()
                        getSharedPreferences("call_mode", MODE_PRIVATE).edit().putString("selectedMode", settings.selectedMode).commit()
                        val role = Build.VERSION.SDK_INT >= 29 && getSystemService(RoleManager::class.java).isRoleHeld(RoleManager.ROLE_CALL_SCREENING)
                        val sims = if (ContextCompat.checkSelfPermission(this, Manifest.permission.READ_PHONE_STATE) == PackageManager.PERMISSION_GRANTED) {
                            getSystemService(SubscriptionManager::class.java).activeSubscriptionInfoList.orEmpty().map {
                                mapOf("id" to it.subscriptionId, "label" to (it.displayName?.toString() ?: "SIM ${it.simSlotIndex + 1}"))
                            }
                        } else emptyList()
                        mapOf("settings" to settings.asMap(), "roleHeld" to role,
                            "contactsGranted" to (ContextCompat.checkSelfPermission(this, Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED),
                            "callLogGranted" to (ContextCompat.checkSelfPermission(this, Manifest.permission.READ_CALL_LOG) == PackageManager.PERMISSION_GRANTED),
                            "smsGranted" to (ContextCompat.checkSelfPermission(this, Manifest.permission.SEND_SMS) == PackageManager.PERMISSION_GRANTED),
                            "phoneStateGranted" to (ContextCompat.checkSelfPermission(this, Manifest.permission.READ_PHONE_STATE) == PackageManager.PERMISSION_GRANTED),
                            "notificationsGranted" to (Build.VERSION.SDK_INT < 33 || ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED),
                            "mobileNetworkType" to currentMobileNetworkType(),
                            "numbers" to dao.allNumbers().map { it.asMap() }, "historyPage" to PhoneHistory(this).page(), "subscriptions" to sims)
                    }.onSuccess { runOnUiThread { result.success(it) } }.onFailure { runOnUiThread { result.error("STORAGE", it.message, null) } }
                }
                "getHistory" -> io.execute {
                    runCatching {
                        val offset = ((call.arguments as? Map<*, *>)?.get("offset") as? Number)?.toInt()?.coerceAtLeast(0) ?: 0
                        PhoneHistory(this).page(offset)
                    }.onSuccess { runOnUiThread { result.success(it) } }
                        .onFailure { runOnUiThread { result.error("HISTORY", "خواندن تاریخچه امکان‌پذیر نیست؛ دسترسی تاریخچه را بررسی کنید.", null) } }
                }
                "setSettings" -> io.execute {
                    runCatching {
                        val old = CallManagerDatabase.get(this).dao().getSettingsOrDefault()
                        val args = call.arguments as Map<*, *>
                        val mode = args["selectedMode"] as? String ?: old.selectedMode
                        require(mode in OperatingMode.entries.map { it.name }) { "حالت تماس نامعتبر است" }
                        CallManagerDatabase.get(this).dao().saveSettings(old.copy(
                            screeningEnabled = mode != OperatingMode.NORMAL.name,
                            selectedMode = mode,
                            autoReplyEnabled = args["autoReplyEnabled"] as? Boolean ?: old.autoReplyEnabled,
                            autoReplyText = args["autoReplyText"] as? String ?: old.autoReplyText,
                            selectedSmsSubscriptionId = if (args.containsKey("selectedSmsSubscriptionId")) (args["selectedSmsSubscriptionId"] as? Number)?.toInt() else old.selectedSmsSubscriptionId,
                            callHistoryEnabled = args["callHistoryEnabled"] as? Boolean ?: old.callHistoryEnabled,
                            notificationsEnabled = args["notificationsEnabled"] as? Boolean ?: old.notificationsEnabled,
                            confirmBeforeRing = false,
                            blockStyle = "IMMEDIATE"))
                        getSharedPreferences("call_mode", MODE_PRIVATE).edit().putString("selectedMode", mode).commit()
                    }.onSuccess { runOnUiThread { result.success(null) } }.onFailure { runOnUiThread { result.error("STORAGE", it.message, null) } }
                }
                "addNumber" -> io.execute {
                    runCatching {
                        val args = call.arguments as Map<*, *>
                        val original = args["number"] as String
                        val normalized = IranianPhoneNumber.normalize(original) ?: error("شماره موبایل معتبر وارد کنید؛ مانند 09123456789")
                        val dao = CallManagerDatabase.get(this).dao()
                        val listType = args["listType"] as? String ?: "ALLOWLIST"
                        if (dao.allNumbers().none { it.normalizedNumber == normalized && it.listType == listType }) dao.addNumber(AllowedNumber(displayName = args["name"] as? String ?: "", originalNumber = original, normalizedNumber = normalized, listType = args["listType"] as? String ?: "ALLOWLIST"))
                    }.onSuccess { runOnUiThread { result.success(null) } }.onFailure { runOnUiThread { result.error("INVALID_NUMBER", it.message, null) } }
                }
                "deleteNumber" -> io.execute {
                    runCatching { CallManagerDatabase.get(this).dao().deleteNumber((call.arguments as Number).toLong()) }
                        .onSuccess { runOnUiThread { result.success(null) } }
                        .onFailure { runOnUiThread { result.error("STORAGE", "حذف شماره انجام نشد", null) } }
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
                        val normalized = IranianPhoneNumber.normalize(original) ?: error("شماره موبایل معتبر وارد کنید؛ مانند 09123456789")
                        val listType = args["listType"] as? String ?: old.listType
                        require(dao.allNumbers().none { it.id != id && it.normalizedNumber == normalized && it.listType == listType }) { "این شماره در فهرست وجود دارد" }
                        dao.updateNumber(old.copy(displayName = args["name"] as? String ?: "", originalNumber = original, normalizedNumber = normalized, listType = args["listType"] as? String ?: "ALLOWLIST"))
                    }.onSuccess { runOnUiThread { result.success(null) } }.onFailure { runOnUiThread { result.error("INVALID_NUMBER", it.message, null) } }
                }
                else -> result.notImplemented()
            }
        }
    }

    private fun requestPermission(permission: String, requestCode: Int, result: MethodChannel.Result) {
        if (ContextCompat.checkSelfPermission(this, permission) == PackageManager.PERMISSION_GRANTED) {
            result.success(true)
            return
        }
        if (pendingPermissionResults.isNotEmpty()) {
            result.error("PERMISSION_PENDING", "درخواست قبلی دسترسی را تکمیل کنید", null)
            return
        }
        pendingPermissionResults[requestCode] = result
        requestPermissions(arrayOf(permission), requestCode)
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        val granted = grantResults.isNotEmpty() && grantResults[0] == PackageManager.PERMISSION_GRANTED
        if (requestCode == REQ_CALL_LOG && granted) observeHistory()
        pendingPermissionResults.remove(requestCode)?.success(granted)
    }

    override fun onResume() {
        super.onResume()
        observeHistory()
    }

    override fun onPause() {
        if (observingHistory) contentResolver.unregisterContentObserver(historyObserver)
        observingHistory = false
        super.onPause()
    }

    private fun observeHistory() {
        if (!observingHistory && ContextCompat.checkSelfPermission(this, Manifest.permission.READ_CALL_LOG) == PackageManager.PERMISSION_GRANTED) {
            runCatching { contentResolver.registerContentObserver(android.provider.CallLog.Calls.CONTENT_URI, true, historyObserver) }
                .onSuccess { observingHistory = true }
        }
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == ROLE_REQUEST_CODE) {
            val held = Build.VERSION.SDK_INT >= 29 &&
                getSystemService(RoleManager::class.java).isRoleHeld(RoleManager.ROLE_CALL_SCREENING)
            pendingRoleResult?.success(held)
            pendingRoleResult = null
        }
    }

    override fun onDestroy() {
        pendingPermissionResults.clear()
        pendingRoleResult = null
        io.shutdown()
        super.onDestroy()
    }

    companion object {
        private const val ROLE_REQUEST_CODE = 41
        private const val REQ_CONTACTS = 42
        private const val REQ_SMS = 43
        private const val REQ_PHONE_STATE = 44
        private const val REQ_NOTIFICATIONS = 45
        private const val REQ_CALL_LOG = 46
    }

    /**
     * A rough hint for the UI: whether the current data network is a packet-switched one that
     * can carry voice over IMS. It cannot prove VoLTE is provisioned, so the UI only uses it to
     * tailor the advice.
     */
    @android.annotation.SuppressLint("MissingPermission")
    private fun currentMobileNetworkType(): String? {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.READ_PHONE_STATE) != PackageManager.PERMISSION_GRANTED) return null
        val type = runCatching { getSystemService(android.telephony.TelephonyManager::class.java).dataNetworkType }.getOrDefault(0)
        return when (type) {
            13 -> "LTE"
            20 -> "NR"
            18 -> "IWLAN"
            else -> null
        }
    }
}

private fun AppSettings.asMap() = mapOf("screeningEnabled" to screeningEnabled, "selectedMode" to selectedMode,
    "autoReplyEnabled" to autoReplyEnabled, "autoReplyText" to autoReplyText, "selectedSmsSubscriptionId" to selectedSmsSubscriptionId,
    "callHistoryEnabled" to callHistoryEnabled, "notificationsEnabled" to notificationsEnabled,
    "confirmBeforeRing" to confirmBeforeRing, "blockStyle" to blockStyle)
private fun AllowedNumber.asMap() = mapOf("id" to id, "displayName" to displayName, "originalNumber" to originalNumber,
    "normalizedNumber" to normalizedNumber, "enabled" to enabled, "listType" to listType)
