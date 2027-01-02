// Best-effort community directory, bundled known BDIX servers and update-version client.
package net.janala.app.data

import android.content.Context
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

object DirectoryClient {
    private const val CATALOG = "https://janala-catalog.janala-bd.workers.dev"
    private var known: List<KnownServer>? = null

    @kotlinx.serialization.Serializable
    data class KnownServer(val u: String = "", val n: String? = null, val tv: Int? = null)

    /** ~1000 known BDIX server addresses bundled as an asset (zero-setup discovery). */
    fun knownServers(ctx: Context): List<KnownServer> {
        known?.let { return it }
        val text = runCatching { ctx.assets.open("known-servers.json").bufferedReader().use { it.readText() } }.getOrDefault("[]")
        val list = runCatching {
            (janalaJson.parseToJsonElement(text) as JsonArray).mapNotNull { el ->
                (el as? JsonObject)?.get("u")?.jsonPrimitive?.contentOrNull?.let {
                    KnownServer(it, el["n"]?.jsonPrimitive?.contentOrNull, el["tv"]?.jsonPrimitive?.intOrNull)
                }
            }
        }.getOrDefault(emptyList())
        known = list
        return list
    }

    fun communityServers(directoryUrl: String, appKey: String): List<DirServer> {
        val headers = if (appKey.isNotEmpty()) mapOf("X-Janala-Key" to appKey) else emptyMap()
        // Static catalog first (free, unlimited), directory API second.
        val catalogRows = runCatching {
            val text = getText("$CATALOG/v1/servers.json", timeoutMs = 6_000, deadlineMs = 12_000, maxBytes = 2 * 1024 * 1024, headers = headers).text
            parseDirServers(janalaJson.parseToJsonElement(text))
        }.getOrDefault(emptyList())
        if (catalogRows.isNotEmpty()) return catalogRows
        val base = directoryUrl.trimEnd('/')
        return runCatching {
            val text = getText("$base/v1/servers", timeoutMs = 6_000, deadlineMs = 12_000, maxBytes = 4 * 1024 * 1024, headers = headers).text
            parseDirServers(janalaJson.parseToJsonElement(text))
        }.getOrDefault(emptyList())
    }

    private fun parseDirServers(rootEl: kotlinx.serialization.json.JsonElement): List<DirServer> {
        val list = when (rootEl) {
            is JsonArray -> rootEl
            is JsonObject -> (rootEl["servers"] ?: rootEl["rows"]) as? JsonArray ?: return emptyList()
            else -> return emptyList()
        }
        return list.mapNotNull { e ->
            val o = e as? JsonObject ?: return@mapNotNull null
            val u = o["url"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
            if (!isAllowedServerUrl(u)) return@mapNotNull null
            val kind = o["kind"]?.jsonPrimitive?.contentOrNull ?: "autoindex"
            val k = runCatching { ServerKind.valueOf(kind.uppercase()) }.getOrDefault(ServerKind.AUTOINDEX)
            DirServer(
                id = o["id"]?.jsonPrimitive?.contentOrNull ?: serverIdFor(u),
                url = u, kind = k.name, name = o["name"]?.jsonPrimitive?.contentOrNull ?: baseName(u),
                roots = (o["roots"] as? JsonArray)?.mapNotNull { (it as? kotlinx.serialization.json.JsonPrimitive)?.contentOrNull } ?: emptyList(),
                verified = o["verified"]?.jsonPrimitive?.contentOrNull == "true",
            )
        }
    }

    /** search.json ids are "janala:" + titleKey ("type:slug:year"); return that titleKey. */
    fun metaKeyFromId(decoded: String): String? {
        if (!decoded.startsWith("janala:")) return null
        val key = decoded.removePrefix("janala:")
        return key.takeIf { it.contains(':') && it.isNotBlank() }
    }

    fun catalogMeta(): Map<String, Meta> {
        return runCatching {
            val text = getText("$CATALOG/v1/search.json", timeoutMs = 8_000, deadlineMs = 20_000, maxBytes = 6 * 1024 * 1024).text
            val rootObj = janalaJson.parseToJsonElement(text).jsonObject
            val rows = (rootObj["rows"] as? JsonObject)?.get("all") as? JsonArray ?: return emptyMap()
            val out = HashMap<String, Meta>(rows.size)
            for (el in rows) {
                val o = el as? JsonObject ?: continue
                val rawId = o["id"]?.jsonPrimitive?.contentOrNull ?: continue
                val decoded = runCatching { java.net.URLDecoder.decode(rawId, "UTF-8") }.getOrDefault(rawId)
                // id format: janala:<type>:<slug>:<year> -- the part after "janala:" IS the titleKey.
                val fullKey = metaKeyFromId(decoded) ?: continue
                val year = fullKey.substringAfterLast(':').toIntOrNull()
                out[fullKey] = Meta(
                    poster = o["poster"]?.jsonPrimitive?.contentOrNull,
                    title = o["name"]?.jsonPrimitive?.contentOrNull,
                    year = year ?: o["releaseInfo"]?.jsonPrimitive?.contentOrNull?.toIntOrNull(),
                )
            }
            out
        }.getOrDefault(emptyMap())
    }

    fun versionInfo(updateUrl: String): VersionInfo? = runCatching {
        val text = getText("${updateUrl.trimEnd('/')}/app/version.json", timeoutMs = 5_000, deadlineMs = 8_000).text
        val o = janalaJson.parseToJsonElement(text).jsonObject
        val and = o["android"] as? JsonObject
        VersionInfo(
            version = o["version"]?.jsonPrimitive?.contentOrNull.orEmpty(),
            minNative = o["minNative"]?.jsonPrimitive?.intOrNull ?: 0,
            android = and?.let { AndroidUpdate(it["level"]?.jsonPrimitive?.intOrNull ?: 0, it["url"]?.jsonPrimitive?.contentOrNull.orEmpty()) },
            notes = o["notes"]?.jsonPrimitive?.contentOrNull,
        )
    }.getOrNull()
}
