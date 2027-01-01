// Merges titles from every reachable server into one Netflix-style catalog.
// Port of packages/core/src/catalog.ts with a small bounded cache for metadata.
package net.janala.app.domain

import net.janala.app.data.Meta
import net.janala.app.data.RawItem
import net.janala.app.data.Title

val HOME_ROWS = listOf(
    "Continue Watching", "Bangla", "Hindi", "English", "Anime", "Animation",
    "Dual Audio", "4K", "South Indian", "Korean", "Documentary", "Wrestling", "Foreign", "IMDb Top",
)

private val QUALITY_RANK = mapOf(
    "2160p" to 5, "1080p" to 4, "720p" to 3, "576p" to 2, "480p" to 1, "360p" to 0,
)

private val GENRE_TO_ROW = mapOf(
    "Animation" to "Animation", "Documentary" to "Documentary", "Horror" to "Horror",
    "Comedy" to "Comedy", "Action" to "Action", "Thriller" to "Thriller",
    "Romance" to "Romance", "Science Fiction" to "Sci-Fi", "Sci-Fi & Fantasy" to "Sci-Fi",
    "Crime" to "Crime", "Family" to "Family",
)

fun buildCatalog(items: Collection<RawItem>, metas: Map<String, Meta> = emptyMap()): List<Title> {
    val map = LinkedHashMap<String, Title>(items.size.coerceAtMost(8192))
    for (it in items) {
        if (it.title.isBlank()) continue
        val key = titleKey(it.title, it.year, it.type)
        val t = map.getOrPut(key) {
            Title(key = key, title = it.title, year = it.year, type = it.type)
        }
        t.sources.add(it)
        if (t.poster == null && !it.poster.isNullOrBlank()) t.poster = it.poster
        for (p in it.posterCandidates) if (t.posterCandidates.size < 6) t.posterCandidates.add(p)
        if (it.addedAt > t.addedAt) t.addedAt = it.addedAt
        t.categories.addAll(it.categories)
        t.tags.addAll(it.tags)
        val q = it.quality
        if (q != null && (QUALITY_RANK[q] ?: -1) > (QUALITY_RANK[t.quality ?: ""] ?: -1)) t.quality = q
        t.hits += it.hits
    }
    for (t in map.values) {
        val m = metas[t.key]
        if (m != null) {
            t.meta = m
            if (!m.poster.isNullOrBlank()) t.poster = m.poster
            for (g in m.genres) GENRE_TO_ROW[g]?.let { t.categories.add(it) }
        }
    }
    return map.values.toList()
}

fun buildRows(titles: List<Title>, pinned: List<String> = emptyList()): Map<String, List<Title>> {
    val byRow = LinkedHashMap<String, MutableList<Title>>()
    val order = (pinned + HOME_ROWS).distinct()
    for (row in order) byRow[row] = ArrayList()
    for (t in titles) {
        for (c in t.categories) byRow.getOrPut(c) { ArrayList() }.add(t)
    }
    val result = LinkedHashMap<String, List<Title>>()
    for ((row, list) in byRow) {
        if (list.isEmpty()) continue
        result[row] = when (row) {
            "Bangla", "Hindi", "Anime", "4K" -> list.sortedByDescending { it.addedAt }
            else -> list.sortedWith(compareByDescending<Title> { it.hits }.thenByDescending { it.addedAt })
        }
    }
    return result
}

/** LRU cache that never grows past [maxEntries]. Used for parsed items and metadata. */
class LruCache<K, V>(private val maxEntries: Int = 4000) {
    private val map = object : LinkedHashMap<K, V>(maxEntries, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<K, V>?): Boolean = size > maxEntries
    }
    @Synchronized fun get(key: K): V? = map[key]
    @Synchronized fun put(key: K, value: V) { map[key] = value }
    @Synchronized fun clear() = map.clear()
    val size: Int @Synchronized get() = map.size
}
