package org.mozkey.inputmethod.engine

/**
* A full-width bracket pair （（）/「」/) put into the editor as composing
* text by the left-number layout's right-edge keys, waiting to see how it is
* finished (requested 2026-12-26):
*
* - confirmed as it is (⏎): the pair stays and the caret moves between the
* brackets, ready to type inside them;
* - any other input first: the pair is committed as ordinary text with the
* caret after it, and the input follows after the pair — it does not go
* inside the brackets;
* - abandoned (mode / field change, the cursor tapped elsewhere): the pair
* is left as ordinary text, caret wherever it already was.
*
* The service owns the editor calls; this is only the state transition, so
* it is unit-tested on the JVM.
*/
object BracketPairState {

/** A pair currently shown as composing text. [start] is its offset in
* the editor, or -1 when the editor did not report a selection. */
data class Pending(val open: String, val close: String, val start: Int = -1) {
val pair: String get() = open + close

/** Caret offset between the brackets, or -1 when [start] is unknown
* (the service then steps one character left from after the pair). */
val caretBetween: Int get() = if (start >= 0) start + open.length else -1

/** Caret offset just after the pair, or -1 when [start] is unknown. */
val caretAfter: Int get() = if (start >= 0) start + pair.length else -1
}

enum class Event { CONFIRM, OTHER_INPUT, ABANDON}

enum class Effect {
/** Nothing was pending; the caller proceeds as usual. */
NONE,

/** Finish the composing pair and put the caret between the brackets. */
CONFIRM_BETWEEN,

/** Finish the composing pair as ordinary text, caret after it. */
COMMIT_NORMAL,
}

/**
* Resolves [pending] for [event], returning the next pending state
* (always null: every event finishes the pair) and what the service
* must do in the editor.
*/
fun resolve(pending: Pending?, event: Event): Pair<Pending?, Effect> {
if (pending == null) return null to Effect.NONE
return null to when (event) {
Event.CONFIRM -> Effect.CONFIRM_BETWEEN
Event.OTHER_INPUT, Event.ABANDON -> Effect.COMMIT_NORMAL
}
}
}
