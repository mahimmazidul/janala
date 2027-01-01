// Hand off playback to VLC / MX Player / the system "Open with" chooser.
package net.janala.app.player

import android.content.Context
import android.content.Intent
import android.net.Uri

object ExternalPlayer {
    fun open(context: Context, url: String, title: String, engine: String) {
        val mime = when {
            url.contains(".m3u8", ignoreCase = true) -> "application/x-mpegURL"
            url.contains(".mpd", ignoreCase = true) -> "application/dash+xml"
            else -> "video/*"
        }
        val packages = when (engine) {
            "mx" -> listOf("com.mxtech.videoplayer.ad", "com.mxtech.videoplayer.pro")
            "vlcapp" -> listOf("org.videolan.vlc")
            else -> emptyList()
        }
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(Uri.parse(url), mime)
            putExtra("title", title)
            putExtra(Intent.EXTRA_TITLE, title)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        for (pkg in packages) {
            val resolved = (intent.clone() as Intent).apply { setPackage(pkg) }
            if (context.packageManager.resolveActivity(resolved, 0) != null) {
                runCatching { context.startActivity(resolved) }
                return
            }
        }
        runCatching { context.startActivity(Intent.createChooser(intent, title)) }
    }
}
