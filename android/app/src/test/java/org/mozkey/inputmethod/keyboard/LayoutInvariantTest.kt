package org.mozkey.inputmethod.keyboard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Layout invariants across every mode, split on/off and the 🌐 switch key
 * shown/hidden: exactly one ⏎, a central invisible spacer in every row of a
 * split layout (and none otherwise) except the split QWERTY and number
 * bottom rows, whose single central space occupies the blank instead, and
 * the あa1 cycle key where the mode has one. The symbol modes split like
 * every other mode.
 */
class LayoutInvariantTest {

    private fun functionKeys(layout: KeyboardLayout, key: FunctionKey): Int =
        layout.rows.flatten().count { (it.action as? KeyAction.Function)?.key == key }

    @Test
    fun everyModeSplitsWithOneSpacerPerRow() {
        for (mode in KeyboardMode.entries) {
            for (split in listOf(false, true)) {
                for (switchKey in listOf(true, false)) {
                    for (leftNumber in listOf(false, true)) {
                        val name = "$mode split=$split switchKey=$switchKey leftNumber=$leftNumber"
                        val layout = KeyboardLayouts.forMode(mode, switchKey, split, leftNumber)
                        assertEquals(name, 1, functionKeys(layout, FunctionKey.ENTER))
                        for ((rowIndex, row) in layout.rows.withIndex()) {
                            val spacers = row.count { it.invisible }
                            // Split QWERTY/number/symbol bottom row: one central
                            // space, no spacer.
                            val centralSpace = split && rowIndex == layout.rows.lastIndex &&
                                (mode == KeyboardMode.ALPHABET || mode == KeyboardMode.KANA_QWERTY ||
                                    mode == KeyboardMode.NUMBER ||
                                    mode == KeyboardMode.SYMBOL_1 || mode == KeyboardMode.SYMBOL_2)
                            // Split QWERTY row 3 also carries the 0.35
                            // offsets that put it on the bottom row's
                            // columns (left edge, and the right edge in
                            // the alphabet layout).
                            val offsets = if (split && mode.isQwerty && rowIndex == 2) {
                                if (mode == KeyboardMode.ALPHABET) 2 else 1
                            } else 0
                            assertEquals(
                                "$name row=${row.map { it.label }}",
                                (if (split && !centralSpace) 1 else 0) + offsets, spacers,
                            )
                            if (split && !centralSpace) {
                                // The central spacer (the wide one) sits
                                // between the two thumb blocks, not at an edge.
                                val index = row.indices.maxByOrNull {
                                    if (row[it].invisible) row[it].weight else 0f
                                } ?: -1
                                assertTrue(name, index in 1 until row.lastIndex)
                            }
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
    fun enterArrowIsFilledReturnShapeAndOnlyForArrowLabel() {
        val points = KeyboardLayouts.ENTER_ARROW_POINTS
        // A real polygon inside the unit box in Gboard's shape (mock
        // shape A): the arrowhead tip at the left, the shaft bending
        // up at the right, spanning the full box both ways.
        assertTrue(points.size >= 3)
        assertTrue(points.all { (x, y) -> x in 0f..1f && y in 0f..1f })
        assertEquals(0f, points.minOf { it.first }, 0f)
        assertEquals(1f, points.maxOf { it.first }, 0f)
        assertEquals(0f, points.minOf { it.second }, 0f)
        assertEquals(1f, points.maxOf { it.second }, 0f)
        // Only the arrow label becomes the filled shape; 確定 and the IME
        // action labels stay text.
        assertTrue(KeyboardLayouts.isEnterArrowLabel(KeyboardLayouts.LABEL_ENTER))
        assertFalse(KeyboardLayouts.isEnterArrowLabel("確定"))
        assertFalse(KeyboardLayouts.isEnterArrowLabel("検索"))
        assertFalse(KeyboardLayouts.isEnterArrowLabel(""))
    }

    @Test
    fun commitUndoArrowIsGboardCurvedReturnShape() {
        // Compact mock shape A3 on the 56x48 viewBox: the arrowhead
        // points left at (10,24), the shaft runs right along y=24 and
        // curves down at the right end with no tail below, stroked
        // thick (4 units).
        val head = KeyboardLayouts.UNDO_ARROW_HEAD_POINTS
        assertEquals(
            listOf(20f to 14f, 10f to 24f, 20f to 34f), head,
        )
        assertEquals(12f, KeyboardLayouts.UNDO_ARROW_CURVE_START_X, 0f)
        assertEquals(24f, KeyboardLayouts.UNDO_ARROW_CURVE_Y, 0f)
        // The quarter arc joins the shaft (y=24) to the tail (x=37).
        assertEquals(
            KeyboardLayouts.UNDO_ARROW_CURVE_Y,
            KeyboardLayouts.UNDO_ARROW_ARC_CENTER_Y -
                KeyboardLayouts.UNDO_ARROW_ARC_RADIUS, 0f,
        )
        assertEquals(
            37f,
            KeyboardLayouts.UNDO_ARROW_ARC_CENTER_X +
                KeyboardLayouts.UNDO_ARROW_ARC_RADIUS, 0f,
        )
        assertEquals(31f, KeyboardLayouts.UNDO_ARROW_TAIL_BOTTOM_Y, 0f)
        assertEquals(4f, KeyboardLayouts.UNDO_ARROW_STROKE_WIDTH, 0f)
        // The stroke-inclusive box holds the whole mark.
        val half = KeyboardLayouts.UNDO_ARROW_STROKE_WIDTH / 2f
        assertTrue(head.minOf { it.first } - half >= KeyboardLayouts.UNDO_ARROW_BOX_LEFT)
        assertTrue(
            KeyboardLayouts.UNDO_ARROW_ARC_CENTER_X +
                KeyboardLayouts.UNDO_ARROW_ARC_RADIUS + half <=
                KeyboardLayouts.UNDO_ARROW_BOX_LEFT + KeyboardLayouts.UNDO_ARROW_BOX_WIDTH,
        )
        assertTrue(head.minOf { it.second } - half >= KeyboardLayouts.UNDO_ARROW_BOX_TOP)
        assertTrue(
            KeyboardLayouts.UNDO_ARROW_TAIL_BOTTOM_Y + half <=
                KeyboardLayouts.UNDO_ARROW_BOX_TOP + KeyboardLayouts.UNDO_ARROW_BOX_HEIGHT,
        )
        assertTrue(
            head.maxOf { it.second } + half <=
                KeyboardLayouts.UNDO_ARROW_BOX_TOP + KeyboardLayouts.UNDO_ARROW_BOX_HEIGHT,
        )
    }

    @Test
    fun arrowMarksKeepOneSizeAcrossModesAndSplitEnterShrinks() {
        // The enter and commit-undo arrows are fixed-size marks: the
        // same physical size in every mode on the cover screen, even
        // though row heights (55/44 dp) and key widths differ. Only
        // the split (tablet) enter arrow shrinks, to two thirds.
        for (mode in KeyboardMode.entries) {
            for (split in listOf(false, true)) {
                for (leftNumber in listOf(false, true)) {
                    val layout = KeyboardLayouts.forMode(
                        mode, showSwitchKey = false, split = split,
                        leftNumber = leftNumber,
                    )
                    assertEquals("$mode split=$split", split, layout.isSplit)
                    assertEquals(
                        "$mode split=$split",
                        if (split) KeyboardLayouts.ENTER_ARROW_HEIGHT_DP * 2f / 3f
                        else KeyboardLayouts.ENTER_ARROW_HEIGHT_DP,
                        KeyboardLayouts.enterArrowHeightDp(layout.isSplit), 0.001f,
                    )
                    // The commit-undo arrow is the same size as the
                    // enter arrow, following its split shrink too.
                    assertEquals(
                        "$mode split=$split",
                        KeyboardLayouts.enterArrowHeightDp(layout.isSplit),
                        KeyboardLayouts.undoArrowHeightDp(layout.isSplit), 0f,
                    )
                }
            }
        }
        // Representative size: about the glyph height of the
        // character labels (width 1.2x); the undo arrow matches it.
        assertEquals(15f, KeyboardLayouts.ENTER_ARROW_HEIGHT_DP, 0f)
        assertEquals(1.2f, KeyboardLayouts.ENTER_ARROW_WIDTH_RATIO, 0f)
    }

    @Test
    fun cycleKeyLabelAndHighlightedSegmentFollowMode() {
        // The label is あa1 (lowercase a, like Gboard) wherever the cycle
        // key exists, including the left-number split variant.
        assertEquals("あa1", KeyboardLayouts.LABEL_CYCLE)
        assertEquals(listOf("あ", "a", "1"), KeyboardLayouts.CYCLE_SEGMENTS)
        for (mode in KeyboardMode.entries) {
            for (split in listOf(false, true)) {
                for (switchKey in listOf(true, false)) {
                    for (leftNumber in listOf(false, true)) {
                        val layout = KeyboardLayouts.forMode(mode, switchKey, split, leftNumber)
                        val labels = layout.rows.flatten()
                            .filter { (it.action as? KeyAction.Function)?.key == FunctionKey.MODE_CYCLE }
                            .map { it.label }
                        assertTrue("$mode split=$split labels=$labels",
                            labels.all { it == "あa1" })
                    }
                }
            }
        }
        // Highlighted segment: kana (both layouts) -> あ, alphabet -> a,
        // number -> 1, symbol -> none.
        assertEquals(0, KeyboardLayouts.cycleSegmentFor(KeyboardMode.KANA_FLICK))
        assertEquals(0, KeyboardLayouts.cycleSegmentFor(KeyboardMode.KANA_QWERTY))
        assertEquals(1, KeyboardLayouts.cycleSegmentFor(KeyboardMode.ALPHABET))
        assertEquals(2, KeyboardLayouts.cycleSegmentFor(KeyboardMode.NUMBER))
        assertEquals(-1, KeyboardLayouts.cycleSegmentFor(KeyboardMode.SYMBOL_1))
        assertEquals(-1, KeyboardLayouts.cycleSegmentFor(KeyboardMode.SYMBOL_2))
        // Font size is fixed: every segment keeps the same size in every
        // mode; the highlight is color and boldness only.
        for (segment in KeyboardLayouts.CYCLE_SEGMENTS.indices) {
            for (current in -1..2) {
                assertEquals("segment=$segment current=$current", 1f,
                    KeyboardLayouts.cycleSegmentTextScale(segment, current), 0f)
            }
        }
        // The symbol modes keep their あいう key (split) untouched.
        for (mode in listOf(KeyboardMode.SYMBOL_1, KeyboardMode.SYMBOL_2)) {
            val split = KeyboardLayouts.forMode(mode, split = true)
            val kanaKeys = split.rows.flatten()
                .filter { (it.action as? KeyAction.Function)?.key == FunctionKey.MODE_KANA }
            assertEquals("$mode", listOf("あいう"), kanaKeys.map { it.label })
        }
    }

    @Test
    fun cycleTargetSkipsNumberPadWhileLeftNumberActive() {
        // Normal cycle: kana -> alphabet -> number -> kana.
        for (kana in listOf(KeyboardMode.KANA_FLICK, KeyboardMode.KANA_QWERTY)) {
            assertEquals(KeyboardMode.ALPHABET,
                KeyboardLayouts.cycleTarget(kana, kana, leftNumberActive = false))
            assertEquals(KeyboardMode.NUMBER,
                KeyboardLayouts.cycleTarget(
                    KeyboardMode.ALPHABET, kana, leftNumberActive = false))
            assertEquals(kana,
                KeyboardLayouts.cycleTarget(
                    KeyboardMode.NUMBER, kana, leftNumberActive = false))
        }
        // Left-number variant on show: あa1 only toggles kana
        // (left-number) <-> alphabet, never the number pad. The label
        // stays あa1 (checked in cycleKeyLabelAndHighlightedSegmentFollowMode).
        assertEquals(KeyboardMode.ALPHABET,
            KeyboardLayouts.cycleTarget(
                KeyboardMode.KANA_FLICK, KeyboardMode.KANA_FLICK,
                leftNumberActive = true))
        assertEquals(KeyboardMode.KANA_FLICK,
            KeyboardLayouts.cycleTarget(
                KeyboardMode.ALPHABET, KeyboardMode.KANA_FLICK,
                leftNumberActive = true))
        // From the number pad (reached by a field's starting mode or
        // 1234) the cycle still returns to kana.
        assertEquals(KeyboardMode.KANA_FLICK,
            KeyboardLayouts.cycleTarget(
                KeyboardMode.NUMBER, KeyboardMode.KANA_FLICK,
                leftNumberActive = true))
    }

    @Test
    fun symbolSplitKeepsEverySymbol() {
        // Split page 1 follows Gboard, so symbols move between pages; the
        // union of both split pages must keep every non-split symbol.
        fun symbols(split: Boolean): Set<String> =
            listOf(KeyboardMode.SYMBOL_1, KeyboardMode.SYMBOL_2).flatMap { mode ->
                KeyboardLayouts.forMode(mode, split = split).rows.flatten()
                    .mapNotNull { (it.action as? KeyAction.Text)?.text }
            }.toSet()
        assertTrue("lost ${symbols(false) - symbols(true)}",
            symbols(true).containsAll(symbols(false)))
    }

    @Test
    fun symbolSplitFollowsGboardLayout() {
        val layout = KeyboardLayouts.forMode(KeyboardMode.SYMBOL_1, split = true)
        assertEquals(
            listOf("1", "2", "3", "4", "5", "", "6", "7", "8", "9", "0"),
            layout.rows[0].map { it.label })
        assertEquals(
            listOf("@", "#", "¥", "%", "&", "", "-", "+", "(", ")", "/"),
            layout.rows[1].map { it.label })
        assertEquals(
            listOf("=\\<", "*", "\"", "'", "", ":", ";", "!", "?", "⌫"),
            layout.rows[2].map { it.label })
        assertEquals(FunctionKey.SYMBOL_PAGE,
            (layout.rows[2].first().action as KeyAction.Function).key)
        // Both thumb blocks of row 3 keep width 5 around the 2.5 spacer.
        val row = layout.rows[2]
        val spacerIndex = row.indexOfFirst { it.invisible }
        assertEquals(5.0, row.take(spacerIndex).sumOf { it.weight.toDouble() }, 0.001)
        assertEquals(5.0, row.drop(spacerIndex + 1).sumOf { it.weight.toDouble() }, 0.001)
        // Bottom row: あいう / comma / 1234 / one central space / period /
        // arrows / enter, total weight matching the rows above.
        for (mode in listOf(KeyboardMode.SYMBOL_1, KeyboardMode.SYMBOL_2)) {
            val split = KeyboardLayouts.forMode(mode, split = true)
            val bottom = split.rows.last()
            assertEquals("$mode",
                listOf("あいう", ",", "1234", "space", ".", "←", "→", "⏎"),
                bottom.map { it.label })
            assertEquals("$mode", 1, functionKeys(split, FunctionKey.SPACE))
            assertEquals("$mode", 1, functionKeys(split, FunctionKey.MODE_KANA))
            assertEquals("$mode", 1, functionKeys(split, FunctionKey.MODE_NUMBER))
            assertEquals("$mode", 1, functionKeys(split, FunctionKey.LEFT))
            assertEquals("$mode", 1, functionKeys(split, FunctionKey.RIGHT))
            assertEquals("$mode", 12.5, bottom.sumOf { it.weight.toDouble() }, 0.001)
        }
        // Page 2 keeps its symbols and gains 、。 from the old page 1.
        val page2 = KeyboardLayouts.forMode(KeyboardMode.SYMBOL_2, split = true)
        val page2Text = page2.rows.flatten()
            .mapNotNull { (it.action as? KeyAction.Text)?.text }.toSet()
        assertTrue(page2Text.containsAll(
            listOf("[", "]", "{", "}", "_", "\\", "|", "~", "<", ">",
                "€", "$", "£", "・", "「", "」", "ー", "〜", "…", "＠", "※", "、", "。")))
        // Non-split symbol layouts are unchanged.
        val plain = KeyboardLayouts.forMode(KeyboardMode.SYMBOL_1, split = false)
        assertEquals(listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "0"),
            plain.rows[0].map { it.label })
        assertEquals("2/2", plain.rows[2].first().label)
        assertEquals(listOf("あ", "ABC", "🌐", "space", "←", "→", "⏎"),
            plain.rows.last().map { it.label })
    }

    @Test
    fun qwertySplitFollowsGboardBottomRowGrid() {
        // Gboard's split QWERTY, laid out on the bottom row's grid:
        // あa1 ?123 , central space . ◀ ▶ ⏎, with the rows above aligned
        // to those columns and g / v duplicated on both blocks.
        for (mode in listOf(KeyboardMode.ALPHABET, KeyboardMode.KANA_QWERTY)) {
            for (switchKey in listOf(true, false)) {
                for (spacerWeight in listOf(0.5f, 2.5f, 5.0f)) {
                    val name = "$mode switchKey=$switchKey spacer=$spacerWeight"
                    val layout = KeyboardLayouts.forMode(
                        mode, switchKey, split = true, spacerWeight = spacerWeight)
                    // Every row totals the same, so columns line up at
                    // any central-blank width.
                    val totals = layout.rows.map { row -> row.sumOf { it.weight.toDouble() } }
                    assertTrue("$name totals=$totals",
                        totals.all { kotlin.math.abs(it - totals.first()) < 0.001 })
                    assertEquals(name, 10.7 + spacerWeight, totals.first(), 0.001)
                    val bottom = layout.rows.last()
                    assertEquals(name,
                        listOf("あa1", "?123",
                            if (mode == KeyboardMode.ALPHABET) "," else "、",
                            if (mode == KeyboardMode.ALPHABET) "English" else "日本語",
                            if (mode == KeyboardMode.ALPHABET) "." else "。",
                            "◀", "▶", "⏎"),
                        bottom.map { it.label })
                    assertEquals(name, 1, functionKeys(layout, FunctionKey.SPACE))
                    assertEquals(name, FunctionKey.MODE_SYMBOL,
                        (bottom[1].action as KeyAction.Function).key)
                    assertEquals(name, FunctionKey.LEFT,
                        (bottom[5].action as KeyAction.Function).key)
                    assertEquals(name, FunctionKey.RIGHT,
                        (bottom[6].action as KeyAction.Function).key)
                    // Column boundaries of the bottom row are the grid:
                    // row 4's Shift/🌐, z, x, c and the right block's
                    // b, n, m, ⌫ start exactly on bottom boundaries.
                    fun starts(row: List<Key>): List<Double> {
                        var x = 0.0
                        return row.map { val start = x; x += it.weight; start }
                    }
                    val grid = starts(bottom)
                    fun onGrid(x: Double) = grid.any { kotlin.math.abs(it - x) < 0.001 }
                    val row4 = layout.rows[3]
                    for (label in listOf("z", "x", "c", "b", "n", "m", "⌫")) {
                        val index = row4.indexOfFirst { it.label == label }
                        assertTrue("$name $label at ${starts(row4)[index]} grid=$grid",
                            onGrid(starts(row4)[index]))
                    }
                    // Row 3 is offset onto the same grid: s, d, f and
                    // h, j, k start on bottom boundaries, g is on both
                    // blocks, and kana keeps ー inside the ⏎ column.
                    val row3 = layout.rows[2]
                    for (label in listOf("s", "d", "f", "h", "j", "k")) {
                        val index = row3.indexOfFirst { it.label == label }
                        assertTrue("$name $label at ${starts(row3)[index]} grid=$grid",
                            onGrid(starts(row3)[index]))
                    }
                    assertEquals(name, 2, row3.count { it.label == "g" })
                    assertEquals(name, 2, row4.count { it.label == "v" })
                    if (mode == KeyboardMode.KANA_QWERTY) {
                        assertEquals(name, 1, row3.count { it.label == "ー" })
                        assertEquals(name, 1, row3.count { it.label == "l" })
                    }
                    // Wide keys are 1.35, letters 1 (rows 3-4) / 1.07
                    // (rows 1-2 spread over the same 5.35 block).
                    assertEquals(name, 1.35f, bottom.first().weight, 0.001f)
                    assertEquals(name, 1.35f, bottom.last().weight, 0.001f)
                    assertEquals(name, 1.35f, row4.first().weight, 0.001f)
                    assertEquals(name, 1.35f, row4.last().weight, 0.001f)
                    assertTrue(name, layout.rows[0].filter { !it.invisible }
                        .all { it.weight == 1.07f })
                    assertTrue(name, layout.rows[1].filter { !it.invisible }
                        .all { it.weight == 1.07f })
                    // Row 4's left wide key: Shift, except kana QWERTY
                    // with 🌐 shown, where 🌐 takes the slot so neither
                    // key is lost.
                    val wideLeft = (row4.first().action as KeyAction.Function).key
                    assertEquals(name,
                        if (mode == KeyboardMode.KANA_QWERTY && switchKey) {
                            FunctionKey.SWITCH_IME
                        } else {
                            FunctionKey.SHIFT
                        }, wideLeft)
                    // No key function lost versus the non-split layout
                    // (the alphabet split layout never had a 🌐 slot).
                    fun functions(split: Boolean) = KeyboardLayouts.forMode(
                        mode, switchKey, split = split)
                        .rows.flatten().mapNotNull { (it.action as? KeyAction.Function)?.key }.toSet()
                    assertTrue("$name lost ${functions(false) - functions(true)}",
                        functions(true).containsAll(functions(false)))
                }
            }
        }
        // Shift sends kana QWERTY romaji uppercase, nothing else.
        assertEquals('A'.code, KeyboardLayouts.mozcCodeWithShift('a'.code, true))
        assertEquals('Z'.code, KeyboardLayouts.mozcCodeWithShift('z'.code, true))
        assertEquals('a'.code, KeyboardLayouts.mozcCodeWithShift('a'.code, false))
        assertEquals('-'.code, KeyboardLayouts.mozcCodeWithShift('-'.code, true))
        assertEquals(','.code, KeyboardLayouts.mozcCodeWithShift(','.code, true))
    }

    @Test
    fun numberSplitBottomRowHasOneCentralSpaceAndKeepsKeys() {
        val layout = KeyboardLayouts.forMode(KeyboardMode.NUMBER, split = true)
        val bottom = layout.rows.last()
        assertEquals(1, functionKeys(layout, FunctionKey.SPACE))
        assertEquals(1, functionKeys(layout, FunctionKey.MODE_CYCLE))
        assertEquals(1, functionKeys(layout, FunctionKey.ENTER))
        // Total weight matches the rows above, so their geometry (and the
        // 2.5 central spacer) is unchanged.
        val total = bottom.sumOf { it.weight.toDouble() }
        for (row in layout.rows.dropLast(1)) {
            assertEquals(total, row.sumOf { it.weight.toDouble() }, 0.001)
            assertEquals(2.5f, row.single { it.invisible }.weight, 0.001f)
        }
        // The space spans roughly 32%..68% of the width, as on Gboard.
        val space = bottom.single { (it.action as? KeyAction.Function)?.key == FunctionKey.SPACE }
        val start = bottom.takeWhile { it !== space }.sumOf { it.weight.toDouble() }
        assertTrue("start=$start total=$total", start / total in 0.30..0.34)
        assertTrue("end=${start + space.weight} total=$total",
            (start + space.weight) / total in 0.66..0.70)
        // Key functions and flick symbols are kept: cycle, comma, !?# flicks,
        // 0 with its flick symbols, period, enter.
        assertEquals(listOf("あa1", ",", "!?#", "空白", "0", ".", "⏎"), bottom.map { it.label })
        val punct = bottom[2]
        assertEquals(listOf("?", "#"),
            punct.flicks.filterNotNull().map { (it.action as KeyAction.Text).text })
        val zero = bottom[4]
        assertEquals(listOf("~", "…", "@", "*"),
            zero.flicks.filterNotNull().map { (it.action as KeyAction.Text).text })
    }

    @Test
    fun kanaSplitRightSwitchKeyBecomesSmallDakutenWhileComposing() {
        for (switchKey in listOf(true, false)) {
            val layout = KeyboardLayouts.forMode(KeyboardMode.KANA_FLICK, switchKey, split = true)
            val bottom = layout.rows.last()
            val leftSmall = bottom[1]
            assertEquals(KeyboardLayouts.LABEL_SMALL_DAKUTEN, leftSmall.label)
            assertNull("left small has no alt", leftSmall.composingAlt)
            val right = bottom[5]
            if (switchKey) {
                assertEquals(KeyboardLayouts.LABEL_SWITCH_IME, right.label)
                assertEquals(FunctionKey.SWITCH_IME,
                    (right.action as KeyAction.Function).key)
            } else {
                // 🌐 hidden: the slot is the ↔ left-number toggle instead.
                assertEquals(KeyboardLayouts.LABEL_LEFT_NUMBER_TOGGLE, right.label)
                assertEquals(FunctionKey.TOGGLE_LEFT_NUMBER,
                    (right.action as KeyAction.Function).key)
            }
            val alt = right.composingAlt
            assertTrue("alt present switchKey=$switchKey", alt != null)
            assertEquals(leftSmall.label, alt!!.label)
            assertEquals(leftSmall.action, alt.action)
            assertEquals(leftSmall.functional, alt.functional)
        }
        // Non-split and other modes keep the plain 🌐 behaviour.
        for (mode in KeyboardMode.entries) {
            for (split in listOf(false, true)) {
                if (mode == KeyboardMode.KANA_FLICK && split) continue
                val layout = KeyboardLayouts.forMode(mode, split = split)
                assertTrue("$mode split=$split",
                    layout.rows.flatten().all { it.composingAlt == null })
            }
        }
    }

    @Test
    fun kanaHiddenSwitchSlotIsCommitUndoKey() {
        // 🌐 hidden: the kana flick layout's top-left slot is the ↩ commit
        // undo key, split and non-split alike (lit only while an undo is
        // on offer, inert otherwise; the lit condition is
        // CommitUndoState.shouldOfferChip, shared with the candidate bar
        // chip and covered by CommitUndoStateTest).
        for (split in listOf(false, true)) {
            val layout = KeyboardLayouts.forMode(KeyboardMode.KANA_FLICK, false, split)
            val topLeft = layout.rows[0][0]
            assertEquals("split=$split",
                KeyboardLayouts.LABEL_COMMIT_UNDO, topLeft.label)
            assertEquals("split=$split", FunctionKey.COMMIT_UNDO,
                (topLeft.action as KeyAction.Function).key)
            assertTrue("split=$split functional", topLeft.functional)
            assertEquals("split=$split", 1,
                functionKeys(layout, FunctionKey.COMMIT_UNDO))
            // 🌐 shown: the slot stays the IME switch key, no undo key.
            val shown = KeyboardLayouts.forMode(KeyboardMode.KANA_FLICK, true, split)
            assertEquals("split=$split",
                KeyboardLayouts.LABEL_SWITCH_IME, shown.rows[0][0].label)
            assertEquals("split=$split", FunctionKey.SWITCH_IME,
                (shown.rows[0][0].action as KeyAction.Function).key)
            assertEquals("split=$split", 0,
                functionKeys(shown, FunctionKey.COMMIT_UNDO))
        }
        // Every other mode keeps its plain 🌐/blank slot.
        for (mode in KeyboardMode.entries) {
            for (split in listOf(false, true)) {
                for (switchKey in listOf(true, false)) {
                    if (mode == KeyboardMode.KANA_FLICK && !switchKey) continue
                    val other = KeyboardLayouts.forMode(mode, switchKey, split)
                    assertEquals("$mode split=$split switchKey=$switchKey",
                        0, functionKeys(other, FunctionKey.COMMIT_UNDO))
                }
            }
        }
    }

    @Test
    fun everyModeHasSameTotalHeight() {
        // Switching keyboards must not change the keyboard height: every
        // mode, split or not, totals the same 220 dp (the old QWERTY
        // height), with the per-row height derived from the row count.
        for (mode in KeyboardMode.entries) {
            for (split in listOf(false, true)) {
                for (switchKey in listOf(true, false)) {
                    for (leftNumber in listOf(false, true)) {
                        val name = "$mode split=$split switchKey=$switchKey leftNumber=$leftNumber"
                        val layout = KeyboardLayouts.forMode(mode, switchKey, split, leftNumber)
                        assertEquals(name, KeyboardLayout.TOTAL_HEIGHT_DP,
                            layout.rowHeightDp * layout.rows.size, 0.001f)
                        assertEquals(name, 220f,
                            layout.rowHeightDp * layout.rows.size, 0.001f)
                    }
                }
            }
        }
    }

    @Test
    fun kanaSplitLeftNumberToggleAndLayout() {
        // The ↔ toggle exists only in split kana flick with 🌐 hidden,
        // in both the plain and the left-number layout; everywhere else
        // (🌐 shown, non-split, other modes) there is none, and asking
        // for the left-number variant there changes nothing.
        for (mode in KeyboardMode.entries) {
            for (split in listOf(false, true)) {
                for (switchKey in listOf(true, false)) {
                    for (leftNumber in listOf(false, true)) {
                        val name = "$mode split=$split switchKey=$switchKey leftNumber=$leftNumber"
                        val layout = KeyboardLayouts.forMode(mode, switchKey, split, leftNumber)
                        val expected =
                            if (mode == KeyboardMode.KANA_FLICK && split && !switchKey) 1 else 0
                        assertEquals(name, expected,
                            functionKeys(layout, FunctionKey.TOGGLE_LEFT_NUMBER))
                    }
                }
            }
        }

        // The !?# symbol picker key exists only in the left-number
        // layout; the number pad's !?# keeps its flick symbols.
        for (mode in KeyboardMode.entries) {
            for (split in listOf(false, true)) {
                for (switchKey in listOf(true, false)) {
                    for (leftNumber in listOf(false, true)) {
                        val name = "$mode split=$split switchKey=$switchKey leftNumber=$leftNumber"
                        val l = KeyboardLayouts.forMode(mode, switchKey, split, leftNumber)
                        val expected = if (mode == KeyboardMode.KANA_FLICK && split &&
                            !switchKey && leftNumber) 1 else 0
                        assertEquals(name, expected, functionKeys(l, FunctionKey.MODE_SYMBOLS))
                    }
                }
            }
        }
        val plainNumber = KeyboardLayouts.forMode(KeyboardMode.NUMBER)
        val flickBang = plainNumber.rows.flatten().first { it.label == "!?#" }
        assertEquals(listOf("?", "#"),
            flickBang.flicks.filterNotNull().map { it.label })

        val layout = KeyboardLayouts.forMode(
            KeyboardMode.KANA_FLICK, showSwitchKey = false, split = true, leftNumber = true)
        // Gboard's layout: number pad on the left, kana on the right.
        assertEquals(listOf("!?#", "1", "2", "3", "（）", "", "↩", "あ", "か", "さ", "⌫"),
            layout.rows[0].map { it.label })
        assertEquals(listOf(":-)", "4", "5", "6", "「」", "", "←", "た", "な", "は", "→"),
            layout.rows[1].map { it.label })
        assertEquals(listOf("☺", "7", "8", "9", "【】", "", "&", "ま", "や", "ら", "空白"),
            layout.rows[2].map { it.label })
        assertEquals(listOf("あa1", "()[]", "0", ".,-/", "・", "", "↔", "小゛゜", "わ", "。", "⏎"),
            layout.rows[3].map { it.label })
        // ↩ commit undo (same lit condition as the plain split layout),
        // the cycle key and ☺ into the emoji picker. ()[] is a bracket
        // flick key like Gboard's (and the number pad's), not a route
        // into symbol mode; symbols here come from the !?# picker.
        assertEquals(1, functionKeys(layout, FunctionKey.COMMIT_UNDO))
        assertEquals(1, functionKeys(layout, FunctionKey.MODE_CYCLE))
        assertEquals(1, functionKeys(layout, FunctionKey.MODE_EMOJI))
        assertEquals(1, functionKeys(layout, FunctionKey.MODE_SYMBOLS))
        assertEquals(0, functionKeys(layout, FunctionKey.MODE_SYMBOL))
        // ()[]: tap (, flick left ), up [, right ]; no down flick. On this
        // block it types into the composition, not direct commit.
        val brackets = layout.rows[3][1]
        assertEquals(KeyAction.MozcAsIs("("), brackets.action)
        assertEquals(listOf(")", "[", "]", null),
            brackets.flicks.map { it?.label })
        assertEquals(listOf(")", "[", "]"),
            brackets.flicks.filterNotNull()
                .map { (it.action as KeyAction.MozcAsIs).text })
        assertEquals(1, functionKeys(layout, FunctionKey.SPACE))
        // While composing ↔ becomes 小゛゜ (so it cannot be tapped then);
        // the 小゛゜ beside it is always there.
        val toggle = layout.rows[3][6]
        assertEquals(KeyboardLayouts.LABEL_SMALL_DAKUTEN, toggle.composingAlt?.label)
        assertNull(layout.rows[3][7].composingAlt)
        // The 。 key taps 。 and flicks 、？！… (the plain key's codes).
        val punct = layout.rows[3][9]
        assertEquals(KeyAction.MozcChar(','.code), punct.action)
        assertEquals(listOf("、", "？", "！", "…"),
            punct.flicks.filterNotNull().map { it.label })
        // Geometry: five keys a side around a 3.125 spacer keeps each
        // block's share of the width (and the central blank) exactly as
        // in the plain split kana layout, at the same 220 dp total.
        assertEquals(4, layout.rows.size)
        assertEquals(220f, layout.rowHeightDp * layout.rows.size, 0.001f)
        for (row in layout.rows) {
            val spacerIndex = row.indexOfFirst { it.invisible }
            assertEquals(3.125f, row[spacerIndex].weight, 0.001f)
            val total = row.sumOf { it.weight.toDouble() }
            assertEquals(4.0 / 10.5,
                row.take(spacerIndex).sumOf { it.weight.toDouble() } / total, 0.001)
            assertEquals(4.0 / 10.5,
                row.drop(spacerIndex + 1).sumOf { it.weight.toDouble() } / total, 0.001)
        }
        // No symbol lost: every digit flick symbol of the number pad and
        // both sides of each bracket pair are reachable here. The left
        // block types into the composition (MozcAsIs), so its texts come
        // from those actions; ! and ? live in the !?# symbol picker now.
        fun texts(l: KeyboardLayout): Set<String> = l.rows.flatten().flatMap { key ->
            listOfNotNull(
                (key.action as? KeyAction.Text)?.text,
                (key.action as? KeyAction.MozcAsIs)?.text,
            ) + key.flicks.filterNotNull().flatMap {
                listOfNotNull(
                    (it.action as? KeyAction.Text)?.text,
                    (it.action as? KeyAction.MozcAsIs)?.text,
                )
            }
        }.toSet()
        val numberPad = KeyboardLayouts.forMode(KeyboardMode.NUMBER, split = false)
        val digitFlicks = numberPad.rows.flatten()
            .filter { it.label in "1234567890".map(Char::toString) }
            .flatMap { it.flicks.filterNotNull() }
            .mapNotNull { (it.action as? KeyAction.Text)?.text }.toSet()
        assertTrue("lost digit flicks ${digitFlicks - texts(layout)}",
            texts(layout).containsAll(digitFlicks))
        assertTrue(texts(layout).containsAll(listOf(
            "#", "(", ")", "[", "]", "（", "）", "「", "」", "【", "】",
            "&", "・", ":-)", ".", ",", "-", "/")))
        // The right-edge bracket keys tap in the full-width pair as
        // composing text (⏎ confirms it with the caret between); flick
        // left / right give the single full-width open / close bracket.
        val pairs = listOf(
            Triple(layout.rows[0][4], "（", "）"),
            Triple(layout.rows[1][4], "「", "」"),
            Triple(layout.rows[2][4], "【", "】"),
        )
        for ((key, open, close) in pairs) {
            assertEquals(open + close, key.label)
            assertEquals(KeyAction.BracketPair(open, close), key.action)
            assertEquals(listOf(open, null, close, null), key.flicks.map { it?.label })
            assertEquals(listOf(open, close),
                key.flicks.filterNotNull().map { (it.action as KeyAction.MozcAsIs).text })
        }
        // The left block's character keys type into the composition
        // (MozcAsIs) instead of committing character by character: no
        // direct-commit Text action anywhere left of the spacer, and the
        // & key on the right block's edge composes too. The mode keys,
        // pickers and bracket-pair keys keep their own actions.
        for (row in layout.rows) {
            val spacerIndex = row.indexOfFirst { it.invisible }
            for (key in row.take(spacerIndex)) {
                val actions = listOf(key.action) +
                    key.flicks.filterNotNull().map { it.action }
                assertTrue("${key.label} commits directly",
                    actions.none { it is KeyAction.Text })
            }
        }
        assertEquals(KeyAction.MozcAsIs("&"), layout.rows[2][6].action)
        assertEquals(KeyAction.MozcAsIs(":-)"), layout.rows[1][0].action)
        assertEquals(KeyAction.MozcAsIs("・"), layout.rows[3][4].action)
        for (digit in "1234567890") {
            val key = layout.rows.flatten().first { it.label == digit.toString() }
            assertEquals(KeyAction.MozcAsIs(digit.toString()), key.action)
            assertTrue(key.flicks.filterNotNull()
                .all { it.action is KeyAction.MozcAsIs })
        }
        // The number pad (あa1's 1) is unchanged: its digits, flick
        // symbols and ()[] still commit directly.
        for (split in listOf(false, true)) {
            val pad = KeyboardLayouts.forMode(KeyboardMode.NUMBER, split = split)
            for (digit in "1234567890") {
                val key = pad.rows.flatten().first { it.label == digit.toString() }
                assertEquals("split=$split $digit",
                    KeyAction.Text(digit.toString()), key.action)
                assertTrue(key.flicks.filterNotNull()
                    .all { it.action is KeyAction.Text })
            }
            val padBrackets = pad.rows.flatten().firstOrNull { it.label == "()[]" }
            if (padBrackets != null) {
                assertEquals(KeyAction.Text("("), padBrackets.action)
            }
        }
        // Bracket-pair keys exist only in this layout.
        for (mode in KeyboardMode.entries) {
            for (split in listOf(false, true)) {
                for (switchKey in listOf(true, false)) {
                    for (leftNumber in listOf(false, true)) {
                        val name = "$mode split=$split switchKey=$switchKey leftNumber=$leftNumber"
                        val l = KeyboardLayouts.forMode(mode, switchKey, split, leftNumber)
                        val expected = if (mode == KeyboardMode.KANA_FLICK && split &&
                            !switchKey && leftNumber) 3 else 0
                        assertEquals(name, expected, l.rows.flatten().count {
                            it.action is KeyAction.BracketPair
                        })
                    }
                }
            }
        }
    }

    @Test
    fun emojiKeyOnlyOnKanaFlick() {
        // Like Gboard, the kana flick layout's 記号 key is the ☺ emoji key
        // (split and not, and the left-number variant's ☺ too). Every
        // other mode keeps its 記号 key into symbol mode, so symbol input
        // is never lost.
        for (mode in KeyboardMode.entries) {
            for (split in listOf(false, true)) {
                for (switchKey in listOf(true, false)) {
                    for (leftNumber in listOf(false, true)) {
                        val name = "$mode split=$split switchKey=$switchKey leftNumber=$leftNumber"
                        val layout = KeyboardLayouts.forMode(mode, switchKey, split, leftNumber)
                        assertEquals(name,
                            if (mode == KeyboardMode.KANA_FLICK) 1 else 0,
                            functionKeys(layout, FunctionKey.MODE_EMOJI))
                        val emojiKey = layout.rows.flatten().firstOrNull {
                            (it.action as? KeyAction.Function)?.key == FunctionKey.MODE_EMOJI
                        }
                        if (emojiKey != null) {
                            assertEquals(name, KeyboardLayouts.LABEL_EMOJI, emojiKey.label)
                        }
                        // Symbol mode stays reachable from the QWERTY
                        // layouts' 記号 key. The kana flick layouts
                        // (left-number included, whose ()[] is a bracket
                        // flick key) have no direct route into it; their
                        // symbols come from the emoji / !?# pickers.
                        val symbolKeys = functionKeys(layout, FunctionKey.MODE_SYMBOL)
                        when {
                            mode == KeyboardMode.KANA_QWERTY ||
                                mode == KeyboardMode.ALPHABET ->
                                assertEquals(name, 1, symbolKeys)
                            mode == KeyboardMode.KANA_FLICK ->
                                assertEquals(name, 0, symbolKeys)
                        }
                    }
                }
            }
        }
    }

    @Test
    fun splitSpacerWeightIsAdjustable() {
        // The size-adjust bar's central-blank width: every split
        // layout's spacer takes the given weight, the left-number
        // variant keeps its 1.25x ratio, and bottom rows whose central
        // space stands in for the spacer take the same delta on that
        // key so the inner boundary stays aligned between rows.
        for (spacerWeight in listOf(0.5f, 2.5f, 4.0f, 5.0f)) {
            for (mode in KeyboardMode.entries) {
                val layout = KeyboardLayouts.forMode(
                    mode, showSwitchKey = false, split = true,
                    leftNumber = true, spacerWeight = spacerWeight,
                )
                val expectedSpacer =
                    if (mode == KeyboardMode.KANA_FLICK) spacerWeight * 1.25f else spacerWeight
                for (row in layout.rows) {
                    for (key in row.filter { it.invisible }) {
                        // The split QWERTY row-3 offsets stay 0.35;
                        // every other invisible key is the central spacer.
                        val expected = if (mode.isQwerty && key.weight == 0.35f) {
                            0.35f
                        } else {
                            expectedSpacer
                        }
                        assertEquals("$mode spacer=$spacerWeight", expected, key.weight, 0.001f)
                    }
                }
                // Central space keys (bottom row) grow/shrink with the spacer.
                val bottomSpace = layout.rows.last()
                    .firstOrNull { (it.action as? KeyAction.Function)?.key == FunctionKey.SPACE }
                val defaultSpace = KeyboardLayouts.forMode(
                    mode, showSwitchKey = false, split = true, leftNumber = true,
                ).rows.last()
                    .firstOrNull { (it.action as? KeyAction.Function)?.key == FunctionKey.SPACE }
                if (bottomSpace != null && defaultSpace != null &&
                    mode != KeyboardMode.KANA_FLICK
                ) {
                    assertEquals(
                        "$mode bottom space spacer=$spacerWeight",
                        defaultSpace.weight + (spacerWeight - 2.5f), bottomSpace.weight, 0.001f,
                    )
                }
            }
        }
        // Out-of-range weights clamp instead of breaking the layout.
        val clamped = KeyboardLayouts.forMode(
            KeyboardMode.ALPHABET, split = true, spacerWeight = 99f,
        )
        assertEquals(
            KeyboardLayouts.MAX_SPACER_WEIGHT,
            clamped.rows.first().single { it.invisible }.weight, 0.001f,
        )
        // Non-split layouts ignore the spacer weight entirely.
        val plain = KeyboardLayouts.forMode(
            KeyboardMode.ALPHABET, split = false, spacerWeight = 5.0f,
        )
        assertEquals(0, plain.rows.flatten().count { it.invisible })
    }
}
