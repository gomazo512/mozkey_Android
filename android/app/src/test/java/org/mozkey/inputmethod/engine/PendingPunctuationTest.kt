package org.mozkey.inputmethod.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Held punctuation (句読点で確定しない) must stay where it was typed: the
 * service commits the composition as it stands when punctuation is typed, so
 * the punctuation is appended right after that commit and typing continues
 * as a new composition (明日は、旅行です。 — not 明日は旅行です、。).
 * It is kept across partial commits, and discarded when the composition is
 * deleted or cancelled without committing (it must not attach itself to the
 * next, unrelated commit).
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
    fun midSentencePunctuationStaysInPlace() {
        // 明日は、旅行です。 typed as: compose 明日は, 、 (commits 明日は),
        // compose 旅行です, 。 (commits 旅行です). Each punctuation is
        // appended after its own commit, in typed order.
        val pending = PendingPunctuation()
        val editor = StringBuilder()
        pending.hold("、")
        editor.append("明日は")
        pending.onOutput(committed = true, hasPreedit = false)?.let(editor::append)
        editor.append("旅行です")
        pending.hold("。")
        pending.onOutput(committed = true, hasPreedit = false)?.let(editor::append)
        assertEquals("明日は、旅行です。", editor.toString())
        assertTrue(pending.isEmpty)
    }

    @Test
    fun consecutivePunctuationAppendedTogetherAfterOneCommit() {
        // 、。 typed before the commit output arrives: both are held and
        // appended together after the one commit; the second SUBMIT's output
        // (no commit, no preedit) then appends nothing.
        val pending = PendingPunctuation()
        pending.hold("、")
        pending.hold("。")
        assertEquals("、。", pending.onOutput(committed = true, hasPreedit = false))
        assertNull(pending.onOutput(committed = false, hasPreedit = false))
        assertTrue(pending.isEmpty)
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
