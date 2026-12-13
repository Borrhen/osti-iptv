package com.borealis.tv.ui.vod

import com.borealis.tv.ui.shell.fadeEdges
import com.borealis.tv.ui.theme.glass
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.width
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import com.borealis.tv.ui.theme.tvStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.borealis.tv.model.Category
import com.borealis.tv.model.Kind
import com.borealis.tv.ui.login.Button
import com.borealis.tv.ui.shell.focusHighlight
import com.borealis.tv.ui.theme.LocalTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Choose the categories to show. Done once; afterwards the section opens straight on them. */
@Composable
fun CategoryFilter(kind: Kind, accountId: Long, services: VodServices, onSaved: (Set<String>) -> Unit) {
    val t = LocalTheme.current
    val scope = rememberCoroutineScope()
    val categories by produceState<List<Category>?>(null, accountId, kind) {
        value = withContext(Dispatchers.IO) { services.catalog.categories(accountId, kind) }
    }
    var checked by remember { mutableStateOf<Set<String>>(emptySet()) }
    LaunchedEffect(accountId, kind) { checked = withContext(Dispatchers.IO) { services.user.filter(accountId, kind) }.orEmpty() }
    val first = remember { FocusRequester() }
    val valid = remember { FocusRequester() }
    fun save() {
        val chosen = checked
        scope.launch { withContext(Dispatchers.IO) { services.user.setFilter(accountId, kind, chosen) }; onSaved(chosen) }
    }
    BackHandler(enabled = checked.isNotEmpty()) { save() }
    val cats = categories
    LaunchedEffect(cats?.size) { if (!cats.isNullOrEmpty()) runCatching { first.requestFocus() } }

    Column(Modifier.fillMaxSize().padding(start = 28.dp, end = 28.dp, top = 28.dp, bottom = 20.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        com.borealis.tv.ui.common.PageTitle(if (kind == Kind.MOVIE) "Films" else "Séries")
        BasicText("Choisis tes catégories", style = tvStyle(color = t.accent, fontSize = 14.sp, fontWeight = FontWeight.SemiBold))
        BasicText("Tu ne le fais qu'une fois. Tu pourras le modifier avec « Modifier le filtre ».", style = tvStyle(color = t.textDim, fontSize = 9.sp))
        if (cats != null && cats.isEmpty()) {
            BasicText("Aucune catégorie sur ce serveur", style = tvStyle(color = t.textDim, fontSize = 10.sp), modifier = Modifier.padding(top = 24.dp))
        }
        // The actions stay in a fixed column: "Right" from any category reaches "Valider", however far down the list is
        Row(Modifier.weight(1f).fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
            LazyColumn(Modifier.weight(1f).fillMaxHeight().focusRestorer().testTag("filter_list").fadeEdges(), verticalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 10.dp, bottom = 16.dp)) {
                items(cats.orEmpty(), key = { it.id }) { c ->
                    val on = c.id in checked
                    val shape = RoundedCornerShape(12.dp)
                    Row(
                        Modifier.fillMaxWidth()
                            .then(if (c.id == cats?.firstOrNull()?.id) Modifier.focusRequester(first) else Modifier)
                            .focusProperties { right = valid }
                            .focusHighlight(shape, 1.02f).then(if (on) Modifier.glass(shape) else Modifier.clip(shape))
                            .clickable { checked = if (on) checked - c.id else checked + c.id }.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        CheckBox(on)
                        BasicText(c.name, style = tvStyle(color = if (on) t.text else t.textDim, fontSize = 10.sp, fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal))
                    }
                }
            }
            Column(Modifier.width(250.dp).padding(horizontal = 12.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(Modifier.focusRequester(valid).focusGroup()) { Button("Valider (${checked.size})", primary = true) { save() } }
                Button("Tout sélectionner", primary = false) { checked = cats.orEmpty().map { it.id }.toSet() }
                Button("Aucun", primary = false) { checked = emptySet() }
                BasicText("Droite : aller à Valider\nRetour : valider et fermer", style = tvStyle(color = t.textDim, fontSize = 8.sp))
            }
        }
    }
}

@Composable
private fun CheckBox(on: Boolean) {
    val t = LocalTheme.current
    Canvas(Modifier.size(24.dp).testTag(if (on) "checked" else "unchecked")) {
        val s = size.minDimension
        if (on) {
            drawRoundRect(t.fill, Offset.Zero, Size(s, s), CornerRadius(s * 0.25f))
            drawLine(t.onFill, Offset(s * 0.22f, s * 0.52f), Offset(s * 0.42f, s * 0.72f), s * 0.12f)
            drawLine(t.onFill, Offset(s * 0.42f, s * 0.72f), Offset(s * 0.78f, s * 0.3f), s * 0.12f)
        } else {
            drawRoundRect(t.textDim, Offset(s * 0.05f, s * 0.05f), Size(s * 0.9f, s * 0.9f), CornerRadius(s * 0.25f), style = Stroke(s * 0.09f))
        }
    }
}
