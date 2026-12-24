package org.mozkey.inputmethod.keyboard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Clipboard history rules: expiry, pinning, caps, duplicates, storage. */
class ClipboardHistoryTest {

    private val hour = ClipboardHistory.EXPIRY_MS
    private val now = 1_700_000_000_000L

    private fun texts(entries: List<ClipboardHistory.Entry>) = entries.map { it.text }

    @Test
    fun sensitiveAndBlankCopiesAreNotRecorded() {
        assertFalse(ClipboardHistory.shouldRecord("secret", sensitive = true))
        assertFalse(ClipboardHistory.shouldRecord("", sensitive = false))
        assertFalse(ClipboardHistory.shouldRecord("  \n ", sensitive = false))
        assertFalse(ClipboardHistory.shouldRecord(null, sensitive = false))
        assertFalse(
            ClipboardHistory.shouldRecord(
                "x".repeat(ClipboardHistory.MAX_TEXT_LENGTH + 1), sensitive = false))
        assertTrue(ClipboardHistory.shouldRecord("hello", sensitive = false))
    }

    @Test
    fun normalItemsExpireAfterOneHourPinnedStay() {
        val entries = listOf(
            ClipboardHistory.Entry("pinned", now - 2 * hour, pinned = true),
            ClipboardHistory.Entry("fresh", now - hour + 1, pinned = false),
            ClipboardHistory.Entry("stale", now - hour, pinned = false),
            ClipboardHistory.Entry("older", now - 2 * hour, pinned = false),
        )
        assertEquals(listOf("pinned", "fresh"), texts(ClipboardHistory.prune(entries, now)))
    }

    @Test
    fun addPutsNewestFirstAndCapsNormalItems() {
        var entries = emptyList<ClipboardHistory.Entry>()
        for (i in 1..ClipboardHistory.MAX_NORMAL + 5) {
            entries = ClipboardHistory.add(entries, "item$i", now + i, now + i)
        }
        assertEquals(ClipboardHistory.MAX_NORMAL, entries.size)
        assertEquals("item${ClipboardHistory.MAX_NORMAL + 5}", entries.first().text)
        assertEquals("item6", entries.last().text)
    }

    @Test
    fun duplicateMovesToFrontWithoutDuplicating() {
        var entries = ClipboardHistory.add(emptyList(), "a", now, now)
        entries = ClipboardHistory.add(entries, "b", now + 1, now + 1)
        entries = ClipboardHistory.add(entries, "a", now + 2, now + 2)
        assertEquals(listOf("a", "b"), texts(entries))
        assertEquals(now + 2, entries.first().timestampMs)
    }

    @Test
    fun sameClipSeenAgainDoesNotRefreshExpiry() {
        val entries = ClipboardHistory.add(emptyList(), "a", now, now)
        // The keyboard opens again half an hour later and re-reads the
        // same clip (same clipboard timestamp): nothing changes.
        val again = ClipboardHistory.add(entries, "a", now, now + hour / 2)
        assertEquals(entries, again)
        // A real re-copy has a newer clipboard timestamp and refreshes.
        val recopied = ClipboardHistory.add(entries, "a", now + hour / 2, now + hour / 2)
        assertEquals(now + hour / 2, recopied.first().timestampMs)
    }

    @Test
    fun pinnedDuplicateStaysPinned() {
        var entries = ClipboardHistory.add(emptyList(), "a", now, now)
        entries = ClipboardHistory.togglePin(entries, "a", now)
        entries = ClipboardHistory.add(entries, "b", now + 1, now + 1)
        entries = ClipboardHistory.add(entries, "a", now + 2, now + 2)
        assertEquals(listOf("a", "b"), texts(entries))
        assertTrue(entries.first().pinned)
    }

    @Test
    fun pinningOrdersPinnedFirstAndCaps() {
        var entries = (1..ClipboardHistory.MAX_PINNED + 1).map {
            ClipboardHistory.Entry("item$it", now + it, pinned = false)
        }
        for (i in 1..ClipboardHistory.MAX_PINNED + 1) {
            entries = ClipboardHistory.togglePin(entries, "item$i", now + 100 + i)
        }
        // The last pin is refused: the pinned section is full.
        assertEquals(ClipboardHistory.MAX_PINNED, entries.count { it.pinned })
        assertEquals(1, entries.count { !it.pinned })
        assertTrue(entries.take(ClipboardHistory.MAX_PINNED).all { it.pinned })
    }

    @Test
    fun unpinningRestartsTheHour() {
        var entries = listOf(ClipboardHistory.Entry("a", now - 2 * hour, pinned = true))
        entries = ClipboardHistory.togglePin(entries, "a", now)
        assertEquals(listOf("a"), texts(entries))
        assertFalse(entries.first().pinned)
        assertEquals(now, entries.first().timestampMs)
        assertEquals(listOf("a"), texts(ClipboardHistory.prune(entries, now + hour - 1)))
        assertEquals(emptyList<String>(), texts(ClipboardHistory.prune(entries, now + hour)))
    }

    @Test
    fun removeAndSerializeRoundTrip() {
        val entries = listOf(
            ClipboardHistory.Entry("pin\twith\ttabs", now, pinned = true),
            ClipboardHistory.Entry("line1\nline2\r\n\\back", now + 1, pinned = false),
            ClipboardHistory.Entry("emoji 😀 and (╯°□°）╯︵ ┻━┻", now + 2, pinned = false),
        )
        assertEquals(entries, ClipboardHistory.parse(ClipboardHistory.serialize(entries)))
        assertEquals(
            listOf("pin\twith\ttabs", "emoji 😀 and (╯°□°）╯︵ ┻━┻"),
            texts(ClipboardHistory.remove(entries, "line1\nline2\r\n\\back")),
        )
        assertEquals(emptyList<ClipboardHistory.Entry>(), ClipboardHistory.parse(null))
        assertEquals(emptyList<ClipboardHistory.Entry>(), ClipboardHistory.parse(""))
        assertEquals(emptyList<ClipboardHistory.Entry>(), ClipboardHistory.parse("garbage"))
    }
}
