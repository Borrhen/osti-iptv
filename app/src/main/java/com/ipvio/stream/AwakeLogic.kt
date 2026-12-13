package com.ipvio.stream

/**
 * Rules for when the screen must stay awake (without Android, testable).
 * Mandatory: while a stream plays or reloads, the screen must never turn off.
 * A pause keeps the screen on (the picture stays on screen). The sleep timer, end, error and the background release it.
 */
object AwakeLogic {
    // Same values as androidx.media3.common.Player.STATE_*
    const val STATE_IDLE = 1
    const val STATE_BUFFERING = 2
    const val STATE_READY = 3
    const val STATE_ENDED = 4

    /**
     * true while playback runs, is loading (also after a reconnect) or is paused by the user.
     * playWhenReady = false means pause or sleep timer expired; [sleepExpired] tells the two apart, so after the
     * sleep timer the screen is released and the TV can go to sleep.
     */
    fun playerNeedsScreen(
        playWhenReady: Boolean, state: Int, hasError: Boolean, foreground: Boolean, sleepExpired: Boolean = false
    ): Boolean =
        foreground && !hasError && (playWhenReady || !sleepExpired) && (state == STATE_BUFFERING || state == STATE_READY)
}

/**
 * Live TV keeps the screen on from the moment a channel is asked for until it is given up for good: also while it is
 * being reconnected (an error, an end sent by the server). Releasing it even for a second there starts the screensaver
 * at once, because the remote has not been touched for longer than the TV's delay.
 */
fun liveMustStayOn(playWhenReady: Boolean, gaveUp: Boolean, foreground: Boolean, sleepExpired: Boolean = false): Boolean =
    foreground && !gaveUp && (playWhenReady || !sleepExpired)

/**
 * Several places can keep the screen awake (player, loading the playlist).
 * The switch stays on as long as at least one of them needs it; no place turns off another's light.
 */
class AwakeTags {
    private val tags = LinkedHashSet<String>()

    /** Sets or removes a reason and returns whether the screen must stay awake afterwards. */
    fun set(tag: String, on: Boolean): Boolean {
        if (on) tags.add(tag) else tags.remove(tag)
        return tags.isNotEmpty()
    }

    val active: Boolean get() = tags.isNotEmpty()
    fun names(): List<String> = tags.toList()
}
