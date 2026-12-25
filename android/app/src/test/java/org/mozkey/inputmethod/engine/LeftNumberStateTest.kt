package org.mozkey.inputmethod.engine

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LeftNumberStateTest {

    @Test
    fun toggleSwitchesBothWays() {
        assertTrue(LeftNumberState.next(false, LeftNumberState.Event.TOGGLE))
        assertFalse(LeftNumberState.next(true, LeftNumberState.Event.TOGGLE))
    }

    @Test
    fun cycleThroughOtherModesKeepsLeftNumber() {
        // あa1: kana (left-number) -> alphabet -> number -> kana again.
        var state = true
        repeat(3) { state = LeftNumberState.next(state, LeftNumberState.Event.MODE_SWITCH) }
        assertTrue(state)
        // And it does not turn itself on when it was off.
        assertFalse(LeftNumberState.next(false, LeftNumberState.Event.MODE_SWITCH))
    }

    @Test
    fun fieldSwitchKeepsLeftNumber() {
        assertTrue(LeftNumberState.next(true, LeftNumberState.Event.FIELD_SWITCH))
        assertFalse(LeftNumberState.next(false, LeftNumberState.Event.FIELD_SWITCH))
    }

    @Test
    fun settingsThatRemoveTheToggleResetIt() {
        assertFalse(LeftNumberState.next(true, LeftNumberState.Event.IME_SWITCH_KEY_SHOWN))
        assertFalse(LeftNumberState.next(true, LeftNumberState.Event.KANA_LAYOUT_CHANGED))
    }
}
