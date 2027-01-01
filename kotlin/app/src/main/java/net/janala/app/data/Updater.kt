// In-app APK update: checks version.json, downloads via DownloadManager, installs with the system prompt.
package net.janala.app.data

import android.app.DownloadManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import androidx.core.content.FileProvider
import java.io.File

class Updater(private val context: Context, private val repo: CatalogRepository) {
    private val manager = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager

    fun check(): VersionInfo? {
        val info = DirectoryClient.versionInfo(repo.settings.value.directoryUrl)
        repo._version.value = info
        return info
    }

    fun updateAvailable(): Boolean {
        val info = repo.version.value ?: return false
        val level = info.android?.level ?: return false
        return level > 100 // versionCode of this native build
    }

    fun downloadAndInstall(url: String): Long {
        val clean = url.substringBefore('?').substringAfterLast('/').ifEmpty { "Janala-update.apk" }
        val req = DownloadManager.Request(Uri.parse(url))
            .setTitle("Janala update")
            .setDescription(clean)
            .setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, "Janala/$clean")
            .setMimeType("application/vnd.android.package-archive")
            .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
        val id = manager.enqueue(req)
        context.getSharedPreferences("janala_update", Context.MODE_PRIVATE).edit().putLong("download_id", id).apply()
        return id
    }

    fun installDownloaded() {
        val prefs = context.getSharedPreferences("janala_update", Context.MODE_PRIVATE)
        val id = prefs.getLong("download_id", -1)
        if (id < 0) return
        val q = DownloadManager.Query().setFilterById(id)
        val uri = manager.query(q)?.use { c ->
            if (c.moveToFirst()) c.getString(c.getColumnIndexOrThrow(DownloadManager.COLUMN_LOCAL_URI)) else null
        } ?: return
        installUri(Uri.parse(uri))
    }

    fun installUri(uri: Uri) {
        val contentUri = if (uri.scheme == "file") {
            val file = File(uri.path ?: return)
            FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        } else uri
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(contentUri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        if (Build.VERSION.SDK_INT >= 26 && !context.packageManager.canRequestPackageInstalls()) {
            context.startActivity(Intent(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${context.packageName}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            return
        }
        context.startActivity(intent)
    }
}
