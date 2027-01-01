// Native Media3 player: HLS / MKV / HEVC / AC3, subtitle and audio track pickers, gestures
// (double-tap seek, vertical brightness), PiP, sleep timer, resume, and live server failover.
package net.janala.app.player

import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.widget.FrameLayout
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import net.janala.app.JanalaApp
import net.janala.app.data.SubtitleFile
import net.janala.app.data.fetchChannels
import net.janala.app.data.safeClient
import net.janala.app.data.stableUrl
import net.janala.app.domain.StallGuard
import net.janala.app.ui.Brand
import net.janala.app.ui.AppIcons
import net.janala.app.ui.Ink900
import net.janala.app.ui.JanalaTheme
import net.janala.app.ui.formatTime
import java.util.Locale

data class PlayRequest(
    val title: String,
    val url: String,
    val startMs: Long = 0,
    val isLive: Boolean = false,
    val videoKey: String = "",
    val subs: List<SubtitleFile> = emptyList(),
)

@UnstableApi
class PlayerActivity : ComponentActivity() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val ui = Handler(Looper.getMainLooper())
    private var player: ExoPlayer? = null
    private var playerView: PlayerView? = null
    private var request = PlayRequest(title = "", url = "")
    private var retries = 0
    private val stallGuard = StallGuard()
    private var sleepAt = 0L
    private var panelUrl: String? = null
    @Volatile private var destroyed = false

    private val saveSpot = object : Runnable {
        override fun run() {
            if (destroyed) return
            val p = player
            if (p != null && !request.isLive && request.videoKey.isNotBlank() && p.duration > 0) {
                val app = application as JanalaApp
                app.container.repo.saveSpot(net.janala.app.data.WatchProgress(
                    key = request.videoKey, title = request.title, positionMs = p.currentPosition,
                    durationMs = p.duration, updatedAt = System.currentTimeMillis(),
                ))
            }
            ui.postDelayed(this, 5_000)
        }
    }

    private val stallTick = object : Runnable {
        override fun run() {
            val p = player
            if (p != null && request.isLive && p.isPlaying) {
                if (stallGuard.bad(System.currentTimeMillis())) switchLiveCopy()
            }
            ui.postDelayed(this, 1_000)
        }
    }

    private val sleepTick = object : Runnable {
        override fun run() {
            if (sleepAt > 0 && System.currentTimeMillis() >= sleepAt) {
                sleepAt = 0
                player?.pause()
                finish()
                return
            }
            ui.postDelayed(this, 1_000)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val app = application as JanalaApp
        request = PlayRequest(
            title = intent.getStringExtra("title").orEmpty(),
            url = intent.getStringExtra("url").orEmpty(),
            startMs = intent.getLongExtra("startMs", 0),
            isLive = intent.getBooleanExtra("isLive", false),
            videoKey = intent.getStringExtra("videoKey").orEmpty(),
            subs = intent.getStringArrayListExtra("subs").orEmpty()
                .zip(intent.getStringArrayListExtra("subLabels").orEmpty())
                .map { (u, l) -> SubtitleFile(u, l) },
        )
        if (request.url.isBlank()) { finish(); return }

        val settings = app.container.repo.settings.value
        if (settings.playerEngine in setOf("vlcapp", "mx")) {
            ExternalPlayer.open(this, request.url, request.title, settings.playerEngine)
            finish()
            return
        }

        val audioAttrs = AudioAttributes.Builder()
            .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
            .setUsage(C.USAGE_MEDIA)
            .build()
        val dataSource = OkHttpDataSource.Factory(safeClient)
        val exo = ExoPlayer.Builder(this)
            .setMediaSourceFactory(DefaultMediaSourceFactory(dataSource))
            .setAudioAttributes(audioAttrs, true)
            .setHandleAudioBecomingNoisy(true)
            .setLoadControl(DefaultLoadControl.Builder().setBufferDurationsMs(
                DefaultLoadControl.DEFAULT_MIN_BUFFER_MS, 30_000,
                DefaultLoadControl.DEFAULT_BUFFER_FOR_PLAYBACK_MS,
                DefaultLoadControl.DEFAULT_BUFFER_FOR_PLAYBACK_AFTER_REBUFFER_MS,
            ).build())
            .build()
        player = exo
        applyTrackPreferences(exo, settings.audioLangs.filterNot { it in settings.audioBlock },
            settings.subLangs.filterNot { it in settings.subBlock }, settings.subLang)
        exo.setPlaybackSpeed(settings.defaultSpeed.coerceIn(0.5f, 2f))
        if (settings.defaultBrightness == "max") {
            window.attributes = window.attributes.apply { screenBrightness = 1f }
        }

        exo.addListener(object : Player.Listener {
            override fun onPlaybackStateChanged(state: Int) {
                if (state == Player.STATE_READY) stallGuard.moved()
                if (state == Player.STATE_ENDED && request.isLive) switchLiveCopy()
            }
            override fun onPlayerError(error: PlaybackException) {
                if (retries < 2 && request.isLive) {
                    retries++
                    switchLiveCopy()
                } else if (retries < 1) {
                    retries++
                    val fresh = if (request.url.contains(".m3u8")) stableUrl(request.url) else request.url
                    exo.setMediaItem(buildMediaItem(fresh))
                    exo.prepare()
                } else {
                    // Offer the system's other video players instead of a dead end.
                    ExternalPlayer.open(this@PlayerActivity, request.url, request.title, "ask")
                }
            }
        })
        exo.setMediaItem(buildMediaItem(request.url))
        val resume = if (request.isLive || request.startMs > 0) request.startMs else
            app.container.repo.lastSpot(request.videoKey)?.positionMs ?: 0
        if (resume > 0) exo.seekTo(resume)
        exo.playWhenReady = true
        exo.prepare()

        setContent {
            JanalaTheme {
                PlayerSurface(exo, request,
                    onPip = { enterPip() },
                    onExternal = { ExternalPlayer.open(this, request.url, request.title, "ask") },
                    onSleep = { minutes -> setSleep(minutes) },
                    onSpeed = { rate -> exo.setPlaybackSpeed(rate) },
                    onBack = { finish() },
                    onSubs = { enabled -> exo.trackSelectionParameters = exo.trackSelectionParameters.buildUpon()
                        .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, !enabled).build() },
                    onAudio = { lang -> exo.trackSelectionParameters = exo.trackSelectionParameters.buildUpon()
                        .setPreferredAudioLanguages(lang).build() },
                )
            }
        }
        ui.post(saveSpot)
        if (request.isLive) ui.post(stallTick)
        ui.post(sleepTick)
    }

    private fun buildMediaItem(url: String): MediaItem {
        val subs = request.subs.map { s ->
            val mime = when {
                s.url.endsWith(".vtt", true) -> androidx.media3.common.MimeTypes.TEXT_VTT
                s.url.endsWith(".ass", true) || s.url.endsWith(".ssa", true) -> androidx.media3.common.MimeTypes.TEXT_SSA
                else -> androidx.media3.common.MimeTypes.APPLICATION_SUBRIP
            }
            androidx.media3.common.MediaItem.SubtitleConfiguration.Builder(android.net.Uri.parse(s.url))
                .setMimeType(mime)
                .setLabel(s.label)
                .build()
        }
        return MediaItem.Builder().setUri(url).setSubtitleConfigurations(subs).build()
    }

    private fun applyTrackPreferences(
        exo: ExoPlayer, audioLangs: List<String>, subLangs: List<String>, subLang: String,
    ) {
        val builder = exo.trackSelectionParameters.buildUpon()
        if (audioLangs.isNotEmpty()) builder.setPreferredAudioLanguages(*audioLangs.toTypedArray())
        val subs = if (subLangs.isNotEmpty()) subLangs else when (subLang) {
            "off" -> listOf()
            "auto" -> listOf("ben", "eng")
            else -> listOf(subLang)
        }
        if (subs.isNotEmpty()) builder.setPreferredTextLanguages(*subs.toTypedArray())
        builder.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, subs.isEmpty())
        exo.trackSelectionParameters = builder.build()
    }

    private fun switchLiveCopy() {
        val app = application as JanalaApp
        scope.launch {
            val id = request.videoKey.removePrefix("live:")
            // Same channel on another server (grouped copies share a liveKey).
            val alt = app.container.repo.channels.value.firstOrNull {
                it.url != request.url &&
                    (it.id == id || net.janala.app.domain.liveKey(it.name) == net.janala.app.domain.liveKey(request.title))
            }
            if (alt != null) {
                request = request.copy(url = alt.url, videoKey = "live:${alt.id}")
                panelUrl = alt.url.substringBeforeLast('/', alt.url)
                player?.setMediaItem(buildMediaItem(alt.url))
                player?.prepare()
                stallGuard.opened(System.currentTimeMillis(), true)
                return@launch
            }
            if (panelUrl != null) {
                runCatching {
                    val ch = fetchChannels(net.janala.app.data.ServerEntry(
                        id = "panel", url = panelUrl!!, kind = net.janala.app.data.ServerKind.LIVETV, name = "panel",
                    )).firstOrNull { it.id == id }
                    if (ch != null && ch.url != request.url) {
                        request = request.copy(url = ch.url)
                        player?.setMediaItem(buildMediaItem(ch.url))
                        player?.prepare()
                        stallGuard.opened(System.currentTimeMillis(), true)
                        return@launch
                    }
                }
            }
            stallGuard.opened(System.currentTimeMillis())
        }
    }

    private fun enterPip() {
        if (Build.VERSION.SDK_INT < 26) return
        val params = android.app.PictureInPictureParams.Builder()
            .setAspectRatio(android.util.Rational(16, 9))
            .build()
        runCatching { enterPictureInPictureMode(params) }
    }

    private fun setSleep(minutes: Int) {
        sleepAt = if (minutes <= 0) 0L else System.currentTimeMillis() + minutes * 60_000L
    }

    override fun onPictureInPictureModeChanged(isInPip: Boolean, newConfig: Configuration) {
        super.onPictureInPictureModeChanged(isInPip, newConfig)
        playerView?.useController = !isInPip
    }

    override fun onPause() {
        super.onPause()
        if (!isInPictureInPictureMode) player?.pause()
    }

    override fun onDestroy() {
        destroyed = true
        val p = player
        if (p != null && !request.isLive && request.videoKey.isNotBlank() && p.duration > 0) {
            val app = application as JanalaApp
            app.container.repo.saveSpot(net.janala.app.data.WatchProgress(
                key = request.videoKey, title = request.title, positionMs = p.currentPosition,
                durationMs = p.duration, updatedAt = System.currentTimeMillis()))
        }
        ui.removeCallbacksAndMessages(null)
        scope.cancel()
        player?.release()
        player = null
        super.onDestroy()
    }
}

@Composable
@UnstableApi
private fun PlayerSurface(
    exo: ExoPlayer,
    request: PlayRequest,
    onPip: () -> Unit,
    onExternal: () -> Unit,
    onSleep: (Int) -> Unit,
    onSpeed: (Float) -> Unit,
    onBack: () -> Unit,
    onSubs: (Boolean) -> Unit,
    onAudio: (String) -> Unit,
) {
    val context = LocalContext.current
    var showMenu by remember { mutableStateOf(false) }
    var showAudio by remember { mutableStateOf(false) }
    var showSleep by remember { mutableStateOf(false) }
    var subsOn by remember { mutableStateOf(true) }
    var hud by remember { mutableStateOf("") }
    var brightness by remember { mutableStateOf(1f) }
    val hudTimer = remember { Handler(Looper.getMainLooper()) }
    fun flash(text: String) {
        hud = text
        hudTimer.removeCallbacksAndMessages(null)
        hudTimer.postDelayed({ hud = "" }, 900)
    }

    DisposableEffect(Unit) { onDispose { hudTimer.removeCallbacksAndMessages(null) } }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                PlayerView(ctx).apply {
                    useController = true
                    resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                    setKeepScreenOn(true)
                    controllerShowTimeoutMs = 4000
                    setPlayer(exo)
                }
            },
        )
        // Gesture zones sit ABOVE PlayerView (its SurfaceView would swallow touches underneath),
        // but only on the left/right thirds so the centre controls keep working.
        Box(
            Modifier.align(Alignment.CenterStart).fillMaxHeight().fillMaxWidth(0.3f)
                .pointerInput(Unit) {
                    detectVerticalDragGestures { _, dragAmount ->
                        brightness = (brightness - dragAmount / 400f).coerceIn(0.15f, 1f)
                        (context as? ComponentActivity)?.window?.attributes?.let { attrs ->
                            attrs.screenBrightness = brightness
                            context.window.attributes = attrs
                        }
                        flash("Brightness ${(brightness * 100).toInt()}%")
                    }
                }
                .pointerInput(Unit) {
                    detectTapGestures(onDoubleTap = {
                        exo.seekTo((exo.currentPosition - 10_000L).coerceAtLeast(0))
                        flash("-10s \u00b7 " + formatTime(exo.currentPosition))
                    })
                },
        )
        Box(
            Modifier.align(Alignment.CenterEnd).fillMaxHeight().fillMaxWidth(0.3f)
                .pointerInput(Unit) {
                    detectTapGestures(onDoubleTap = {
                        exo.seekTo(exo.currentPosition + 10_000L)
                        flash("+10s \u00b7 " + formatTime(exo.currentPosition))
                    })
                },
        )
        Column(
            Modifier.align(Alignment.TopStart).padding(12.dp)
                .clip(RoundedCornerShape(10.dp)).background(Color.Black.copy(alpha = 0.55f))
                .padding(horizontal = 10.dp, vertical = 6.dp),
        ) {
            Text(request.title, color = Color.White, style = MaterialTheme.typography.titleSmall,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(if (request.isLive) "LIVE" else formatTime(exo.currentPosition) + " / " + formatTime(exo.duration),
                color = Color.White.copy(alpha = 0.75f), style = MaterialTheme.typography.bodySmall)
        }
        Row(Modifier.align(Alignment.TopEnd).padding(8.dp), horizontalArrangement = Arrangement.End) {
            IconButton(onClick = onBack) { Icon(Icons.Filled.Close, "Close", tint = Color.White) }
            IconButton(onClick = onPip) { Icon(AppIcons.PictureInPicture, "PiP", tint = Color.White) }
        }
        if (hud.isNotEmpty()) {
            Text(hud, color = Color.White, modifier = Modifier
                .align(Alignment.Center).clip(RoundedCornerShape(8.dp))
                .background(Color.Black.copy(alpha = 0.7f)).padding(horizontal = 14.dp, vertical = 8.dp))
        }
        Row(Modifier.align(Alignment.BottomStart).padding(10.dp)) {
            FilterChip(selected = showMenu, onClick = { showMenu = !showMenu; showSleep = false; showAudio = false },
                label = { Text("Speed") })
            Spacer(Modifier.width(6.dp))
            FilterChip(selected = showAudio, onClick = { showAudio = !showAudio; showMenu = false; showSleep = false },
                label = { Text("Audio") })
            Spacer(Modifier.width(6.dp))
            FilterChip(selected = showSleep, onClick = { showSleep = !showSleep; showMenu = false },
                label = { Text("Sleep") })
            Spacer(Modifier.width(6.dp))
            FilterChip(selected = subsOn, onClick = { subsOn = !subsOn; onSubs(subsOn) }, label = { Text("CC") })
            Spacer(Modifier.width(6.dp))
            FilterChip(selected = false, onClick = onExternal, label = { Text("VLC / MX") })
        }
        if (showMenu) {
            Row(Modifier.align(Alignment.BottomCenter).padding(bottom = 56.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f).forEach { rate ->
                    FilterChip(selected = kotlin.math.abs(exo.playbackParameters.speed - rate) < 0.01f,
                        onClick = { onSpeed(rate) }, label = { Text(rate.toString()) })
                }
            }
        }
        if (showAudio) {
            Row(Modifier.align(Alignment.BottomCenter).padding(bottom = 56.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("ben" to "বাংলা", "eng" to "English", "hin" to "हिन्दी").forEach { (code, label) ->
                    FilterChip(selected = false, onClick = { onAudio(code); showAudio = false },
                        label = { Text(label) })
                }
            }
        }
        if (showSleep) {
            Row(Modifier.align(Alignment.BottomCenter).padding(bottom = 56.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(0, 30, 60, 90).forEach { m ->
                    FilterChip(selected = false, onClick = { onSleep(m); showSleep = false },
                        label = { Text(if (m == 0) "Off" else "$m min") })
                }
            }
        }
    }
}
