// Live TV channel health: probes streams on the current ISP and keeps only channels that really play.
// Port of the core rules in apps/web/src/lib/channelHealth.ts ("no answer may be our own line").
package net.janala.app.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import net.janala.app.domain.StallGuard
import net.janala.app.domain.liveCatRank
import net.janala.app.domain.liveInfo

data class ChannelHealth(var ok: Int = 0, var fail: Int = 0, var lastCheck: Long = 0)

class LiveRepository(private val repo: CatalogRepository) {
    private val health = HashMap<String, ChannelHealth>()
    private val probeSem = Semaphore(6)
    private val _healthyIds = MutableStateFlow<Set<String>>(emptySet())
    val healthyIds = _healthyIds.asStateFlow()

    val stallGuard = StallGuard()

    suspend fun checkAll(onProgress: (Int, Int) -> Unit = { _, _ -> }) = withContext(Dispatchers.Default) {
        val list = repo.channels.value
        if (list.isEmpty()) return@withContext
        // One check per unique URL; many servers share identical channel copies.
        val byUrl = list.distinctBy { stableUrl(it.url) }
        val done = java.util.concurrent.atomic.AtomicInteger(0)
        byUrl.map { ch ->
            async {
                probeSem.withPermit {
                    val ok = checkStream(stableUrl(ch.url))
                    synchronized(health) {
                        for (c in list) {
                            if (stableUrl(c.url) == stableUrl(ch.url)) {
                                val h = health.getOrPut(c.id) { ChannelHealth() }
                                if (ok) h.ok++ else h.fail++
                                h.lastCheck = System.currentTimeMillis()
                            }
                        }
                    }
                    onProgress(done.incrementAndGet(), byUrl.size)
                }
            }
        }.forEach { it.await() }
        // "No answer may be our own line": if almost everything failed, don't mark channels dead.
        val totalOk = synchronized(health) { health.values.sumOf { it.ok } }
        val networkOk = totalOk > 3 || byUrl.size < 10
        if (networkOk) {
            _healthyIds.value = list.filter { synchronized(health) { (health[it.id]?.ok ?: 0) > (health[it.id]?.fail ?: 0) } }
                .map { it.id }.toSet()
        } else {
            _healthyIds.value = list.map { it.id }.toSet()
        }
    }

    private fun checkStream(url: String): Boolean = runCatching {
        val r = fetch(HttpRequest(url = url, method = "GET", deadlineMs = 4_000, maxBytes = 4096))
        val ct = r.headers["content-type"].orEmpty().lowercase()
        r.status in 200..399 && (ct.contains("video") || ct.contains("mpeg") || ct.contains("octet-stream") || ct.isEmpty() || r.text.isNotEmpty())
    }.getOrDefault(false)

    fun markFailed(channelId: String) {
        synchronized(health) {
            val h = health.getOrPut(channelId) { ChannelHealth() }
            h.fail++
        }
    }

    fun markPlayed(channelId: String) {
        synchronized(health) {
            val h = health.getOrPut(channelId) { ChannelHealth() }
            h.ok++
        }
        _healthyIds.value = _healthyIds.value + channelId
    }

    /** Channel copies grouped by normalised name, ordered by category tab and health. */
    fun groupedChannels(): Map<String, List<Channel>> {
        val hidden = repo.store.hiddenCats
        val ok = healthyIds.value
        val byKey = LinkedHashMap<String, MutableList<Channel>>()
        for (c in repo.channels.value) {
            val info = liveInfo(c.category, c.name, c.id)
            if (hidden.isNotEmpty() && net.janala.app.domain.isLiveHidden(info.cats, hidden)) continue
            val key = net.janala.app.domain.liveKey(c.name) + info.region
            byKey.getOrPut(key) { ArrayList() }.add(c)
        }
        val result = LinkedHashMap<String, MutableList<Channel>>()
        for (copies in byKey.values) {
            val best = copies.firstOrNull { it.id in ok } ?: copies.first()
            val info = liveInfo(best.category, best.name, best.id)
            for (cat in info.cats.sortedBy { liveCatRank(it) }) {
                result.getOrPut(cat) { ArrayList() }.add(best)
            }
        }
        return result.mapValues { (_, list) -> list.sortedBy { it.name.lowercase() } }
    }
}
