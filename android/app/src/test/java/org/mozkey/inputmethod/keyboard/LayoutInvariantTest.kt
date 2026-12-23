package org.mozkey.inputmethod.keyboard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Layout invariants across every mode, split on/off and the 🌐 switch key
 * shown/hidden: exactly one ⏎, a central invisible spacer in every row of a
 * split layout (and none otherwise), and the あ/A/1 cycle key where the mode
 * has one. The symbol modes split like every other mode.
 */
class LayoutInvariantTest {

    private fun functionKeys(layout: KeyboardLayout, key: FunctionKey): Int =
        layout.rows.flatten().count { (it.action as? KeyAction.Function)?.key == key }

    @Test
    fun everyModeSplitsWithOneSpacerPerRow() {
        for (mode in KeyboardMode.entries) {
            for (split in listOf(false, true)) {
                for (switchKey in listOf(true, false)) {
                    val name = "$mode split=$split switchKey=$switchKey"
                    val layout = KeyboardLayouts.forMode(mode, switchKey, split)
                    assertEquals(name, 1, functionKeys(layout, FunctionKey.ENTER))
                    for (row in layout.rows) {
                        val spacers = row.count { it.invisible }
                        assertEquals("$name row=${row.map { it.label }}", if (split) 1 else 0, spacers)
                        if (split) {
                            // The spacer sits between the two thumb blocks, not at an edge.
                            val index = row.indexOfFirst { it.invisible }
                            assertTrue(name, index in 1 until row.lastIndex)
                        }
                    }
                }
            }
        }
    }

    @Test
    fun cycleKeyPresenceByMode() {
        for (mode in KeyboardMode.entries) {
            for (split in listOf(false, true)) {
                val layout = KeyboardLayouts.forMode(mode, split = split)
                val expected = when (mode) {
                    KeyboardMode.SYMBOL_1, KeyboardMode.SYMBOL_2 -> 0
                    else -> 1
                }
                assertEquals("$mode split=$split", expected, functionKeys(layout, FunctionKey.MODE_CYCLE))
            }
        }
    }

    @Test
    fun symbolSplitKeepsEverySymbol() {
        for (mode in listOf(KeyboardMode.SYMBOL_1, KeyboardMode.SYMBOL_2)) {
            fun symbols(split: Boolean): List<String> =
                KeyboardLayouts.forMode(mode, split = split).rows.flatten()
                    .mapNotNull { (it.action as? KeyAction.Text)?.text }
                    .sorted()
            assertEquals("$mode", symbols(false), symbols(true))
        }
    }
}
