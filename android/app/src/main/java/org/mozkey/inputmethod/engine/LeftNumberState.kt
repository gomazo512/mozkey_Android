package org.mozkey.inputmethod.engine

/**
 * Whether the split kana keyboard shows the left-number variant (digits on
 * the left block, kana on the right) instead of kana on both sides.
 *
 * The variant is a keyboard the user switched to with the ↔ key, so it
 * stays until the user switches back with ↔: cycling あa1 to the
 * alphabet keyboard and back to kana returns to the left-number
 * variant (while it is on show the cycle never goes to the number
 * pad; see KeyboardLayouts.cycleTarget), and moving to another text
 * field keeps it too
 * (the field's own starting mode still applies first; the variant shows
 * when kana comes up). Only the settings that remove the ↔ key's home
 * or change what kana means drop it: showing the 🌐 IME switch key again
 * (the ↔ toggle lives in its hidden slot) and changing the kana layout.
 *
 * Plain Kotlin, no Android dependencies, so it is unit-tested on the JVM.
 */
object LeftNumberState {

    enum class Event {
        /** The ↔ key was tapped. */
        TOGGLE,

        /** The keyboard mode changed (あa1 cycle, symbol page, ...). */
        MODE_SWITCH,

        /** Input started in another text field. */
        FIELD_SWITCH,

        /** The 🌐 IME switch key was shown again in settings. */
        IME_SWITCH_KEY_SHOWN,

        /** The kana layout setting (flick / QWERTY) changed. */
        KANA_LAYOUT_CHANGED,
    }

    fun next(current: Boolean, event: Event): Boolean = when (event) {
        Event.TOGGLE -> !current
        Event.MODE_SWITCH, Event.FIELD_SWITCH -> current
        Event.IME_SWITCH_KEY_SHOWN, Event.KANA_LAYOUT_CHANGED -> false
    }
}
