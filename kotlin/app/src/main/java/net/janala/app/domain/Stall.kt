// Live TV stall detection and server-copy failover. Port of packages/core/src/stall.ts.
package net.janala.app.domain

object Stall {
    const val START_MS = 12_000L
    const val START_MORE_MS = 8_000L
    const val STOP_MS = 10_000L
    const val WINDOW_MS = 60_000L
    const val MAX_STOPS = 4
}

class StallGuard {
    var shown: Boolean = false
        private set
    private var startMs: Long = Stall.START_MS
    private var since: Long? = null
    private val stops = ArrayDeque<Long>()

    /** more = another server has the same channel: wait less for a first picture. */
    fun opened(now: Long, more: Boolean = false) {
        startMs = if (more) Stall.START_MORE_MS else Stall.START_MS
        shown = false
        since = now
        stops.clear()
    }

    fun stopped(now: Long) {
        if (since != null) return
        since = now
        if (shown) stops.addLast(now)
    }

    fun moved() {
        shown = true
        since = null
    }

    /** paused / hidden: this time doesn't count. */
    fun idle(now: Long) {
        if (since != null) since = now
    }

    fun bad(now: Long): Boolean {
        val s = since
        if (s != null && now - s >= if (shown) Stall.STOP_MS else startMs) return true
        while (stops.isNotEmpty() && now - stops.first() > Stall.WINDOW_MS) stops.removeFirst()
        return stops.size >= Stall.MAX_STOPS
    }
}

enum class LiveFail { SLOW, STALL, ENDED, VLC }

class CopyTries(private val copies: Int, var at: Int = 0, private val max: Int = 4) {
    private var opened = 1
    private var again = false
    private val used = HashSet<Int>(listOf(at))

    val more: Boolean get() = opened < max && used.size < copies

    fun next(why: LiveFail, playedMs: Long): Int? {
        if (playedMs >= 5 * 60_000L) {
            opened = 1
            again = false
            used.clear()
            used.add(at)
        }
        if (opened >= max) return null
        val fresh = !again && why != LiveFail.SLOW && (playedMs > 0 || (copies == 1 && why != LiveFail.STALL))
        if (fresh) {
            again = true
        } else {
            var i = 0
            while (used.contains(i)) i++
            if (i >= copies) return null
            used.add(i)
            at = i
            again = false
        }
        opened++
        return at
    }
}
