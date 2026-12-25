package org.mozkey.inputmethod.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BracketPairStateTest {

    private val pending = BracketPairState.Pending("（", "）", start = 5)

    @Test
    fun confirmPutsCaretBetweenBrackets() {
        val (next, effect) = BracketPairState.resolve(
            pending, BracketPairState.Event.CONFIRM)
        assertNull(next)
        assertEquals(BracketPairState.Effect.CONFIRM_BETWEEN, effect)
        assertEquals("（）", pending.pair)
        assertEquals(6, pending.caretBetween)
        assertEquals(7, pending.caretAfter)
    }

    @Test
    fun otherInputCommitsPairNormally() {
        val (next, effect) = BracketPairState.resolve(
            pending, BracketPairState.Event.OTHER_INPUT)
        assertNull(next)
        assertEquals(BracketPairState.Effect.COMMIT_NORMAL, effect)
    }

    @Test
    fun abandonLeavesPairAsOrdinaryText() {
        val (next, effect) = BracketPairState.resolve(
            BracketPairState.Pending("「", "」", start = 0),
            BracketPairState.Event.ABANDON)
        assertNull(next)
        assertEquals(BracketPairState.Effect.COMMIT_NORMAL, effect)
    }

    @Test
    fun nothingPendingIsNoOpForEveryEvent() {
        for (event in BracketPairState.Event.entries) {
            val (next, effect) = BracketPairState.resolve(null, event)
            assertNull(next)
            assertEquals(BracketPairState.Effect.NONE, effect)
        }
    }

    @Test
    fun unknownStartHasNoAbsoluteCaret() {
        val unknown = BracketPairState.Pending("【", "】")
        assertEquals(-1, unknown.caretBetween)
        assertEquals(-1, unknown.caretAfter)
        // Confirming still asks for the caret between the brackets; the
        // service steps left from after the pair instead.
        assertEquals(BracketPairState.Effect.CONFIRM_BETWEEN,
            BracketPairState.resolve(unknown, BracketPairState.Event.CONFIRM).second)
    }
}
