package com.borealis.tv.ui.theme

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/**
 * The look of the whole app, chosen in Settings: "cinema" (the projection room: obsidian, brushed gold, a menu along the top,
 * big text, the light of the film on the walls), "editorial" (flat black, lime lettering, menu along the bottom) or "glass"
 * (the first frosted look with the menu on the left).
 */
val LocalSkin = staticCompositionLocalOf { "glass" }

const val SKIN_EDITORIAL = "editorial"
const val SKIN_CINEMA = "cinema"

/** The colour of what the remote is on, spilled onto the walls of the room (cinema look only). */
class Ambient {
    var tint by mutableStateOf(Color.Transparent)
    /** The poster of the title under the remote: shown large and faded behind the screen. */
    var image by mutableStateOf<String?>(null)
}

val LocalAmbient = staticCompositionLocalOf { Ambient() }

/** True when the cinema look puts its menu down the left side instead of along the top. */
val LocalMenuSide = staticCompositionLocalOf { false }
