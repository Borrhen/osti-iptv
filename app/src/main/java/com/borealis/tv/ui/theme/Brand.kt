package com.borealis.tv.ui.theme

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.borealis.tv.R

@Composable
fun AppEmblem(size: Dp, modifier: Modifier = Modifier) {
    Image(painterResource(R.drawable.app_icon), null, modifier.size(size))
}

/** "Osti IPTV": Osti in the theme gradient (Medium), IPTV in soft white (Light), wide tracking, a fading rule underneath. */
@Composable
fun Wordmark(modifier: Modifier = Modifier, fontSize: Float = 46f) {
    val t = LocalTheme.current
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(18.dp), verticalAlignment = Alignment.Bottom) {
            BasicText("Osti", style = tvStyle(brush = Brush.horizontalGradient(listOf(t.fill, t.accent)), fontSize = fontSize.sp, letterSpacing = 4.sp, medium = true))
            BasicText("IPTV", style = tvStyle(color = Color.White.copy(alpha = 0.92f), fontSize = fontSize.sp, letterSpacing = 4.sp))
        }
        Box(Modifier.width((fontSize * 4.6f).dp).height(2.dp).background(Brush.horizontalGradient(listOf(t.accent, Color.Transparent))))
    }
}
