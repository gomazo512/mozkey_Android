package org.mozkey.inputmethod.keyboard

/** Keys that are handled by the IME service rather than typed as text. */
enum class FunctionKey {
    BACKSPACE, ENTER, SPACE, LEFT, RIGHT,
    MODE_KANA, MODE_ALPHABET, MODE_SYMBOL, MODE_NUMBER, MODE_CYCLE,
    SHIFT, SYMBOL_PAGE, SWITCH_IME, COMMIT_UNDO, TOGGLE_LEFT_NUMBER, MODE_EMOJI, MODE_SYMBOLS, NONE,
}

sealed class KeyAction {
    /** A key code interpreted by Mozc's romaji table (kana modes). */
    data class MozcChar(val code: Int) : KeyAction()

    /** Text committed as is (alphabet and symbol modes). */
    data class Text(val text: String) : KeyAction()

    data class Function(val key: FunctionKey) : KeyAction()

    /**
     * Several key codes sent to Mozc one after another, each as if typed alone
     * (turn flick outputs such as "が" = か + 濁点). Never use [Text] for kana:
     * it commits the composition instead of extending it.
     */
    class MozcSequence(val codes: IntArray) : KeyAction() {
        override fun equals(other: Any?): Boolean = other is MozcSequence && codes.contentEquals(other.codes)
        override fun hashCode(): Int = codes.contentHashCode()
        override fun toString(): String = "MozcSequence(${codes.joinToString { it.toChar().toString() }})"
    }

    /**
     * Text typed into the composition as is (Mozc input_style AS_IS), not through the
     * romaji table: the turn flick digits (design notes §16.1) and the left-number
     * split block's digits and symbols. Half-width stays half-width, and the text
     * being composed is extended rather than committed, so consecutive taps pile up
     * as one composition that ⏎ or a candidate confirms. In fields where composing
     * must not happen (password, raw input, numeric classes) the service falls back
     * to committing the text directly (AsIsInput).
     */
    data class MozcAsIs(val text: String) : KeyAction()

    /**
     * A full-width bracket pair （（）/「」/【】) put in as composing text:
     * confirmed as it is, the caret lands between the brackets; any other
     * input first commits the pair as ordinary text (BracketPairState).
     * The left-number layout's right-edge keys only.
     */
    data class BracketPair(val open: String, val close: String) : KeyAction()
}

/** One flick target of a key. */
class Flick(val label: String, val action: KeyAction)

/**
 * The eight absolute directions used by the turn flick. [angle] is in degrees,
 * counterclockwise from east with y pointing up (screen y is flipped).
 */
enum class Dir8(val angle: Float) {
    E(0f), NE(45f), N(90f), NW(135f), W(180f), SW(225f), S(270f), SE(315f);

    val isDiagonal: Boolean get() = ordinal % 2 == 1

    /** Unit vector in screen coordinates (y down). */
    val dx: Float get() = UNIT[ordinal * 2]
    val dy: Float get() = UNIT[ordinal * 2 + 1]

    companion object {
        private const val D = 0.70710677f
        private val UNIT = floatArrayOf(1f, 0f, D, -D, 0f, -1f, -D, -D, -1f, 0f, -D, D, 0f, 1f, D, D)

        /** The direction of a [Key.LEFT]..[Key.DOWN] flick. */
        fun ofFlick(index: Int): Dir8 = when (index) {
            Key.LEFT -> W
            Key.UP -> N
            Key.RIGHT -> E
            else -> S
        }
    }
}

/** How a turn target is shown in the guide. */
enum class GuideStyle {
    /** A key-sized bubble beside its parent (the plain flick targets). */
    BUBBLE,

    /**
     * A small mark ("゛" "゜" "小", "う" after a small ゅ/ょ, 外来音 "ぃ") on a corner of its
     * parent's bubble or cell, or on the middle of a side when [TurnNode.guideAt] is
     * orthogonal.
     */
    CORNER_MARK,

    /**
     * A smaller bubble just outside one side of the first-direction bubble (the
     * "frame"): the small ゃ ゅ ょ of the い段 (design notes §13.6).
     */
    CELL,

    /**
     * A small mark chosen by place, not by turning: the 連母音 "う" (design notes
     * §14.10) and the digits (§16.2). It stands for the plain flick cell on its
     * [TurnNode.guideAt] side, in the row of the key itself (right = where け is for
     * "う", left = where き is for the digits), and is drawn on the middle of that
     * cell's outer side (the right / left side of the guide).
     */
    PLACE_MARK,
}

/** Directions a cell-mode node accepts for one child, in degrees (design notes §13.2.4). */
class Sector(val centerDeg: Float, val halfDeg: Float)

/**
 * One node of a key's turn flick tree. The root is the key itself (tap); its
 * children are the plain flick targets, and deeper nodes are reached by turning.
 * [children] are keyed by the direction the finger has to move to reach them.
 */
class TurnNode(
    /** Text entered on release: kana, or a digit (Phase 5); "" when the node stands for nothing. */
    val output: String,
    /** Sent on release. */
    val action: KeyAction,
    /** Shown in the guide when this node is selected, and on the key without the guide. */
    val label: String = output,
    /** Short glyph for [GuideStyle.CORNER_MARK] targets. */
    val mark: String = label,
    val style: GuideStyle = GuideStyle.BUBBLE,
    /** Where the guide draws this node relative to its parent (side or corner). */
    val guideAt: Dir8? = null,
    val children: Map<Dir8, TurnNode> = emptyMap(),
    /**
     * True when [TurnEngine] judges moves from this node with the cell rules
     * (design notes §13.2): every first-direction bubble with targets and everything
     * below it (the い段 since Phase 3, the う段 / え段 / お段 since Phase 4, §14.2.1).
     */
    val cellMode: Boolean = false,
    /**
     * Directions in which a cell-mode parent accepts this node, overriding the
     * default (the map key's direction ± [TurnEngine.SNAP_DEG]). Used by the "う" of 拗長音.
     */
    val accept: Sector? = null,
)

class Key(
    val label: String,
    val action: KeyAction,
    /** Flick targets in the order left, up, right, down; null where none. */
    val flicks: List<Flick?> = emptyList(),
    val weight: Float = 1f,
    /** Rendered in the secondary key color. */
    val functional: Boolean = false,
    /** Fires on touch down and repeats while held. */
    val repeatable: Boolean = false,
    /** Split-layout spacer: occupies width but is neither drawn nor touchable. */
    val invisible: Boolean = false,
    /**
     * Turn flick tree (root = tap), used only while the turn flick style is on.
     * Null for keys without turn targets; such keys always behave as plain flick keys.
     */
    val turnRoot: TurnNode? = null,
    /**
     * [turnRoot] without the turn flick digits (design notes §16.9-6), used while the
     * numbers setting is off: the Phase 1–4 tree. Null where only the digits made a
     * tree (わ), so such a key keeps the plain flick.
     */
    val turnRootWithoutNumbers: TurnNode? = turnRoot,
    /**
     * Key shown and fired instead of this one while a composition is in
     * progress (the split kana layout's right 🌐 becomes 小゛゜, like Gboard).
     * Geometry is this key's; only label, colour and action come from the alt.
     */
    val composingAlt: Key? = null,
) {
    val hasFlicks: Boolean get() = flicks.any { it != null }

    companion object {
        const val LEFT = 0
        const val UP = 1
        const val RIGHT = 2
        const val DOWN = 3
    }
}

/**
 * A keyboard layout whose total height is the same for every mode, split or
 * not, so switching keyboards never moves the app content above it. The
 * per-row height is derived from the row count; the user's height setting
 * and the landscape shrink scale the total in KeyboardView.
 */
class KeyboardLayout(val rows: List<List<Key>>) {
    init {
        require(rows.isNotEmpty())
    }

    val rowHeightDp: Float = TOTAL_HEIGHT_DP / rows.size

    /** True for a split (tablet) layout: it carries the invisible spacer. */
    val isSplit: Boolean = rows.any { row -> row.any { it.invisible } }

    companion object {
        /** Total keyboard height in dp (the old QWERTY 44 dp x 5 rows). */
        const val TOTAL_HEIGHT_DP = 220f
    }
}

enum class KeyboardMode { KANA_FLICK, KANA_QWERTY, ALPHABET, NUMBER, SYMBOL_1, SYMBOL_2 }

/**
 * QWERTY layouts (kana romaji and alphabet): ten keys across.
 */
val KeyboardMode.isQwerty: Boolean
    get() = this == KeyboardMode.KANA_QWERTY || this == KeyboardMode.ALPHABET

/**
 * Modes where the side dock (左右寄せ) never applies — they always
 * stay full width, like the split layout: QWERTY (ten keys across)
 * and the symbol pages reached from QWERTY. The dock setting itself
 * is kept and applies again in the flick / number modes.
 */
val KeyboardMode.isDockDisabled: Boolean
    get() = isQwerty || this == KeyboardMode.SYMBOL_1 || this == KeyboardMode.SYMBOL_2

object KeyboardLayouts {

    fun forMode(
        mode: KeyboardMode,
        showSwitchKey: Boolean = true,
        split: Boolean = false,
        leftNumber: Boolean = false,
        spacerWeight: Float = DEFAULT_SPACER_WEIGHT,
    ): KeyboardLayout {
        // The split layouts' central blank, adjustable from the size-adjust
        // bar (0.5-5.0, historical fixed value 2.5). Bottom rows whose
        // central space key stands in for the spacer take the same delta
        // on that key, so the inner boundary stays aligned between rows.
        val spacer = spacerWeight.coerceIn(MIN_SPACER_WEIGHT, MAX_SPACER_WEIGHT)
        return when (mode) {
            // The left-number variant exists only where its ↔ toggle key does:
            // split kana flick with the 🌐 switch key hidden.
            KeyboardMode.KANA_FLICK -> when {
                split && !showSwitchKey && leftNumber -> kanaFlickSplitLeftNumber(spacer)
                split -> kanaFlickSplit(showSwitchKey, spacer)
                else -> kanaFlick(showSwitchKey)
            }
            KeyboardMode.KANA_QWERTY ->
                if (split) kanaQwertySplit(showSwitchKey, spacer) else kanaQwerty(showSwitchKey)
            KeyboardMode.ALPHABET ->
                if (split) alphabetSplit(showSwitchKey, spacer) else alphabet(showSwitchKey)
            KeyboardMode.NUMBER ->
                if (split) numberSplit(showSwitchKey, spacer) else number(showSwitchKey)
            KeyboardMode.SYMBOL_1 -> if (split) symbols1Split(spacer) else symbols1(showSwitchKey)
            KeyboardMode.SYMBOL_2 -> if (split) symbols2Split(spacer) else symbols2(showSwitchKey)
        }
    }

    const val DEFAULT_SPACER_WEIGHT = 2.5f
    const val MIN_SPACER_WEIGHT = 0.5f
    const val MAX_SPACER_WEIGHT = 5.0f

    private fun fn(label: String, key: FunctionKey, weight: Float = 1f, repeatable: Boolean = false) =
        Key(label, KeyAction.Function(key), weight = weight, functional = true, repeatable = repeatable)

    /** The IME-switch slot: the real key, or an inert blank key that keeps the
     *  layout's geometry unchanged when the switch key is hidden. */
    private fun switchKeySlot(showSwitchKey: Boolean): Key =
        if (showSwitchKey) fn(LABEL_SWITCH_IME, FunctionKey.SWITCH_IME)
        else Key("", KeyAction.Function(FunctionKey.NONE), functional = true)

    /** The kana flick layout's top-left slot (split and non-split alike):
     *  with the 🌐 switch key hidden it is the ↩ commit undo key (like
     *  Gboard), lit only right after a commit that can be taken back and
     *  inert (greyed) otherwise. KeyboardView holds the lit state; the
     *  service keeps it in step with the candidate bar's undo chip. */
    private fun kanaTopLeftSlot(showSwitchKey: Boolean): Key =
        if (showSwitchKey) switchKeySlot(showSwitchKey)
        else fn(LABEL_COMMIT_UNDO, FunctionKey.COMMIT_UNDO)

    private fun text(label: String, weight: Float = 1f) = Key(label, KeyAction.Text(label), weight = weight)

    private fun textRow(characters: String): List<Key> =
        characters.codePoints().toArray().map { text(String(Character.toChars(it))) }

    private fun mozc(label: String, code: Char, weight: Float = 1f) =
        Key(label, KeyAction.MozcChar(code.code), weight = weight)

    /**
     * A 12-key flick key. [codes] are the five key codes (center, left, up, right,
     * down) and [labels] the matching characters, exactly as defined by
     * src/data/preedit/flick-hiragana.tsv. A space in [labels] means "no flick".
     */
    private fun flick(labels: String, codes: String): Key {
        require(labels.length == 5 && codes.length == 5)
        val flicks = (1..4).map { i ->
            if (labels[i] == ' ') null
            else Flick(labels[i].toString(), KeyAction.MozcChar(codes[i].code))
        }
        val action = KeyAction.MozcChar(codes[0].code)
        return Key(
            labels[0].toString(), action, flicks,
            turnRoot = TurnTables.build(labels, action, flicks),
            turnRootWithoutNumbers = TurnTables.build(labels, action, flicks, numbers = false),
        )
    }

    /**
     * A flick key whose center and flick targets commit text directly, or
     * with [asIs] type it into the composition instead (the left-number
     * split block, so its input is not confirmed character by character).
     */
    private fun flickText(
        label: String, center: String, vararg flickLabels: String?,
        weight: Float = 1f, asIs: Boolean = false,
    ): Key {
        fun action(text: String): KeyAction =
            if (asIs) KeyAction.MozcAsIs(text) else KeyAction.Text(text)
        val flicks = flickLabels.map { if (it == null) null else Flick(it, action(it)) }
        return Key(label, action(center), flicks, weight = weight)
    }

    /** A plain key typing [label] into the composition (left-number block). */
    private fun textAsIs(label: String) = Key(label, KeyAction.MozcAsIs(label))

    /** The 小゛゜ key of the 12-key kana layout. */
    private fun smallDakutenKey() = Key(LABEL_SMALL_DAKUTEN, KeyAction.MozcChar('*'.code))

    /** The あa1 mode-cycle key (kana -> alphabet -> number -> kana). */
    private fun cycleKey(weight: Float = 1f) = fn(LABEL_CYCLE, FunctionKey.MODE_CYCLE, weight = weight)

    /** Central blank of a split layout. */
    private fun spacer(weight: Float = DEFAULT_SPACER_WEIGHT) =
        Key("", KeyAction.Function(FunctionKey.NONE), weight = weight, invisible = true)

    const val LABEL_CYCLE = "あa1"

    /** Segments of the cycle key label, in cycle order. */
    val CYCLE_SEGMENTS = listOf("あ", "a", "1")

    /**
     * Which [CYCLE_SEGMENTS] entry a mode highlights: kana (flick or
     * QWERTY, including the left-number split variant, which is still kana
     * mode) -> あ, alphabet -> a, number -> 1, symbol -> none (-1; the
     * symbol layouts have no cycle key, their あいう key is unchanged).
     */
    fun cycleSegmentFor(mode: KeyboardMode): Int = when (mode) {
        KeyboardMode.KANA_FLICK, KeyboardMode.KANA_QWERTY -> 0
        KeyboardMode.ALPHABET -> 1
        KeyboardMode.NUMBER -> 2
        KeyboardMode.SYMBOL_1, KeyboardMode.SYMBOL_2 -> -1
    }

    /**
     * Text size scale of one あa1 segment. Always 1: switching modes must
     * not change any segment's font size; the highlight is color and
     * boldness only.
     */
    fun cycleSegmentTextScale(segmentIndex: Int, currentSegment: Int): Float = 1f

    /**
     * Where the あa1 cycle key goes from [current]: kana -> alphabet ->
     * number -> kana, except while the left-number split variant is on
     * show ([leftNumberActive]), where it only toggles kana (the
     * left-number layout) <-> alphabet and never goes to the number
     * pad — that layout already has digits on its left block. The key
     * label stays あa1 either way. [kanaMode] is the kana layout from
     * settings (flick / QWERTY).
     */
    fun cycleTarget(
        current: KeyboardMode, kanaMode: KeyboardMode, leftNumberActive: Boolean,
    ): KeyboardMode = when (current) {
        KeyboardMode.KANA_FLICK, KeyboardMode.KANA_QWERTY -> KeyboardMode.ALPHABET
        KeyboardMode.ALPHABET ->
            if (leftNumberActive) kanaMode else KeyboardMode.NUMBER
        else -> kanaMode
    }

    /**
     * A Mozc key code with Shift applied: romaji letters go uppercase
     * (Mozc reads them as katakana / alphabet input, like Gboard's
     * Japanese QWERTY Shift); every other code passes through.
     */
    fun mozcCodeWithShift(code: Int, shift: Boolean): Int =
        if (shift && code in 'a'.code..'z'.code) code - ('a'.code - 'A'.code) else code

    /** A 12-key kana key, with its key codes looked up in [FlickCodes.KANA_KEYS]. */
    private fun kana(labels: String): Key = flick(labels, FlickCodes.KANA_KEYS.getValue(labels))

    const val LABEL_BACKSPACE = "⌫"
    const val LABEL_ENTER = "⏎"

    /**
     * Outline of the enter key's return arrow as a filled polygon in
     * unit-box coordinates (x right, y down), in Gboard's shape: the
     * triangular arrowhead points left, a slim shaft runs right, and at
     * the right end it bends up into a vertical bar. Drawn as a path by
     * the view (with rounded corners) instead of the "⏎" glyph, whose
     * outline-only rendering depends on the font.
     */
    // Shape A from the approved mock (viewBox 64x48 path
    // M52 8v18H26l7-7-4.5-4.5L13 30l15.5 15.5L33 41l-7-7h32V8z),
    // normalized to its bounding box (x 13..58, y 8..45.5).
    val ENTER_ARROW_POINTS: List<Pair<Float, Float>> = listOf(
        0.867f to 0.000f, // up bar, inner top
        0.867f to 0.480f, // shaft top, right (inner corner of the bend)
        0.289f to 0.480f, // shaft top, left
        0.444f to 0.293f, // arrowhead notch, top
        0.344f to 0.173f, // arrowhead top
        0.000f to 0.587f, // arrowhead tip
        0.344f to 1.000f, // arrowhead bottom
        0.444f to 0.880f, // arrowhead notch, bottom
        0.289f to 0.693f, // shaft bottom, left
        1.000f to 0.693f, // shaft bottom, right (outer corner of the bend)
        1.000f to 0.000f, // up bar, outer top
    )

    /**
     * True when the enter key shows the return arrow. While composing it
     * reads 確定 and with an IME action it reads 検索/送信 etc.; those stay
     * text, only the arrow label is drawn as the filled shape.
     */
    fun isEnterArrowLabel(label: String): Boolean = label == LABEL_ENTER

    /**
     * Fixed enter-arrow height in dp, the same in every mode so the
     * mark does not change size when switching keyboards on the cover
     * screen: about the glyph height of the character labels (the
     * QWERTY label font is 44 dp row x 0.42, and the glyphs sit
     * smaller than that). The view
     * still scales it with the user's height setting and the
     * landscape shrink, like the keys themselves. In split (tablet)
     * layouts it is two thirds of this, as the wider enter key made
     * the full size look oversized there.
     */
    const val ENTER_ARROW_HEIGHT_DP = 15f
    const val ENTER_ARROW_WIDTH_RATIO = 1.2f
    const val SPLIT_ENTER_ARROW_SCALE = 2f / 3f

    fun enterArrowHeightDp(split: Boolean): Float =
        ENTER_ARROW_HEIGHT_DP * if (split) SPLIT_ENTER_ARROW_SCALE else 1f

    /**
     * Commit-undo arrow height in dp: the same size as the enter
     * arrow, split layouts included (there it follows the enter
     * arrow's two-thirds shrink), so the two marks always match.
     * Width follows the stroke-inclusive box ratio below.
     */
    fun undoArrowHeightDp(split: Boolean): Float = enterArrowHeightDp(split)
    const val LABEL_SPACE = "空白"
    const val LABEL_SWITCH_IME = "🌐"
    const val LABEL_COMMIT_UNDO = "↩"

    /**
     * Geometry of the commit undo key's curved return arrow, drawn as
     * stroked paths by the view instead of the "↩" glyph so it matches
     * Gboard's mark regardless of the font. Coordinates are the
     * approved mock's 56x48 viewBox (compact shape A3, thick line
     * drawing, matched to Gboard's split right-top key): the
     * arrowhead polyline (20,14)-(10,24)-(20,34) and the curve
     * (12,24) right to x=30, then a quarter arc of radius 7 around
     * (30,31) ending at (37,31) with no tail below, stroked 4 units
     * wide with round caps and joins. The stroke-inclusive bounding
     * box is x 8..39, y 12..36.
     */
    val UNDO_ARROW_HEAD_POINTS: List<Pair<Float, Float>> = listOf(
        20f to 14f,
        10f to 24f,
        20f to 34f,
    )
    const val UNDO_ARROW_CURVE_START_X = 12f
    const val UNDO_ARROW_CURVE_Y = 24f
    const val UNDO_ARROW_ARC_CENTER_X = 30f
    const val UNDO_ARROW_ARC_CENTER_Y = 31f
    const val UNDO_ARROW_ARC_RADIUS = 7f
    const val UNDO_ARROW_TAIL_BOTTOM_Y = 31f
    const val UNDO_ARROW_STROKE_WIDTH = 4f
    const val UNDO_ARROW_BOX_LEFT = 8f
    const val UNDO_ARROW_BOX_TOP = 12f
    const val UNDO_ARROW_BOX_WIDTH = 31f
    const val UNDO_ARROW_BOX_HEIGHT = 24f
    const val LABEL_LEFT_NUMBER_TOGGLE = "↔"
    const val LABEL_EMOJI = "☺"
    const val LABEL_SMALL_DAKUTEN = "小゛゜"
    const val LABEL_SHIFT = "⇧"

    // ---- かな (12 キー・フリック) ---------------------------------------------
    private fun kanaFlick(showSwitchKey: Boolean) = KeyboardLayout(
        rows = listOf(
            listOf(
                kanaTopLeftSlot(showSwitchKey),
                kana("あいうえお"),
                kana("かきくけこ"),
                kana("さしすせそ"),
                fn(LABEL_BACKSPACE, FunctionKey.BACKSPACE, repeatable = true),
            ),
            listOf(
                fn("←", FunctionKey.LEFT, repeatable = true),
                kana("たちつてと"),
                kana("なにぬねの"),
                kana("はひふへほ"),
                fn("→", FunctionKey.RIGHT, repeatable = true),
            ),
            listOf(
                // Like Gboard, the kana layout's symbol key opens the emoji
                // picker; symbol mode is reached from QWERTY's 記号.
                fn(LABEL_EMOJI, FunctionKey.MODE_EMOJI),
                kana("まみむめも"),
                kana("や(ゆ)よ"),
                kana("らりるれろ"),
                fn(LABEL_SPACE, FunctionKey.SPACE),
            ),
            listOf(
                cycleKey(),
                smallDakutenKey(),
                kana("わをんー〜"),
                kana("、。？！…"),
                fn(LABEL_ENTER, FunctionKey.ENTER),
            ),
        ),
    )

    // ---- かな (QWERTY ローマ字) -----------------------------------------------
    private fun kanaQwerty(showSwitchKey: Boolean) = KeyboardLayout(
        rows = listOf(
            textRow("1234567890"),
            "qwertyuiop".map { mozc(it.toString(), it) },
            "asdfghjkl".map { mozc(it.toString(), it) } + mozc("ー", '-'),
            listOf(cycleKey(weight = 1.5f)) +
                "zxcvbnm".map { mozc(it.toString(), it) } +
                fn(LABEL_BACKSPACE, FunctionKey.BACKSPACE, weight = 1.5f, repeatable = true),
            listOf(
                fn("記号", FunctionKey.MODE_SYMBOL, weight = 1.3f),
                switchKeySlot(showSwitchKey),
                mozc("、", ','),
                fn(LABEL_SPACE, FunctionKey.SPACE, weight = 2.7f),
                mozc("。", '.'),
                fn("←", FunctionKey.LEFT, repeatable = true),
                fn("→", FunctionKey.RIGHT, repeatable = true),
                fn(LABEL_ENTER, FunctionKey.ENTER, weight = 1.5f),
            ),
        ),
    )

    // ---- 英字 (直接入力) -------------------------------------------------------
    private fun alphabet(showSwitchKey: Boolean) = KeyboardLayout(
        rows = listOf(
            textRow("1234567890"),
            textRow("qwertyuiop"),
            textRow("asdfghjkl"),
            listOf(fn(LABEL_SHIFT, FunctionKey.SHIFT, weight = 1.5f)) +
                textRow("zxcvbnm") +
                fn(LABEL_BACKSPACE, FunctionKey.BACKSPACE, weight = 1.5f, repeatable = true),
            listOf(
                cycleKey(weight = 1.3f),
                fn("記号", FunctionKey.MODE_SYMBOL, weight = 1.3f),
                text(","),
                fn("space", FunctionKey.SPACE, weight = 3.4f),
                text("."),
                fn(LABEL_ENTER, FunctionKey.ENTER, weight = 1.5f),
            ),
        ),
    )

    // ---- 数字・記号 (直接入力) --------------------------------------------------
    private fun symbolBottomRow(showSwitchKey: Boolean) = listOf(
        fn("あ", FunctionKey.MODE_KANA, weight = 1.3f),
        fn("ABC", FunctionKey.MODE_ALPHABET, weight = 1.3f),
        switchKeySlot(showSwitchKey),
        fn("space", FunctionKey.SPACE, weight = 2.4f),
        fn("←", FunctionKey.LEFT, repeatable = true),
        fn("→", FunctionKey.RIGHT, repeatable = true),
        fn(LABEL_ENTER, FunctionKey.ENTER, weight = 1.5f),
    )

    private fun symbols1(showSwitchKey: Boolean) = KeyboardLayout(
        rows = listOf(
            textRow("1234567890"),
            textRow("-/:;()¥&@\""),
            listOf(fn("2/2", FunctionKey.SYMBOL_PAGE, weight = 1.5f)) +
                textRow(".,?!'、。") +
                fn(LABEL_BACKSPACE, FunctionKey.BACKSPACE, weight = 1.5f, repeatable = true),
            symbolBottomRow(showSwitchKey),
        ),
    )

    private fun symbols2(showSwitchKey: Boolean) = KeyboardLayout(
        rows = listOf(
            textRow("[]{}#%^*+="),
            textRow("_\\|~<>€$£・"),
            listOf(fn("1/2", FunctionKey.SYMBOL_PAGE, weight = 1.5f)) +
                textRow("「」ー〜…＠※") +
                fn(LABEL_BACKSPACE, FunctionKey.BACKSPACE, weight = 1.5f, repeatable = true),
            symbolBottomRow(showSwitchKey),
        ),
    )
    // ---- 数字 (テンキー・フリック記号) ------------------------------------------

    /**
     * The ()[] bracket flick key, shared by the number pad and the
     * left-number split block, with Gboard's assignment: tap (, flick
     * left ), up [, right ]; no down flick. On the left-number block it
     * types into the composition ([asIs]); on the number pad it commits
     * directly, like the rest of that pad.
     */
    private fun bracketFlickKey(asIs: Boolean = false) =
        flickText("()[]", "(", ")", "[", "]", null, asIs = asIs)

    /**
     * A right-edge bracket key of the left-number block: tap puts in the
     * full-width pair as composing text (confirming it lands the caret
     * between the brackets), flick left / right give the single full-width
     * open / close bracket typed into the composition, like the rest of
     * the left-number block.
     */
    private fun bracketPairKey(open: String, close: String) = Key(
        open + close,
        KeyAction.BracketPair(open, close),
        listOf(
            Flick(open, KeyAction.MozcAsIs(open)),
            null,
            Flick(close, KeyAction.MozcAsIs(close)),
            null,
        ),
    )

    /**
     * A digit key with Gboard's flick symbols. Direct commit on the number
     * pad; with [asIs] (the left-number split block) the digit and its
     * flick symbols go into the composition instead.
     */
    private fun digitKey(digit: String, weight: Float = 1f, asIs: Boolean = false): Key =
        when (digit) {
            "1" -> flickText("1", "1", "☆", "♪", "→", null, weight = weight, asIs = asIs)
            "2" -> flickText("2", "2", "¥", "$", "€", ":", weight = weight, asIs = asIs)
            "3" -> flickText("3", "3", "%", "°", "#", "*", weight = weight, asIs = asIs)
            "4" -> flickText("4", "4", "°", "*", "・", "+", weight = weight, asIs = asIs)
            "5" -> flickText("5", "5", "+", "×", "÷", "=", weight = weight, asIs = asIs)
            "6" -> flickText("6", "6", "<", "=", ">", "/", weight = weight, asIs = asIs)
            "7" -> flickText("7", "7", "「", "」", ":", "(", weight = weight, asIs = asIs)
            "8" -> flickText("8", "8", "テ", "々", "〆", ")", weight = weight, asIs = asIs)
            "9" -> flickText("9", "9", "^", "|", "\\", "#", weight = weight, asIs = asIs)
            else -> flickText("0", "0", "~", "…", "@", "*", weight = weight, asIs = asIs)
        }

    private fun number(showSwitchKey: Boolean) = KeyboardLayout(
        rows = listOf(
            listOf(
                switchKeySlot(showSwitchKey),
                digitKey("1"), digitKey("2"), digitKey("3"),
                fn(LABEL_BACKSPACE, FunctionKey.BACKSPACE, repeatable = true),
            ),
            listOf(
                fn("←", FunctionKey.LEFT, repeatable = true),
                digitKey("4"), digitKey("5"), digitKey("6"),
                fn("→", FunctionKey.RIGHT, repeatable = true),
            ),
            listOf(
                flickText("!?#", "!", "?", "#", null, null),
                digitKey("7"), digitKey("8"), digitKey("9"),
                fn(LABEL_SPACE, FunctionKey.SPACE),
            ),
            listOf(
                cycleKey(),
                bracketFlickKey(),
                digitKey("0"),
                flickText(".,-/", ".", ",", "-", "/", null),
                fn(LABEL_ENTER, FunctionKey.ENTER),
            ),
        ),
    )

    // ---- 分割レイアウト (タブレットモード) ---------------------------------------
    // Central invisible spacer; both thumbs keep their own key block, with the
    // boundary keys duplicated on both sides like Gboard's split keyboard.

    private fun kanaFlickSplit(showSwitchKey: Boolean, spacerWeight: Float) = KeyboardLayout(
        rows = listOf(
            listOf(
                kanaTopLeftSlot(showSwitchKey),
                flick("あいうえお", "1_;:@"),
                flick("かきくけこ", "2abc|"),
                flick("さしすせそ", "3def~"),
                spacer(spacerWeight),
                flick("あいうえお", "1_;:@"),
                flick("かきくけこ", "2abc|"),
                flick("さしすせそ", "3def~"),
                fn(LABEL_BACKSPACE, FunctionKey.BACKSPACE, repeatable = true),
            ),
            listOf(
                fn("←", FunctionKey.LEFT, repeatable = true),
                flick("たちつてと", "4ghi$"),
                flick("なにぬねの", "5jkl%"),
                flick("はひふへほ", "6mno&"),
                spacer(spacerWeight),
                flick("たちつてと", "4ghi$"),
                flick("なにぬねの", "5jkl%"),
                flick("はひふへほ", "6mno&"),
                fn("→", FunctionKey.RIGHT, repeatable = true),
            ),
            listOf(
                fn(LABEL_EMOJI, FunctionKey.MODE_EMOJI),
                flick("まみむめも", "7pqrs"),
                flick("や(ゆ)よ", "8tuv^"),
                flick("らりるれろ", "9wxyz"),
                spacer(spacerWeight),
                flick("まみむめも", "7pqrs"),
                flick("や(ゆ)よ", "8tuv^"),
                flick("らりるれろ", "9wxyz"),
                fn(LABEL_SPACE, FunctionKey.SPACE),
            ),
            listOf(
                cycleKey(),
                smallDakutenKey(),
                flick("わをんー〜", "0+/-<"),
                flick("、。？！…", "#,?!>"),
                spacer(spacerWeight),
                // While composing, this key becomes 小゛゜ like the left one
                // (Gboard's split kana layout); it returns on commit. With
                // the 🌐 switch key hidden it is the ↔ toggle instead: a tap
                // while not composing swaps the left block for the number
                // pad (kanaFlickSplitLeftNumber), like Gboard.
                if (showSwitchKey) {
                    switchKeySlot(showSwitchKey).let {
                        Key(it.label, it.action, weight = it.weight, functional = it.functional,
                            composingAlt = smallDakutenKey())
                    }
                } else {
                    fn(LABEL_LEFT_NUMBER_TOGGLE, FunctionKey.TOGGLE_LEFT_NUMBER).let {
                        Key(it.label, it.action, weight = it.weight, functional = it.functional,
                            composingAlt = smallDakutenKey())
                    }
                },
                flick("わをんー〜", "0+/-<"),
                flick("、。？！…", "#,?!>"),
                fn(LABEL_ENTER, FunctionKey.ENTER),
            ),
        ),
    )

    /**
     * Split kana flick with the left block swapped for a number pad, like
     * Gboard's ↔ toggle (only with the 🌐 switch key hidden; the toggle key
     * sits in its slot at the right block's bottom left). Both blocks are
     * five keys wide; the spacer is 1.25x the plain spacer (3.125 at the
     * default) so each block keeps the plain
     * split kana block's share of the width (4/10.5 = 5/13.125) and the
     * central blank does not move when toggling. While composing the ↔
     * becomes 小゛゜, so the toggle can only be tapped with no composition;
     * after commit it returns as ↔ with the left block still numbers.
     *
     * The left block's character keys type into the Mozc composition
     * (MozcAsIs) instead of committing character by character, so digits
     * and symbols pile up as one composition with the right block's kana
     * and ⏎ or a candidate confirms them together. The number pad
     * (あa1's 1) keeps committing directly. The mode keys (あa1, ↔), the
     * pickers (!?#, ☺) and the bracket-pair keys keep their own behaviour.
     */
    private fun kanaFlickSplitLeftNumber(spacerWeight: Float) = KeyboardLayout(
        rows = listOf(
            listOf(
                // Gboard-style symbol selection instead of flick symbols.
                fn("!?#", FunctionKey.MODE_SYMBOLS),
                digitKey("1", asIs = true), digitKey("2", asIs = true),
                digitKey("3", asIs = true),
                bracketPairKey("（", "）"),
                spacer(spacerWeight * 1.25f),
                fn(LABEL_COMMIT_UNDO, FunctionKey.COMMIT_UNDO),
                kana("あいうえお"),
                kana("かきくけこ"),
                kana("さしすせそ"),
                fn(LABEL_BACKSPACE, FunctionKey.BACKSPACE, repeatable = true),
            ),
            listOf(
                textAsIs(":-)"),
                digitKey("4", asIs = true), digitKey("5", asIs = true),
                digitKey("6", asIs = true),
                bracketPairKey("「", "」"),
                spacer(spacerWeight * 1.25f),
                fn("←", FunctionKey.LEFT, repeatable = true),
                kana("たちつてと"),
                kana("なにぬねの"),
                kana("はひふへほ"),
                fn("→", FunctionKey.RIGHT, repeatable = true),
            ),
            listOf(
                fn(LABEL_EMOJI, FunctionKey.MODE_EMOJI),
                digitKey("7", asIs = true), digitKey("8", asIs = true),
                digitKey("9", asIs = true),
                bracketPairKey("【", "】"),
                spacer(spacerWeight * 1.25f),
                textAsIs("&"),
                kana("まみむめも"),
                kana("や(ゆ)よ"),
                kana("らりるれろ"),
                fn(LABEL_SPACE, FunctionKey.SPACE),
            ),
            listOf(
                cycleKey(),
                // Gboard-style bracket flicks, like the number pad's ()[].
                bracketFlickKey(asIs = true),
                digitKey("0", asIs = true),
                flickText(".,-/", ".", ",", "-", "/", null, asIs = true),
                textAsIs("・"),
                spacer(spacerWeight * 1.25f),
                fn(LABEL_LEFT_NUMBER_TOGGLE, FunctionKey.TOGGLE_LEFT_NUMBER).let {
                    Key(it.label, it.action, weight = it.weight, functional = it.functional,
                        composingAlt = smallDakutenKey())
                },
                smallDakutenKey(),
                kana("わをんー〜"),
                // 。 on tap (Gboard's label), 、？！… on flicks: the same
                // codes as the plain 、。？！… key, reordered.
                flick("。、？！…", ",#?!>"),
                fn(LABEL_ENTER, FunctionKey.ENTER),
            ),
        ),
    )

    private fun numberSplit(showSwitchKey: Boolean, spacerWeight: Float) = KeyboardLayout(
        rows = listOf(
            listOf(
                text("-"), text("+"), text("*"), text("/"),
                spacer(spacerWeight),
                digitKey("1"), digitKey("2"), digitKey("3"), text("%"),
            ),
            listOf(
                text("("), text(")"), text("{"), text("}"),
                spacer(spacerWeight),
                digitKey("4"), digitKey("5"), digitKey("6"), text("="),
            ),
            listOf(
                text("√"), text("π"), text("×"), text("÷"),
                spacer(spacerWeight),
                digitKey("7"), digitKey("8"), digitKey("9"),
                fn(LABEL_BACKSPACE, FunctionKey.BACKSPACE, repeatable = true),
            ),
            // Gboard-style bottom row: one wide central space instead of a
            // duplicated pair. Total weight stays 10.5 like every other row,
            // so the rows above keep their geometry; the space takes the
            // spacer's delta from the default (see forMode),
            // the side keys widen slightly (1.12) so the space spans roughly
            // 32%..68% of the width, as measured on Gboard.
            listOf(
                cycleKey(weight = 1.12f), text(",", weight = 1.12f),
                flickText("!?#", "!", "?", "#", null, null, weight = 1.12f),
                fn(LABEL_SPACE, FunctionKey.SPACE, weight = 3.78f + (spacerWeight - DEFAULT_SPACER_WEIGHT)),
                digitKey("0", weight = 1.12f), text(".", weight = 1.12f),
                fn(LABEL_ENTER, FunctionKey.ENTER, weight = 1.12f),
            ),
        ),
    )

    /**
     * Split QWERTY geometry, Gboard-style, laid out on the bottom row's
     * grid (the bottom row is the reference): あa1 / ⏎ and Shift / ⌫ are
     * 1.35 wide, every other bottom key is 1 wide, and the rows above
     * align to those columns — z under ?123, x under the comma, c under
     * the space's left edge, b under the period, n under ◀, m under ▶,
     * ⌫ over ⏎; row 3 is offset by 0.35 so s/d/f line up with
     * ?123 / comma / space and h/j/k with period / ◀ / ▶, with g and v
     * duplicated on both blocks like Gboard. Each thumb block is 5.35
     * wide; rows 1-2 spread their five keys over the same block (1.07
     * each, as measured on Gboard). Every row totals 10.7 + spacer, the
     * bottom row included: its central space (5.5 at the default
     * spacer, spanning roughly 25%..67%) takes the spacer's delta, so
     * adjusting the central blank keeps every column aligned.
     */
    private fun qwertySplitBottomRow(
        comma: Key, spaceLabel: String, period: Key, spacerWeight: Float,
    ) = listOf(
        cycleKey(weight = 1.35f),
        fn("?123", FunctionKey.MODE_SYMBOL),
        comma,
        fn(spaceLabel, FunctionKey.SPACE, weight = 5.5f + (spacerWeight - DEFAULT_SPACER_WEIGHT)),
        period,
        fn("◀", FunctionKey.LEFT, repeatable = true),
        fn("▶", FunctionKey.RIGHT, repeatable = true),
        fn(LABEL_ENTER, FunctionKey.ENTER, weight = 1.35f),
    )

    private fun kanaQwertySplit(showSwitchKey: Boolean, spacerWeight: Float) = KeyboardLayout(
        rows = listOf(
            "12345".map { text(it.toString(), weight = 1.07f) } + spacer(spacerWeight) +
                "67890".map { text(it.toString(), weight = 1.07f) },
            "qwert".map { mozc(it.toString(), it, weight = 1.07f) } + spacer(spacerWeight) +
                "yuiop".map { mozc(it.toString(), it, weight = 1.07f) },
            // Offset by 0.35 onto the bottom row's columns (see above).
            // The right block ends with l (0.65) and ー (0.7) sharing the
            // ⏎ column, so ー keeps its key without widening the block.
            listOf(spacer(0.35f)) +
                "asdfg".map { mozc(it.toString(), it) } + spacer(spacerWeight) +
                "ghjk".map { mozc(it.toString(), it) } +
                mozc("l", 'l', weight = 0.65f) + mozc("ー", '-', weight = 0.7f),
            // Shift over あa1, like Gboard; with the 🌐 switch key shown
            // it takes this slot instead, so neither key is lost (the
            // alphabet split layout has no 🌐 slot, as before).
            listOf(
                if (showSwitchKey) {
                    switchKeySlot(showSwitchKey).let {
                        Key(it.label, it.action, weight = 1.35f, functional = it.functional)
                    }
                } else {
                    fn(LABEL_SHIFT, FunctionKey.SHIFT, weight = 1.35f)
                },
            ) +
                "zxcv".map { mozc(it.toString(), it) } + spacer(spacerWeight) +
                "vbnm".map { mozc(it.toString(), it) } +
                fn(LABEL_BACKSPACE, FunctionKey.BACKSPACE, weight = 1.35f, repeatable = true),
            qwertySplitBottomRow(
                comma = mozc("、", ','),
                spaceLabel = "日本語",
                period = mozc("。", '.'),
                spacerWeight = spacerWeight,
            ),
        ),
    )

    private fun alphabetSplit(showSwitchKey: Boolean, spacerWeight: Float) = KeyboardLayout(
        rows = listOf(
            "12345".map { text(it.toString(), weight = 1.07f) } + spacer(spacerWeight) +
                "67890".map { text(it.toString(), weight = 1.07f) },
            "qwert".map { text(it.toString(), weight = 1.07f) } + spacer(spacerWeight) +
                "yuiop".map { text(it.toString(), weight = 1.07f) },
            // Offset by 0.35 onto the bottom row's columns (see above);
            // the trailing offset keeps l inside the ⏎ column.
            listOf(spacer(0.35f)) +
                "asdfg".map { text(it.toString()) } + spacer(spacerWeight) +
                "ghjkl".map { text(it.toString()) } +
                listOf(spacer(0.35f)),
            listOf(fn(LABEL_SHIFT, FunctionKey.SHIFT, weight = 1.35f)) +
                "zxcv".map { text(it.toString()) } + spacer(spacerWeight) +
                "vbnm".map { text(it.toString()) } +
                fn(LABEL_BACKSPACE, FunctionKey.BACKSPACE, weight = 1.35f, repeatable = true),
            qwertySplitBottomRow(
                comma = text(","),
                spaceLabel = "English",
                period = text("."),
                spacerWeight = spacerWeight,
            ),
        ),
    )

    /**
     * Bottom row of the split symbol layouts, Gboard-style: あいう back to
     * kana, comma, 1234 to the number pad, one wide central space, period,
     * enter. Total weight 12.5 matches the rows above, so their geometry
     * (and the central spacer) is unchanged; the space takes the
    // spacer's delta from the default (see forMode).
     */
    // Same bottom-row geometry as the split QWERTY layout: the space's
    // right side is shortened to keep the cursor arrows, total weight
    // stays 12.5 so the rows above keep their exact geometry.
    private fun symbolBottomRowSplit(spacerWeight: Float) = listOf(
        fn("あいう", FunctionKey.MODE_KANA, weight = 1.2f),
        text(",", weight = 1.2f),
        fn("1234", FunctionKey.MODE_NUMBER, weight = 1.2f),
        fn("space", FunctionKey.SPACE, weight = 4.4f + (spacerWeight - DEFAULT_SPACER_WEIGHT)),
        text(".", weight = 1.05f),
        fn("←", FunctionKey.LEFT, weight = 1.05f, repeatable = true),
        fn("→", FunctionKey.RIGHT, weight = 1.05f, repeatable = true),
        fn(LABEL_ENTER, FunctionKey.ENTER, weight = 1.35f),
    )

    // Split symbol page 1 follows Gboard's split symbol layout. Symbols
    // that used to live here but not in Gboard's page 1 (、。) moved to
    // page 2, so the union of both pages loses nothing.
    private fun symbols1Split(spacerWeight: Float) = KeyboardLayout(
        rows = listOf(
            textRow("12345") + spacer(spacerWeight) + textRow("67890"),
            textRow("@#¥%&") + spacer(spacerWeight) + textRow("-+()/"),
            // =\< toggles to page 2; the wide page/backspace keys keep both
            // thumb blocks at width 5, so the inner boundary does not move.
            listOf(fn("=\\<", FunctionKey.SYMBOL_PAGE, weight = 1.7f)) +
                "*\"'".map { text(it.toString(), weight = 1.1f) } + spacer(spacerWeight) +
                ":;!?".map { text(it.toString(), weight = 0.925f) } +
                fn(LABEL_BACKSPACE, FunctionKey.BACKSPACE, weight = 1.3f, repeatable = true),
            symbolBottomRowSplit(spacerWeight),
        ),
    )

    private fun symbols2Split(spacerWeight: Float) = KeyboardLayout(
        rows = listOf(
            textRow("[]{}#") + spacer(spacerWeight) + textRow("%^*+="),
            textRow("_\\|~<") + spacer(spacerWeight) + textRow(">€$£・"),
            listOf(fn("=\\<", FunctionKey.SYMBOL_PAGE)) + textRow("「」ー〜") + spacer(spacerWeight) +
                textRow("…＠※、。") +
                fn(LABEL_BACKSPACE, FunctionKey.BACKSPACE, repeatable = true),
            symbolBottomRowSplit(spacerWeight),
        ),
    )

}
