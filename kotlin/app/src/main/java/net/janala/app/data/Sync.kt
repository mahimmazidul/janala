// Backup / restore and device pairing (janala://pair?code=...) without an account.
package net.janala.app.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import net.janala.app.domain.titleKey
import java.security.MessageDigest
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec
import android.util.Base64

@Serializable
data class BackupData(
    val version: Int = 1,
    val servers: List<ServerEntry> = emptyList(),
    val myList: List<String> = emptyList(),
    val progress: List<WatchProgress> = emptyList(),
)

class Sync(private val repo: CatalogRepository) {
    /** Personal session tokens are stripped before any server list leaves the device. */
    fun exportJson(): String {
        val servers = repo.servers.value.map { s ->
            // Never include personal credentials in an export or shared backup.
            s.copy(secret = null)
        }
        return janalaJson.encodeToString(BackupData(
            servers = servers, myList = repo.myList.value.toList(), progress = repo.watch.value,
        ))
    }

    fun importJson(text: String): Boolean = runCatching {
        val data = janalaJson.decodeFromString<BackupData>(text)
        for (s in data.servers) if (isAllowedServerUrl(s.url)) repo.addServerOrUpdate(s)
        repo.store.myList = data.myList.toMutableSet()
        repo.store.progress = data.progress.toMutableList()
        true
    }.getOrDefault(false)

    /** Derive a 256-bit key from the user's pairing code so backups can be encrypted end-to-end. */
    private fun keyOf(code: String): SecretKeySpec {
        val digest = MessageDigest.getInstance("SHA-256").digest(code.toByteArray(Charsets.UTF_8))
        return SecretKeySpec(digest, "AES")
    }

    fun encrypt(plain: String, code: String): String {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        val iv = ByteArray(12).also { java.security.SecureRandom().nextBytes(it) }
        cipher.init(Cipher.ENCRYPT_MODE, keyOf(code), GCMParameterSpec(128, iv))
        return Base64.encodeToString(iv + cipher.doFinal(plain.toByteArray(Charsets.UTF_8)), Base64.NO_WRAP)
    }

    fun decrypt(encoded: String, code: String): String {
        val raw = Base64.decode(encoded, Base64.NO_WRAP)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, keyOf(code), GCMParameterSpec(128, raw.copyOfRange(0, 12)))
        return String(cipher.doFinal(raw.copyOfRange(12, raw.size)), Charsets.UTF_8)
    }

    fun pairIntent(code: String): Intent = Intent(Intent.ACTION_VIEW,
        Uri.parse("https://janalabd.cv/pair?code=$code"))

    fun handlePairUri(uri: Uri?): String? {
        if (uri?.scheme != "janala" || uri.host != "pair") return null
        return uri.getQueryParameter("code")
    }

    fun matchingProgress(key: String): WatchProgress? = repo.watch.value.firstOrNull {
        titleKey(it.title, null, if (it.isLive) "series" else "movie") == key
    }
}

class AppContainer(val context: Context) {
    val repo = CatalogRepository(context)
    val live = LiveRepository(repo)
    val downloads = Downloads(context)
    val sync = Sync(repo)
    val updater = Updater(context, repo)
}
