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
        val base = directoryUrl.trimEnd('/')
        val url = "$base/servers" + (if (appKey.isNotEmpty()) "?k=$appKey" else "")
        return runCatching {
            val arr = janalaJson.parseToJsonElement(getJson(url, 6_000))
            val list = when (arr) {
                is JsonArray -> arr
                is JsonObject -> (arr["servers"] ?: arr["rows"]) as? JsonArray ?: return emptyList()
                else -> return emptyList()
            }
            list.mapNotNull { e ->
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
        }.getOrDefault(emptyList())
    }

    fun catalogMeta(): Map<String, Meta> {
        return runCatching {
            val text = getText("$CATALOG/meta.json", timeoutMs = 6_000, deadlineMs = 10_000, maxBytes = 2 * 1024 * 1024).text
            val obj = janalaJson.parseToJsonElement(text).jsonObject
            obj.entries.associate { (k, v) ->
                val o = v as? JsonObject ?: return@associate k to Meta()
                k to Meta(
                    poster = o["poster"]?.jsonPrimitive?.contentOrNull,
                    backdrop = o["backdrop"]?.jsonPrimitive?.contentOrNull,
                    overview = o["overview"]?.jsonPrimitive?.contentOrNull,
                    rating = o["rating"]?.jsonPrimitive?.contentOrNull?.toDoubleOrNull(),
                    genres = (o["genres"] as? JsonArray)?.mapNotNull { (it as? kotlinx.serialization.json.JsonPrimitive)?.contentOrNull } ?: emptyList(),
                    cast = (o["cast"] as? JsonArray)?.mapNotNull { (it as? kotlinx.serialization.json.JsonPrimitive)?.contentOrNull } ?: emptyList(),
                    director = (o["director"] as? JsonArray)?.mapNotNull { (it as? kotlinx.serialization.json.JsonPrimitive)?.contentOrNull } ?: emptyList(),
                    trailer = o["trailer"]?.jsonPrimitive?.contentOrNull,
                )
            }
        }.getOrDefault(emptyMap())
    }

    fun versionInfo(directoryUrl: String): VersionInfo? = runCatching {
        val text = getText("${directoryUrl.trimEnd('/')}/app/version.json", timeoutMs = 5_000, deadlineMs = 8_000).text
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
