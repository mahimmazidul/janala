// Chunked JSON persistence. Android kills an app whose saved state passes 1 MB, so large catalogs
// are never placed in intent extras or saved state; each key is its own small file.
package net.janala.app.data

import android.content.Context
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.serializer
import java.io.File

val janalaJson = Json { ignoreUnknownKeys = true; isLenient = true; coerceInputValues = true }

class SafeStore(ctx: Context) {
    private val dir = File(ctx.filesDir, "janala_kv").apply { mkdirs() }

    private fun file(key: String) = File(dir, "${key.filter { it.isLetterOrDigit() || it == '_' }}.json")

    fun <T> get(key: String, serializer: kotlinx.serialization.KSerializer<T>): T? {
        val f = file(key)
        if (!f.exists()) return null
        return runCatching { janalaJson.decodeFromString(serializer, f.readText()) }.getOrNull()
    }

    inline fun <reified T> get(key: String): T? =
        get(key, serializer<T>())

    fun <T> put(key: String, serializer: kotlinx.serialization.KSerializer<T>, value: T) {
        runCatching {
            val f = file(key)
            val tmp = File(dir, "${f.name}.tmp")
            tmp.writeText(janalaJson.encodeToString(serializer, value))
            if (!tmp.renameTo(f)) { f.writeText(tmp.readText()); tmp.delete() }
        }
    }

    inline fun <reified T> put(key: String, value: T) =
        put(key, serializer<T>(), value)

    fun remove(key: String) { file(key).delete() }
    fun clearAll() { dir.listFiles()?.forEach { it.delete() } }

    // ── typed accessors ──────────────────────────────────────────────────────
    var settings: Settings
        get() = get<Settings>("settings") ?: Settings()
        set(v) = put("settings", v)

    var servers: List<ServerEntry>
        get() = get<List<ServerEntry>>("servers")?.toMutableList() ?: mutableListOf()
        set(v) = put("servers", v.toList())

    var cachedItems: List<RawItem>
        get() = get<List<RawItem>>("items")?.toMutableList() ?: mutableListOf()
        set(v) = put("items", v.toList())

    var cachedChannels: List<Channel>
        get() = get<List<Channel>>("channels")?.toMutableList() ?: mutableListOf()
        set(v) = put("channels", v.toList())

    var progress: List<WatchProgress>
        get() = get<List<WatchProgress>>("progress")?.toMutableList() ?: mutableListOf()
        set(v) = put("progress", v.toList())

    var myList: MutableSet<String>
        get() = get<List<String>>("mylist")?.toSet()?.toMutableSet() ?: mutableSetOf()
        set(v) = put("mylist", v.toList())

    var hiddenCats: MutableSet<String>
        get() = get<List<String>>("hidden_cats")?.toSet()?.toMutableSet() ?: mutableSetOf()
        set(v) = put("hidden_cats", v.toList())

    fun lastSpot(key: String): WatchProgress? = get<WatchProgress>("spot_${hashId(key)}")
    fun saveSpot(v: WatchProgress) = put("spot_${hashId(v.key)}", v)
}
