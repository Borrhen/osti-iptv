package com.borealis.tv.ui.theme

import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color

/** Colour tokens only: plain colours and simple gradients (no blur, no heavy shadows). Six themes live in Themes.kt. */
data class BorealisTheme(
    val id: String,
    val name: String,
    val bg: Brush,
    val bgDark: Color,
    val surface: Color,
    val surfaceFocused: Color,
    /** Highlight colour (IPVIO's colour 2): frames, selected text, icons. */
    val accent: Color,
    /** Button / bar colour (IPVIO's colour 1) and the text colour that reads on it. */
    val fill: Color,
    val onFill: Color,
    val text: Color,
    val textDim: Color,
    /** The look of the ground behind the glass: "aurora", "spotlight", "horizon", "duo" or "ember". */
    val style: String = "aurora",
    /** The two coloured lights of that ground. */
    val pool1: Color = fill,
    val pool2: Color = accent,
)

val LocalTheme = staticCompositionLocalOf<BorealisTheme> { error("BorealisTheme not provided") }
