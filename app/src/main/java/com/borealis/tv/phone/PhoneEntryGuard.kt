package com.borealis.tv.phone

import java.security.MessageDigest

/**
 * Brute-force protection for the 4-digit code (10 000 possibilities): [maxFailures] wrong codes lock that address for
 * [lockMs]; [globalCap] wrong codes from anyone within [globalWindowMs] lock everybody. [onLock] lets the server rotate the code.
 */
class PhoneEntryGuard(
    private val maxFailures: Int = 5,
    private val lockMs: Long = 60_000,
    private val globalCap: Int = 20,
    private val globalWindowMs: Long = 600_000,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    sealed interface Result {
        data object Ok : Result
        data object Wrong : Result
        data class Locked(val remainingMs: Long) : Result
    }

    var onLock: (() -> Unit)? = null

    private class Entry { var failures = 0; var lockedUntil = 0L }
    private val perIp = HashMap<String, Entry>()
    private val globalFailures = ArrayDeque<Long>()

    @Synchronized fun check(ip: String, code: String, expected: String): Result {
        val now = clock()
        val e = perIp.getOrPut(ip) { Entry() }
        if (now < e.lockedUntil) return Result.Locked(e.lockedUntil - now)
        while (globalFailures.isNotEmpty() && now - globalFailures.first() > globalWindowMs) globalFailures.removeFirst()
        if (globalFailures.size >= globalCap) return Result.Locked(globalWindowMs - (now - globalFailures.first()))

        if (MessageDigest.isEqual(code.toByteArray(), expected.toByteArray())) {
            e.failures = 0
            return Result.Ok
        }
        globalFailures.addLast(now)
        e.failures++
        if (e.failures >= maxFailures) {
            e.failures = 0
            e.lockedUntil = now + lockMs
            onLock?.invoke()
        }
        return Result.Wrong
    }
}
