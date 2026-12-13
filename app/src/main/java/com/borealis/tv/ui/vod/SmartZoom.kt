package com.borealis.tv.ui.vod

import android.content.Context
import android.graphics.Bitmap
import android.graphics.PointF
import android.graphics.drawable.BitmapDrawable
import android.media.FaceDetector
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import coil.compose.AsyncImage
import coil.imageLoader
import coil.request.ImageRequest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.abs

/** Height of the poster the frame of the opened tile can show. */
private const val SEEN = 0.62f
private const val UPPER = 0.08f // where to start when nothing is known
private val tops = android.util.LruCache<String, Float>(160)

/**
 * The picture of the opened tile, still: the part of the poster that is shown is chosen to keep the face when one is found,
 * with as much of the lettering as fits around it; without a face, the busiest part. Worked out on the TV itself.
 */
@Composable
fun SmartPoster(url: String, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    // nothing is drawn until the framing is known, so the picture never jumps
    val top by produceState(tops.get(url), url) { value = runCatching { topOf(context, url) }.getOrDefault(UPPER) }
    val from = top ?: return
    AsyncImage(
        model = ImageRequest.Builder(context).data(url).size(640, 960).build(), contentDescription = null,
        contentScale = ContentScale.Crop, alignment = BiasAlignment(0f, (2f * from / (1f - SEEN) - 1f).coerceIn(-1f, 1f)), modifier = modifier,
    )
}

/** Works the framing out ahead of time, for the neighbours of the opened tile. */
suspend fun prepareSmartPoster(context: Context, url: String) { runCatching { topOf(context, url) } }

private suspend fun topOf(context: Context, url: String): Float {
    tops.get(url)?.let { return it }
    val answer = context.imageLoader.execute(ImageRequest.Builder(context).data(url).size(240, 360).allowHardware(false).build())
    val picture = (answer.drawable as? BitmapDrawable)?.bitmap ?: return UPPER
    return withContext(Dispatchers.Default) { findTop(picture) }.also { tops.put(url, it) }
}

/** The top of the shown part, as a share of the poster's height. */
private fun findTop(src: Bitmap): Float {
    val w = src.width and 1.inv(); val h = src.height // the face finder wants an even width
    if (w < 16 || h < 16) return UPPER
    val rgb = Bitmap.createBitmap(src, 0, 0, w, h).copy(Bitmap.Config.RGB_565, false)
    val faces = arrayOfNulls<FaceDetector.Face>(5)
    val found = FaceDetector(w, h, faces.size).findFaces(rgb, faces)
    val face = faces.take(found).filterNotNull().filter { it.confidence() >= FaceDetector.Face.CONFIDENCE_THRESHOLD }.maxByOrNull { it.eyesDistance() }
    // Detail of each line of the picture: lettering and figures stand out
    val cols = 32; val rows = 48
    val small = Bitmap.createScaledBitmap(src, cols, rows, true)
    fun luma(x: Int, y: Int) = small.getPixel(x, y).let { ((it shr 16 and 0xFF) * 3 + (it shr 8 and 0xFF) * 6 + (it and 0xFF)) / 10 }
    val detail = IntArray(rows) { y -> (1 until cols).sumOf { x -> abs(luma(x, y) - luma(x - 1, y)) } }
    val band = (rows * SEEN).toInt()
    var choices = 0..rows - band
    if (face != null) {
        // the whole head stays in: from well above the eyes to the chin
        val eyes = PointF().also(face::getMidPoint)
        val head = ((eyes.y - face.eyesDistance() * 1.3f) / h * rows).toInt()
        val chin = ((eyes.y + face.eyesDistance() * 1.6f) / h * rows).toInt()
        val low = (chin - band).coerceIn(0, rows - band); val high = head.coerceIn(0, rows - band)
        choices = if (low <= high) low..high else high..high
    }
    val best = choices.maxByOrNull { from -> (from until from + band).sumOf { detail[it] } } ?: return UPPER
    return best.toFloat() / rows
}
