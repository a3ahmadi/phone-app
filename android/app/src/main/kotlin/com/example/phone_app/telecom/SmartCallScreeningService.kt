package com.example.phone_app.telecom

import android.content.Intent
import android.os.Build
import android.os.SystemClock
import android.telecom.Call
import android.telecom.CallScreeningService
import android.util.Log
import com.example.phone_app.data.BlockStyle
import com.example.phone_app.data.CallHistory
import com.example.phone_app.data.CallManagerDatabase
import com.example.phone_app.data.OperatingMode
import com.example.phone_app.data.getSettingsOrDefault
import com.example.phone_app.notifications.CallNotifications

import com.example.phone_app.sms.AutoReplySender
import java.util.concurrent.CompletableFuture
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

class SmartCallScreeningService : CallScreeningService() {
    /**
     * Screening must run off the main thread. `onScreenCall` is delivered on the main looper,
     * and the "confirm before ring" prompt waits up to ~4.7 s for the user. Blocking the main
     * thread would freeze the very prompt we are waiting for, because the prompt Activity lives
     * in the same process. A cached pool also keeps a second simultaneous call from queueing
     * behind the first one.
     */
    private val screeningIo = Executors.newCachedThreadPool()
    private val io = Executors.newSingleThreadExecutor()

    override fun onScreenCall(details: Call.Details) {
        if (Build.VERSION.SDK_INT < 29 || details.callDirection != Call.Details.DIRECTION_INCOMING) {
            respondToCall(details, CallResponse.Builder().build())
            return
        }
        val number = details.handle?.takeIf { it.scheme == "tel" }?.schemeSpecificPart
        // Telecom gives the whole screening pass ~5 s, not 5 s for the prompt alone. Pin one
        // absolute deadline so policy lookup + prompt + response all fit inside it.
        val deadline = SystemClock.elapsedRealtime() + RESPOND_BUDGET_MS
        screeningIo.execute { handleIncomingCall(details, number, deadline) }
    }

    private fun handleIncomingCall(details: Call.Details, number: String?, deadline: Long) {
        // 1) Policy. Fast database lookup; fall back to "allow" if it takes too long.
        val policy = try {
            val settings = loadSettings()
            val mode = runCatching { OperatingMode.valueOf(settings.selectedMode) }
                .getOrDefault(OperatingMode.NORMAL)
            val allowlist = if (mode == OperatingMode.ALLOWLIST || mode == OperatingMode.BLOCKLIST) {
                CallManagerDatabase.get(this).dao().enabledNumbers()
                    .filter { it.listType == mode.name }.map { it.normalizedNumber }
                    .toSet()
            } else emptySet()
            CallPolicyEngine.decide(settings.screeningEnabled, mode, number, allowlist) to settings
        } catch (error: Exception) {
            Log.e(TAG, "Could not load call policy; allowing call", error)
            PolicyResult(CallDecision.ALLOW, "policy_unavailable") to null
        }
        val (result, settings) = policy

        val decision = result
        val style = BlockStyle.IMMEDIATE
        val rejected = decision.decision == CallDecision.REJECT
        val action = BlockingStrategy.actionFor(rejected, style)
        Log.i(TAG, "Screened incoming call: decision=${decision.decision}, reason=${decision.reason}, style=$style")

        // 4) History, notification, auto-reply. Dispatched *before* respondToCall because
        // Telecom unbinds the service right after the response, and onDestroy may shut the
        // executor down before we get a chance to queue this.
        runCatching {
            io.execute {
                runCatching {
                    val dao = CallManagerDatabase.get(this).dao()
                    val liveSettings = dao.getSettingsOrDefault()
                    var historyId: Long? = null
                    if (liveSettings.callHistoryEnabled) historyId = dao.addHistory(
                        CallHistory(phoneNumber = number, selectedMode = liveSettings.selectedMode, decision = decision.decision.name, reason = decision.reason,
                            smsResult = if (rejected && liveSettings.autoReplyEnabled && number != null) "pending" else null)
                    )
                    if (rejected && liveSettings.notificationsEnabled) CallNotifications.rejected(this, number)
                    if (rejected && liveSettings.autoReplyEnabled && number != null) {
                        val smsStatus = AutoReplySender.send(this, number, liveSettings.autoReplyText, liveSettings.selectedSmsSubscriptionId)
                        Log.i(TAG, "Auto-reply SMS result=$smsStatus")
                        if (historyId != null) dao.updateSmsResult(historyId, smsStatus)
                    }
                }
            }
        }

        respondToCall(
            details,
            CallResponse.Builder()
                .setDisallowCall(!action.allow)
                .setRejectCall(action.rejectNow)
                .build(),
        )
    }

    private fun loadSettings() = CompletableFuture.supplyAsync({
        CallManagerDatabase.get(this).dao().getSettingsOrDefault()
    }, screeningIo).get(1200, TimeUnit.MILLISECONDS)

    override fun onDestroy() {
        io.shutdown()
        screeningIo.shutdown()
        super.onDestroy()
    }

    companion object {
        private const val TAG = "SmartCallScreening"

        /** Telecom un-silences the call and ignores us after 5 s, so stay well inside that. */
        private const val RESPOND_BUDGET_MS = 4700L
        private const val PROMPT_WINDOW_MS = 4000L
        private const val MIN_PROMPT_MS = 1200L
        private const val RESPONSE_RESERVE_MS = 250L
        private const val PROMPT_GRACE_MS = 100L
    }
}
