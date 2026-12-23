package org.mozkey.inputmethod.engine

/**
 * Punctuation held while composing (句読点で確定しない): sending it to Mozc
 * would force-commit and discard the conversion, so it is kept here and
 * appended right after the composition commits.
 *
 * State transitions, driven by each Mozc output:
 * - commit with no preedit left: the held punctuation is appended after the
 *   committed text ([onOutput] returns it) and cleared.
 * - commit with preedit remaining (one segment of several): kept.
 * - no commit and no preedit: the composition was deleted or cancelled
 *   without committing, so the held punctuation is discarded instead of
 *   lingering and attaching itself to the next, unrelated commit.
 * - no commit with preedit: kept (still composing).
 *
 * Plain Kotlin, no Android or protobuf dependencies, so it is unit-tested
 * on the JVM.
 */
class PendingPunctuation {

    private val held = StringBuilder()

    val isEmpty: Boolean get() = held.isEmpty()

    fun hold(text: String) {
        held.append(text)
    }

    /**
     * Feeds one Mozc output. Returns the punctuation to append after the
     * committed text, or null when nothing is appended now.
     */
    fun onOutput(committed: Boolean, hasPreedit: Boolean): String? {
        if (held.isEmpty()) return null
        return when {
            committed && !hasPreedit -> drain()
            !committed && !hasPreedit -> {
                held.setLength(0)
                null
            }
            else -> null
        }
    }

    /** Takes the held punctuation out, clearing it (history commit, finish). */
    fun drain(): String {
        val text = held.toString()
        held.setLength(0)
        return text
    }

    fun clear() {
        held.setLength(0)
    }
}
