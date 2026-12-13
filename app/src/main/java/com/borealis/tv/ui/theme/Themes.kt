package com.borealis.tv.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor

/**
 * The seven ready-made designs of IPVIO Stream, then ours, (colour 1 + colour 2 on a ground / surface / surface 2), flat colours only:
 * no gradients, no blur, nothing that costs GPU time on a TV box.
 */
object Themes {
    private val navy = Color(0xFF0B0F19)

    private fun theme(id: String, name: String, bg: Long, surf: Long, surf2: Long, fill: Long, high: Long, style: String = "aurora", light1: Long? = null, light2: Long? = null, text: Long = 0xF4F6FB, dim: Long = 0xA9B1C3): BorealisTheme {
        val f = Color(0xFF000000 or fill)
        // Text on the button colour: white or navy, whichever reads better (same idea as IPVIO's ThemeMath.onAccent)
        val onFill = if (contrast(Color.White, f) >= contrast(navy, f)) Color.White else navy
        return BorealisTheme(
            id, name, SolidColor(Color(0xFF000000 or bg)), Color(0xFF000000 or bg), Color(0xFF000000 or surf), Color(0xFF000000 or surf2),
            Color(0xFF000000 or high), f, onFill, Color(0xFF000000 or text), Color(0xFF000000 or dim),
            style, Color(0xFF000000 or (light1 ?: fill)), Color(0xFF000000 or (light2 ?: high)),
        )
    }

    /** The three lightings of the cinema look: same obsidian room, three colours of light. */
    val lighting: List<BorealisTheme> = listOf(
        theme("or", "Or brossé", 0x07080B, 0x14161B, 0x1E2128, 0xC4923F, 0xF1D08A, "salle", 0xD8A657, 0x3B2A10, 0xECE8E1, 0xA39F96),
        theme("ambre", "Ambre braise", 0x080706, 0x171412, 0x221D19, 0xE0662B, 0xFFB074, "salle", 0xFF8A3D, 0x6B1D0C, 0xEDE7E1, 0xA59C93),
        theme("cyan", "Cyan glacier", 0x06080A, 0x121619, 0x1A2126, 0x1FA6B8, 0x8FEAF2, "salle", 0x22D3EE, 0x0B3C5D, 0xE6EDEE, 0x9AA7AA),
    )

    val classic: List<BorealisTheme> = listOf(
        theme("nuit", "Nuit IPVIO", 0x0B0F19, 0x151B2A, 0x1F2739, 0x4ADE80, 0x86EFAC),
        // From the ui-ux-pro-max "Video Streaming / OTT" palette: true black, near-black cards, rose accent
        // The "Éditorial" look: lime on near-black
        theme("acide", "Acide", 0x0B0B0D, 0x151518, 0x1F1F24, 0x84CC16, 0xBEF264, "spotlight", 0x84CC16, 0x14532D),
        theme("cinema", "Cinéma", 0x000000, 0x0C0C0D, 0x181818, 0xE11D48, 0xFDA4AF, "spotlight", 0xE11D48, 0x312E81),
        theme("minuit", "Minuit doré", 0x000000, 0x0B0C10, 0x15171E, 0x9A6414, 0xFFD166, "spotlight", 0xB7791F, 0x3B2A0C),
        theme("neon", "Néon Tokyo", 0x08060F, 0x130D22, 0x1E1535, 0xE11D74, 0x22D3EE, "duo", 0xE11D74, 0x0891B2),
        theme("crepuscule", "Crépuscule", 0x0F0A22, 0x1B1336, 0x2A1E4D, 0xEA580C, 0xFDBA74, "horizon", 0xF97316, 0x7C3AED),
        theme("glacier", "Glacier", 0x050F16, 0x0C1B26, 0x142B3A, 0x0EA5E9, 0xE0F2FE, "spotlight", 0x38BDF8, 0x0C4A6E),
        theme("carthage", "Carthage", 0x190A0C, 0x2A1013, 0x3B181C, 0xC8102E, 0xFFD166, "horizon", 0xC8102E, 0x7A4B00),
        theme("lave", "Lave", 0x0F0403, 0x1F0B08, 0x301510, 0xEA580C, 0xFACC15, "ember", 0xDC2626, 0xF59E0B),
        theme("jade", "Jade impérial", 0x03100C, 0x08201A, 0x0F3128, 0x059669, 0xFDE68A, "duo", 0x059669, 0xB45309),
        theme("aurore2", "Aurore boréale", 0x03111A, 0x0A222B, 0x11333E, 0x0F766E, 0x5EEAD4, "duo", 0x14B8A6, 0x7C3AED),
        theme("amethyste", "Améthyste", 0x110B1F, 0x1C1432, 0x291D47, 0x6D28D9, 0xC4B5FD, "duo", 0x7C3AED, 0xDB2777),
        theme("saphir", "Saphir", 0x060C20, 0x0D1738, 0x172552, 0x1D4ED8, 0x93C5FD),
        theme("abysses", "Abysses", 0x04121A, 0x0B2330, 0x133446, 0x2F6FE0, 0x5CD6FF, "horizon", 0x0EA5E9, 0x1D4ED8),
        theme("vampire", "Vampire", 0x1B1424, 0x2A2038, 0x3A2D4D, 0x9333EA, 0xE879F9, "spotlight", 0x9333EA, 0x831843),
        theme("rose", "Rose des sables", 0x1A1214, 0x2A1D21, 0x3C2A2F, 0xA85563, 0xF4C2C2, "horizon", 0xBE6B7A, 0xB45309),
        theme("obsidienne", "Obsidienne", 0x000000, 0x0A0A0B, 0x161618, 0x71717A, 0xFAFAFA, "spotlight", 0xA1A1AA, 0x27272A),
        theme("graphite", "Graphite", 0x0E0E11, 0x1A1A1F, 0x2A2A31, 0x52525B, 0xE4E4E7),
    )

    val all: List<BorealisTheme> = classic + lighting

    /** All the designs, whatever the look: the three lightings come first in the cinema look. */
    fun forSkin(skin: String): List<BorealisTheme> = if (skin == SKIN_CINEMA) lighting + classic else classic + lighting

    fun byId(id: String): BorealisTheme = all.firstOrNull { it.id == id } ?: all.first()

    internal fun contrast(a: Color, b: Color): Double {
        fun lum(c: Color): Double {
            fun f(v: Float) = v.toDouble().let { if (it <= 0.03928) it / 12.92 else Math.pow((it + 0.055) / 1.055, 2.4) }
            return 0.2126 * f(c.red) + 0.7152 * f(c.green) + 0.0722 * f(c.blue)
        }
        val (hi, lo) = listOf(lum(a), lum(b)).sortedDescending()
        return (hi + 0.05) / (lo + 0.05)
    }
}
