package org.mozkey.inputmethod.keyboard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Picker grid column counts. The first-open bug (only one column of
 * emoji, three visible) came from GridView's AUTO_FIT default measuring
 * as a single column before any width was known; the pickers now start
 * at MIN_COLUMNS and settle the count in onMeasure. These pin the
 * counts that path must produce, including that no width yields 1.
 */
class PickerColumnsTest {

    @Test
    fun emojiColumnsFollowWidthAndNeverCollapseToOne() {
        // Cover screen (~360 dp) and narrower docked widths.
        assertEquals(7, EmojiPickerView.columnsForWidthDp(360f, kaomoji = false))
        assertEquals(7, EmojiPickerView.columnsForWidthDp(200f, kaomoji = false))
        assertEquals(7, EmojiPickerView.columnsForWidthDp(0f, kaomoji = false))
        // Main / split screen.
        assertEquals(13, EmojiPickerView.columnsForWidthDp(700f, kaomoji = false))
        assertEquals(16, EmojiPickerView.columnsForWidthDp(1200f, kaomoji = false))
        for (widthDp in 0..1200 step 10) {
            assertTrue(
                "width $widthDp",
                EmojiPickerView.columnsForWidthDp(widthDp.toFloat(), kaomoji = false) >= 7,
            )
        }
    }

    @Test
    fun kaomojiColumnsAreWiderAndBounded() {
        assertEquals(3, EmojiPickerView.columnsForWidthDp(360f, kaomoji = true))
        assertEquals(6, EmojiPickerView.columnsForWidthDp(700f, kaomoji = true))
        assertEquals(3, EmojiPickerView.columnsForWidthDp(0f, kaomoji = true))
    }

    @Test
    fun symbolColumnsFollowGridWidthAndNeverCollapseToOne() {
        // Grid width excludes the 84 dp category column.
        assertEquals(5, SymbolPickerView.columnsForWidthDp(276f))
        assertEquals(5, SymbolPickerView.columnsForWidthDp(0f))
        assertEquals(11, SymbolPickerView.columnsForWidthDp(600f))
        assertEquals(16, SymbolPickerView.columnsForWidthDp(1200f))
        for (widthDp in 0..1200 step 10) {
            assertTrue(
                "width $widthDp",
                SymbolPickerView.columnsForWidthDp(widthDp.toFloat()) >= 5,
            )
        }
    }
}
