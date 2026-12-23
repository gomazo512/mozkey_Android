package org.mozkey.inputmethod.keyboard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

/**
 * The split-layout spacer is a dead zone: touches over it must not fire the
 * nearest neighbour, and it must not count as a character key for the trim
 * flick area or guide.
 */
class KeyHitTestTest {

    private fun char(label: String) = Key(label, KeyAction.Text(label))
    private fun fn(label: String) = Key(label, KeyAction.Function(FunctionKey.SPACE), functional = true)
    private fun spacer() = Key("", KeyAction.Function(FunctionKey.NONE), weight = 2.5f, invisible = true)

    // Left char key, spacer, right char key, function key below the spacer.
    private val left = KeyHitTest.Entry(char("あ"), 0f, 0f, 90f, 90f)
    private val blank = KeyHitTest.Entry(spacer(), 100f, 0f, 340f, 90f)
    private val right = KeyHitTest.Entry(char("か"), 350f, 0f, 440f, 90f)
    private val below = KeyHitTest.Entry(fn("space"), 100f, 100f, 340f, 190f)
    private val entries = listOf(left, blank, right, below)

    @Test
    fun spacerIsDeadZone() {
        assertNull(KeyHitTest.nearest(entries, 220f, 45f, invisibleMargin = 5f))
        assertNull(KeyHitTest.nearest(entries, 220f, 45f, charOnly = true, invisibleMargin = 5f))
        // The blank cell includes half the gap on each side.
        assertNull(KeyHitTest.nearest(entries, 96f, 45f, invisibleMargin = 5f))
        assertNull(KeyHitTest.nearest(entries, 344f, 45f, invisibleMargin = 5f))
    }

    @Test
    fun keysAndGapsStillHitNearest() {
        assertSame(left, KeyHitTest.nearest(entries, 45f, 45f, invisibleMargin = 5f))
        assertSame(right, KeyHitTest.nearest(entries, 395f, 45f, invisibleMargin = 5f))
        // In the gap beside a real key (outside the spacer cell): nearest key.
        assertSame(left, KeyHitTest.nearest(entries, 93f, 45f, invisibleMargin = 5f))
        assertSame(below, KeyHitTest.nearest(entries, 220f, 145f, invisibleMargin = 5f))
    }

    @Test
    fun charOnlySkipsFunctionKeys() {
        assertSame(left, KeyHitTest.nearest(entries, 220f, 145f, charOnly = true, invisibleMargin = 5f))
    }

    @Test
    fun charAreaExcludesSpacerAndFunctionKeys() {
        val area = KeyHitTest.charArea(entries)
        assertEquals(0f, area.left, 0f)
        assertEquals(0f, area.top, 0f)
        assertEquals(440f, area.right, 0f)
        assertEquals(90f, area.bottom, 0f)
    }
}
