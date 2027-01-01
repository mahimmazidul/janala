// Reusable UI pieces. Fixed 2:3 poster sizes and reserved skeleton space prevent layout shift;
// press feedback starts on pointer-down (skills: emil-design-eng, fix-layout-shift, mobile-native).
package net.janala.app.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.foundation.focusable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import net.janala.app.data.Progress
import net.janala.app.data.Title

@Composable
fun SectionHeader(title: String, action: String? = null, onAction: () -> Unit = {}) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (action != null) {
            Text(action, style = MaterialTheme.typography.bodySmall, color = Brand400,
                modifier = Modifier.clickable(onClick = onAction))
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun PosterCard(title: Title, onClick: () -> Unit, onLongClick: () -> Unit = {}) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.96f else 1f, label = "press")
    var focused by remember { mutableStateOf(false) }
    var loadFailed by remember(title.key) { mutableStateOf(false) }
    Column(
        modifier = Modifier
            .width(104.dp)
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .onFocusChanged { focused = it.isFocused }
            .focusable(interactionSource = interaction)
            .combinedClickable(interactionSource = interaction, indication = null, onClick = onClick, onLongClick = onLongClick),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(2f / 3f) // reserved space: no shift while the poster loads
                .clip(RoundedCornerShape(10.dp))
                .border(if (focused) 2.dp else 1.dp, if (focused) Brand else Color.White.copy(alpha = 0.06f), RoundedCornerShape(10.dp)),
        ) {
            val poster = title.poster ?: title.posterCandidates.firstOrNull()
            if (!poster.isNullOrBlank() && !loadFailed) {
                AsyncImage(
                    model = ImageRequest.Builder(LocalContext.current).data(poster).crossfade(false).build(),
                    contentDescription = title.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxWidth(),
                    onError = { loadFailed = true },
                )
            } else {
                Box(Modifier.fillMaxWidth().aspectRatio(2f / 3f)) {
                    Text(title.title.take(2).uppercase(), modifier = Modifier.align(Alignment.Center),
                        style = MaterialTheme.typography.titleLarge, color = Brand400)
                }
            }
            val quality = title.quality
            if (!quality.isNullOrBlank()) {
                Text(quality, style = MaterialTheme.typography.bodySmall,
                    color = Color.White, modifier = Modifier
                        .align(Alignment.TopStart).padding(5.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(Color.Black.copy(alpha = 0.72f))
                        .padding(horizontal = 4.dp, vertical = 2.dp))
            }
        }
        Spacer(Modifier.height(5.dp))
        Text(title.title, style = MaterialTheme.typography.bodySmall, color = Color(0xFFECECF2),
            maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(listOfNotNull(title.year?.toString(), "${title.sources.size} servers").joinToString(" · "),
            style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
fun PosterRow(header: String, titles: List<Title>, onOpen: (Title) -> Unit, action: String? = null, onAction: () -> Unit = {}) {
    if (titles.isEmpty()) return
    Column {
        SectionHeader(header, action, onAction)
        LazyRow(
            contentPadding = PaddingValues(horizontal = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(9.dp),
        ) {
            items(titles.take(80), key = { it.key }) { PosterCard(it, onClick = { onOpen(it) }) }
        }
    }
}

@Composable
fun ProgressBar(p: Progress) {
    if (p.label.isBlank() && !p.done) return
    Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(p.label, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f),
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (p.total > 0) Text("${p.current}/${p.total}", style = MaterialTheme.typography.bodySmall)
        }
        if (p.total > 0 && !p.done) {
            Spacer(Modifier.height(4.dp))
            LinearProgressIndicator(
                progress = { p.current.toFloat() / p.total },
                modifier = Modifier.fillMaxWidth().height(3.dp),
                color = Brand,
            )
        }
    }
}
