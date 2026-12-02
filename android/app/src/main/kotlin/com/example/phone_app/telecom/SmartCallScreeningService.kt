package com.example.phone_app.telecom

import android.net.Uri
import android.os.Build
import android.telecom.Call
import android.telecom.CallScreeningService
import com.example.phone_app.data.CallHistory
import com.example.phone_app.data.CallManagerDatabase
import com.example.phone_app.data.OperatingMode
import com.example.phone_app.data.getSettingsOrDefault
import com.example.phone_app.sms.AutoReplySender
import com.example.phone_app.notifications.CallNotifications
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

class SmartCallScreeningService : CallScreeningService() {
    private val io = Executors.newSingleThreadExecutor()
    private val screeningIo = Executors.newSingleThreadExecutor()

    override fun onScreenCall(details: Call.Details) {
        if (Build.VERSION.SDK_INT < 29 || details.callDirection != Call.Details.DIRECTION_INCOMING) {
            respondToCall(details, CallResponse.Builder().build())
            return
        }
        val number = details.handle?.takeIf { it.scheme == "tel" }?.schemeSpecificPart
        val result = try {
            screeningIo.submit<PolicyResult> {
                val dao = CallManagerDatabase.get(this).dao()
                val settings = dao.getSettingsOrDefault()
                val mode = runCatching { OperatingMode.valueOf(settings.selectedMode) }.getOrDefault(OperatingMode.NORMAL)
                val allowlist = dao.enabledNumbers().mapNotNull { it.normalizedNumber }.toSet()
                CallPolicyEngine.decide(settings.screeningEnabled, mode, number, allowlist)
            }.get(1200, TimeUnit.MILLISECONDS)
        } catch (_: Exception) { PolicyResult(CallDecision.ALLOW, "policy_unavailable") }

        val rejected = result.decision == CallDecision.REJECT
        respondToCall(details, CallResponse.Builder().setRejectCall(rejected).build())

        io.execute {
            runCatching {
                val dao = CallManagerDatabase.get(this).dao()
                val settings = dao.getSettingsOrDefault()
                var historyId: Long? = null
                if (settings.callHistoryEnabled) historyId = dao.addHistory(
                    CallHistory(phoneNumber = number, selectedMode = settings.selectedMode, decision = result.decision.name, reason = result.reason,
                        smsResult = if (rejected && settings.autoReplyEnabled && number != null) "pending" else null)
                )
                if (rejected && settings.notificationsEnabled) CallNotifications.rejected(this, number)
                if (rejected && settings.autoReplyEnabled && number != null) {
                    val smsStatus = AutoReplySender.send(this, number, settings.autoReplyText, settings.selectedSmsSubscriptionId)
                    if (historyId != null) dao.updateSmsResult(historyId, smsStatus)
                }
            }
        }
    }

    override fun onDestroy() { io.shutdown(); screeningIo.shutdown(); super.onDestroy() }
}
