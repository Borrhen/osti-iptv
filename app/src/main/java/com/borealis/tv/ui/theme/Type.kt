package com.borealis.tv.ui.theme

import android.content.res.Resources
import android.os.Build
import android.os.StrictMode
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.borealis.tv.R

import android.graphics.Typeface
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp

/**
 * A style of writing: one Latin font and the Arabic font that goes with it. [scale] evens out fonts that look small.
 * All shipped with the app, SIL Open Font License.
 */
class FontSet(
    val id: String, val name: String, val latin: Int, val arabic: Int, val arabicMedium: Int = arabic, val arabicBold: Int = arabic, val scale: Float = 1f,
    /** Titles in another face and weight (the projection style: heavy and tight). */
    val displayLatin: Int? = null, val displayWeight: Int = 300, val tracking: Float = -0.5f,
)

/** The four weights of one [FontSet]. Each typeface holds both scripts: an Arabic channel name uses the Arabic font by itself. */
class Faces(val light: FontFamily, val regular: FontFamily, val medium: FontFamily, val strong: FontFamily, val scale: Float, val display: FontFamily = light, val tracking: Float = -0.5f, val heavy: FontFamily = strong)

/** The fonts on screen. [use] changes them everywhere at once (texts read [now] while drawing). System fonts before Android 10. */
object Fonts {
    val sets = listOf(
        FontSet("moderne", "Moderne", R.font.outfit, R.font.tajawal, R.font.tajawal_medium, R.font.tajawal_bold),
        FontSet("epuree", "Épurée", R.font.inter, R.font.cairo, scale = 0.96f),
        FontSet("prestige", "Prestige", R.font.cormorant, R.font.amiri, scale = 1.14f),
        FontSet("cairo", "Cairo", R.font.cairo, R.font.cairo, scale = 0.98f),
        FontSet("magazine", "Magazine", R.font.playfair, R.font.elmessiri, scale = 1.0f),
        FontSet("royale", "Royale", R.font.cinzel, R.font.arefruqaa, R.font.arefruqaa, R.font.arefruqaa_bold, scale = 0.94f),
        FontSet("andalouse", "Andalouse", R.font.marcellus, R.font.reemkufi, scale = 1.02f),
    )

    private fun system(name: String) = FontFamily(Typeface.create(name, Typeface.NORMAL))
    private val fallback = Faces(system("sans-serif-light"), system("sans-serif"), system("sans-serif-medium"), system("sans-serif-medium"), 1f)
    private val built = HashMap<String, Faces>()
    private var resources: Resources? = null
    var now by mutableStateOf(fallback); private set
    /** Text size factor: the cinema look reads from three metres and draws everything larger. */
    var boost by mutableStateOf(1f)

    val regular: FontFamily get() = now.regular

    fun init(res: Resources) { resources = res; use("moderne") }

    fun use(id: String) { now = faces(id) }

    /** The typefaces of a style, built once (a few small files read from the app itself). */
    fun faces(id: String): Faces {
        val set = sets.firstOrNull { it.id == id } ?: sets.first()
        built[set.id]?.let { return it }
        val res = resources ?: return fallback
        if (Build.VERSION.SDK_INT < 29) return fallback
        val policy = StrictMode.allowThreadDiskReads()
        return try {
            fun family(weight: Int, arabic: Int, latin: Int = set.latin): FontFamily {
                fun font(id: Int) = android.graphics.fonts.Font.Builder(res, id).setFontVariationSettings("'wght' $weight").build()
                return FontFamily(
                    Typeface.CustomFallbackBuilder(android.graphics.fonts.FontFamily.Builder(font(latin)).build())
                        .addCustomFallback(android.graphics.fonts.FontFamily.Builder(font(arabic)).build())
                        .setSystemFallback("sans-serif").build(),
                )
            }
            Faces(family(300, set.arabic), family(400, set.arabic), family(500, set.arabicMedium), family(600, set.arabicBold), set.scale,
                display = if (set.displayLatin != null) family(set.displayWeight, set.arabicBold, set.displayLatin) else family(300, set.arabic), tracking = set.tracking, heavy = family(800, set.arabicBold)).also { built[set.id] = it }
        } catch (e: Exception) {
            fallback
        } finally {
            StrictMode.setThreadPolicy(policy)
        }
    }
}

/** The one text style factory of the app. The weight picks the typeface: >= 30 sp is a title (Light, tight), bold/semibold below is Medium. */
fun tvStyle(
    color: Color = Color.Unspecified,
    fontSize: TextUnit = TextUnit.Unspecified,
    fontWeight: FontWeight? = null,
    letterSpacing: TextUnit = TextUnit.Unspecified,
    brush: Brush? = null,
    medium: Boolean = false, // force the Medium typeface even for a title (used by the wordmark)
    heavy: Boolean = false, // the heaviest weight (the name in the menu)
): TextStyle {
    val title = fontSize != TextUnit.Unspecified && fontSize.value >= 30f
    val strong = fontWeight == FontWeight.Bold || fontWeight == FontWeight.SemiBold
    val faces = Fonts.now
    val family = when { heavy -> faces.heavy; medium -> faces.medium; title -> faces.display; strong -> faces.strong; else -> faces.regular }
    val size = if (fontSize == TextUnit.Unspecified) fontSize else (fontSize.value * faces.scale * 0.92f * Fonts.boost).sp // read from a sofa, but more of each name fits
    val spacing = if (letterSpacing != TextUnit.Unspecified) letterSpacing else if (title) faces.tracking.sp else TextUnit.Unspecified
    return if (brush != null) TextStyle(brush = brush, fontSize = size, fontFamily = family, fontWeight = FontWeight.Normal, letterSpacing = spacing)
    else TextStyle(color = color, fontSize = size, fontFamily = family, fontWeight = FontWeight.Normal, letterSpacing = spacing)
}
