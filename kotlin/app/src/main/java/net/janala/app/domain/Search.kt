// Typo-tolerant search over titles, actors and directors (Bangla / English / Hindi).
package net.janala.app.domain

import net.janala.app.data.Title
import kotlin.math.min

private fun normalize(s: String): String = s.lowercase()
    .replace(Regex("""[\u0300-\u036f]"""), "")
    .replace("&", " and ")
    .replace(Regex("""[^a-z0-9\u0980-\u09ff]+"""), " ")
    .trim()

/** Damerau–Levenshtein bounded to [max] so searching 20k titles stays instant on cheap phones. */
fun editDistance(a: String, b: String, max: Int = 3): Int {
    if (a == b) return 0
    if (kotlin.math.abs(a.length - b.length) > max) return max + 1
    val prev = IntArray(b.length + 1) { it }
    val cur = IntArray(b.length + 1)
    for (i in 1..a.length) {
        cur[0] = i
        var rowMin = cur[0]
        for (j in 1..b.length) {
            val cost = if (a[i - 1] == b[j - 1]) 0 else 1
            cur[j] = min(min(cur[j - 1] + 1, prev[j] + 1), prev[j - 1] + cost)
            if (i > 1 && j > 1 && a[i - 1] == b[j - 2] && a[i - 2] == b[j - 1]) {
                cur[j] = min(cur[j], prev[j - 2] + 1)
            }
            if (cur[j] < rowMin) rowMin = cur[j]
        }
        if (rowMin > max) return max + 1
        for (j in 0..b.length) prev[j] = cur[j]
    }
    return prev[b.length]
}

fun searchTitles(titles: List<Title>, query: String, limit: Int = 120): List<Title> {
    val q = normalize(query)
    if (q.isEmpty()) return titles.sortedByDescending { it.hits }.take(limit)
    val words = q.split(Regex("""\s+""")).filter { it.isNotEmpty() }
    val scored = ArrayList<Pair<Int, Title>>(min(titles.size, 512))
    for (t in titles) {
        val hay = normalize(t.title)
        var score = 0
        var ok = true
        for (w in words) {
            val inTitle = hay.contains(w)
            val inMeta = (t.meta?.cast?.plus(t.meta?.director.orEmpty())?.joinToString(" ")?.let { normalize(it) } ?: "").contains(w)
            when {
                inTitle && hay.startsWith(w) -> score += 10
                inTitle -> score += 6
                inMeta -> score += 3
                w.length >= 4 && hay.split(' ').any { editDistance(it, w, 2) <= (if (w.length >= 7) 2 else 1) } -> score += 3
                else -> { ok = false; break }
            }
        }
        if (ok) scored.add(score + min(t.hits / 1000, 5).toInt() to t)
    }
    return scored.sortedByDescending { it.first }.take(limit).map { it.second }
}
