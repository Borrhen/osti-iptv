package com.borealis.tv.ui.common

import com.borealis.tv.ui.theme.glass
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import com.borealis.tv.ui.theme.tvStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.borealis.tv.model.Channel
import com.borealis.tv.ui.shell.focusHighlight
import com.borealis.tv.ui.theme.LocalTheme

/**
 * One line of the channel list: logo, name, and the favourite star at the right end. The initial is always drawn under the
 * logo, so a missing or failing logo still looks intentional. [previewing]: this channel is the one playing on the right.
 */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun ChannelTile(channel: Channel, modifier: Modifier = Modifier, favorite: Boolean = false, previewing: Boolean = false, compact: Boolean = false, onLongClick: () -> Unit = {}, onClick: () -> Unit) {
    val t = LocalTheme.current
    val shape = RoundedCornerShape(if (compact) 11.dp else 14.dp)
    Row(
        modifier.fillMaxWidth().height(if (compact) 36.dp else 50.dp).testTag("channel_tile").focusHighlight(shape, 1.03f).glass(shape, strong = previewing)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick).padding(horizontal = 7.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp),
    ) {
        // Just the channel's own picture, no frame behind it. An initial only when there is none (or it will not load).
        Box(Modifier.size(if (compact) 34.dp else 50.dp, if (compact) 26.dp else 38.dp), contentAlignment = Alignment.Center) {
            var broken by remember(channel.logo) { mutableStateOf(false) }
            if (channel.logo == null || broken) {
                BasicText(
                    channel.name.trim().firstOrNull()?.uppercase() ?: "?",
                    style = tvStyle(color = t.textDim, fontSize = if (compact) 13.sp else 20.sp, fontWeight = FontWeight.Bold),
                    modifier = Modifier.testTag("logo_placeholder"),
                )
            } else {
                AsyncImage(
                    model = ImageRequest.Builder(LocalContext.current).data(channel.logo).size(256, 184).allowRgb565(false).build(),
                    contentDescription = null, contentScale = ContentScale.Fit, filterQuality = FilterQuality.High,
                    onError = { broken = true }, modifier = Modifier.fillMaxSize(),
                )
            }
        }
        BasicText(
            channel.name, maxLines = if (compact) 1 else 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
            style = tvStyle(color = if (previewing) t.accent else t.text, fontSize = if (compact) 9.sp else 13.sp, fontWeight = if (previewing) FontWeight.SemiBold else FontWeight.Normal),
        )
        FavBadge(size = if (compact) 15.dp else 22.dp, on = favorite)
    }
}

/** A channel on the ribbon: its number, its picture, its name; a gold foot under the one playing. */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun RibbonCard(channel: Channel, number: Int, modifier: Modifier = Modifier, favorite: Boolean = false, previewing: Boolean = false, onLongClick: () -> Unit = {}, onClick: () -> Unit) {
    val t = LocalTheme.current
    val shape = RoundedCornerShape(12.dp)
    Box(
        modifier.width(124.dp).height(90.dp).testTag("channel_tile").focusHighlight(shape, 1.07f).glass(shape, strong = previewing).clip(shape)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick),
    ) {
        BasicText("$number", style = tvStyle(color = if (previewing) t.accent else t.textDim, fontSize = 9.sp, fontWeight = FontWeight.Bold), modifier = Modifier.align(Alignment.TopStart).padding(start = 9.dp, top = 6.dp))
        Box(Modifier.align(Alignment.Center).width(70.dp).height(40.dp), contentAlignment = Alignment.Center) {
            var broken by remember(channel.logo) { mutableStateOf(false) }
            if (channel.logo == null || broken) BasicText(channel.name.trim().firstOrNull()?.uppercase() ?: "?", style = tvStyle(color = t.textDim, fontSize = 20.sp, fontWeight = FontWeight.Bold))
            else AsyncImage(
                model = ImageRequest.Builder(LocalContext.current).data(channel.logo).size(256, 184).allowRgb565(false).build(),
                contentDescription = null, contentScale = ContentScale.Fit, filterQuality = FilterQuality.High, onError = { broken = true }, modifier = Modifier.fillMaxSize(),
            )
        }
        BasicText(
            channel.name, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.align(Alignment.BottomCenter).padding(horizontal = 6.dp, vertical = 7.dp),
            style = tvStyle(color = if (previewing) t.accent else t.text, fontSize = 8.sp, fontWeight = if (previewing) FontWeight.Bold else FontWeight.Normal),
        )
        FavBadge(Modifier.align(Alignment.TopEnd).padding(4.dp), size = 14.dp, on = favorite)
        if (previewing) Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(3.dp).background(t.accent))
    }
}
