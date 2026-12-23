package org.mozkey.inputmethod.keyboard

/**
 * Touch hit testing over placed keys, in plain Kotlin so it can be unit tested.
 *
 * Touches in the gaps between keys go to the nearest key, but the invisible
 * split-layout spacer is a dead zone: a touch inside it (expanded by
 * [invisibleMargin], half the inter-key gap, so the whole blank cell counts)
 * hits nothing instead of the nearest neighbour.
 */
object KeyHitTest {

    class Entry(
        val key: Key,
        val left: Float,
        val top: Float,
        val right: Float,
        val bottom: Float,
    )

    /**
     * The nearest visible key to ([x], [y]), or null when the point is over an
     * invisible spacer. With [charOnly], only character (non-function) keys
     * count, for the trim flick guide.
     */
    fun nearest(
        entries: List<Entry>,
        x: Float,
        y: Float,
        charOnly: Boolean = false,
        invisibleMargin: Float = 0f,
    ): Entry? {
        for (entry in entries) {
            if (!entry.key.invisible) continue
            if (x >= entry.left - invisibleMargin && x <= entry.right + invisibleMargin &&
                y >= entry.top - invisibleMargin && y <= entry.bottom + invisibleMargin
            ) {
                return null
            }
        }
        var best: Entry? = null
        var bestDistance = Float.MAX_VALUE
        for (entry in entries) {
            if (entry.key.invisible) continue
            if (charOnly && entry.key.functional) continue
            // Distance to the key rectangle; touches in the gaps go to the nearest key.
            val dx = if (x < entry.left) entry.left - x else if (x > entry.right) x - entry.right else 0f
            val dy = if (y < entry.top) entry.top - y else if (y > entry.bottom) y - entry.bottom else 0f
            val distance = dx * dx + dy * dy
            if (distance < bestDistance) {
                bestDistance = distance
                best = entry
            }
        }
        return best
    }

    /** Bounding box of the visible character keys: where a trim flick lands. */
    fun charArea(entries: List<Entry>): TrimTracker.Area {
        val chars = entries.filter { !it.key.functional && !it.key.invisible }
        if (chars.isEmpty()) return TrimTracker.Area(0f, 0f, 0f, 0f)
        return TrimTracker.Area(
            chars.minOf { it.left }, chars.minOf { it.top },
            chars.maxOf { it.right }, chars.maxOf { it.bottom },
        )
    }
}
