package org.mozkey.inputmethod.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Held punctuation (句読点で確定しない) must follow the composition it was
 * typed in: appended after its commit, kept across partial commits, and
 * discarded when the composition is deleted or cancelled without committing
 * (it must not attach itself to the next, unrelated commit).
 */
class PendingPunctuationTest {

    @Test
    fun appendedAfterFinalCommit() {
        val pending = PendingPunctuation()
        pending.hold("。")
        assertEquals("。", pending.onOutput(committed = true, hasPreedit = false))
        assertTrue(pending.isEmpty)
        assertNull(pending.onOutput(committed = true, hasPreedit = false))
    }

    @Test
    fun keptAcrossPartialCommitAndTyping() {
        val pending = PendingPunctuation()
        pending.hold("、")
        assertNull(pending.onOutput(committed = false, hasPreedit = true))
        assertNull(pending.onOutput(committed = true, hasPreedit = true))
        assertEquals("、", pending.onOutput(committed = true, hasPreedit = false))
    }

    @Test
    fun discardedWhenCompositionDeletedWithoutCommit() {
        val pending = PendingPunctuation()
        pending.hold("。")
        assertNull(pending.onOutput(committed = false, hasPreedit = false))
        assertTrue(pending.isEmpty)
        // The next, unrelated commit gets no punctuation.
        assertNull(pending.onOutput(committed = true, hasPreedit = false))
    }

    @Test
    fun multipleHeldAndDrainForHistoryCommit() {
        val pending = PendingPunctuation()
        pending.hold("、")
        pending.hold("。")
        assertEquals("、。", pending.drain())
        assertTrue(pending.isEmpty)
        assertEquals("", pending.drain())
    }

    @Test
    fun clearDropsHeld() {
        val pending = PendingPunctuation()
        pending.hold("？")
        pending.clear()
        assertTrue(pending.isEmpty)
        assertNull(pending.onOutput(committed = true, hasPreedit = false))
    }
}
