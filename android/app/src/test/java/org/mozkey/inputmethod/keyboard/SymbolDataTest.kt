package org.mozkey.inputmethod.keyboard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The symbol picker's bundled data and its recent list. */
class SymbolDataTest {

    @Test
    fun categoriesAreGboardGroupedWithNoDuplicates() {
        assertEquals(
            listOf("一般", "括弧", "矢印", "数学", "数字", "図形"),
            SymbolData.categories.map { it.label },
        )
        val all = SymbolData.categories.flatMap { it.items }
        assertEquals("duplicate symbols", all.size, all.distinct().size)
        for (category in SymbolData.categories) {
            assertTrue(category.label, category.items.size >= 20)
            assertTrue(category.label, category.items.none { it.isBlank() })
        }
        // The old flick symbols stay reachable in the picker.
        for (symbol in listOf("!", "?", "#")) {
            assertTrue(symbol, symbol in all)
        }
    }

    @Test
    fun recentSymbolsMoveToFrontAndCapAtThirty() {
        var recent = emptyList<String>()
        for (i in 1..35) recent = RecentEmojis.updated(recent, "s$i")
        assertEquals(30, recent.size)
        assertEquals("s35", recent.first())
        recent = RecentEmojis.updated(recent, "s20")
        assertEquals("s20", recent.first())
        assertEquals(30, recent.size)
        assertEquals(recent, RecentEmojis.parse(RecentEmojis.serialize(recent)))
    }
}
