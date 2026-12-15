package com.borealis.tv.ui.settings

import com.borealis.tv.ui.shell.fadeEdges
import com.borealis.tv.ui.theme.glass
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.testTag
import com.borealis.tv.ui.theme.tvStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.borealis.tv.AppContainer
import com.borealis.tv.data.RefreshResult
import com.borealis.tv.model.Account
import com.borealis.tv.ui.shell.focusHighlight
import androidx.compose.ui.focus.focusRequester
import com.borealis.tv.ui.theme.BorealisTheme
import com.borealis.tv.ui.theme.LocalTheme
import com.borealis.tv.ui.theme.Themes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.DateFormat
import java.util.Date

/** Réglages: refresh the playlist (favourites and preferences stay), add or switch lists, choose a design, reset the Films / Séries filters. */
@Composable
fun SettingsScreen(accountId: Long, c: AppContainer, onAddList: () -> Unit) {
    val t = LocalTheme.current
    val scope = rememberCoroutineScope()
    val themeId by c.settings.themeId.collectAsState()
    val fontId by c.settings.fontId.collectAsState()
    val refreshMode by c.settings.refreshMode.collectAsState()
    val homeStyle by c.settings.homeStyle.collectAsState()
    val skin by c.settings.skin.collectAsState()
    val menuStyle by c.settings.menuStyle.collectAsState()
    val tileStyle by c.settings.tileStyle.collectAsState()
    val liveStyle by c.settings.liveStyle.collectAsState()
    var showAccount by remember { mutableStateOf(false) }
    if (showAccount) { AccountScreen(accountId, c) { showAccount = false }; return }
    var showSubsPhone by remember { mutableStateOf(false) }
    val appCtx = androidx.compose.ui.platform.LocalContext.current
    if (showSubsPhone) {
        com.borealis.tv.ui.login.PhoneEntryPanel(
            onCredentials = { _, _, _ -> }, onBack = { showSubsPhone = false },
            onSubtitles = { k, u, p -> com.ipvio.stream.SubSearch.save(appCtx, k, u, p); showSubsPhone = false },
        )
        return
    }
    var refreshing by remember { mutableStateOf(false) }
    var refreshMsg by remember { mutableStateOf<String?>(null) }
    var filtersMsg by remember { mutableStateOf<String?>(null) }
    var switchOpen by remember { mutableStateOf(false) }
    val accounts by produceState<List<Account>>(emptyList(), accountId, switchOpen) { value = withContext(Dispatchers.IO) { c.user.accounts() } }
    val last by produceState(0L, accountId, refreshMsg) { value = withContext(Dispatchers.IO) { c.user.lastRefresh(accountId) } }

    fun refresh() {
        if (refreshing) return // a second press never starts a second download
        refreshing = true; refreshMsg = null
        // appScope, not this screen's scope: leaving Réglages must not cancel the download
        c.appScope.launch {
            val r = withContext(Dispatchers.IO) {
                val a = c.user.account(accountId); val p = c.vault.get(accountId)
                if (a == null || p == null) RefreshResult.Failed("compte introuvable") else c.catalog.refresh(a, p, onProgress = { msg -> refreshMsg = msg })
            }
            refreshMsg = when (r) {
                is RefreshResult.Done -> "Liste actualisée (${r.live} chaînes, ${r.movies} films, ${r.series} séries). Favoris et préférences conservés."
                is RefreshResult.Failed -> "Échec : ${r.message}. Ta liste actuelle est intacte."
            }
            refreshing = false
        }
    }

    // Opening Réglages lands on the first line, at the top of the page
    val first = remember { androidx.compose.ui.focus.FocusRequester() }
    androidx.compose.runtime.LaunchedEffect(Unit) { runCatching { first.requestFocus() } }

    LazyColumn(
        Modifier.fillMaxSize().testTag("settings").fadeEdges(), contentPadding = PaddingValues(start = 28.dp, end = 28.dp, top = 28.dp, bottom = 40.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item { com.borealis.tv.ui.common.PageTitle("Réglages", Modifier.padding(bottom = 8.dp)) }
        item {
            androidx.compose.foundation.layout.Box(Modifier.focusRequester(first)) {
            Row2(
                if (refreshing) "Actualisation en cours…" else "Actualiser la playlist",
                refreshMsg ?: if (last > 0) "Dernière mise à jour : " + DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(last)) + ". Tes favoris et préférences sont conservés." else "Jamais actualisée",
            ) { refresh() }
            }
        }
        item { Row2("Mon abonnement", "Date d'expiration, écrans utilisés, test de la connexion") { showAccount = true } }
        item { Section("Style d'interface") }
        item { Choices(listOf("cinema" to "Projection", "editorial" to "Éditorial", "glass" to "Classique (verre)"), skin) { c.settings.setSkin(it) } }
        item { Section("Style des tuiles de l'accueil") }
        item { Choices(listOf("wide" to "B · Affiche agrandie", "expand" to "1 · Cartes qui s'ouvrent", "elastic" to "2 · Galerie élastique", "hand" to "6 · Éventail", "netflix" to "7 · Top Netflix", "arc" to "A · Arc de projection", "plain" to "Classique"), tileStyle) { c.settings.setTileStyle(it) } }
        item { Section("Style de la TV en direct") }
        item { Choices(listOf("stage" to "Scène", "classic" to "Liste (ancien)", "banner" to "Bandeau de catégories"), liveStyle) { c.settings.setLiveStyle(it) } }
        item { Section("Menu (style Projection)") }
        item { Choices(listOf("top" to "En haut", "side" to "Latéral"), menuStyle) { c.settings.setMenuStyle(it) } }
        item { Section("Écran d'accueil") }
        item { Choices(listOf("projection" to "Projection", "editorial" to "Éditorial", "carousel" to "Carrousel 3D", "billboard" to "Affiche et rails", "gallery" to "Galerie", "showpiece" to "Vitrine", "lounge" to "Salon"), homeStyle) { c.settings.setHomeStyle(it) } }
        item { Section("Actualisation automatique de la liste") }
        item {
            Choices(listOf("manual" to "Manuelle", "open" to "À chaque ouverture", "daily" to "Chaque jour", "weekly" to "Chaque semaine"), refreshMode) { c.settings.setRefreshMode(it) }
        }
        item { Row2("Ajouter une liste", "Identifiants Xtream, à la télécommande ou depuis le téléphone") { onAddList() } }
        if (accounts.size > 1) {
            item { Row2("Changer de liste", "Liste active : " + (accounts.firstOrNull { it.id == accountId }?.name ?: "?")) { switchOpen = !switchOpen } }
            if (switchOpen) items(accounts, key = { it.id }) { a ->
                Row2((if (a.id == accountId) "✓  " else "     ") + a.name, a.user, indent = true) { c.settings.setActive(a.id); switchOpen = false }
            }
        }
        item { Section("Police d'écriture") }
        item {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(14.dp), contentPadding = PaddingValues(vertical = 10.dp, horizontal = 10.dp), modifier = Modifier.testTag("fonts")) {
                items(com.borealis.tv.ui.theme.Fonts.sets, key = { it.id }) { f -> FontCard(f, f.id == fontId) { c.settings.setFont(f.id) } }
            }
        }
        item { Section("Design") }
        item {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(14.dp), contentPadding = PaddingValues(vertical = 10.dp, horizontal = 10.dp), modifier = Modifier.testTag("themes")) {
                items(Themes.forSkin(skin), key = { it.id }) { th -> ThemeCard(th, th.id == Themes.byId(themeId).id) { c.settings.setTheme(th.id) } }
            }
        }
        item { Section("Films et Séries") }
        item {
            Row2("Réinitialiser les filtres", filtersMsg ?: "Tu pourras choisir à nouveau tes catégories") {
                scope.launch { withContext(Dispatchers.IO) { c.user.resetFilters(accountId) }; filtersMsg = "Filtres réinitialisés" }
            }
        }
        item { Section("Sous-titres en ligne") }
        item { OnlineSubsFields { showSubsPhone = true } }
        item { Section("À propos") }
        item {
            Column(Modifier.padding(start = 4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                BasicText("Osti IPTV " + com.borealis.tv.BuildConfig.VERSION_NAME, style = tvStyle(color = t.text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold))
                BasicText("Logiciel libre sous licence GPL-3.0, d'après IPVIO Stream (Emrodev). Aucun contenu fourni : lecteur pour tes propres listes.", style = tvStyle(color = t.textDim, fontSize = 11.sp))
            }
        }
    }
}

@Composable
private fun Section(title: String) {
    val t = LocalTheme.current
    BasicText(title.uppercase(), style = tvStyle(color = t.accent, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp), modifier = Modifier.padding(top = 16.dp, start = 4.dp))
}

@Composable
private fun Row2(title: String, subtitle: String, indent: Boolean = false, onClick: () -> Unit) {
    val t = LocalTheme.current
    val shape = RoundedCornerShape(14.dp)
    Column(
        Modifier.fillMaxWidth().padding(start = if (indent) 28.dp else 0.dp).focusHighlight(shape, 1.015f).glass(shape)
            .clickable(onClick = onClick).padding(horizontal = 18.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        BasicText(title, style = tvStyle(color = t.text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold))
        BasicText(subtitle, style = tvStyle(color = t.textDim, fontSize = 9.sp), maxLines = 2)
    }
}

/** A few answers side by side, the current one filled. */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun Choices(options: List<Pair<String, String>>, current: String, onPick: (String) -> Unit) {
    // long lists wrap onto a second line: nothing is cut at the edge of the screen
    androidx.compose.foundation.layout.FlowRow(Modifier.fillMaxWidth().padding(vertical = 8.dp, horizontal = 8.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        options.forEach { (id, label) ->
            com.borealis.tv.ui.common.Pill(label, Modifier.testTag("choice_$id"), selected = id == current) { onPick(id) }
        }
    }
}

/** A writing style shown in itself: Latin and Arabic side by side. */
@Composable
private fun FontCard(f: com.borealis.tv.ui.theme.FontSet, selected: Boolean, onClick: () -> Unit) {
    val t = LocalTheme.current
    val shape = RoundedCornerShape(16.dp)
    val faces = remember(f.id) { com.borealis.tv.ui.theme.Fonts.faces(f.id) }
    Column(
        Modifier.width(170.dp).testTag("font_" + f.id).focusHighlight(shape, 1.06f).glass(shape, strong = selected).clickable(onClick = onClick).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        BasicText("Aa  أبجد", maxLines = 1, style = androidx.compose.ui.text.TextStyle(color = t.text, fontSize = (19 * f.scale).sp, fontFamily = faces.medium))
        BasicText("Osti · قناة مباشرة", maxLines = 1, style = androidx.compose.ui.text.TextStyle(color = t.textDim, fontSize = (11 * f.scale).sp, fontFamily = faces.regular))
        Row(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            BasicText(f.name, maxLines = 1, style = tvStyle(color = t.text, fontSize = 11.sp, fontWeight = FontWeight.SemiBold))
            if (selected) BasicText("✓", style = tvStyle(color = t.accent, fontSize = 12.sp, fontWeight = FontWeight.Bold))
        }
    }
}

/** A design preview in its own colours: ground, surface, colour 1 and colour 2. */
@Composable
private fun ThemeCard(th: BorealisTheme, selected: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(16.dp)
    Column(
        Modifier.width(170.dp).testTag("theme_" + th.id).focusHighlight(shape, 1.06f).clip(shape).background(th.bgDark).clickable(onClick = onClick).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Canvas(Modifier.fillMaxWidth().size(width = 146.dp, height = 56.dp)) {
            val w = size.width; val h = size.height; val r = CornerRadius(10.dp.toPx())
            drawRoundRect(th.surface, Offset.Zero, Size(w, h), r)
            drawRoundRect(th.surfaceFocused, Offset(w * 0.06f, h * 0.18f), Size(w * 0.5f, h * 0.28f), CornerRadius(6.dp.toPx()))
            drawRoundRect(th.fill, Offset(w * 0.06f, h * 0.58f), Size(w * 0.42f, h * 0.26f), CornerRadius(6.dp.toPx()))
            drawCircle(th.accent, h * 0.2f, Offset(w * 0.8f, h * 0.5f))
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            BasicText(th.name, style = tvStyle(color = th.text, fontSize = 12.sp, fontWeight = FontWeight.SemiBold), maxLines = 1)
            if (selected) BasicText("✓", style = tvStyle(color = th.accent, fontSize = 12.sp, fontWeight = FontWeight.Bold))
        }
    }
}


/** The key and the account of OpenSubtitles, for the subtitles (Arabic, French) searched online when a stream has none of its own. */
@Composable
private fun OnlineSubsFields(onPhone: () -> Unit) {
    val t = LocalTheme.current
    val ctx = androidx.compose.ui.platform.LocalContext.current
    var key by remember { mutableStateOf(com.ipvio.stream.SubSearch.apiKey(ctx)) }
    var user by remember { mutableStateOf(com.ipvio.stream.SubSearch.user(ctx)) }
    var pass by remember { mutableStateOf(com.ipvio.stream.SubSearch.password(ctx)) }
    fun store() = com.ipvio.stream.SubSearch.save(ctx, key, user, pass)
    Column(Modifier.padding(start = 4.dp).width(520.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        BasicText(
            "Sert seulement quand le flux n'a pas de sous-titres arabes ou français. Clé API, identifiant et mot de passe de ton compte opensubtitles.com (gratuit). Seul le titre du film est envoyé.",
            style = tvStyle(color = t.textDim, fontSize = 9.sp),
        )
        Row2("Saisir depuis le téléphone", "Un QR code à scanner : tu colles la clé, l'identifiant et le mot de passe avec le clavier du téléphone") { onPhone() }
        com.borealis.tv.ui.shell.TvTextField(key, { key = it; store() }, hint = "Clé API OpenSubtitles", ime = androidx.compose.ui.text.input.ImeAction.Next)
        com.borealis.tv.ui.shell.TvTextField(user, { user = it; store() }, hint = "Identifiant", ime = androidx.compose.ui.text.input.ImeAction.Next)
        com.borealis.tv.ui.shell.TvTextField(pass, { pass = it; store() }, hint = "Mot de passe", password = true)
    }
}
