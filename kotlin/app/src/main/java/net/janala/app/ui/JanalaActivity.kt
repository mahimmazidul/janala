// Main edge-to-edge Compose host: bottom navigation, voice search, deep links and TV D-pad support.
package net.janala.app.ui

import android.Manifest
import android.annotation.SuppressLint
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.speech.RecognizerIntent
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import net.janala.app.JanalaApp
import net.janala.app.data.AppContainer
import net.janala.app.data.SubtitleFile
import net.janala.app.domain.I18n
import net.janala.app.player.PlayerActivity
import net.janala.app.player.PlayRequest

private sealed class Route {
    object Home : Route()
    object Search : Route()
    object Live : Route()
    object Servers : Route()
    object Downloads : Route()
    object MyList : Route()
    object MyVideos : Route()
    object Settings : Route()
    data class Title(val key: String) : Route()
}

private data class Tab(val route: Route, val icon: ImageVector, val labelKey: String)

private val TABS = listOf(
    Tab(Route.Home, Icons.Filled.Home, "home"),
    Tab(Route.Search, Icons.Filled.Search, "search"),
    Tab(Route.Live, AppIcons.LiveTv, "live"),
    Tab(Route.Downloads, AppIcons.Download, "downloads"),
    Tab(Route.MyList, Icons.Filled.Favorite, "myList"),
    Tab(Route.Settings, Icons.Filled.Settings, "settings"),
)

class JanalaActivity : ComponentActivity() {
    private val backStack = mutableStateListOf<Route>(Route.Home)
    private var voiceQuery by mutableStateOf("")
    private lateinit var voiceLauncher: ActivityResultLauncher<Intent>
    private lateinit var permissionLauncher: ActivityResultLauncher<Array<String>>
    private var tvChannelIndex by mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        val container = (application as JanalaApp).container

        voiceLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
            if (res.resultCode == RESULT_OK) {
                val heard = res.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
                if (!heard.isNullOrBlank()) {
                    voiceQuery = heard
                    navigate(Route.Search)
                }
            }
        }

        permissionLauncher = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { results ->
            if (results[Manifest.permission.RECORD_AUDIO] == true) {
                startVoice((application as JanalaApp).container)
            }
        }

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (backStack.size > 1) backStack.removeAt(backStack.lastIndex) else finish()
            }
        })

        handleIncomingIntent(intent)

        setContent {
            JanalaTheme {
                Surface(modifier = Modifier.fillMaxSize(), color = Ink950) {
                    AppShell(container)
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun handleIncomingIntent(intent: Intent) {
        val uri = intent.data ?: return
        if (uri.scheme == "janala" && uri.host == "pair") {
            val code = uri.getQueryParameter("code")
            if (!code.isNullOrBlank()) {
                getSharedPreferences("janala_pair", MODE_PRIVATE).edit().putString("code", code).apply()
            }
        } else if (uri.scheme == "content" || uri.scheme == "file") {
            play(PlayRequest(uri.lastPathSegment ?: "Video", uri.toString(), 0, false, "intent:$uri"))
        }
    }

    private fun navigate(route: Route) {
        if (backStack.lastOrNull() == route) return
        backStack.add(route)
    }

    private fun startVoice(container: AppContainer) {
        val s = container.repo.settings.value
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            permissionLauncher.launch(arrayOf(Manifest.permission.RECORD_AUDIO))
            return
        }
        val lang = s.voiceLang.ifEmpty { "bn-BD" }
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, lang)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
            putExtra(RecognizerIntent.EXTRA_PROMPT, I18n.t("voice", s.lang == "bn"))
        }
        runCatching { voiceLauncher.launch(intent) }
    }

    @SuppressLint("UnsafeOptInUsageError")
    private fun play(req: PlayRequest) {
        val intent = Intent(this, PlayerActivity::class.java).apply {
            putExtra("title", req.title)
            putExtra("url", req.url)
            putExtra("startMs", req.startMs)
            putExtra("isLive", req.isLive)
            putExtra("videoKey", req.videoKey)
            putStringArrayListExtra("subs", ArrayList(req.subs.map { it.url }))
            putStringArrayListExtra("subLabels", ArrayList(req.subs.map { it.label }))
        }
        startActivity(intent)
    }

    /** Android TV remote: Channel ↑/↓ (or single DPAD taps with no focus movement target) changes channel on Live TV. DPAD scrolling stays intact. */
    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (backStack.lastOrNull() is Route.Live && (keyCode == KeyEvent.KEYCODE_CHANNEL_UP || keyCode == KeyEvent.KEYCODE_CHANNEL_DOWN)) {
            val container = (application as JanalaApp).container
            val channels = container.live.groupedChannels().values.flatten().distinctBy { it.id }
            if (channels.isNotEmpty()) {
                tvChannelIndex = (tvChannelIndex + (if (keyCode == KeyEvent.KEYCODE_CHANNEL_DOWN) 1 else channels.size - 1)) % channels.size
                val ch = channels[tvChannelIndex]
                play(PlayRequest(ch.name, ch.url, 0, true, "live:${ch.id}"))
                return true
            }
        }
        return super.onKeyDown(keyCode, event)
    }

    @Composable
    private fun AppShell(container: AppContainer) {
        val route = backStack.lastOrNull() ?: Route.Home
        val s by container.repo.settings.collectAsState()
        val bn = s.lang == "bn"
        var showOnboarding by remember { mutableStateOf(!s.onboarded) }

        androidx.compose.foundation.layout.Column(
            modifier = Modifier
                .fillMaxSize()
                .background(Ink950)
                .windowInsetsPadding(WindowInsets.statusBars.union(WindowInsets.navigationBars)),
        ) {
            if (showOnboarding) {
                OnboardingScreen(container) { showOnboarding = false }
            } else {
                Box(Modifier.weight(1f)) {
                    when (route) {
                        Route.Home -> HomeScreen(
                            container,
                            onOpenTitle = { navigate(Route.Title(it.key)) },
                            onPlay = { play(it) },
                            onBrowse = { navigate(Route.Servers) },
                        )
                        Route.Search -> SearchScreen(
                            container,
                            onOpenTitle = { navigate(Route.Title(it.key)) },
                            onVoice = { startVoice(container) },
                            externalQuery = voiceQuery,
                        )
                        Route.Live -> LiveScreen(container, onPlay = { play(it) })
                        Route.Servers -> ServersScreen(container)
                        Route.MyList -> LibraryScreen(container, "list", onPlay = { play(it) },
                            onOpenTitle = { navigate(Route.Title(it.key)) })
                        Route.Downloads -> LibraryScreen(container, "downloads", onPlay = { play(it) },
                            onMyVideos = { navigate(Route.MyVideos) })
                        Route.MyVideos -> LibraryScreen(container, "local", onPlay = { play(it) })
                        Route.Settings -> SettingsScreen(container, onReload = {})
                        is Route.Title -> TitleScreen(
                            container,
                            key = route.key,
                            onBack = { if (backStack.size > 1) backStack.removeAt(backStack.lastIndex) },
                            onPlay = { play(it) },
                            onDownload = { f, title -> container.downloads.start(f.url, title) },
                        )
                    }
                }
                if (route !is Route.Title) {
                    NavigationBar(containerColor = Ink900, tonalElevation = 0.dp) {
                        for (tab in TABS) {
                            NavigationBarItem(
                                selected = route == tab.route,
                                onClick = {
                                    while (backStack.size > 1) backStack.removeAt(backStack.lastIndex)
                                    if (tab.route != Route.Home) navigate(tab.route)
                                },
                                icon = { Icon(tab.icon, contentDescription = I18n.t(tab.labelKey, bn)) },
                                label = { Text(I18n.t(tab.labelKey, bn), maxLines = 1) },
                            )
                        }
                    }
                }
            }
        }
    }
}
