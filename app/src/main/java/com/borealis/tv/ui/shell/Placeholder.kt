package com.borealis.tv.ui.shell

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.borealis.tv.ui.theme.tvStyle
import androidx.compose.ui.unit.sp
import com.borealis.tv.ui.theme.LocalTheme

/** Temporary body of a section until its real screen exists. */
@Composable
fun SectionPlaceholder(title: String) {
    val t = LocalTheme.current
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        BasicText(title, style = tvStyle(color = t.textDim, fontSize = 28.sp))
    }
}
