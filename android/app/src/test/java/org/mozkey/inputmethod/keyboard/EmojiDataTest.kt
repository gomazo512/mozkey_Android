package org.mozkey.inputmethod.keyboard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The bundled emoji data and the recent list's pure update logic. */
class EmojiDataTest {

    @Test
    fun categoriesAreWellFormed() {
        val ids = EmojiData.categories.map { it.id }
        assertEquals(ids.size, ids.distinct().size)
        assertTrue(EmojiData.KAOMOJI_ID in ids)
        var emojiCount = 0
        val seen = HashSet<String>()
        for (category in EmojiData.categories) {
            assertTrue(category.id, category.label.isNotEmpty())
            assertTrue(category.id, category.items.size >= 40)
            for (item in category.items) {
                assertTrue("${category.id}: blank item", item.isNotBlank())
                assertTrue("${category.id}: duplicate $item", seen.add(item))
                // No lone surrogates and no orphaned joiner / variation
                // selector: every item must render as one glyph cluster.
                assertTrue(item, !item.startsWith("\uFE0F"))
                assertTrue(item, !item.startsWith("\u200D") && !item.endsWith("\u200D"))
                var i = 0
                while (i < item.length) {
                    val cp = item.codePointAt(i)
                    assertTrue(item, cp !in 0xD800..0xDFFF)
                    i += Character.charCount(cp)
                }
            }
            if (category.id != EmojiData.KAOMOJI_ID) emojiCount += category.items.size
        }
        assertTrue("only $emojiCount emoji", emojiCount >= 400)
    }

    @Test
    fun recentRoundTripsZwJAndKaomoji() {
        val items = listOf("😀", "(╯°□°）╯︵ ┻━┻", "❤️", "m(_ _)m")
        assertEquals(items, RecentEmojis.parse(RecentEmojis.serialize(items)))
        assertEquals(emptyList<String>(), RecentEmojis.parse(null))
        assertEquals(emptyList<String>(), RecentEmojis.parse(""))
    }

    @Test
    fun recentUpdateMovesToFrontAndCaps() {
        assertEquals(listOf("😀"), RecentEmojis.updated(emptyList(), "😀"))
        assertEquals(
            listOf("😀", "🐶", "🍣"),
            RecentEmojis.updated(listOf("🐶", "😀", "🍣"), "😀"),
        )
        val many = (1..RecentEmojis.MAX + 5).map { "e$it" }
        val capped = RecentEmojis.updated(many, "new")
        assertEquals(RecentEmojis.MAX, capped.size)
        assertEquals("new", capped.first())
        // Parsing a stored list also drops duplicates and caps.
        val stored = RecentEmojis.serialize(many + many)
        assertEquals(RecentEmojis.MAX, RecentEmojis.parse(stored).size)
    }
}
