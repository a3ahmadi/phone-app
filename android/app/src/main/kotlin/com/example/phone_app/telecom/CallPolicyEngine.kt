package com.example.phone_app.telecom

import com.example.phone_app.data.OperatingMode

enum class CallDecision { ALLOW, REJECT }
data class PolicyResult(val decision: CallDecision, val reason: String)

object IranianPhoneNumber {
    fun normalize(input: String): String? {
        val digits = input.trim().mapNotNull { char ->
            when (char) {
                in '۰'..'۹' -> ('0'.code + (char.code - '۰'.code)).toChar()
                in '٠'..'٩' -> ('0'.code + (char.code - '٠'.code)).toChar()
                else -> char.takeIf(Char::isDigit)
            }
        }.joinToString("")
        val canonical = when {
            digits.startsWith("0098") && digits.length == 14 -> "+" + digits.drop(2)
            digits.startsWith("98") && digits.length == 12 -> "+$digits"
            digits.startsWith("0") && digits.length == 11 -> "+98${digits.drop(1)}"
            else -> return null
        }
        return canonical.takeIf { it.matches(Regex("\\+989\\d{9}")) }
    }
}

object CallPolicyEngine {
    fun decide(enabled: Boolean, mode: OperatingMode, caller: String?, allowlist: Set<String>): PolicyResult {
        if (!enabled) return PolicyResult(CallDecision.ALLOW, "screening_disabled")
        if (mode == OperatingMode.NORMAL) return PolicyResult(CallDecision.ALLOW, "normal_mode")
        if (caller.isNullOrBlank()) return PolicyResult(CallDecision.ALLOW, "caller_unavailable")
        return when (mode) {
            OperatingMode.NORMAL -> PolicyResult(CallDecision.ALLOW, "normal_mode")
            OperatingMode.DO_NOT_DISTURB -> PolicyResult(CallDecision.REJECT, "do_not_disturb")
            OperatingMode.ALLOWLIST -> if (IranianPhoneNumber.normalize(caller)?.let { it in allowlist } == true) {
                PolicyResult(CallDecision.ALLOW, "allowlist_match")
            } else PolicyResult(CallDecision.REJECT, "not_in_allowlist")
        }
    }
}
