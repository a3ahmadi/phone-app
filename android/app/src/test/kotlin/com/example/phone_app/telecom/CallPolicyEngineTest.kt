package com.example.phone_app.telecom

import com.example.phone_app.data.OperatingMode
import org.junit.Assert.assertEquals
import org.junit.Test

class CallPolicyEngineTest {
    @Test fun blocklistRejectsOnlyListedNumbers() {
        val blocked = setOf("+989123456789")
        assertEquals(CallDecision.REJECT, CallPolicyEngine.decide(true, OperatingMode.BLOCKLIST, "09123456789", blocked).decision)
        assertEquals(CallDecision.ALLOW, CallPolicyEngine.decide(true, OperatingMode.BLOCKLIST, "09121111111", blocked).decision)
        assertEquals(CallDecision.ALLOW, CallPolicyEngine.decide(true, OperatingMode.BLOCKLIST, "+442079460000", blocked).decision)
    }

    @Test fun normalModeIgnoresLists() {
        assertEquals(CallDecision.ALLOW, CallPolicyEngine.decide(true, OperatingMode.NORMAL, "09123456789", setOf("+989123456789")).decision)
    }

    @Test fun persianAndArabicNumbersNormalize() {
        assertEquals("+989123456789", IranianPhoneNumber.normalize("۰۹۱۲ ۳۴۵ ۶۷۸۹"))
        assertEquals("+989123456789", IranianPhoneNumber.normalize("٠٩١٢٣٤٥٦٧٨٩"))
        assertEquals("+989123456789", IranianPhoneNumber.normalize("9123456789"))
    }
    @Test fun screeningOffAlwaysAllows() {
        assertEquals(CallDecision.ALLOW, CallPolicyEngine.decide(false, OperatingMode.DO_NOT_DISTURB, "+989121234567", emptySet()).decision)
    }

    @Test fun normalModeAllows() {
        assertEquals(CallDecision.ALLOW, CallPolicyEngine.decide(true, OperatingMode.NORMAL, "+989121234567", emptySet()).decision)
    }

    @Test fun hiddenNumberAlwaysAllows() {
        assertEquals(CallDecision.ALLOW, CallPolicyEngine.decide(true, OperatingMode.DO_NOT_DISTURB, null, emptySet()).decision)
    }

    @Test fun allowlistUsesExactNormalizedNumber() {
        assertEquals(CallDecision.ALLOW, CallPolicyEngine.decide(true, OperatingMode.ALLOWLIST, "09121234567", setOf("+989121234567")).decision)
        assertEquals(CallDecision.REJECT, CallPolicyEngine.decide(true, OperatingMode.ALLOWLIST, "09121234568", setOf("+989121234567")).decision)
    }

    @Test fun dndRejectsIdentifiableNumber() {
        assertEquals(CallDecision.REJECT, CallPolicyEngine.decide(true, OperatingMode.DO_NOT_DISTURB, "+989121234567", emptySet()).decision)
    }

    @Test fun dndRejectsIdentifiableNumberEvenWhenNotIranianMobile() {
        assertEquals(CallDecision.REJECT, CallPolicyEngine.decide(true, OperatingMode.DO_NOT_DISTURB, "+442079460000", emptySet()).decision)
    }

    @Test fun allowlistRejectsIdentifiableNumberWithUnsupportedFormat() {
        assertEquals(CallDecision.REJECT, CallPolicyEngine.decide(true, OperatingMode.ALLOWLIST, "+442079460000", emptySet()).decision)
    }

    @Test fun iranianFormatsNormalizeExactly() {
        assertEquals("+989121234567", IranianPhoneNumber.normalize("09121234567"))
        assertEquals("+989121234567", IranianPhoneNumber.normalize("+989121234567"))
        assertEquals("+989121234567", IranianPhoneNumber.normalize("00989121234567"))
        assertEquals(null, IranianPhoneNumber.normalize("91234567"))
    }
}
