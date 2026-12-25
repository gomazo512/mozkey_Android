package org.mozkey.inputmethod.engine

/**
 * Whether AS_IS text (the left-number split block's digits and symbols, the
 * turn flick digits) may go into the Mozc composition, or must be committed
 * directly instead.
 *
 * Composing is the point on the left-number block: consecutive taps pile up
 * as one composition that ⏎ or a candidate confirms, instead of every
 * character being confirmed at once. But some fields must not see a
 * composition from these keys:
 *
 * - Password fields: nothing typed there is remembered or shown back, and
 *   candidates for the digits would expose them. (These fields open on the
 *   alphabet keyboard; the left-number block is only reachable by cycling
 *   back to kana, and then its keys still commit directly.)
 * - Raw input (TYPE_NULL, such as terminals): there is no text model to
 *   compose in.
 * - Numeric classes (number / phone / datetime): they open on the number
 *   pad, which commits directly; cycling back to kana does not change what
 *   the field expects, so the left block's digits commit directly there too.
 * - Engine not ready: Mozc cannot take the key, and dropping the tap (the
 *   old turn-digit behaviour) would lose input on the left block, so the
 *   text is committed directly until the engine is up.
 *
 * Plain Kotlin, no Android dependencies, so it is unit-tested on the JVM.
 */
object AsIsInput {

    fun shouldCompose(
        engineReady: Boolean,
        isPassword: Boolean,
        isRawInput: Boolean,
        isNumericClass: Boolean,
    ): Boolean = engineReady && !isPassword && !isRawInput && !isNumericClass
}
