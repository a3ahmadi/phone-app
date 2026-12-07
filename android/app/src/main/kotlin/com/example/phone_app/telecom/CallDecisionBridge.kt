package com.example.phone_app.telecom

import android.os.SystemClock
import java.util.concurrent.CompletableFuture

/**
 * In-process hand-off between [SmartCallScreeningService] (waits for the answer) and
 * [CallDecisionActivity] (shows the prompt). Telecom requires a response within 5 seconds,
 * so the activity and the service share one absolute deadline.
 */
object CallDecisionBridge {
    class Session(val number: String?, val deadlineElapsedMs: Long) {
        val decision = CompletableFuture<Boolean>()

        /** True once the prompt actually reached the screen; used to avoid blocking calls blind. */
        @Volatile var promptShown: Boolean = false

        fun remainingMs(): Long = (deadlineElapsedMs - SystemClock.elapsedRealtime()).coerceAtLeast(0L)

        fun decide(accept: Boolean): Boolean = decision.complete(accept)
    }

    @Volatile private var active: Session? = null

    @Synchronized
    fun begin(number: String?, windowMs: Long): Session {
        // A second call while a prompt is open: decline the stale one instead of leaving
        // its service waiting for the full timeout.
        active?.decide(false)
        val session = Session(number, SystemClock.elapsedRealtime() + windowMs)
        active = session
        return session
    }

    fun current(): Session? = active

    @Synchronized
    fun clear(session: Session) {
        if (active === session) active = null
    }

    fun decide(accept: Boolean): Boolean = active?.decide(accept) ?: false
}