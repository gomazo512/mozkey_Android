package org.mozkey.inputmethod.engine

/**
 * ← / → with nothing composing: whether the DPAD key event may go to the editor.
 *
 * The arrows move the cursor by sending KEYCODE_DPAD_LEFT / RIGHT. When the
 * cursor cannot move that way — an empty field, the start of the text for ←,
 * the end for → — the editor does not consume the key, and Android turns it
 * into a focus move: the text field loses focus (reported 2026-12-26). So in
 * that case the key is not sent at all and the tap does nothing.
 *
 * A selection is the exception: ← / → collapse it to its start / end, which
 * the editor always consumes, even when the selection touches the start or
 * the end of the text. That ordinary behaviour is kept.
 *
 * While composing, the arrows go to Mozc as VIRTUAL_LEFT / RIGHT and never
 * reach this test; only the direct-to-editor path is guarded.
 *
 * Plain Kotlin, no Android dependencies, so it is unit-tested on the JVM.
 */
object ArrowMove {

    enum class Direction { LEFT, RIGHT }

    /**
     * [selectionStart] / [selectionEnd]: from `getExtractedText`, -1 when the
     * editor does not report a selection. [hasTextBefore] / [hasTextAfter]:
     * whether a character sits before the cursor (or selection start) / after
     * the cursor (or selection end), null when the editor does not say.
     * Unknown is treated as movable: the old behaviour, since blocking a move
     * that would have worked is worse than the focus move it prevents.
     */
    fun shouldSend(
        direction: Direction,
        selectionStart: Int,
        selectionEnd: Int,
        hasTextBefore: Boolean?,
        hasTextAfter: Boolean?,
    ): Boolean {
        // A selection collapses to one end; the editor consumes the key.
        if (selectionStart >= 0 && selectionEnd >= 0 && selectionStart != selectionEnd) return true
        return when (direction) {
            Direction.LEFT -> hasTextBefore != false
            Direction.RIGHT -> hasTextAfter != false
        }
    }
}
