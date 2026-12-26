package org.mozkey.inputmethod.settings

import kotlin.math.round
import kotlin.math.roundToInt

/**
 * Per-screen keyboard size memory for foldables: the cover screen
 * (width 600 dp or less) and the main screen (over 600 dp, where the
 * split layout can apply) each remember their own height, dock width
 * and split central-spacer width, so opening or closing the device
 * restores the size chosen for that screen instead of carrying the
 * other screen's size over.
 *
 * Pure logic (no Android types) so the drag math of the size-adjust
 * bar can be unit-tested on the host.
 */
enum class ScreenClass(val suffix: String) {
    COVER("cover"),
    MAIN("main"),
}

object SizeAdjust {

    /** Split layout applies strictly above this width; the main screen class matches it. */
    const val MAIN_SCREEN_MIN_WIDTH_DP = 601

    fun screenClass(screenWidthDp: Int): ScreenClass =
        if (screenWidthDp >= MAIN_SCREEN_MIN_WIDTH_DP) ScreenClass.MAIN else ScreenClass.COVER

    /** SharedPreferences key of a per-screen value, e.g. "keyboard_height_percent_main". */
    fun keyFor(baseKey: String, screen: ScreenClass): String = baseKey + "_" + screen.suffix

    // ---- split central spacer ---------------------------------------------

    const val DEFAULT_SPACER_WEIGHT = 2.5f
    const val MIN_SPACER_WEIGHT = 0.5f
    const val MAX_SPACER_WEIGHT = 5.0f

    /** The left-number split block keeps the plain split block's width share: 3.125 / 2.5. */
    const val LEFT_NUMBER_SPACER_RATIO = 1.25f

    fun clampSpacer(weight: Float): Float =
        if (weight.isNaN()) DEFAULT_SPACER_WEIGHT
        else weight.coerceIn(MIN_SPACER_WEIGHT, MAX_SPACER_WEIGHT)

    /** Spacer weights are kept in 0.05 steps so drags do not relayout per pixel. */
    fun roundSpacer(weight: Float): Float = clampSpacer(round(weight * 20f) / 20f)

    // ---- drag math ----------------------------------------------------------

    enum class Handle { LEFT, CENTER, RIGHT }

    /**
     * Height percent after dragging the center handle [dyDp] dp
     * (negative = up = taller). One full keyboard height of travel
     * (220 dp at 100 %) changes the setting by 100 points.
     */
    fun heightFromDrag(startPercent: Int, dyDp: Float): Int =
        (startPercent - dyDp / 220f * 100f).roundToInt()
            .coerceIn(Prefs.MIN_KEYBOARD_HEIGHT_PERCENT, Prefs.MAX_KEYBOARD_HEIGHT_PERCENT)

    /**
     * Split central-spacer weight after dragging a side handle by
     * [dxFraction] of the panel width. Dragging the right handle right
     * or the left handle left widens the central blank; the factor
     * maps a full panel width of travel to about one row's total weight.
     */
    fun spacerFromDrag(startWeight: Float, handle: Handle, dxFraction: Float): Float {
        val signed = if (handle == Handle.LEFT) -dxFraction else dxFraction
        return roundSpacer(startWeight + signed * 10f)
    }

    /** Result of a width drag on the non-split (docked) keyboard. */
    data class DockDrag(val dock: KeyboardDock, val widthPercent: Int)

    /**
     * Dock side and width after dragging the bar's width handle
     * (◀ 幅 ▶) by [dxPercent] percent of the screen width. The free
     * edge follows the finger: docked left, dragging right widens;
     * docked right, dragging left widens (the panel's left edge is
     * the one that moves). From center (full width), dragging left
     * past [CENTER_START_THRESHOLD_PERCENT] starts docking to the
     * right at the remaining width, and dragging right starts
     * docking to the left, so width adjustment can begin without
     * visiting the settings first.
     */
    fun dockFromWidthDrag(
        startDock: KeyboardDock,
        startWidthPercent: Int,
        dxPercent: Float,
    ): DockDrag = when (startDock) {
        KeyboardDock.LEFT -> DockDrag(
            startDock,
            clampDockWidth(startWidthPercent + dxPercent.roundToInt()),
        )
        KeyboardDock.RIGHT -> DockDrag(
            startDock,
            clampDockWidth(startWidthPercent - dxPercent.roundToInt()),
        )
        KeyboardDock.CENTER -> when {
            dxPercent <= -CENTER_START_THRESHOLD_PERCENT ->
                DockDrag(KeyboardDock.RIGHT, clampDockWidth(100 + dxPercent.roundToInt()))
            dxPercent >= CENTER_START_THRESHOLD_PERCENT ->
                DockDrag(KeyboardDock.LEFT, clampDockWidth(100 - dxPercent.roundToInt()))
            else -> DockDrag(KeyboardDock.CENTER, startWidthPercent)
        }
    }

    const val CENTER_START_THRESHOLD_PERCENT = 2f

    fun clampDockWidth(percent: Int): Int =
        percent.coerceIn(Prefs.MIN_DOCK_WIDTH_PERCENT, Prefs.MAX_DOCK_WIDTH_PERCENT)

    fun clampHeight(percent: Int): Int =
        percent.coerceIn(Prefs.MIN_KEYBOARD_HEIGHT_PERCENT, Prefs.MAX_KEYBOARD_HEIGHT_PERCENT)
}
