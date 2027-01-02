// JVM unit tests for the ported core rules (run in GitHub Actions, no emulator needed).
package net.janala.app

import net.janala.app.data.RawItem
import net.janala.app.data.Title
import net.janala.app.domain.StallGuard
import net.janala.app.domain.CopyTries
import net.janala.app.domain.LiveFail
import net.janala.app.domain.buildCatalog
import net.janala.app.domain.categorize
import net.janala.app.domain.isCamName
import net.janala.app.domain.isGroupingFolder
import net.janala.app.domain.parseName
import net.janala.app.domain.searchTitles
import net.janala.app.domain.titleKey
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class JanalaCoreTest {
    @Test fun parsesMessyBdixName() {
        val p = parseName("Death of a Unicorn (2025) 1080p BluRay x265 HEVC ESub [Dual Audio][Hindi 5.1+English 5.1] -HDHub.mkv")
        assertEquals("Death of a Unicorn", p.title)
        assertEquals(2025, p.year)
        assertEquals("1080p", p.quality)
        assertTrue(p.tags.contains("Dual Audio"))
        assertTrue(p.tags.contains("Hindi"))
    }

    @Test fun parsesEpisode() {
        val p = parseName("Breaking Bad S03E05 720p.mkv")
        assertEquals("Breaking Bad", p.title)
        assertEquals(3, p.season)
        assertEquals(5, p.episode)
        assertTrue(p.isSeries)
    }

    @Test fun detectsCamAndGroupingFolders() {
        assertTrue(isCamName("Movie (2025) 1080p HD-CAM.mkv"))
        assertFalse(isCamName("Movie (2025) 1080p BluRay.mkv"))
        assertTrue(isGroupingFolder("2025 1080p"))
        assertTrue(isGroupingFolder("Season 1"))
        assertFalse(isGroupingFolder("Jailer 2 (2026)"))
    }

    @Test fun categoriesAndTitleKeys() {
        assertTrue(categorize("Bangla Movies / 2025").contains("Bangla"))
        val parsed = parseName("dark knight (2008) 1080p.mkv")
        assertEquals(titleKey("The Dark Knight", 2008, "movie"), titleKey(parsed.title, parsed.year, "movie"))
    }

    @Test fun mergesSourcesIntoOneCard() {
        val a = RawItem("s1", "/a", "Interstellar", 2014, categories = listOf("English"), hits = 10)
        val b = RawItem("s2", "/b", "Interstellar", 2014, categories = listOf("4K"), hits = 20, quality = "2160p")
        val titles = buildCatalog(listOf(a, b))
        assertEquals(1, titles.size)
        assertEquals(2, titles[0].sources.size)
        assertEquals(30, titles[0].hits)
        assertEquals("2160p", titles[0].quality)
        assertTrue(titles[0].categories.containsAll(listOf("English", "4K")))
    }

    @Test fun searchIsTypoTolerant() {
        val t = Title(key = "k", title = "Interstellar", year = 2014)
        val hits = searchTitles(listOf(t), "Interstelar")
        assertEquals(1, hits.size)
    }

    @Test fun stallGuardAndCopyTries() {
        val g = StallGuard()
        g.opened(0, more = true)
        assertFalse(g.bad(5_000))
        assertTrue(g.bad(9_000))
        g.moved()
        assertFalse(g.bad(20_000))
        val c = CopyTries(3, at = 0)
        assertEquals(1, c.next(LiveFail.STALL, 0))
        assertEquals(2, c.next(LiveFail.STALL, 0))
        assertEquals(null, c.next(LiveFail.STALL, 0))
    }

    @Test fun catalogMetaKeyMatchesTitleKey() {
        assertEquals(
            titleKey("Less Than Evil", 2018, "series"),
            net.janala.app.data.DirectoryClient.metaKeyFromId("janala:series:lessthanevil:2018"),
        )
        assertEquals(
            titleKey("The Dark Knight", 2008, "movie"),
            net.janala.app.data.DirectoryClient.metaKeyFromId("janala:movie:darkknight:2008"),
        )
        assertEquals(null, net.janala.app.data.DirectoryClient.metaKeyFromId("bogus"))
    }
}
