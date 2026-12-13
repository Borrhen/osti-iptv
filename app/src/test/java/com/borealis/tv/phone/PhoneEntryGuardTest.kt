package com.borealis.tv.phone

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PhoneEntryGuardTest {
    private var now = 1_000_000L
    private fun guard(max: Int = 5, lock: Long = 60_000, cap: Int = 20) = PhoneEntryGuard(max, lock, cap, 600_000) { now }

    @Test fun rightCodeIsOk() {
        assertEquals(PhoneEntryGuard.Result.Ok, guard().check("1.1.1.1", "1234", "1234"))
    }

    @Test fun wrongCodeIsWrong() {
        assertEquals(PhoneEntryGuard.Result.Wrong, guard().check("1.1.1.1", "0000", "1234"))
    }

    @Test fun fiveWrongThenEvenTheRightCodeIsLocked() {
        val g = guard()
        repeat(5) { assertEquals(PhoneEntryGuard.Result.Wrong, g.check("1.1.1.1", "0000", "1234")) }
        assertTrue(g.check("1.1.1.1", "1234", "1234") is PhoneEntryGuard.Result.Locked)
    }

    @Test fun lockEndsAfterLockMs() {
        val g = guard()
        repeat(5) { g.check("1.1.1.1", "0000", "1234") }
        now += 60_001
        assertEquals(PhoneEntryGuard.Result.Ok, g.check("1.1.1.1", "1234", "1234"))
    }

    @Test fun anotherIpIsNotAffected() {
        val g = guard()
        repeat(5) { g.check("1.1.1.1", "0000", "1234") }
        assertEquals(PhoneEntryGuard.Result.Ok, g.check("2.2.2.2", "1234", "1234"))
    }

    @Test fun lockingFiresTheOnLockCallbackOnce() {
        var n = 0
        val g = guard().also { it.onLock = { n++ } }
        repeat(8) { g.check("1.1.1.1", "0000", "1234") }
        assertEquals(1, n)
    }

    @Test fun globalCapLocksEveryoneAcrossManyIps() {
        val g = guard(max = 5, cap = 6)
        // 6 wrong codes from 6 different addresses (never 5 from one) exhaust the global budget
        (1..6).forEach { g.check("10.0.0.$it", "0000", "1234") }
        assertTrue(g.check("10.0.0.99", "1234", "1234") is PhoneEntryGuard.Result.Locked)
        now += 600_001
        assertEquals(PhoneEntryGuard.Result.Ok, g.check("10.0.0.99", "1234", "1234"))
    }
}
