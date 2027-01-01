// Server detection + connectors for BDIX directory, Live TV and media-server panels.
// Port of packages/core/src/detect.ts and packages/core/src/connectors/* with coroutine-bounded crawling.
package net.janala.app.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import net.janala.app.domain.categorize
import net.janala.app.domain.isGroupingFolder
import net.janala.app.domain.isJunkFolder
import net.janala.app.domain.looksLikeSeriesContainer
import net.janala.app.domain.parseName
import java.net.URI
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

data class Detection(
    val kind: ServerKind,
    val name: String,
    val url: String,
    val roots: List<String> = emptyList(),
    val secret: ServerSecret? = null,
    val discovered: List<String> = emptyList(),
)

data class Resolved(
    val files: List<MediaFile> = emptyList(),
    val episodes: List<Episode> = emptyList(),
    val poster: String? = null,
    val overview: String? = null,
)

private val ANCHOR = Regex("""<a\b[^>]*\bhref\s*=\s*(?:"([^"]*)"|'([^']*)'|([^\s>]+))[^>]*>([\s\S]*?)</a>""", RegexOption.IGNORE_CASE)
private val TITLE_TAG = Regex("""<title[^>]*>([\s\S]*?)</title>""", RegexOption.IGNORE_CASE)
private val MONTHS = mapOf("jan" to 0, "feb" to 1, "mar" to 2, "apr" to 3, "may" to 4, "jun" to 5,
    "jul" to 6, "aug" to 7, "sep" to 8, "oct" to 9, "nov" to 10, "dec" to 11)
private val POSTER_NAMES = listOf("a_AL_.jpg", "poster.jpg", "folder.jpg", "cover.jpg")
private val SECRET_PARAM = Regex("""^(sess|session|sessionid|sid|token|auth|key|hash|sig|sign|signature|exp|expire|expires|wmsauthsign|hdnts|st|e|ts|nonce)=""", RegexOption.IGNORE_CASE)

private fun cleanHtml(s: String): String = s.replace(Regex("""<[^>]+>"""), " ").replace(Regex("""\s+"""), " ").trim()
private fun htmlEntities(s: String): String = s.replace("&amp;", "&").replace("&quot;", "\"").replace("&#39;", "'").replace("&nbsp;", " ")

fun anchors(html: String, base: String): List<Pair<String, Int>> {
    val out = ArrayList<Pair<String, Int>>()
    for (m in ANCHOR.findAll(html)) {
        val href = htmlEntities(m.groupValues[1].ifEmpty { m.groupValues[2].ifEmpty { m.groupValues[3] } })
        if (href.startsWith("#") || href.startsWith("javascript:") || href.startsWith("mailto:")) continue
        out.add(resolveUrl(base, href) to m.range.first)
    }
    return out
}

fun titleOf(html: String): String = TITLE_TAG.find(html)?.groupValues?.get(1)?.let { cleanHtml(htmlEntities(it)) } ?: ""

fun discoverLinks(html: String, base: String): List<String> {
    val baseUri = runCatching { URI(base) }.getOrNull() ?: return emptyList()
    val baseOrigin = "${baseUri.scheme}://${baseUri.host}${if (baseUri.port > 0) ":${baseUri.port}" else ""}"
    val seen = LinkedHashSet<String>()
    for ((u, _) in anchors(html, base)) {
        val p = runCatching { URI(u) }.getOrNull() ?: continue
        val origin = "${p.scheme}://${p.host}${if (p.port > 0) ":${p.port}" else ""}"
        if (origin == baseOrigin && p.path == "/") continue
        if (p.path.endsWith('/') || isVideoFile(p.path) || isImageFile(p.path)) {
            if (isAllowedServerUrl(u)) seen.add(u)
        }
        if (seen.size >= 60) break
    }
    return seen.toList()
}

private fun parseListingDate(text: String): Long = runCatching {
    Regex("""(\d{4})-(\d{2})-(\d{2})[ T](\d{2}):(\d{2})""").find(text)?.let {
        val a = it.destructured
        return java.util.Calendar.getInstance(java.util.TimeZone.getDefault()).apply {
            clear(); set(a.component1().toInt(), a.component2().toInt() - 1, a.component3().toInt(), a.component4().toInt(), a.component5().toInt())
        }.timeInMillis
    }
    Regex("""(\d{1,2})-([A-Za-z]{3})-(\d{4}) (\d{2}):(\d{2})""").find(text)?.let {
        val d = it.destructured
        val mon = MONTHS[d.component2().lowercase()] ?: return 0L
        return java.util.Calendar.getInstance().apply { clear(); set(d.component3().toInt(), mon, d.component1().toInt(), d.component4().toInt(), d.component5().toInt()) }.timeInMillis
    }
    0L
}.getOrDefault(0L)

private fun parseSize(text: String): Long {
    val m = Regex("""(?:^|\s)(\d+(?:\.\d+)?)\s*([KMGT])i?B?(?:\s|$)""", RegexOption.IGNORE_CASE).find(text)
        ?: Regex("""(?:^|\s)(\d{4,})(?:\s|$)""").find(text) ?: return 0
    val n = m.groupValues[1].toDoubleOrNull() ?: return 0
    val mul = when ((m.groupValues.getOrNull(2) ?: "").uppercase(Locale.ROOT)) {
        "K" -> 1024.0; "M" -> 1024.0 * 1024; "G" -> 1024.0 * 1024 * 1024
        "T" -> 1024.0 * 1024 * 1024 * 1024; else -> 1.0
    }
    return (n * mul).toLong()
}

/** Parse direct-child links from an h5ai or Apache/nginx/lighttpd HTML listing. */
fun htmlList(html: String, pageUrl: String): List<DirEntry> {
    val base = runCatching { URI(pageUrl) }.getOrNull() ?: return emptyList()
    val dirPath = if (base.path.endsWith('/')) base.path else "${base.path}/"
    val origin = "${base.scheme}://${base.host}${if (base.port > 0) ":${base.port}" else ""}"
    val seen = HashSet<String>()
    val out = ArrayList<DirEntry>()
    for ((url, pos) in anchors(html, pageUrl)) {
        val u = runCatching { URI(url) }.getOrNull() ?: continue
        val uOrigin = "${u.scheme}://${u.host}${if (u.port > 0) ":${u.port}" else ""}"
        if (uOrigin != origin || !u.query.isNullOrEmpty() || !u.path.startsWith(dirPath)) continue
        val rest = u.path.substring(dirPath.length)
        val isDir = rest.endsWith('/')
        val seg = if (isDir) rest.dropLast(1) else rest
        if (seg.isEmpty() || seg.contains('/') || !seen.add(seg)) continue
        val tail = html.substring(pos, (pos + 400).coerceAtMost(html.length))
            .split(Regex("""\n|</tr>""", RegexOption.IGNORE_CASE)).firstOrNull().orEmpty()
            .replace(Regex("""<[^>]+>"""), " ")
        out.add(DirEntry(decodeName(seg), url, isDir, if (isDir) 0 else parseSize(tail), parseListingDate(tail)))
    }
    return out
}

/** h5ai JSON API, falling back to HTML when disabled. */
fun h5aiList(html: String, dirUrl: String): List<DirEntry> = htmlList(html, dirUrl)

suspend fun listDirectory(dirUrl: String): List<DirEntry> = withContext(Dispatchers.IO) {
    val u = URI(dirUrl)
    val path = if (u.path.endsWith('/')) u.path else "${u.path}/"
    val origin = "${u.scheme}://${u.host}${if (u.port > 0) ":${u.port}" else ""}"
    val baseUrl = "$origin$path"
    try {
        val body = """{"action":"get","items":{"href":"$path","what":1}}"""
        val res = fetch(HttpRequest(
            url = "$baseUrl?", method = "POST",
            headers = mapOf("Content-Type" to "application/json", "Accept" to "application/json"),
            body = body, timeoutMs = 12_000, deadlineMs = 20_000, maxBytes = 2 * 1024 * 1024,
        ))
        val items = (janalaJson.parseToJsonElement(res.text).jsonObject["items"] as? JsonArray)
            ?: throw IllegalStateException("no items")
        val dir = decodeName(path)
        val out = ArrayList<DirEntry>()
        for (el in items) {
            val obj = el as? JsonObject ?: continue
            val href = obj["href"]?.jsonPrimitive?.contentOrNull ?: continue
            val decoded = decodeName(href)
            if (decoded == dir || !decoded.startsWith(dir)) continue
            val rest = decoded.substring(dir.length)
            val isDir = rest.endsWith('/')
            val seg = if (isDir) rest.dropLast(1) else rest
            if (seg.isEmpty() || seg.contains('/')) continue
            val encoded = if (Regex("""%[0-9a-f]{2}""", RegexOption.IGNORE_CASE).containsMatchIn(href)) href else runCatching { URI(null, null, href, null).rawPath }.getOrDefault(href)
            out.add(DirEntry(seg, origin + encoded, isDir, obj["size"]?.jsonPrimitive?.longOrNull ?: 0, obj["time"]?.jsonPrimitive?.longOrNull ?: 0))
        }
        if (out.isNotEmpty()) return@withContext out
    } catch (_: Exception) { /* h5ai API disabled → HTML */ }
    val html = getText(baseUrl, timeoutMs = 12_000, deadlineMs = 20_000, maxBytes = 3 * 1024 * 1024)
    htmlList(html.text, html.url)
}

fun fileFormat(url: String): String = when {
    Regex("""\.m3u8(\?|$)|/index\.m3u8""", RegexOption.IGNORE_CASE).containsMatchIn(url) -> "hls"
    Regex("""\.mpd(\?|$)""", RegexOption.IGNORE_CASE).containsMatchIn(url) -> "dash"
    else -> "file"
}

fun stableUrl(url: String): String {
    val q = url.indexOf('?')
    if (q < 0) return url
    val keep = url.substring(q + 1).split('&').filter { !SECRET_PARAM.containsMatchIn(it) }
    return url.substring(0, q) + if (keep.isEmpty()) "" else "?" + keep.joinToString("&")
}

suspend fun detectServer(input: String): Detection = withContext(Dispatchers.IO) {
    val url = normalizeUrl(input)
    if (!isAllowedServerUrl(url)) throw IllegalStateException("This address is not allowed")
    val session = extractSession(url)
    val res = try { getText(url, timeoutMs = 8_000, deadlineMs = 16_000, maxBytes = 2 * 1024 * 1024) }
    catch (e: HttpException) { if (e.status !in setOf(401, 403)) throw e; HttpResponse(e.status, url, "", emptyMap()) }
    val final = res.url
    val text = res.text
    val name = cleanName(titleOf(text).ifEmpty { URI(final).host.orEmpty() })
    val discovered = discoverLinks(text, final)
    val rootPath = URI(final).path.orEmpty()
    val roots = if (rootPath != "/" && rootPath.endsWith("/")) listOf(decodeName(rootPath)) else emptyList()
    val base = originOf(final)

    if (text.trimStart().startsWith("#EXTM3U")) return@withContext Detection(ServerKind.M3U, name.ifEmpty { "IPTV playlist" }, final, emptyList(), null, discovered)
    if (Regex("channel_logo|/api/channels|LiveTV", RegexOption.IGNORE_CASE).containsMatchIn(text)) {
        runCatching {
            val arr = janalaJson.parseToJsonElement(getJson(base + "api/channels", 6_000))
            if (arr is JsonArray && arr.isNotEmpty()) {
                val label = if (name == "LiveTV") "Live TV ${URI(base).host}" else name
                return@withContext Detection(ServerKind.LIVETV, label, base, emptyList(), null, discovered)
            }
        }
    }
    if (Regex("h5ai", RegexOption.IGNORE_CASE).containsMatchIn(text)) return@withContext Detection(ServerKind.H5AI, name, base, roots, null, discovered)
    if (Regex("""<title>\s*Index of\s*/|<h1>\s*Index of\s*/""", RegexOption.IGNORE_CASE).containsMatchIn(text))
        return@withContext Detection(ServerKind.AUTOINDEX, name, base, roots, null, discovered)
    if (Regex("""dashboard\.php\?session=|player\.php\?session=|dashboard\.php""", RegexOption.IGNORE_CASE).containsMatchIn(text) || final.contains("dashboard.php")) {
        val s = session ?: extractSession(final)
        return@withContext Detection(ServerKind.SOFTIN, name, base, emptyList(), s?.let { ServerSecret(session = it) }, discovered)
    }
    if (Regex("""/watch/(movie|series)/""", RegexOption.IGNORE_CASE).containsMatchIn(text))
        return@withContext Detection(ServerKind.FLIXHUB, name, base, emptyList(), null, discovered)
    if (Regex("""load_more_movies\.php|(view|tview)\.php\?id=\d+""", RegexOption.IGNORE_CASE).containsMatchIn(text))
        return@withContext Detection(ServerKind.CMS, name, base, emptyList(), null, discovered)

    for ((kind, path) in listOf("jellyfin" to "System/Info/Public", "emby" to "emby/System/Info/Public")) {
        runCatching {
            val info = janalaJson.parseToJsonElement(getJson(base + path, 6_000)).jsonObject
            if (info.containsKey("Id") || info.containsKey("ServerName")) {
                val product = info["ProductName"]?.jsonPrimitive?.contentOrNull.orEmpty()
                val k = if (Regex("emby", RegexOption.IGNORE_CASE).containsMatchIn(product) || kind == "emby") ServerKind.EMBY else ServerKind.JELLYFIN
                return@withContext Detection(k, info["ServerName"]?.jsonPrimitive?.contentOrNull ?: name, base, emptyList(), null, discovered)
            }
        }
    }
    if (discovered.size >= 2) return@withContext Detection(ServerKind.PORTAL, name, final, emptyList(), null, discovered)
    throw IllegalStateException("Could not recognise this server. Please report it so support can be added.")
}

private fun cleanName(s: String): String = htmlEntities(s)
    .replace(Regex("""\s*[-|–]\s*(h5ai|Index of.*|Apache.*|nginx.*|LiteSpeed.*)$""", RegexOption.IGNORE_CASE), "")
    .replace(Regex("""\s+"""), " ").trim()
    .take(80)

/** Fast reachability probe for the ~1000 known BDIX servers. */
suspend fun probe(url: String): Long? = withContext(Dispatchers.IO) {
    val started = System.nanoTime()
    runCatching {
        val r = fetch(HttpRequest(url = url, timeoutMs = 2_500, deadlineMs = 3_500, maxBytes = 2048))
        if (r.status < 500) (System.nanoTime() - started) / 1_000_000L else null
    }.getOrNull()
}

fun groupByHost(urls: List<String>): Map<String, List<String>> {
    val out = LinkedHashMap<String, MutableList<String>>()
    for (raw in urls) {
        runCatching {
            val u = URI(raw)
            val base = "${u.scheme}://${u.host}${if (u.port > 0) ":${u.port}" else ""}/"
            val list = out.getOrPut(base) { ArrayList() }
            val p = u.path.trimEnd('/')
            if (p.isNotEmpty()) list.add(p)
        }
    }
    return out
}

/** Bounded BFS directory crawler — never holds more than [concurrency] requests in flight. */
suspend fun walkDirectory(
    server: ServerEntry,
    maxDepth: Int = 5,
    maxItems: Int = 20_000,
    concurrency: Int = 4,
    onItem: suspend (RawItem) -> Unit,
): Int = withContext(Dispatchers.IO) {
    data class Job(val url: String, val depth: Int, val trail: List<String>)
    val roots = if (server.roots.isNotEmpty()) server.roots.map { resolveUrl(server.url, it) } else listOf(server.url)
    var queue: List<Job> = roots.map { Job(it, 0, listOf(baseName(it))) }
    val seen = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()
    var emitted = 0
    val sem = Semaphore(concurrency)
    coroutineScope {
        while (queue.isNotEmpty() && emitted < maxItems) {
            val batch = queue
            queue = emptyList()
            val results = batch.map { job ->
                async {
                    sem.withPermit {
                        if (!seen.add(job.url)) return@async emptyList<Job>() to emptyList<RawItem>()
                        val entries = runCatching { listDirectory(job.url) }.getOrDefault(emptyList())
                        val trailText = job.trail.joinToString(" / ")
                        val seriesContext = looksLikeSeriesContainer(trailText)
                        val next = ArrayList<Job>()
                        val found = ArrayList<RawItem>()
                        for (e in entries.sortedByDescending { it.mtime }) {
                            if (e.isDir) {
                                if (isJunkFolder(e.name)) continue
                                if (job.depth < maxDepth && !Regex("""(?:^|[^0-9])(19|20)\d{2}(?:[^0-9]|$)""").containsMatchIn(e.name)) {
                                    next.add(Job(e.url, job.depth + 1, job.trail + e.name))
                                    continue
                                }
                                if (isGroupingFolder(e.name)) continue
                                val p = parseName(e.name)
                                found.add(RawItem(
                                    serverId = server.id, ref = e.url, title = p.title, year = p.year,
                                    type = if (p.isSeries || seriesContext) "series" else "movie",
                                    categories = categorize(trailText, e.name),
                                    addedAt = e.mtime, quality = p.quality, tags = p.tags,
                                    posterCandidates = POSTER_NAMES.map { resolveUrl(e.url, it) },
                                ))
                            } else if (isVideoFile(e.name)) {
                                val p = parseName(e.name)
                                val file = MediaFile(e.url, e.name, e.size, p.quality, fileFormat(e.url))
                                found.add(RawItem(
                                    serverId = server.id, ref = e.url, title = p.title, year = p.year,
                                    type = if (p.episode != null || seriesContext) "series" else "movie",
                                    categories = categorize(trailText, e.name),
                                    addedAt = e.mtime, quality = p.quality, tags = p.tags,
                                    files = listOf(file),
                                ))
                            }
                        }
                        next to found
                    }
                }
            }
            for (deferred in results) {
                val (next, found) = deferred.await()
                queue = queue + next
                for (item in found) {
                    if (emitted >= maxItems) break
                    emitted++
                    onItem(item)
                }
            }
        }
    }
    emitted
}

/** Lazily resolve a title's playable files / episodes + sibling subtitles. */
suspend fun resolveDirectoryItem(server: ServerEntry, item: RawItem): Resolved = withContext(Dispatchers.IO) {
    val ref = item.ref
    val folderUrl = if (ref.endsWith('/')) ref else "$ref/"
    val entries = runCatching { listDirectory(folderUrl) }.getOrDefault(emptyList())
    val subs = entries.filter { !it.isDir && isSubtitleFile(it.name) }
        .map { SubtitleFile(it.url, it.name.substringBeforeLast('.')) }
    val files = entries.filter { !it.isDir && isVideoFile(it.name) }.map {
        MediaFile(it.url, it.name, it.size, parseName(it.name).quality, fileFormat(it.url), subs)
    }
    val poster = entries.firstOrNull { !it.isDir && isImageFile(it.name) }?.url
    val episodes = if (item.type == "series") {
        files.map { f ->
            val p = parseName(f.name)
            Episode(p.season ?: 1, p.episode ?: 0, p.title.ifEmpty { f.name }, listOf(f))
        }.sortedWith(compareBy({ it.season }, { it.episode }))
    } else emptyList()
    Resolved(if (item.type == "series") emptyList() else files, episodes, poster)
}

/** Flussonic LiveTV panel + M3U playlist parsing. */
suspend fun fetchChannels(server: ServerEntry): List<Channel> = withContext(Dispatchers.IO) {
    when (server.kind) {
        ServerKind.LIVETV -> {
            val url = resolveUrl(originOf(server.url), "api/channels")
            val arr = when (val el = janalaJson.parseToJsonElement(getJson(url, 8_000))) {
                is JsonArray -> el
                is JsonObject -> (el["channels"] ?: el["data"]) as? JsonArray ?: return@withContext emptyList()
                else -> return@withContext emptyList()
            }
            arr.take(2000).mapNotNull { e ->
                val o = e as? JsonObject ?: return@mapNotNull null
                val str = { k: String -> o[k]?.jsonPrimitive?.contentOrNull }
                val name = str("name") ?: str("title") ?: return@mapNotNull null
                val stream = str("url") ?: str("stream") ?: return@mapNotNull null
                val id = str("id") ?: name
                Channel(
                    id = id, serverId = server.id, name = name.trim(),
                    logo = str("logo")?.let { resolveUrl(server.url, it) },
                    category = str("category") ?: str("group"),
                    url = resolveUrl(server.url, stream),
                    group = str("group").orEmpty(),
                )
            }
        }
        ServerKind.M3U -> {
            val text = getText(server.url, deadlineMs = 15_000, maxBytes = 4 * 1024 * 1024).text
            parseM3u(text, server.id, server.url)
        }
        else -> emptyList()
    }
}

fun parseM3u(text: String, serverId: String, baseUrl: String): List<Channel> {
    val out = ArrayList<Channel>()
    var name = ""
    var logo: String? = null
    var group = ""
    var id = ""
    for (rawLine in text.lineSequence()) {
        val line = rawLine.trim().removePrefix("\uFEFF")
        if (line.startsWith("#EXTINF")) {
            name = Regex(""",([^,]*)$""").find(line)?.groupValues?.get(1)?.trim().orEmpty()
            logo = Regex("""tvg-logo="([^"]*)"""").find(line)?.groupValues?.get(1)
            group = Regex("""group-title="([^"]*)"""").find(line)?.groupValues?.get(1).orEmpty()
            id = Regex("""tvg-id="([^"]*)"""").find(line)?.groupValues?.get(1).orEmpty()
        } else if (line.isNotEmpty() && !line.startsWith('#')) {
            if (name.isNotEmpty()) {
                val url = resolveUrl(baseUrl, line)
                out.add(Channel(id.ifEmpty { hashId(url) }, serverId, name, logo?.let { resolveUrl(baseUrl, it) }, group, url, group))
            }
            name = ""; logo = null; group = ""; id = ""
        }
        if (out.size >= 3000) break
    }
    return out
}

/** Best-effort crawlers for Emby / Jellyfin and HTML CMS servers. */
suspend fun scanMediaServer(server: ServerEntry, onItem: suspend (RawItem) -> Unit): Int = withContext(Dispatchers.IO) {
    var count = 0
    try {
        when (server.kind) {
            ServerKind.JELLYFIN, ServerKind.EMBY -> {
                val prefix = if (server.kind == ServerKind.EMBY) "emby/" else ""
                val headers = server.secret?.token?.let { mapOf("X-Emby-Token" to it) } ?: emptyMap()
                val userId = server.secret?.userId ?: runCatching {
                    val users = janalaJson.parseToJsonElement(getJson(resolveUrl(server.url, "${prefix}Users"), 6_000, headers)) as JsonArray
                    (users.firstOrNull() as? JsonObject)?.get("Id")?.jsonPrimitive?.contentOrNull
                }.getOrNull().orEmpty()
                val url = resolveUrl(server.url, "${prefix}Users/$userId/Items?Recursive=true&Fields=DateCreated,Genres,ProviderIds&Limit=10000")
                val items = (janalaJson.parseToJsonElement(getJson(url, 12_000, headers)).jsonObject["Items"] as? JsonArray) ?: emptyList()
                for (el in items) {
                    val o = el as? JsonObject ?: continue
                    val title = o["Name"]?.jsonPrimitive?.contentOrNull ?: continue
                    val type = o["Type"]?.jsonPrimitive?.contentOrNull ?: ""
                    if (type !in setOf("Movie", "Series")) continue
                    val year = o["ProductionYear"]?.jsonPrimitive?.intOrNull
                    val id = o["Id"]?.jsonPrimitive?.contentOrNull ?: hashId(title)
                    val added = o["DateCreated"]?.jsonPrimitive?.contentOrNull.orEmpty()
                    val genres = (o["Genres"] as? JsonArray)?.mapNotNull { (it as? kotlinx.serialization.json.JsonPrimitive)?.contentOrNull } ?: emptyList()
                    val itemUrl = resolveUrl(server.url, "${prefix}Users/$userId/Items/$id")
                    count++
                    onItem(RawItem(
                        serverId = server.id, ref = itemUrl, title = title, year = year,
                        type = if (type == "Series") "series" else "movie",
                        categories = categorize(genres.joinToString(" "), title),
                        addedAt = runCatching { java.time.Instant.parse(added).toEpochMilli() }.getOrDefault(0L),
                        poster = resolveUrl(server.url, "${prefix}Items/$id/Images/Primary"),
                    ))
                    if (count >= 15_000) break
                }
            }
            ServerKind.CMS, ServerKind.FLIXHUB, ServerKind.SOFTIN, ServerKind.PORTAL -> {
                val html = getText(server.url, deadlineMs = 15_000, maxBytes = 3 * 1024 * 1024).text
                // Generic title extraction from links that look like movie / watch / tview URLs.
                val seen = HashSet<String>()
                for ((u, pos) in anchors(html, server.url)) {
                    if (!Regex("""/(watch|movie|view|tview|film|detail)""", RegexOption.IGNORE_CASE).containsMatchIn(u)) continue
                    val label = cleanHtml(ANCHOR.findAll(html).firstOrNull { it.range.first == pos }?.groupValues?.get(4).orEmpty())
                    if (label.length < 2 || !seen.add(label.lowercase())) continue
                    val p = parseName(label)
                    count++
                    onItem(RawItem(serverId = server.id, ref = u, title = p.title, year = p.year,
                        type = if (p.isSeries) "series" else "movie", categories = categorize(label),
                        quality = p.quality, tags = p.tags, files = listOf(MediaFile(u, label, format = "web"))))
                    if (count >= 5_000) break
                }
            }
            else -> Unit
        }
    } catch (_: Exception) { /* server went away; keep what we already streamed */ }
    count
}

private val concurrentProbes = ConcurrentHashMap<String, Long>()
fun lastProbe(url: String): Long = concurrentProbes[url] ?: 0L
fun recordProbe(url: String, ms: Long) { concurrentProbes[url] = ms }
