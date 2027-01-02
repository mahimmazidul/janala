// Main Compose screens for phone and Android TV.
package net.janala.app.ui

import android.app.DownloadManager
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import coil.compose.AsyncImage
import androidx.compose.ui.platform.LocalContext
import android.content.Intent
import android.net.Uri
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch
import net.janala.app.data.AppContainer
import net.janala.app.data.Channel
import net.janala.app.data.MediaFile
import net.janala.app.data.Progress
import net.janala.app.data.Resolved
import net.janala.app.data.ServerEntry
import net.janala.app.data.WatchProgress
import net.janala.app.domain.I18n
import net.janala.app.domain.HOME_ROWS
import net.janala.app.domain.buildRows
import net.janala.app.domain.liveCatLabel
import net.janala.app.domain.searchTitles
import net.janala.app.domain.titleKey
import net.janala.app.player.PlayRequest

@Composable
private fun tr(container: AppContainer, key: String): String {
    val s by container.repo.settings.collectAsState()
    return I18n.t(key, s.lang == "bn")
}

@Composable
fun HomeScreen(
    container: AppContainer,
    onOpenTitle: (net.janala.app.data.Title) -> Unit,
    onPlay: (PlayRequest) -> Unit,
    onBrowse: () -> Unit,
) {
    val titles by container.repo.titles.collectAsState()
    val watch by container.repo.watch.collectAsState()
    val p by container.repo.progress.collectAsState()
    val s by container.repo.settings.collectAsState()
    val bn = s.lang == "bn"

    val heroScope = rememberCoroutineScope()
    var rows by remember { mutableStateOf(emptyMap<String, List<net.janala.app.data.Title>>()) }
    LaunchedEffect(titles, s.pinRows) {
        rows = withContext(Dispatchers.Default) { buildRows(titles, s.pinRows) }
    }
    val heroSpot = watch.firstOrNull { !it.isLive }
    val heroTitle = titles.firstOrNull()
    // Dynamic hero: rotate featured titles with real artwork every 6s (unless resuming a spot).
    val featured = remember(titles) {
        titles.filter { !it.poster.isNullOrBlank() || !it.meta?.backdrop.isNullOrBlank() }.take(5)
    }
    var heroIdx by remember { mutableStateOf(0) }
    LaunchedEffect(featured) {
        if (featured.size > 1) {
            while (true) {
                kotlinx.coroutines.delay(6_000)
                heroIdx = (heroIdx + 1) % featured.size
            }
        }
    }
    val heroDisplay = if (heroSpot != null) {
        titles.firstOrNull { it.key == heroSpot.key }
    } else {
        featured.getOrNull(heroIdx % featured.size.coerceAtLeast(1)) ?: heroTitle
    }

    LazyColumn(modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
        item {
            Box(
                modifier = Modifier.fillMaxWidth().height(196.dp).padding(horizontal = 12.dp, vertical = 8.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(Brush.linearGradient(listOf(Color(0xFF3A1422), Color(0xFF151019)))),
            ) {
                val heroImg = heroDisplay?.meta?.backdrop ?: heroDisplay?.poster
                if (!heroImg.isNullOrBlank()) {
                    androidx.compose.animation.Crossfade(targetState = heroImg, label = "hero") { url ->
                        AsyncImage(model = url, contentDescription = null, contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize())
                    }
                }
                Box(Modifier.fillMaxWidth().height(196.dp).background(
                    Brush.verticalGradient(listOf(Color.Transparent, Color(0xFF07070A)))
                ))
                Column(Modifier.align(Alignment.BottomStart).padding(14.dp)) {
                    Text(if (heroSpot != null) tr(container, "continue") else tr(container, "trending"), color = Brand400, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Bold)
                    Text(heroSpot?.title ?: heroDisplay?.title ?: heroTitle?.title ?: tr(container, "onboardingTitle"),
                        style = MaterialTheme.typography.titleLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(heroSpot?.let { formatTime(it.positionMs) + " / " + formatTime(it.durationMs) } ?: tr(container, "discovering"),
                        style = MaterialTheme.typography.bodySmall)
                    Spacer(Modifier.height(8.dp))
                    Button(onClick = {
                        val spot = heroSpot
                        if (spot != null) {
                            val match = titles.firstOrNull { it.key == spot.key }
                            if (match != null) {
                                heroScope.launch {
                                    val src = container.repo.bestSource(match.sources)
                                    val res = src?.let { runCatching { container.repo.resolve(it) }.getOrNull() }
                                    val f = res?.files?.firstOrNull() ?: res?.episodes?.firstOrNull()?.files?.firstOrNull()
                                    if (f != null) onPlay(PlayRequest(spot.title, f.url, spot.positionMs, false, spot.key, f.subs))
                                    else onOpenTitle(match)
                                }
                            } else if (heroTitle != null) {
                                onOpenTitle(heroTitle)
                            }
                        } else if (heroDisplay != null) {
                            onOpenTitle(heroDisplay)
                        }
                    }, colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Color.Black)) {
                        Icon(Icons.Filled.PlayArrow, null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(tr(container, "play"), fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
        item { ProgressBar(p) }
        if (watch.isNotEmpty()) {
            item {
                PosterRow(tr(container, "continue"), watch.mapNotNull { w ->
                    titles.firstOrNull { titleKey(it.title, it.year, it.type) == titleKey(w.title, null, "movie") }
                }, onOpenTitle, action = tr(container, "seeAll"), onAction = onBrowse)
            }
        }
        items(rows.keys.toList()) { row ->
            PosterRow(if (bn && row in BN_ROWS) BN_ROWS[row]!! else row, rows[row].orEmpty(), onOpenTitle)
        }
    }
}

private val BN_ROWS = mapOf(
    "Continue Watching" to "চালিয়ে দেখুন", "Bangla" to "বাংলা", "Hindi" to "হিন্দি",
    "English" to "ইংরেজি", "Anime" to "অ্যানিমে", "Animation" to "অ্যানিমেশন",
    "Dual Audio" to "ডুয়াল অডিও", "4K" to "৪কে", "South Indian" to "সাউথ ইন্ডিয়ান",
    "Korean" to "কোরিয়ান", "Documentary" to "ডকুমেন্টারি", "Wrestling" to "রেসলিং",
    "Foreign" to "বিদেশি", "IMDb Top" to "IMDb টপ",
)

@Composable
fun SearchScreen(
    container: AppContainer,
    onOpenTitle: (net.janala.app.data.Title) -> Unit,
    onVoice: () -> Unit,
    externalQuery: String = "",
) {
    val titles by container.repo.titles.collectAsState()
    var query by remember { mutableStateOf(externalQuery) }
    LaunchedEffect(externalQuery) { if (externalQuery.isNotBlank()) query = externalQuery }
    Column(Modifier.fillMaxSize()) {
        OutlinedTextField(
            value = query, onValueChange = { query = it },
            placeholder = { Text(tr(container, "searchHint")) },
            leadingIcon = { Icon(Icons.Filled.Search, null) },
            trailingIcon = {
                IconButton(onClick = onVoice) { Icon(AppIcons.Mic, contentDescription = tr(container, "voice"), tint = Brand400) }
            },
            singleLine = true, modifier = Modifier.fillMaxWidth().padding(12.dp),
        )
        val quick = listOf("Bangla", "Dual Audio", "2025", "1080p", "Anime", "Hindi")
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(horizontal = 12.dp)) {
            quick.take(4).forEach { q -> FilterChip(selected = query == q, onClick = { query = q }, label = { Text(q, style = MaterialTheme.typography.bodySmall) }) }
        }
        var results by remember { mutableStateOf(emptyList<net.janala.app.data.Title>()) }
        LaunchedEffect(query, titles) {
            results = withContext(Dispatchers.Default) { searchTitles(titles, query, 160) }
        }
        LazyColumn(contentPadding = PaddingValues(bottom = 24.dp)) {
            items(results, key = { it.key }) { t ->
                Row(
                    modifier = Modifier.fillMaxWidth().clickable { onOpenTitle(t) }.padding(horizontal = 14.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    var thumbFailed by remember(t.key) { mutableStateOf(false) }
                    val thumb = t.poster ?: t.meta?.poster ?: t.posterCandidates.firstOrNull()
                    Box(Modifier.size(40.dp, 56.dp).clip(RoundedCornerShape(6.dp)).background(Ink800), contentAlignment = Alignment.Center) {
                        if (!thumb.isNullOrBlank() && !thumbFailed) {
                            AsyncImage(model = thumb, contentDescription = t.title, contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize(), onError = { thumbFailed = true })
                        } else {
                            Text(t.title.take(2).uppercase(), color = Brand400, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Bold)
                        }
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(t.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(listOfNotNull(t.year?.toString(), t.quality, "${t.sources.size} servers").joinToString(" · "),
                            style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
    }
}

@Composable
fun TitleScreen(
    container: AppContainer,
    key: String,
    onBack: () -> Unit,
    onPlay: (PlayRequest) -> Unit,
    onDownload: (MediaFile, String) -> Unit,
) {
    val titles by container.repo.titles.collectAsState()
    val t = titles.firstOrNull { it.key == key }
    val scope = rememberCoroutineScope()
    var resolved by remember { mutableStateOf<Resolved?>(null) }
    var chosen by remember { mutableStateOf<MediaFile?>(null) }
    val inList = key in container.repo.myList.collectAsState().value

    if (t == null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text("Loading…") }
        return
    }
    LaunchedEffect(key) {
        val source = container.repo.bestSource(t.sources)
        if (source != null) resolved = container.repo.resolve(source)
    }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 32.dp)) {
        item {
            Box(Modifier.fillMaxWidth().height(220.dp).background(
                Brush.linearGradient(listOf(Color(0xFF3A1422), Ink950))
            )) {
                val backdrop = t.meta?.backdrop ?: t.poster
                if (!backdrop.isNullOrBlank()) {
                    AsyncImage(model = backdrop, contentDescription = t.title, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Transparent, Ink950))))
                }
                IconButton(onClick = onBack, modifier = Modifier.padding(8.dp)) {
                    Icon(Icons.Filled.Close, contentDescription = "Back")
                }
                Column(Modifier.align(Alignment.BottomStart).padding(16.dp)) {
                    Text(t.title, style = MaterialTheme.typography.titleLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(listOfNotNull(t.year?.toString(), t.quality, "${t.sources.size} servers", t.meta?.overview).joinToString(" · "),
                        style = MaterialTheme.typography.bodySmall, maxLines = 3, overflow = TextOverflow.Ellipsis)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 10.dp)) {
                        Button(onClick = {
                            val f = chosen ?: resolved?.files?.firstOrNull() ?: resolved?.episodes?.firstOrNull()?.files?.firstOrNull()
                            if (f != null) onPlay(PlayRequest(t.title, f.url, 0, false, t.key, f.subs))
                        }) {
                            Icon(Icons.Filled.PlayArrow, null); Spacer(Modifier.width(4.dp)); Text(tr(container, "play"))
                        }
                        Button(onClick = { container.repo.toggleMyList(t.key) },
                            colors = ButtonDefaults.buttonColors(containerColor = Ink700)) {
                            Icon(Icons.Filled.Favorite, null, tint = if (inList) Brand400 else Color.White)
                        }
                    }
                }
            }
        }
        val trailerUrl = t.meta?.trailer
        if (!trailerUrl.isNullOrBlank()) {
            item {
                val ctx = LocalContext.current
                androidx.compose.material3.TextButton(onClick = {
                    runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(trailerUrl))) }
                }) { Text(tr(container, "trailer")) }
            }
        }
        item { SectionHeader(tr(container, "files")) }
        val files = resolved?.files.orEmpty() + resolved?.episodes?.flatMap { it.files }.orEmpty()
        if (files.isEmpty()) {
            item { Text(tr(container, "serverFail"), color = Muted, modifier = Modifier.padding(16.dp)) }
        }
        items(files) { f ->
            Card(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp)
                    .clickable {
                        chosen = f
                        onPlay(PlayRequest(t.title, f.url, 0, false, t.key, f.subs))
                    },
                colors = CardDefaults.cardColors(containerColor = Ink850),
            ) {
                Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(f.name.ifEmpty { t.title }, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(listOfNotNull(f.quality, f.format, if (f.size > 0) formatBytes(f.size) else null).joinToString(" · "),
                            style = MaterialTheme.typography.bodySmall)
                    }
                    IconButton(onClick = { onDownload(f, t.title) }) { Icon(AppIcons.Download, null) }
                }
            }
        }
        item { SectionHeader(tr(container, "servers")) }
        items(t.sources) { src ->
            val srv = container.repo.servers.collectAsState().value.firstOrNull { it.id == src.serverId }
            Text("${srv?.name ?: src.serverId} · ${src.quality ?: "HD"}",
                style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(horizontal = 16.dp, vertical = 5.dp))
        }
    }
}

@Composable
fun LiveScreen(
    container: AppContainer,
    onPlay: (PlayRequest) -> Unit,
) {
    val allChannels by container.repo.channels.collectAsState()
    val healthy by container.live.healthyIds.collectAsState()
    val groups = remember(allChannels, healthy) { container.live.groupedChannels() }
    val s by container.repo.settings.collectAsState()
    var cat by remember { mutableStateOf("") } // stable category id; "" = All (never a translated label)
    val allLabel = tr(container, "all")
    val effectiveCat = if (cat.isEmpty() || !groups.containsKey(cat)) "" else cat
    val cats = remember(groups) { listOf("") + groups.keys.sortedBy { net.janala.app.domain.liveCatRank(it) } }
    val channels = if (effectiveCat.isEmpty()) groups.values.flatten().distinctBy { it.id }
        else groups[effectiveCat].orEmpty()

    Column(Modifier.fillMaxSize()) {
        androidx.compose.foundation.lazy.LazyRow(
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            items(cats) { c ->
                FilterChip(selected = effectiveCat == c, onClick = { cat = c },
                    label = { Text(if (c.isEmpty()) allLabel else if (s.lang == "bn") liveCatLabel(c, true) else c, style = MaterialTheme.typography.bodySmall) })
            }
        }
        LazyColumn(contentPadding = PaddingValues(bottom = 24.dp)) {
            items(channels.distinctBy { it.id }, key = { it.id }) { ch ->
                Card(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp)
                        .clickable { onPlay(PlayRequest(ch.name, ch.url, 0, true, "live:${ch.id}")) },
                    colors = CardDefaults.cardColors(containerColor = Ink850),
                ) {
                    Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        var logoFailed by remember(ch.id) { mutableStateOf(false) }
                        Box(Modifier.size(38.dp).clip(RoundedCornerShape(8.dp)).background(Brand.copy(alpha = 0.25f)),
                            contentAlignment = Alignment.Center) {
                            if (!ch.logo.isNullOrBlank() && !logoFailed) {
                                AsyncImage(model = ch.logo, contentDescription = ch.name, contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize(), onError = { logoFailed = true })
                            } else {
                                Text(ch.name.take(2).uppercase(), fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(ch.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(ch.category.orEmpty(), style = MaterialTheme.typography.bodySmall)
                        }
                        Text(tr(container, "live"), color = BdGreen, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
    }
}

@Composable
fun ServersScreen(container: AppContainer) {
    val servers by container.repo.servers.collectAsState()
    val p by container.repo.progress.collectAsState()
    var url by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(value = url, onValueChange = { url = it },
                placeholder = { Text("http://10.x.x.x/") }, singleLine = true, modifier = Modifier.weight(1f))
            Spacer(Modifier.width(8.dp))
            Button(onClick = {
                scope.launch {
                    error = null
                    runCatching { container.repo.addServer(url) }.onFailure { error = it.message }
                    url = ""
                }
            }) { Text(tr(container, "addServer")) }
        }
        if (error != null) Text(error!!, color = Brand400, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 12.dp))
        ProgressBar(p)
        Row(Modifier.padding(horizontal = 12.dp, vertical = 4.dp)) {
            Button(onClick = { container.repo.scanAll(force = true) }) {
                Icon(Icons.Filled.Refresh, null); Spacer(Modifier.width(4.dp)); Text(tr(container, "scanning"))
            }
            Spacer(Modifier.width(8.dp))
            Button(onClick = { scope.launch { container.live.checkAll() } },
                colors = ButtonDefaults.buttonColors(containerColor = Ink700)) { Text("Check live channels") }
        }
        LazyColumn(contentPadding = PaddingValues(bottom = 24.dp)) {
            items(servers.sortedBy { it.name.lowercase() }, key = { it.id }) { s ->
                ServerRow(s, container)
            }
        }
    }
}

@Composable
private fun ServerRow(s: ServerEntry, container: AppContainer) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(s.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("${s.url} · ${s.kind.name.lowercase()}" + if (s.reachable) " · ${tr(container, "working")}" else "",
                style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        val favs = container.repo.settings.collectAsState().value.favServers
        IconButton(onClick = {
            container.repo.updateSettings { st ->
                st.copy(favServers = if (s.id in st.favServers) st.favServers - s.id else st.favServers + s.id)
            }
        }) { Icon(Icons.Filled.Favorite, "Favourite", tint = if (s.id in favs) Brand400 else Muted) }
        IconButton(onClick = { container.repo.removeServer(s.id) }) { Icon(Icons.Filled.Close, "Delete", tint = Brand400) }
        Switch(checked = s.enabled, onCheckedChange = { container.repo.setServerEnabled(s.id, it) })
    }
}

@Composable
fun LibraryScreen(container: AppContainer, mode: String, onPlay: (PlayRequest) -> Unit, onOpenTitle: (net.janala.app.data.Title) -> Unit = {}, onMyVideos: () -> Unit = {}) {
    val titles by container.repo.titles.collectAsState()
    val my by container.repo.myList.collectAsState()
    val downloads by container.downloads.downloads.collectAsState()
    val local by container.downloads.local.collectAsState()
    LaunchedEffect(mode) { container.downloads.refresh() }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
        when (mode) {
            "list" -> {
                val mine = titles.filter { it.key in my }
                if (mine.isEmpty()) item { Text(tr(container, "empty"), color = Muted, modifier = Modifier.padding(16.dp)) }
                items(mine.chunked(3)) { row ->
                    Row(Modifier.padding(horizontal = 12.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        row.forEach { PosterCard(it, onClick = { onOpenTitle(it) }) }
                    }
                }
            }
            "downloads" -> {
                item { androidx.compose.material3.TextButton(onClick = onMyVideos) { Text(tr(container, "myVideos")) } }
                items(downloads) { d ->
                Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(d.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (d.status == DownloadManager.STATUS_RUNNING) {
                            LinearProgressIndicator(progress = { d.progress / 100f }, modifier = Modifier.fillMaxWidth().padding(top = 4.dp))
                        } else Text("${d.progress}%", style = MaterialTheme.typography.bodySmall)
                    }
                    if (d.status == DownloadManager.STATUS_SUCCESSFUL && d.uri.isNotBlank()) {
                        IconButton(onClick = { onPlay(PlayRequest(d.title, d.uri, 0, false, "local:${d.id}")) }) {
                            Icon(Icons.Filled.PlayArrow, null)
                        }
                    }
                }
                }
            }
            else -> items(local) { v ->
                Row(Modifier.fillMaxWidth().clickable { onPlay(PlayRequest(v.title, v.uri, 0, false, "local:${v.id}")) }
                    .padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.PlayArrow, null, tint = Brand400)
                    Spacer(Modifier.width(10.dp))
                    Text(v.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

@Composable
fun SettingsScreen(container: AppContainer, onReload: () -> Unit) {
    val s by container.repo.settings.collectAsState()
    val scope = rememberCoroutineScope()
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 32.dp)) {
        item { SectionHeader(tr(container, "language")) }
        item {
            Row(Modifier.padding(horizontal = 14.dp)) {
                FilterChip(selected = s.lang == "bn", onClick = { container.repo.updateSettings { it.copy(lang = "bn") }; onReload() }, label = { Text("বাংলা") })
                Spacer(Modifier.width(8.dp))
                FilterChip(selected = s.lang == "en", onClick = { container.repo.updateSettings { it.copy(lang = "en") }; onReload() }, label = { Text("English") })
            }
        }
        item { SectionHeader(tr(container, "playerEngine")) }
        item {
            Row(Modifier.padding(horizontal = 14.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("exo", "vlcapp", "mx", "ask").forEach { eng ->
                    FilterChip(selected = s.playerEngine == eng, onClick = { container.repo.updateSettings { it.copy(playerEngine = eng) } },
                        label = { Text(eng, style = MaterialTheme.typography.bodySmall) })
                }
            }
        }
        item { SectionHeader(tr(container, "privacy")) }
        item { ToggleRow(tr(container, "shareServers"), s.shareServers) { container.repo.updateSettings { x -> x.copy(shareServers = it) } } }
        item { ToggleRow(tr(container, "hideCam"), s.hideCam) { container.repo.updateSettings { x -> x.copy(hideCam = it) } } }
        item { ToggleRow(tr(container, "shareStats"), s.shareStats) { container.repo.updateSettings { x -> x.copy(shareStats = it) } } }
        item { ToggleRow(tr(container, "shareProblems"), s.shareProblems) { container.repo.updateSettings { x -> x.copy(shareProblems = it) } } }
        item { ToggleRow(tr(container, "bgTrailer"), s.bgTrailer) { container.repo.updateSettings { x -> x.copy(bgTrailer = it) } } }
        item { SectionHeader(tr(container, "subLang")) }
        item {
            Row(Modifier.padding(horizontal = 14.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("auto" to "Auto", "off" to "Off", "ben" to "বাংলা", "eng" to "English").forEach { (code, label) ->
                    FilterChip(selected = s.subLang == code, onClick = { container.repo.updateSettings { it.copy(subLang = code) } },
                        label = { Text(label, style = MaterialTheme.typography.bodySmall) })
                }
            }
        }
        item { SectionHeader(tr(container, "defaultSpeed")) }
        item {
            Row(Modifier.padding(horizontal = 14.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(0.5f, 0.75f, 1f, 1.5f, 2f).forEach { sp ->
                    FilterChip(selected = s.defaultSpeed == sp, onClick = { container.repo.updateSettings { it.copy(defaultSpeed = sp) } },
                        label = { Text(if (sp == 1f) "1×" else "${sp}×", style = MaterialTheme.typography.bodySmall) })
                }
            }
        }
        item { SectionHeader(tr(container, "defaultBrightness")) }
        item {
            Row(Modifier.padding(horizontal = 14.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("system" to "System", "max" to "Max").forEach { (code, label) ->
                    FilterChip(selected = s.defaultBrightness == code, onClick = { container.repo.updateSettings { it.copy(defaultBrightness = code) } },
                        label = { Text(label, style = MaterialTheme.typography.bodySmall) })
                }
            }
        }
        item { SectionHeader(tr(container, "voiceLang")) }
        item {
            Row(Modifier.padding(horizontal = 14.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("bn-BD" to "বাংলা", "en-US" to "English", "hi-IN" to "हिन्दी").forEach { (code, label) ->
                    FilterChip(selected = s.voiceLang == code, onClick = { container.repo.updateSettings { it.copy(voiceLang = code) } },
                        label = { Text(label, style = MaterialTheme.typography.bodySmall) })
                }
            }
        }
        item { ToggleRow("Intro / background sound", s.introSound) { container.repo.updateSettings { x -> x.copy(introSound = it) } } }
        item { SectionHeader(tr(container, "audioLang")) }
        item {
            Row(Modifier.padding(horizontal = 14.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("ben" to "বাংলা", "eng" to "English", "hin" to "हिन्दी").forEach { (code, label) ->
                    FilterChip(selected = code in s.audioLangs, onClick = {
                        container.repo.updateSettings { it.copy(audioLangs = if (code in it.audioLangs) it.audioLangs - code else it.audioLangs + code) }
                    }, label = { Text(label, style = MaterialTheme.typography.bodySmall) })
                }
            }
        }
        item { SectionHeader("Pinned home rows") }
        item {
            Column(Modifier.padding(horizontal = 14.dp)) {
                HOME_ROWS.chunked(3).forEach { chunk ->
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(bottom = 6.dp)) {
                        chunk.forEach { row ->
                            FilterChip(selected = row in s.pinRows, onClick = {
                                container.repo.updateSettings { it.copy(pinRows = if (row in it.pinRows) it.pinRows - row else it.pinRows + row) }
                            }, label = { Text(row, style = MaterialTheme.typography.bodySmall) })
                        }
                    }
                }
            }
        }
        item { SectionHeader(tr(container, "backup")) }
        item {
            Row(Modifier.padding(horizontal = 14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = {
                    val json = container.sync.exportJson()
                    container.repo.store.put("last_backup", json)
                }) { Text("Export") }
                Button(onClick = {
                    container.repo.store.get<String>("last_backup")?.let { container.sync.importJson(it) }
                }, colors = ButtonDefaults.buttonColors(containerColor = Ink700)) { Text("Restore") }
            }
        }
        item { SectionHeader(tr(container, "about")) }
        item {
            Column(Modifier.padding(horizontal = 14.dp)) {
                Text("Janala Kotlin · 1.0.0 (100)", style = MaterialTheme.typography.bodyMedium)
                Text("Android 15+ · net.janala.app", style = MaterialTheme.typography.bodySmall)
                Button(onClick = { scope.launch { container.updater.check() } }) { Text(tr(container, "checkUpdate")) }
                val v by container.repo.version.collectAsState()
                if (v != null && container.updater.updateAvailable()) {
                    Button(onClick = { v?.android?.url?.let { container.updater.downloadAndInstall(it) } }) {
                        Text(tr(container, "update") + " ${v?.version}")
                    }
                }
                Spacer(Modifier.height(8.dp))
                Button(onClick = { container.repo.clearImageCache(container.repo.context) },
                    colors = ButtonDefaults.buttonColors(containerColor = Ink700)) { Text(tr(container, "clearCache")) }
            }
        }
    }
}

@Composable
private fun ToggleRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().clickable { onChange(!checked) }.padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
fun OnboardingScreen(container: AppContainer, onDone: () -> Unit) {
    Box(Modifier.fillMaxSize().background(Ink950).padding(24.dp), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text("জানালা", style = MaterialTheme.typography.titleLarge, color = Brand400)
            Spacer(Modifier.height(16.dp))
            Text(tr(container, "onboardingTitle"), style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(8.dp))
            Text(tr(container, "onboardingText"), style = MaterialTheme.typography.bodyMedium, color = Muted)
            Spacer(Modifier.height(24.dp))
            Button(onClick = { container.repo.updateSettings { it.copy(onboarded = true) }; onDone() }) {
                Text(tr(container, "getStarted"))
            }
        }
    }
}

fun formatTime(ms: Long): String {
    val total = (ms / 1000).coerceAtLeast(0)
    val h = total / 3600
    val m = (total % 3600) / 60
    val s = total % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
}

fun formatBytes(bytes: Long): String {
    val units = listOf("B", "KB", "MB", "GB")
    var v = bytes.toDouble()
    var i = 0
    while (v >= 1024 && i < units.lastIndex) { v /= 1024; i++ }
    return "%.1f %s".format(v, units[i])
}
