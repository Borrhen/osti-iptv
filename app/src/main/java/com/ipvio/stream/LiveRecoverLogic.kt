package com.ipvio.stream

/**
 * T-093: how the player gets a live channel back after a short break, without stopping the picture longer than needed and
 * without a message for every hiccup. Pure logic (no Media3), covered by LiveRecoverLogicTest.
 *
 * Before: every error showed "Connection lost – retrying (n)" at once and waited 1.5 s × n; a stream the server ended was
 * reconnected at most 30 times per playback, so a provider that ends streams every few minutes stopped the channel after
 * some hours; a stalled live picture waited 15 s before a reconnect.
 */
object LiveRecoverLogic {
    /** Media3 PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW (guarded by Media3ContractTest). */
    const val BEHIND_LIVE_WINDOW = 1002

    /** Errors in a row that are retried silently (only the loading circle shows) before the message appears. */
    const val SILENT_TRIES = 2

    /** Playback that ran this long without a break counts as stable: the counter of server-ended streams starts again. */
    const val STABLE_MS = 60_000L

    /** Server-ended streams in a row (without [STABLE_MS] of playback in between) before the player gives up. */
    const val MAX_ENDS = 30

    /** Pause before attempt [attempt] (1 = first). Live: at once, then growing up to 10 s. Movies and episodes as before. */
    fun retryDelayMs(live: Boolean, attempt: Int, errorCode: Int): Long {
        val n = attempt.coerceAtLeast(1)
        if (!live) return minOf(1500L * n, 15_000L)
        if (errorCode == BEHIND_LIVE_WINDOW) return 0L
        return when (n) { 1 -> 250L; 2 -> 1_000L; else -> minOf(1_500L * (n - 1), 10_000L) }
    }

    /** Whether attempt [attempt] shows the "Connection lost" message. Live: not for the first quiet tries, never for a jump back to the live edge. */
    fun showMessage(live: Boolean, attempt: Int, errorCode: Int): Boolean =
        !live || (errorCode != BEHIND_LIVE_WINDOW && attempt > SILENT_TRIES)

    /** Buffering this long without progress triggers a reconnect (live) or a new attempt (movies and episodes, as before). */
    fun stallMs(live: Boolean): Long = if (live) 10_000L else 30_000L

    /** Counter of server-ended streams after a new end at [nowMs]; reset when the last stable start is [STABLE_MS] ago. */
    fun nextEnds(ends: Int, readySinceMs: Long, nowMs: Long): Int =
        if (readySinceMs > 0 && nowMs - readySinceMs >= STABLE_MS) 1 else ends + 1
}
