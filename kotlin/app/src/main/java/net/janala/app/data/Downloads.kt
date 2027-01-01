// Downloads via the system DownloadManager (no foreground service RAM cost) + local video listing.
package net.janala.app.data

import android.app.DownloadManager
import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

data class DownloadItem(
    val id: Long,
    val title: String,
    val uri: String,
    val status: Int,
    val progress: Int,
    val bytes: Long,
    val total: Long,
)

class Downloads(private val context: Context) {
    private val manager = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _downloads = MutableStateFlow<List<DownloadItem>>(emptyList())
    val downloads: StateFlow<List<DownloadItem>> = _downloads

    private val _local = MutableStateFlow<List<DownloadItem>>(emptyList())
    val local: StateFlow<List<DownloadItem>> = _local

    /** Re-query DownloadManager + MediaStore off the main thread. Cheap, bounded, no service RAM. */
    fun refresh() {
        scope.launch {
            val d = withContext(Dispatchers.IO) { runCatching { list() }.getOrDefault(emptyList()) }
            _downloads.value = d
            val l = withContext(Dispatchers.IO) { runCatching { localVideos() }.getOrDefault(emptyList()) }
            _local.value = l
        }
    }

    fun start(url: String, title: String): Long {
        val clean = title.replace(Regex("""[\\/:*?"<>|\p{Cntrl}]"""), " ").replace(Regex("""\s+"""), " ").trim().take(120)
        val ext = url.substringBefore('?').substringBefore('#').substringAfterLast('.', "mkv").lowercase(Locale.ROOT)
            .takeIf { it.length in 2..4 } ?: "mkv"
        val request = DownloadManager.Request(Uri.parse(url))
            .setTitle(clean)
            .setDescription("Janala")
            .setDestinationInExternalPublicDir(Environment.DIRECTORY_MOVIES, "Janala/$clean.$ext")
            .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
            .setAllowedOverMetered(true)
            .setAllowedOverRoaming(false)
        val id = manager.enqueue(request)
        refresh()
        return id
    }

    fun list(): List<DownloadItem> {
        val out = ArrayList<DownloadItem>()
        val q = DownloadManager.Query().setFilterByStatus(
            DownloadManager.STATUS_PENDING or DownloadManager.STATUS_RUNNING or
                DownloadManager.STATUS_PAUSED or DownloadManager.STATUS_SUCCESSFUL,
        )
        manager.query(q)?.use { c ->
            val idI = c.getColumnIndexOrThrow(DownloadManager.COLUMN_ID)
            val titleI = c.getColumnIndexOrThrow(DownloadManager.COLUMN_TITLE)
            val uriI = c.getColumnIndexOrThrow(DownloadManager.COLUMN_LOCAL_URI)
            val statusI = c.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS)
            val doneI = c.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR)
            val totalI = c.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES)
            while (c.moveToNext()) {
                val total = c.getLong(totalI)
                val done = c.getLong(doneI)
                out.add(DownloadItem(
                    id = c.getLong(idI), title = c.getString(titleI), uri = c.getString(uriI).orEmpty(),
                    status = c.getInt(statusI), progress = if (total > 0) (done * 100 / total).toInt() else 0,
                    bytes = done, total = total,
                ))
            }
        }
        return out
    }

    fun remove(id: Long) { manager.remove(id) }

    /** Videos on the device (Downloaded Janala files + MediaStore videos). */
    fun localVideos(): List<DownloadItem> {
        val out = ArrayList<DownloadItem>()
        val projection = arrayOf(MediaStore.Video.Media._ID, MediaStore.Video.Media.DISPLAY_NAME, MediaStore.Video.Media.DURATION, MediaStore.Video.Media.SIZE)
        runCatching {
            context.contentResolver.query(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, projection, null, null,
                "${MediaStore.Video.Media.DATE_ADDED} DESC")?.use { c ->
                val idI = c.getColumnIndexOrThrow(MediaStore.Video.Media._ID)
                val nameI = c.getColumnIndexOrThrow(MediaStore.Video.Media.DISPLAY_NAME)
                val sizeI = c.getColumnIndexOrThrow(MediaStore.Video.Media.SIZE)
                while (c.moveToNext() && out.size < 500) {
                    val id = c.getLong(idI)
                    val uri = ContentUris.withAppendedId(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, id)
                    out.add(DownloadItem(id, c.getString(nameI), uri.toString(), DownloadManager.STATUS_SUCCESSFUL, 100, c.getLong(sizeI), c.getLong(sizeI)))
                }
            }
        }
        return out
    }
}
