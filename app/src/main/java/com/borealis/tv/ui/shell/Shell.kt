package com.borealis.tv.ui.shell

import com.borealis.tv.ui.theme.appBackground
import androidx.activity.compose.BackHandler
import android.os.SystemClock
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import kotlinx.coroutines.delay

/**
 * How lists follow the remote: the focused line glides to a steady spot a third of the way down (or across) and the list
 * slides under it, instead of jumping only when the focus reaches the edge.
 */
@OptIn(ExperimentalFoundationApi::class)
internal val RemotePivotSpec: BringIntoViewSpec get() = RemotePivot

@OptIn(ExperimentalFoundationApi::class)
private val RemotePivot = object : BringIntoViewSpec {
    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float {
        val wanted = (containerSize - size) * 0.35f
        return offset - wanted.coerceIn(0f, (containerSize - size).coerceAtLeast(0f))
    }
}

/**
 * For a list of equal items: the focused one rests after [before] whole items, so nothing on the leading side is ever
 * shown cut in half. [gap] between items, [lead] the list's padding before the first one.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun wholeItemSteps(gap: Dp, lead: Dp, before: Int): BringIntoViewSpec {
    val density = LocalDensity.current
    return remember(density, gap, lead, before) {
        val g = with(density) { gap.toPx() }
        val l = with(density) { lead.toPx() }
        object : BringIntoViewSpec {
            override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float =
                offset - (l + before * (size + g)).coerceAtMost((containerSize - size).coerceAtLeast(0f))
        }
    }
}

/** Not UI state: what the remote just did, to tell a deliberate move to the banner from a focus that fell on it by itself. */
private class RemoteMemory { var leftAt = 0L; var asked = true /* the very first focus, at start */ }

/**
 * Banner on the left, the current section on the right.
 * The banner opens only at start, on a Left arrow that reaches it, or on Back (which, from a section, goes back to the
 * start screen). OK on a section shrinks it and moves into the
 * section (as soon as the section has something to focus). If the focus falls on it by itself (a screen still loading, an item
 * that disappeared) it stays small and the focus is handed back to the content: it never stays open on its own.
 */
@OptIn(ExperimentalComposeUiApi::class, ExperimentalFoundationApi::class)
@Composable
fun Shell(
    section: Section, onSection: (Section) -> Unit, backEnabled: Boolean = true,
    /** Non-null inside a section: Back, or OK again on that section in the banner, returns to the start screen. */
    onHome: (() -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    val skin = com.borealis.tv.ui.theme.LocalSkin.current
    if (skin == com.borealis.tv.ui.theme.SKIN_EDITORIAL || skin == com.borealis.tv.ui.theme.SKIN_CINEMA) {
        EditorialShell(section, onSection, backEnabled, onHome, content, cinema = skin == com.borealis.tv.ui.theme.SKIN_CINEMA)
        return
    }
    val requesters = remember { Section.entries.associateWith { FocusRequester() } }
    val focus = LocalFocusManager.current
    val remote = remember { RemoteMemory() }
    var open by remember { mutableStateOf(false) }
    var bannerHasFocus by remember { mutableStateOf(false) }
    var toBody by remember { mutableStateOf(0) }
    val active by rememberUpdatedState(backEnabled)
    LaunchedEffect(Unit) { requesters.getValue(section).requestFocus() }
    LaunchedEffect(toBody) {
        if (toBody == 0) return@LaunchedEffect
        repeat(150) { // up to ~9 s: a section can take a moment to read its catalogue
            delay(60)
            if (open || !bannerHasFocus || !active) return@LaunchedEffect
            focus.moveFocus(FocusDirection.Right)
        }
    }
    // backEnabled is false while a full-screen player covers the shell: Back then belongs to the player alone.
    BackHandler(enabled = backEnabled && (onHome != null || !(bannerHasFocus && open))) {
        if (!bannerHasFocus) { remote.asked = true; requesters.getValue(section).requestFocus() }
        open = true
        onHome?.invoke()
    }

    Box(
        Modifier.fillMaxSize().appBackground().onPreviewKeyEvent { e ->
            if (e.type == KeyEventType.KeyDown) {
                remote.leftAt = if (e.key == Key.DirectionLeft) SystemClock.uptimeMillis() else 0L
                // Using the arrows while a small banner holds the focus opens it
                if (bannerHasFocus && !open && (e.key == Key.DirectionUp || e.key == Key.DirectionDown || e.key == Key.DirectionLeft)) open = true
            }
            false
        },
    ) {
        Box(Modifier.fillMaxSize().padding(start = CollapsedBannerWidth).focusRestorer()) {
            CompositionLocalProvider(LocalBringIntoViewSpec provides RemotePivot) { content() }
        }
        Banner(
            section, open,
            { picked ->
                if (picked == section && onHome != null) onHome() // the banner stays open over the start screen
                else { open = false; onSection(picked); toBody++ }
            },
            requesters,
            Modifier.align(Alignment.CenterStart).onFocusChanged {
                if (it.hasFocus == bannerHasFocus) return@onFocusChanged
                bannerHasFocus = it.hasFocus
                if (!it.hasFocus) { open = false; return@onFocusChanged }
                if (remote.asked || SystemClock.uptimeMillis() - remote.leftAt < 700) open = true else { open = false; toBody++ }
                remote.asked = false
            },
        )
    }
}
