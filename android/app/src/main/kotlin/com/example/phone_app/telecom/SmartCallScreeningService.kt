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
import com.example.phone_app.notifications.CallPromptNotifier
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
            val allowlist = if (mode == OperatingMode.ALLOWLIST) {
                CallManagerDatabase.get(this).dao().enabledNumbers()
                    .map { it.normalizedNumber }
                    .toSet()
            } else emptySet()
            CallPolicyEngine.decide(settings.screeningEnabled, mode, number, allowlist) to settings
        } catch (error: Exception) {
            Log.e(TAG, "Could not load call policy; allowing call", error)
            PolicyResult(CallDecision.ALLOW, "policy_unavailable") to null
        }
        val (result, settings) = policy

        // 2) Optional "confirm before ring". Runs inside the same 5 s screening window.
        var decision = result
        if (settings != null && settings.screeningEnabled && settings.confirmBeforeRing &&
            result.decision == CallDecision.ALLOW
        ) {
            // Reserve the last ~250 ms for respondToCall itself.
            val remaining = deadline - SystemClock.elapsedRealtime() - RESPONSE_RESERVE_MS
            if (remaining >= MIN_PROMPT_MS) {
                decision = askBeforeRing(number, minOf(PROMPT_WINDOW_MS, remaining))
            } else {
                // No time left worth showing a prompt: let the call ring normally rather
                // than dropping it without ever asking.
                Log.w(TAG, "Skipping pre-ring prompt: only ${remaining}ms left in the window")
            }
        }

        // 3) How the call is ended (decided before the follow-up so history/SMS know).
        val style = runCatching { BlockStyle.valueOf(settings?.blockStyle ?: BlockStyle.IMMEDIATE.name) }
            .getOrDefault(BlockStyle.IMMEDIATE)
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

    /**
     * Shows the pre-ring prompt and waits (bounded) for the answer.
     *
     * The prompt is posted as a full-screen notification *and* started directly. A screening
     * service is not reliably allowed to launch activities from the background (Android 15+
     * blocks it even for the call-screening role), while a full-screen intent is the one path
     * the platform guarantees; whichever lands first wins.
     *
     * If nothing reached the screen at all, the call is allowed rather than leaving the caller
     * in silence for five seconds. If the prompt *was* visible and the user ignored it, the
     * call is blocked - which is exactly what the feature is for.
     */
    private fun askBeforeRing(number: String?, windowMs: Long): PolicyResult {
        val session = CallDecisionBridge.begin(number, windowMs)
        CallPromptNotifier.show(this, number, windowMs)
        try {
            val launch = Intent(this, CallDecisionActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_NO_ANIMATION)
                .putExtra(CallDecisionActivity.EXTRA_NUMBER, number)
                .putExtra(CallDecisionActivity.EXTRA_WINDOW_MS, windowMs)
            startActivity(launch)
        } catch (error: Exception) {
            Log.w(TAG, "Could not start the pre-ring prompt activity", error)
        }

        // Give the prompt a few extra milliseconds to close itself after the countdown, but
        // never wait beyond its own deadline by much.
        val accepted = try {
            session.decision.get(windowMs + PROMPT_GRACE_MS, TimeUnit.MILLISECONDS)
        } catch (_: Exception) {
            false
        } finally {
            CallDecisionBridge.clear(session)
            CallPromptNotifier.cancel(this)
        }
        return when {
            accepted -> PolicyResult(CallDecision.ALLOW, "user_accepted")
            !session.promptShown -> PolicyResult(CallDecision.ALLOW, "confirm_prompt_not_visible")
            else -> PolicyResult(CallDecision.REJECT, "user_declined")
        }
    }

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