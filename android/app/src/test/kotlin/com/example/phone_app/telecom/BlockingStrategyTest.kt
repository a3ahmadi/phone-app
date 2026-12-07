package com.example.phone_app.telecom

import com.example.phone_app.data.BlockStyle
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BlockingStrategyTest {
    @Test fun allowedCallAlwaysRingsNormally() {
        BlockStyle.entries.forEach { style ->
            val action = BlockingStrategy.actionFor(rejected = false, style = style)
            assertTrue(action.allow)
            assertFalse(action.rejectNow)
        }
    }

    @Test fun immediateStyleRejectsWithoutRinging() {
        val action = BlockingStrategy.actionFor(rejected = true, style = BlockStyle.IMMEDIATE)
        assertFalse(action.allow)
        assertTrue(action.rejectNow)
    }

    @Test fun silentStyleNeverRejects() {
        // Not rejected on purpose: the caller hears ordinary ringback instead of a busy tone.
        val action = BlockingStrategy.actionFor(rejected = true, style = BlockStyle.SILENT)
        assertFalse(action.allow)
        assertFalse(action.rejectNow)
    }
}