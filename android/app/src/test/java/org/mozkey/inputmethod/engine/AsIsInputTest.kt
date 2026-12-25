package org.mozkey.inputmethod.engine

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AsIsInputTest {

    @Test
    fun composesInOrdinaryTextField() {
        assertTrue(AsIsInput.shouldCompose(
            engineReady = true, isPassword = false,
            isRawInput = false, isNumericClass = false))
    }

    @Test
    fun commitsDirectlyWhereComposingMustNotHappen() {
        // Password: candidates would expose what was typed.
        assertFalse(AsIsInput.shouldCompose(
            engineReady = true, isPassword = true,
            isRawInput = false, isNumericClass = false))
        // Raw input (TYPE_NULL): no text model to compose in.
        assertFalse(AsIsInput.shouldCompose(
            engineReady = true, isPassword = false,
            isRawInput = true, isNumericClass = false))
        // Numeric classes open on the directly-committing number pad.
        assertFalse(AsIsInput.shouldCompose(
            engineReady = true, isPassword = false,
            isRawInput = false, isNumericClass = true))
        // Engine not ready: commit directly rather than drop the tap.
        assertFalse(AsIsInput.shouldCompose(
            engineReady = false, isPassword = false,
            isRawInput = false, isNumericClass = false))
    }
}
