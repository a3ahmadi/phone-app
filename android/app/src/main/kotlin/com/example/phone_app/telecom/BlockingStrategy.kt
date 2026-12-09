package com.example.phone_app.telecom

import com.example.phone_app.data.BlockStyle

/**
 * The two things a [android.telecom.CallScreeningService] can actually do to a call it does
 * not want to ring.
 *
 * Android cannot make the carrier play a "subscriber unreachable" announcement, and the data
 * session is already suspended by the network before screening runs (unless VoLTE/VoNR is
 * active). So the only choice is how the call ends:
 *
 *  - [BlockStyle.IMMEDIATE]: disallow + reject. The caller may hear a short busy/end tone,
 *    but the call is over fastest, so mobile data comes back soonest.
 *  - [BlockStyle.SILENT]: disallow without rejecting. The caller just hears ordinary ringback
 *    until they or the network give up - indistinguishable from a phone that is ringing
 *    somewhere - but data stays suspended for the whole ring.
 */
data class ScreeningAction(val allow: Boolean, val rejectNow: Boolean)

object BlockingStrategy {
    fun actionFor(rejected: Boolean, style: BlockStyle): ScreeningAction = when {
        !rejected -> ScreeningAction(allow = true, rejectNow = false)
        style == BlockStyle.SILENT -> ScreeningAction(allow = false, rejectNow = false)
        else -> ScreeningAction(allow = false, rejectNow = true)
    }
}
