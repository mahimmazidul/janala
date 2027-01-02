// Central repository: loads cached state instantly, then probes and scans reachable servers
// concurrently with bounded parallelism and hard memory caps.
package net.janala.app.data

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import net.janala.app.domain.LruCache
import net.janala.app.domain.buildCatalog
import net.janala.app.domain.isCamItem
import net.janala.app.domain.titleKey
import java.util.Locale

private const val MAX_ITEMS = 50_000          // hard cap: ~30 MB of model objects even on huge libraries
private const val MAX_CHANNELS = 6_000
private const val PROBE_CONCURRENCY = 8
private const val SCAN_CONCURRENCY = 3

class CatalogRepository(val context: Context) {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val store = SafeStore(context)

    private val _settings = MutableStateFlow(store.settings)
    val settings: StateFlow<Settings> = _settings.asStateFlow()

    private val _servers = MutableStateFlow(store.servers)
    val servers: StateFlow<List<ServerEntry>> = _servers.asStateFlow()

    private val _titles = MutableStateFlow<List<net.janala.app.data.Title>>(emptyList())
    val titles: StateFlow<List<net.janala.app.data.Title>> = _titles.asStateFlow()

    private val _channels = MutableStateFlow(store.cachedChannels)
    val channels: StateFlow<List<Channel>> = _channels.asStateFlow()

    private val _progress = MutableStateFlow(Progress())
    val progress: StateFlow<Progress> = _progress.asStateFlow()

    private val _myList = MutableStateFlow(store.myList)
    val myList: StateFlow<Set<String>> = _myList.asStateFlow()

    private val _watch = MutableStateFlow(store.progress.sortedByDescending { it.updatedAt })
    val watch: StateFlow<List<WatchProgress>> = _watch.asStateFlow()

    internal val _version = MutableStateFlow<VersionInfo?>(null)
    val version: StateFlow<VersionInfo?> = _version.asStateFlow()

    private val items = ArrayList<RawItem>(store.cachedItems)
    private val metaCache = LruCache<String, Meta>(4000)
    private var metasFetched = false
    private val resolvedCache = LruCache<String, Resolved>(300)
    private var bootstrapJob: Job? = null
    private var scanJob: Job? = null

    init {
        scope.launch(Dispatchers.Default) { rebuildCatalog(store.cachedItems.isEmpty()) }
        bootstrapJob = scope.launch { bootstrap() }
    }

    fun updateSettings(transform: (Settings) -> Settings) {
        val next = transform(_settings.value)
        _settings.value = next
        store.settings = next
    }

    fun addServerOrUpdate(entry: ServerEntry) {
        val list = _servers.value.toMutableList()
        val idx = list.indexOfFirst { it.id == entry.id }
        if (idx >= 0) list[idx] = entry else list.add(entry)
        _servers.value = list
        store.servers = list
    }

    fun removeServer(id: String) {
        val list = _servers.value.filterNot { it.id == id }
        _servers.value = list
        store.servers = list
        synchronized(items) { items.removeAll { it.serverId == id } }
        rebuildCatalog(false)
    }

    fun setServerEnabled(id: String, enabled: Boolean) {
        val list = _servers.value.map { if (it.id == id) it.copy(enabled = enabled) else it }
        _servers.value = list
        store.servers = list
    }

    fun toggleMyList(key: String) {
        val next = _myList.value.toMutableSet()
        if (!next.add(key)) next.remove(key)
        _myList.value = next
        store.myList = next
    }

    fun saveSpot(spot: WatchProgress) {
        val list = _watch.value.filterNot { it.key == spot.key }.toMutableList()
        list.add(0, spot)
        val trimmed = list.take(80)
        _watch.value = trimmed
        store.progress = trimmed
        store.saveSpot(spot)
    }

    fun lastSpot(key: String): WatchProgress? = store.lastSpot(key)

    fun clearImageCache(context: Context) {
        runCatching {
            val dir = java.io.File(context.cacheDir, "image_cache")
            dir.listFiles()?.forEach { it.deleteRecursively() }
        }
    }

    private suspend fun bootstrap() = withContext(Dispatchers.IO) {
        _progress.value = Progress(label = "Loading community directory…")
        val appKey = System.getenv("JANALA_APP_KEY").orEmpty()
        val dirServers = runCatching { DirectoryClient.communityServers(_settings.value.directoryUrl, appKey) }.getOrDefault(emptyList())
        for (d in dirServers) {
            if (_servers.value.none { it.url == d.url || it.id == d.id }) {
                addServerOrUpdate(ServerEntry(
                    id = d.id.ifEmpty { serverIdFor(d.url) }, url = d.url,
                    kind = runCatching { ServerKind.valueOf(d.kind) }.getOrDefault(ServerKind.AUTOINDEX),
                    name = d.name, roots = d.roots, source = "directory",
                ))
            }
        }

        _version.value = DirectoryClient.versionInfo(_settings.value.updateUrl)

        // Probe bundled known servers in the BACKGROUND (only when we haven't done it recently):
        // probing 400 hosts must never block scanning servers we already have -- Home fills
        // dynamically from real scans first; newly discovered servers are scanned afterwards.
        val probeJob = scope.launch {
            val last = store.get<Long>("last_discovery") ?: 0L
            if (System.currentTimeMillis() - last > 3 * 24 * 3600_000L) {
                val known = DirectoryClient.knownServers(context)
                val candidates = known.filter { isAllowedServerUrl(normalizeOrNull(it.u)) }
                    .map { normalizeOrNull(it.u) }
                    .filter { _servers.value.none { s -> s.url == it } }
                    .distinct().take(400)
                _progress.value = Progress(0, candidates.size, "Finding servers on your ISP…")
                probeAll(candidates)
                store.put("last_discovery", System.currentTimeMillis())
            }
        }

        scanAll(force = false)?.join()
        probeJob.join()
        scanAll(force = false)?.join()
    }

    private fun normalizeOrNull(s: String): String = runCatching { normalizeUrl(s) }.getOrDefault("")

    /** Bounded parallel probe; adds servers that answer and can be recognised. */
    suspend fun probeAll(urls: List<String>) {
        val sem = Semaphore(PROBE_CONCURRENCY)
        val hits = ArrayList<Pair<String, Long>>()
        withContext(Dispatchers.IO) {
            val tasks = urls.chunked(40).flatMap { chunk ->
                chunk.map { url ->
                    async {
                        sem.withPermit {
                            val ms = probe(url)
                            if (ms != null) synchronized(hits) { hits.add(url to ms) }
                        }
                    }
                }
            }
            // update progress as jobs complete
            var done = 0
            for (t in tasks) { t.await(); done++; if (done % 10 == 0) _progress.value = Progress(done, tasks.size, "Finding servers…") }
        }
        for ((url, ms) in hits) {
            if (_servers.value.any { it.url == url }) continue
            runCatching { detectServer(url) }.onSuccess { d ->
                addServerOrUpdate(ServerEntry(
                    id = serverIdFor(d.url), url = d.url, kind = d.kind, name = d.name,
                    roots = d.roots, secret = d.secret, source = "discovered", reachable = true, latencyMs = ms,
                ))
            }
        }
        _progress.value = Progress(hits.size, urls.size, "Found ${hits.size} reachable servers")
    }

    suspend fun addServer(input: String): ServerEntry = withContext(Dispatchers.IO) {
        val d = detectServer(input)
        val entry = ServerEntry(
            id = serverIdFor(d.url), url = d.url, kind = d.kind, name = d.name,
            roots = d.roots, secret = d.secret, source = "user", reachable = true,
        )
        addServerOrUpdate(entry)
        scanServer(entry)
        entry
    }

    fun scanAll(force: Boolean): Job? {
        if (scanJob?.isActive == true) return scanJob
        scanJob = scope.launch {
            val targets = _servers.value.filter { it.enabled && (force || it.lastScan == 0L) }
            _progress.value = Progress(0, targets.size, "Scanning servers…")
            val sem = Semaphore(SCAN_CONCURRENCY)
            val done = java.util.concurrent.atomic.AtomicInteger(0)
            withContext(Dispatchers.IO) {
                targets.map { server ->
                    async {
                        sem.withPermit {
                            runCatching { scanServer(server) }
                            val d = done.incrementAndGet()
                            _progress.value = Progress(d, targets.size, "Scanning ${server.name}", d >= targets.size)
                        }
                    }
                }.awaitAll()
            }
            scanChannels()
            persistNow()
        }
        return scanJob
    }

    suspend fun scanServer(entry: ServerEntry) = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        val limit = when (_settings.value.tvLimit) { "fast" -> 800; "more" -> 2500; else -> 0 }
        var count = 0
        var lastRebuildMs = 0L
        val onItem: suspend (RawItem) -> Unit = onItem@{ item ->
            if (_settings.value.hideCam && isCamItem(item.title, item.ref, item.tags)) return@onItem
            synchronized(items) {
                items.add(item)
                while (items.size > MAX_ITEMS) items.removeAt(0)
            }
            count++
            val nowMs = System.currentTimeMillis()
            if (nowMs - lastRebuildMs > 3_000) {
                lastRebuildMs = nowMs
                rebuildCatalog(false)
                _progress.value = Progress(label = "${entry.name}: $count titles")
            }
        }
        when (entry.kind) {
            ServerKind.H5AI, ServerKind.AUTOINDEX -> walkDirectory(entry, maxItems = if (limit > 0) limit else 20_000, onItem = onItem)
            ServerKind.LIVETV, ServerKind.M3U -> updateChannels(entry.id, fetchChannels(entry))
            else -> scanMediaServer(entry, onItem)
        }
        addServerOrUpdate(entry.copy(reachable = true, lastScan = now))
        rebuildCatalog(true)
    }

    private fun updateChannels(serverId: String, found: List<Channel>) {
        val list = _channels.value.filterNot { it.serverId == serverId }.toMutableList()
        list.addAll(found)
        val trimmed = list.take(MAX_CHANNELS)
        _channels.value = trimmed
        store.cachedChannels = trimmed
    }

    suspend fun scanChannels() = withContext(Dispatchers.IO) {
        val liveServers = _servers.value.filter { it.kind in setOf(ServerKind.LIVETV, ServerKind.M3U) && it.enabled }
        val sem = Semaphore(4)
        liveServers.map { s ->
            async {
                sem.withPermit { runCatching { updateChannels(s.id, fetchChannels(s)) } }
            }
        }.awaitAll()
    }

    fun rebuildCatalog(withMeta: Boolean = false) {
        val snapshot = synchronized(items) { items.toList() }
        val metas = if (withMeta && !metasFetched) {
            metasFetched = true
            runCatching { DirectoryClient.catalogMeta() }.getOrDefault(emptyMap()).also {
                for ((k, v) in it) metaCache.put(k, v)
            }
        } else emptyMap()
        val map = HashMap<String, Meta>()
        for (t in snapshot) {
            val k = titleKey(t.title, t.year, t.type)
            metaCache.get(k)?.let { map[k] = it }
        }
        map.putAll(metas)
        val built = buildCatalog(snapshot, map)
        val filtered = if (_settings.value.hideCam) built.filterNot { t ->
            t.sources.all { isCamItem(it.title, it.ref, it.tags) }
        } else built
        _titles.value = filtered
    }

    suspend fun resolve(source: RawItem): Resolved {
        resolvedCache.get(source.ref)?.let { return it }
        val server = _servers.value.firstOrNull { it.id == source.serverId }
        if (source.files.isNotEmpty()) return Resolved(source.files)
        if (server == null) return Resolved()
        val r = when (server.kind) {
            ServerKind.H5AI, ServerKind.AUTOINDEX -> resolveDirectoryItem(server, source)
            else -> Resolved(source.files)
        }
        resolvedCache.put(source.ref, r)
        return r
    }

    fun bestSource(sources: List<RawItem>): RawItem? {
        if (sources.isEmpty()) return null
        val fav = _settings.value.favServers.toSet()
        return sources.sortedWith(
            compareByDescending<RawItem> { it.serverId in fav }
                .thenByDescending { _servers.value.firstOrNull { s -> s.id == it.serverId }?.latencyMs?.let { -it } ?: 0L }
                .thenByDescending { it.quality ?: "" }
        ).first()
    }

    fun persistNow() {
        store.cachedItems = synchronized(items) { items.toList() }
        store.servers = _servers.value
        store.cachedChannels = _channels.value
    }
}

private fun normalizeOrNull(s: String): String = runCatching { normalizeUrl(s) }.getOrDefault("")
fun String.uppercaseLocale(): String = uppercase(Locale.ROOT)
