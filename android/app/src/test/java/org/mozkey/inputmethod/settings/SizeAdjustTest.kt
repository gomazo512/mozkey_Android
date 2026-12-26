package org.mozkey.inputmethod.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.mozkey.inputmethod.keyboard.KeyboardMode
import org.mozkey.inputmethod.keyboard.isDockDisabled
import org.mozkey.inputmethod.keyboard.isQwerty
import org.junit.Test

/** Per-screen size memory and the size-adjust bar's drag math. */
class SizeAdjustTest {

    @Test
    fun screenClassBoundaryMatchesSplitWidth() {
        // Split applies strictly above 600 dp; the main screen class
        // (which remembers the split central width) starts there too.
        assertEquals(ScreenClass.COVER, SizeAdjust.screenClass(360))
        assertEquals(ScreenClass.COVER, SizeAdjust.screenClass(600))
        assertEquals(ScreenClass.MAIN, SizeAdjust.screenClass(601))
        assertEquals(ScreenClass.MAIN, SizeAdjust.screenClass(900))
    }

    @Test
    fun perScreenKeysAreDistinct() {
        assertEquals(
            "keyboard_height_percent_cover",
            SizeAdjust.keyFor(Prefs.KEY_KEYBOARD_HEIGHT, ScreenClass.COVER),
        )
        assertEquals(
            "keyboard_height_percent_main",
            SizeAdjust.keyFor(Prefs.KEY_KEYBOARD_HEIGHT, ScreenClass.MAIN),
        )
        // The preference listener watches legacy and per-screen keys alike.
        for (key in listOf(
            Prefs.KEY_KEYBOARD_HEIGHT,
            "keyboard_height_percent_cover",
            "keyboard_dock_width_percent_main",
            "split_spacer_weight_main",
        )) {
            assertEquals(key, true, key in Prefs.KEYBOARD_SIZE_KEYS)
        }
    }

    @Test
    fun qwertyModesNeverDock() {
        // 左右寄せ (side dock) is disabled for QWERTY layouts and the
        // symbol pages reached from them: always full width. Flick
        // and number modes keep the dock.
        assertTrue(KeyboardMode.KANA_QWERTY.isQwerty)
        assertTrue(KeyboardMode.ALPHABET.isQwerty)
        assertFalse(KeyboardMode.KANA_FLICK.isQwerty)
        assertFalse(KeyboardMode.NUMBER.isQwerty)
        assertFalse(KeyboardMode.SYMBOL_1.isQwerty)
        assertFalse(KeyboardMode.SYMBOL_2.isQwerty)
        assertTrue(KeyboardMode.KANA_QWERTY.isDockDisabled)
        assertTrue(KeyboardMode.ALPHABET.isDockDisabled)
        assertTrue(KeyboardMode.SYMBOL_1.isDockDisabled)
        assertTrue(KeyboardMode.SYMBOL_2.isDockDisabled)
        assertFalse(KeyboardMode.KANA_FLICK.isDockDisabled)
        assertFalse(KeyboardMode.NUMBER.isDockDisabled)
    }

    @Test
    fun heightDragUpIsTallerAndClamps() {
        assertEquals(100, SizeAdjust.heightFromDrag(100, 0f))
        // 22 dp up = 10 points taller; 22 dp down = 10 points shorter.
        assertEquals(110, SizeAdjust.heightFromDrag(100, -22f))
        assertEquals(90, SizeAdjust.heightFromDrag(100, 22f))
        assertEquals(
            Prefs.MAX_KEYBOARD_HEIGHT_PERCENT,
            SizeAdjust.heightFromDrag(140, -220f),
        )
        assertEquals(
            Prefs.MIN_KEYBOARD_HEIGHT_PERCENT,
            SizeAdjust.heightFromDrag(80, 220f),
        )
    }

    @Test
    fun spacerDragWidensOutwardAndClamps() {
        // Right handle right / left handle left widens the central blank.
        assertEquals(
            3.5f,
            SizeAdjust.spacerFromDrag(2.5f, SizeAdjust.Handle.RIGHT, 0.1f), 0.001f,
        )
        assertEquals(
            3.5f,
            SizeAdjust.spacerFromDrag(2.5f, SizeAdjust.Handle.LEFT, -0.1f), 0.001f,
        )
        assertEquals(
            1.5f,
            SizeAdjust.spacerFromDrag(2.5f, SizeAdjust.Handle.RIGHT, -0.1f), 0.001f,
        )
        assertEquals(
            SizeAdjust.MAX_SPACER_WEIGHT,
            SizeAdjust.spacerFromDrag(4.5f, SizeAdjust.Handle.RIGHT, 0.5f), 0.001f,
        )
        assertEquals(
            SizeAdjust.MIN_SPACER_WEIGHT,
            SizeAdjust.spacerFromDrag(1.0f, SizeAdjust.Handle.RIGHT, -0.5f), 0.001f,
        )
        // 0.05 steps, so a drag does not relayout per pixel.
        assertEquals(2.55f, SizeAdjust.roundSpacer(2.53f), 0.001f)
        assertEquals(SizeAdjust.DEFAULT_SPACER_WEIGHT, SizeAdjust.clampSpacer(Float.NaN), 0.001f)
    }

    @Test
    fun widthDragFreeEdgeFollowsFinger() {
        // Docked left: the right edge moves, dragging right widens.
        assertEquals(
            SizeAdjust.DockDrag(KeyboardDock.LEFT, 85),
            SizeAdjust.dockFromWidthDrag(KeyboardDock.LEFT, 75, 10f),
        )
        assertEquals(
            SizeAdjust.DockDrag(KeyboardDock.LEFT, 65),
            SizeAdjust.dockFromWidthDrag(KeyboardDock.LEFT, 75, -10f),
        )
        // Docked right: the left edge moves, dragging left widens.
        assertEquals(
            SizeAdjust.DockDrag(KeyboardDock.RIGHT, 85),
            SizeAdjust.dockFromWidthDrag(KeyboardDock.RIGHT, 75, -10f),
        )
        assertEquals(
            SizeAdjust.DockDrag(KeyboardDock.RIGHT, 65),
            SizeAdjust.dockFromWidthDrag(KeyboardDock.RIGHT, 75, 10f),
        )
        // Clamped to the dock width range (30-90 % of the full width).
        assertEquals(30, Prefs.MIN_DOCK_WIDTH_PERCENT)
        assertEquals(
            SizeAdjust.DockDrag(KeyboardDock.RIGHT, Prefs.MAX_DOCK_WIDTH_PERCENT),
            SizeAdjust.dockFromWidthDrag(KeyboardDock.RIGHT, 75, -20f),
        )
        assertEquals(
            SizeAdjust.DockDrag(KeyboardDock.LEFT, Prefs.MIN_DOCK_WIDTH_PERCENT),
            SizeAdjust.dockFromWidthDrag(KeyboardDock.LEFT, 75, -60f),
        )
        assertEquals(
            SizeAdjust.DockDrag(KeyboardDock.RIGHT, Prefs.MIN_DOCK_WIDTH_PERCENT),
            SizeAdjust.dockFromWidthDrag(KeyboardDock.RIGHT, 75, 60f),
        )
    }

    @Test
    fun widthDragFromCenterStartsDocking() {
        // Dragging left from full width docks right at the remaining width.
        assertEquals(
            SizeAdjust.DockDrag(KeyboardDock.RIGHT, 80),
            SizeAdjust.dockFromWidthDrag(KeyboardDock.CENTER, 75, -20f),
        )
        // Dragging right from full width docks left at the remaining width.
        assertEquals(
            SizeAdjust.DockDrag(KeyboardDock.LEFT, 80),
            SizeAdjust.dockFromWidthDrag(KeyboardDock.CENTER, 75, 20f),
        )
        // A small pull does nothing yet; a huge pull clamps to the minimum width.
        assertEquals(
            SizeAdjust.DockDrag(KeyboardDock.CENTER, 75),
            SizeAdjust.dockFromWidthDrag(KeyboardDock.CENTER, 75, -1f),
        )
        assertEquals(
            SizeAdjust.DockDrag(KeyboardDock.CENTER, 75),
            SizeAdjust.dockFromWidthDrag(KeyboardDock.CENTER, 75, 1f),
        )
        assertEquals(
            SizeAdjust.DockDrag(KeyboardDock.RIGHT, Prefs.MIN_DOCK_WIDTH_PERCENT),
            SizeAdjust.dockFromWidthDrag(KeyboardDock.CENTER, 75, -80f),
        )
    }
}
