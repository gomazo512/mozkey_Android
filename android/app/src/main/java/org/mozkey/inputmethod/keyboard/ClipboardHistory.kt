package org.mozkey.inputmethod.keyboard

/**
 * Clipboard history, Gboard-style: copied text is kept for one hour,
 * pinned items are kept until deleted. Text only, stored on the device
 * only (the service persists [serialize] in the app's settings store).
 * All the rules live here as pure functions so they can be unit-tested;
 * the service only reads the clipboard and saves the result.
 *
 * Ordering: pinned items first, then normal items, each newest first.
 */
object ClipboardHistory {

    class Entry(val text: String, val timestampMs: Long, val pinned: Boolean) {
        override fun equals(other: Any?): Boolean =
            other is Entry && text == other.text &&
                timestampMs == other.timestampMs && pinned == other.pinned

        override fun hashCode(): Int =
            31 * (31 * text.hashCode() + timestampMs.hashCode()) + pinned.hashCode()

        override fun toString(): String = "Entry(pinned=$pinned, ts=$timestampMs, text=$text)"
    }

    const val MAX_NORMAL = 20
    const val MAX_PINNED = 20

    /** Normal items live this long from when they were copied. */
    const val EXPIRY_MS = 60L * 60L * 1000L

    /** Longer copies are not recorded (a whole document is not a snippet). */
    const val MAX_TEXT_LENGTH = 10_000

    /**
     * Whether a copy may enter the history: never a sensitive clip
     * (ClipDescription.EXTRA_IS_SENSITIVE, Android 13+), never blank,
     * never huge.
     */
    fun shouldRecord(text: String?, sensitive: Boolean): Boolean =
        !sensitive && !text.isNullOrBlank() && text.length <= MAX_TEXT_LENGTH

    /** Drops normal items older than [EXPIRY_MS]; pinned items stay. */
    fun prune(entries: List<Entry>, nowMs: Long): List<Entry> =
        entries.filter { it.pinned || nowMs - it.timestampMs < EXPIRY_MS }

    /**
     * Records a copy of [text] made at [clipTimestampMs] (the clipboard's
     * own timestamp, or [nowMs] when it has none). A duplicate moves to
     * the front of its section (a pinned duplicate stays pinned); the
     * same copy seen again with the same timestamp changes nothing, so
     * re-reading the current clip when the keyboard opens does not keep
     * refreshing its expiry. Expired items are pruned and the normal
     * section is capped, oldest first out.
     */
    fun add(entries: List<Entry>, text: String, clipTimestampMs: Long, nowMs: Long): List<Entry> {
        val pruned = prune(entries, nowMs)
        val existing = pruned.firstOrNull { it.text == text }
        if (existing != null && clipTimestampMs > 0 && existing.timestampMs >= clipTimestampMs) {
            return pruned
        }
        val entry = Entry(
            text,
            if (clipTimestampMs > 0) clipTimestampMs else nowMs,
            pinned = existing?.pinned ?: false,
        )
        return normalize(listOf(entry) + pruned.filter { it.text != text })
    }

    /**
     * Pins or unpins [text]. Pinning beyond [MAX_PINNED] changes nothing.
     * Unpinning restarts the one-hour clock, so an old pinned item does
     * not vanish the moment it is unpinned.
     */
    fun togglePin(entries: List<Entry>, text: String, nowMs: Long): List<Entry> {
        val pruned = prune(entries, nowMs)
        val existing = pruned.firstOrNull { it.text == text } ?: return pruned
        if (!existing.pinned && pruned.count { it.pinned } >= MAX_PINNED) return pruned
        val entry = Entry(text, nowMs, pinned = !existing.pinned)
        return normalize(listOf(entry) + pruned.filter { it.text != text })
    }

    fun remove(entries: List<Entry>, text: String): List<Entry> =
        entries.filter { it.text != text }

    /** Pinned first, then normal, each in the order given; caps applied. */
    private fun normalize(entries: List<Entry>): List<Entry> =
        entries.filter { it.pinned }.take(MAX_PINNED) +
            entries.filter { !it.pinned }.take(MAX_NORMAL)

    // One entry per line: pinned flag, timestamp, escaped text. Escaping
    // keeps tabs and newlines inside the copied text intact.
    fun serialize(entries: List<Entry>): String = entries.joinToString("\n") { entry ->
        val escaped = entry.text
            .replace("\\", "\\\\")
            .replace("\n", "\\n")
            .replace("\r", "\\r")
            .replace("\t", "\\t")
        "${if (entry.pinned) 1 else 0}\t${entry.timestampMs}\t$escaped"
    }

    fun parse(stored: String?): List<Entry> {
        if (stored.isNullOrEmpty()) return emptyList()
        val entries = ArrayList<Entry>()
        for (line in stored.split('\n')) {
            val parts = line.split('\t', limit = 3)
            if (parts.size != 3) continue
            val timestamp = parts[1].toLongOrNull() ?: continue
            val text = unescape(parts[2])
            if (text.isEmpty()) continue
            entries.add(Entry(text, timestamp, pinned = parts[0] == "1"))
        }
        return normalize(entries.distinctBy { it.text })
    }

    private fun unescape(text: String): String {
        if ('\\' !in text) return text
        val out = StringBuilder(text.length)
        var i = 0
        while (i < text.length) {
            val c = text[i]
            if (c == '\\' && i + 1 < text.length) {
                when (text[i + 1]) {
                    'n' -> out.append('\n')
                    'r' -> out.append('\r')
                    't' -> out.append('\t')
                    '\\' -> out.append('\\')
                    else -> {
                        out.append(c)
                        out.append(text[i + 1])
                    }
                }
                i += 2
            } else {
                out.append(c)
                i++
            }
        }
        return out.toString()
    }
}
