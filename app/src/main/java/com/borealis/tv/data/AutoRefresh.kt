package com.borealis.tv.data

/** When the playlist has to be read again by itself. [last] and [now] in milliseconds; "open" is once per start of the app. */
fun refreshDue(mode: String, last: Long, now: Long): Boolean = when (mode) {
    "open" -> true
    "daily" -> now - last >= 86_400_000L
    "weekly" -> now - last >= 7 * 86_400_000L
    else -> false
}
