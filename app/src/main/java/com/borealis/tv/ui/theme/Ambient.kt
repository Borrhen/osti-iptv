package com.borealis.tv.ui.theme

import android.content.Context
import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import coil.imageLoader
import coil.request.ImageRequest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private val seen = HashMap<String, Color>()

/**
 * The colour a poster gives off: its most vivid colour, taken from a tiny copy of it (the picture is already in the cache because it
 * is on screen). A title with no picture gets a colour of its own from its number, so the room never goes grey.
 */
suspend fun dominantColor(context: Context, url: String?, id: Int): Color {
    val fallback = Color.hsv(((id * 47) % 360).toFloat(), 0.55f, 0.85f)
    if (url.isNullOrBlank()) return fallback
    seen[url]?.let { return it }
    val found = withContext(Dispatchers.Default) {
        runCatching {
            val result = context.imageLoader.execute(ImageRequest.Builder(context).data(url).size(24, 36).allowHardware(false).build())
            val bmp: Bitmap = (result.drawable as? BitmapDrawable)?.bitmap ?: return@runCatching null
            var best = 0f; var pick = 0
            val px = IntArray(bmp.width * bmp.height).also { bmp.getPixels(it, 0, bmp.width, 0, 0, bmp.width, bmp.height) }
            for (p in px) {
                val hsv = FloatArray(3); android.graphics.Color.colorToHSV(p, hsv)
                val score = hsv[1] * hsv[2]
                if (score > best) { best = score; pick = p }
            }
            if (best < 0.08f) null else Color(pick)
        }.getOrNull()
    } ?: fallback
    seen[url] = found
    return found
}
