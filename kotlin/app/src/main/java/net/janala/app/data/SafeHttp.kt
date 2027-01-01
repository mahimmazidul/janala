// Safe, bounded HTTP + URL helpers. Port of packages/core/src/net.ts and http.ts.
// Every unknown-server request has a total deadline and a hard byte cap: some BDIX servers never stop answering.
package net.janala.app.data

import okhttp3.Call
import okhttp3.ConnectionPool
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.net.URI
import java.net.URL
import java.net.URLDecoder
import java.util.concurrent.TimeUnit

const val MAX_BODY = 8 * 1024 * 1024

class HttpException(val status: Int, val url: String) : IOException("HTTP $status for $url")

private val SECRET_PARAMS = setOf(
    "session", "sess", "token", "api_key", "apikey", "key", "auth", "password", "pass",
    "sid", "phpsessid", "x-emby-token",
)
private val VIDEO_EXT = Regex("""\.(mkv|mp4|m4v|avi|mov|wmv|webm|ts|m2ts|mpg|mpeg|flv|3gp)$""", RegexOption.IGNORE_CASE)
private val IMAGE_EXT = Regex("""\.(jpe?g|png|webp)$""", RegexOption.IGNORE_CASE)
private val PRIVATE_HOST = Regex("""^[a-z0-9.-]+\.[a-z]{2,}$""", RegexOption.IGNORE_CASE)

object NetPolicy { var allowLoopback = false }

val safeClient: OkHttpClient by lazy {
    OkHttpClient.Builder()
        .connectTimeout(6, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .writeTimeout(10, TimeUnit.SECONDS)
        .callTimeout(25, TimeUnit.SECONDS)
        .connectionPool(ConnectionPool(24, 2, TimeUnit.MINUTES))
        .followRedirects(true)
        .followSslRedirects(true)
        .retryOnConnectionFailure(false)
        .build()
}

data class HttpRequest(
    val url: String,
    val method: String = "GET",
    val headers: Map<String, String> = emptyMap(),
    val body: String? = null,
    val timeoutMs: Long = 8_000,
    val deadlineMs: Long = 20_000,
    val maxBytes: Int = MAX_BODY,
)

data class HttpResponse(val status: Int, val url: String, val text: String, val headers: Map<String, String>)

fun fetch(req: HttpRequest): HttpResponse {
    if (!isAllowedServerUrl(req.url)) throw IOException("Address is not allowed")
    val builder = Request.Builder().url(req.url)
    for ((k, v) in req.headers) builder.header(k, v)
    val body = req.body?.let { it.toRequestBody(null) }
    builder.method(req.method, if (req.method == "GET" || req.method == "HEAD") null else body)
    val call: Call = safeClient.newCall(builder.build())
    call.timeout().deadline(req.deadlineMs, TimeUnit.MILLISECONDS)
    call.execute().use { resp ->
        val bytes = java.io.ByteArrayOutputStream(8192)
        val source = resp.body?.source()
        if (source != null && req.method != "HEAD") {
            val buf = ByteArray(8192)
            val started = System.nanoTime()
            while (!source.exhausted()) {
                if (bytes.size() >= req.maxBytes) break
                if ((System.nanoTime() - started) / 1_000_000L > req.deadlineMs) break
                val n = source.read(buf, 0, minOf(buf.size, req.maxBytes - bytes.size()))
                if (n < 0) break
                bytes.write(buf, 0, n)
            }
        }
        val hdrs = resp.headers.toMultimap().mapValues { it.value.firstOrNull() ?: "" }
        return HttpResponse(resp.code, resp.request.url.toString(), String(bytes.toByteArray(), Charsets.UTF_8), hdrs)
    }
}

fun getText(url: String, timeoutMs: Long = 8_000, deadlineMs: Long = 20_000, maxBytes: Int = MAX_BODY, headers: Map<String, String> = emptyMap()): HttpResponse {
    val r = fetch(HttpRequest(url = url, timeoutMs = timeoutMs, deadlineMs = deadlineMs, maxBytes = maxBytes, headers = headers))
    if (r.status >= 400) throw HttpException(r.status, url)
    return r
}

fun getJson(url: String, timeoutMs: Long = 8_000, headers: Map<String, String> = emptyMap()): String {
    val t = getText(url, timeoutMs = timeoutMs, maxBytes = 2 * 1024 * 1024, headers = headers).text.trim()
    if (!t.startsWith("{") && !t.startsWith("[")) throw IOException("Not JSON")
    return t
}

fun stripSecrets(raw: String): String {
    val u = URI(raw)
    val cleanQuery = u.query?.split('&')?.filter { part ->
        val k = part.substringBefore('=').lowercase()
        k !in SECRET_PARAMS
    }?.joinToString("&")
    val host = u.host ?: ""
    val port = if (u.port > 0) ":${u.port}" else ""
    return "${u.scheme}://$host$port${u.path}${"?$cleanQuery".takeIf { !cleanQuery.isNullOrEmpty() } ?: ""}"
}

fun hasPersonalToken(raw: String): Boolean = runCatching {
    val u = URI(raw)
    !u.userInfo.isNullOrEmpty() || Regex("token|sess|auth|key|exp|sig", RegexOption.IGNORE_CASE).containsMatchIn(u.query ?: "")
}.getOrDefault(true)

fun extractSession(raw: String): String? = runCatching {
    val u = URI(raw)
    for (part in (u.query ?: "").split('&')) {
        val k = part.substringBefore('=').lowercase()
        val v = part.substringAfter('=', "")
        if (k in setOf("session", "sess", "sid", "token") && Regex("^[A-Za-z0-9_-]{8,256}$").matches(v)) return v
    }
    null
}.getOrDefault(null)

fun normalizeUrl(input: String): String {
    val trimmed = input.trim()
    if (trimmed.isEmpty()) throw IOException("Empty URL")
    val withScheme = if (Regex("^[a-z]+://", RegexOption.IGNORE_CASE).containsMatchIn(trimmed)) trimmed else "http://$trimmed"
    val u = URI(withScheme)
    if (u.scheme !in setOf("http", "https")) throw IOException("Only http/https are supported")
    val host = u.host ?: throw IOException("Invalid host")
    val path = if (u.path.isNullOrEmpty()) "/" else u.path
    val port = if (u.port > 0) ":${u.port}" else ""
    val q = u.query?.let { "?$it" } ?: ""
    return "${u.scheme.lowercase()}://${host.lowercase()}$port$path$q"
}

fun originOf(url: String): String {
    val u = URI(url)
    val port = if (u.port > 0) ":${u.port}" else ""
    return "${u.scheme}://${u.host}$port/"
}

fun resolveUrl(base: String, href: String): String = runCatching { URL(URL(base), href).toString() }.getOrDefault(href)

private fun isIPv4(host: String): Boolean {
    val p = host.split('.')
    if (p.size != 4) return false
    return p.all { it.toIntOrNull() in 0..255 }
}

private fun isPrivateIPv4(host: String): Boolean {
    if (!isIPv4(host)) return false
    val p = host.split('.').map { it.toInt() }
    return p[0] == 10 || (p[0] == 172 && p[1] in 16..31) || (p[0] == 192 && p[1] == 168) || (p[0] == 100 && p[1] in 64..127)
}

fun isForbiddenHost(hostRaw: String): Boolean {
    val h = hostRaw.lowercase().trim('[', ']')
    if (NetPolicy.allowLoopback && (h == "127.0.0.1" || h == "localhost")) return false
    if (h == "localhost" || h.endsWith(".localhost") || h == "0.0.0.0" || h == "::" || h == "::1") return true
    if (h.endsWith(".internal") || h == "metadata.google.internal") return true
    if (isIPv4(h)) {
        val p = h.split('.').map { it.toInt() }
        if (p[0] == 127 || p[0] == 0 || (p[0] == 169 && p[1] == 254) || p[0] >= 224) return true
    }
    if (h.contains(':')) return !Regex("""^f[cd][0-9a-f]{2}:""", RegexOption.IGNORE_CASE).containsMatchIn(h)
    return false
}

fun isAllowedServerUrl(raw: String): Boolean = runCatching {
    if (raw.length > 512) return false
    val u = URI(raw)
    if (u.scheme !in setOf("http", "https")) return false
    if (!u.userInfo.isNullOrEmpty()) return false
    val host = u.host ?: return false
    if (isForbiddenHost(host)) return false
    if (u.port != -1 && u.port !in 1..65535) return false
    isPrivateIPv4(host) || PRIVATE_HOST.matches(host) || isIPv4(host) || (NetPolicy.allowLoopback && host == "localhost")
}.getOrDefault(false)

/** FNV-1a 32-bit hash → base36 id, matching core/src/net.ts. */
fun hashId(s: String): String {
    var h = 0x811c9dc5.toInt()
    for (ch in s) {
        h = h xor ch.code
        h *= 0x01000193
    }
    return (h.toUInt()).toString(36)
}

fun serverIdFor(url: String): String {
    val u = URI(stripSecrets(normalizeUrl(url)))
    return hashId((u.host ?: "") + (u.path ?: "").trimEnd('/'))
}

fun decodeName(s: String): String = runCatching { URLDecoder.decode(s, "UTF-8") }.getOrDefault(s)

fun baseName(url: String): String {
    val path = URI(url).path?.trimEnd('/') ?: ""
    return decodeName(path.substringAfterLast('/'))
}

fun isVideoFile(name: String): Boolean = !Regex("""\.d\.ts$""", RegexOption.IGNORE_CASE).containsMatchIn(name) && VIDEO_EXT.containsMatchIn(name)
fun isImageFile(name: String): Boolean = IMAGE_EXT.containsMatchIn(name)
fun isSubtitleFile(name: String): Boolean = Regex("""\.(srt|vtt|ass|ssa)$""", RegexOption.IGNORE_CASE).containsMatchIn(name)
