package com.example.phone_app.telecom

import android.telecom.Call
import android.telecom.CallScreeningService
import android.util.Log
import com.example.phone_app.data.*
import com.example.phone_app.notifications.CallNotifications
import com.example.phone_app.sms.AutoReplySender
import java.util.concurrent.CompletableFuture
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

class SmartCallScreeningService : CallScreeningService() {
    override fun onScreenCall(details: Call.Details) {
        // Outgoing calls are informational only; Telecom does not accept a response.
        if (details.callDirection != Call.Details.DIRECTION_INCOMING) return
        if (getSharedPreferences("call_mode", MODE_PRIVATE).getString("selectedMode", null) == OperatingMode.NORMAL.name) {
            respondToCall(details, CallResponse.Builder().build())
            return
        }
        val number = details.handle?.takeIf { it.scheme == "tel" }?.schemeSpecificPart
        screening.execute {
            val policy = CompletableFuture.supplyAsync({
                val dao = CallManagerDatabase.get(this).dao()
                val settings = dao.getSettingsOrDefault()
                val mode = runCatching { OperatingMode.valueOf(settings.selectedMode) }.getOrDefault(OperatingMode.NORMAL)
                val numbers = if (mode == OperatingMode.ALLOWLIST || mode == OperatingMode.BLOCKLIST)
                    dao.enabledNumbers().filter { it.listType == mode.name }.map { it.normalizedNumber }.toSet()
                else emptySet()
                CallPolicyEngine.decide(true, mode, number, numbers) to settings
            }, database)
            val outcome = runCatching { policy.get(1500, TimeUnit.MILLISECONDS) }.getOrElse {
                policy.cancel(true)
                Log.w("CallManager", "Call policy unavailable; allowing call")
                null
            }
            val rejected = outcome?.first?.decision == CallDecision.REJECT
            respondToCall(details, CallResponse.Builder().setDisallowCall(rejected).setRejectCall(rejected).build())
            val (decision, settings) = outcome ?: return@execute
            // NORMAL has no app history, notification or SMS side effects.
            if (settings.selectedMode == OperatingMode.NORMAL.name) return@execute
            effects.execute {
                runCatching {
                    val dao = CallManagerDatabase.get(this).dao()
                    val id = if (settings.callHistoryEnabled) dao.addHistory(CallHistory(
                        phoneNumber = number,
                        timestamp = details.creationTimeMillis.takeIf { it > 0 } ?: System.currentTimeMillis(),
                        selectedMode = settings.selectedMode, decision = decision.decision.name, reason = decision.reason,
                        smsResult = if (rejected && settings.autoReplyEnabled && number != null) "pending" else null,
                    )) else null
                    if (rejected && settings.notificationsEnabled) CallNotifications.rejected(this, number)
                    if (rejected && settings.autoReplyEnabled && number != null) {
                        val status = AutoReplySender.send(this, number, settings.autoReplyText, settings.selectedSmsSubscriptionId)
                        if (id != null) dao.updateSmsResult(id, status)
                    }
                }.onFailure { Log.w("CallManager", "Could not save call result") }
            }
        }
    }

    companion object {
        // Survive Telecom unbinding immediately after the response.
        private val screening = Executors.newCachedThreadPool()
        private val database = Executors.newCachedThreadPool()
        private val effects = Executors.newSingleThreadExecutor()
    }
}
