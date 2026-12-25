package org.mozkey.inputmethod.engine

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** ← / → must not reach the editor when the cursor cannot move (focus loss). */
class ArrowMoveTest {

    private fun send(
        direction: ArrowMove.Direction,
        selectionStart: Int = -1,
        selectionEnd: Int = -1,
        hasTextBefore: Boolean? = null,
        hasTextAfter: Boolean? = null,
    ) = ArrowMove.shouldSend(direction, selectionStart, selectionEnd, hasTextBefore, hasTextAfter)

    @Test
    fun emptyFieldSendsNeitherArrow() {
        assertFalse(send(ArrowMove.Direction.LEFT, hasTextBefore = false, hasTextAfter = false))
        assertFalse(send(ArrowMove.Direction.RIGHT, hasTextBefore = false, hasTextAfter = false))
    }

    @Test
    fun startOfTextBlocksLeftOnly() {
        assertFalse(send(ArrowMove.Direction.LEFT, hasTextBefore = false, hasTextAfter = true))
        assertTrue(send(ArrowMove.Direction.RIGHT, hasTextBefore = false, hasTextAfter = true))
    }

    @Test
    fun endOfTextBlocksRightOnly() {
        assertTrue(send(ArrowMove.Direction.LEFT, hasTextBefore = true, hasTextAfter = false))
        assertFalse(send(ArrowMove.Direction.RIGHT, hasTextBefore = true, hasTextAfter = false))
    }

    @Test
    fun middleOfTextSendsBoth() {
        assertTrue(send(ArrowMove.Direction.LEFT, hasTextBefore = true, hasTextAfter = true))
        assertTrue(send(ArrowMove.Direction.RIGHT, hasTextBefore = true, hasTextAfter = true))
    }

    @Test
    fun selectionCollapsesEvenAtTheEdges() {
        // Whole text selected: nothing before or after, but ← / → still
        // collapse the selection instead of moving focus.
        assertTrue(
            send(ArrowMove.Direction.LEFT, selectionStart = 0, selectionEnd = 3,
                hasTextBefore = false, hasTextAfter = false),
        )
        assertTrue(
            send(ArrowMove.Direction.RIGHT, selectionStart = 0, selectionEnd = 3,
                hasTextBefore = false, hasTextAfter = false),
        )
        // A reversed selection (end before start) is still a selection.
        assertTrue(
            send(ArrowMove.Direction.LEFT, selectionStart = 3, selectionEnd = 0,
                hasTextBefore = false, hasTextAfter = false),
        )
    }

    @Test
    fun bareCursorIsNotASelection() {
        assertFalse(
            send(ArrowMove.Direction.LEFT, selectionStart = 0, selectionEnd = 0,
                hasTextBefore = false, hasTextAfter = true),
        )
        assertFalse(
            send(ArrowMove.Direction.RIGHT, selectionStart = 3, selectionEnd = 3,
                hasTextBefore = true, hasTextAfter = false),
        )
    }

    @Test
    fun unknownEditorStateKeepsOldBehaviour() {
        assertTrue(send(ArrowMove.Direction.LEFT))
        assertTrue(send(ArrowMove.Direction.RIGHT))
    }
}
