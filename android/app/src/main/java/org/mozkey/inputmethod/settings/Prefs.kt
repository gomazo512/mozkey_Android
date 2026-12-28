package org.mozkey.inputmethod.settings

import android.content.Context
import android.content.SharedPreferences

/** User settings shared by the IME service and the settings screen (same process). */
class Prefs(context: Context) {

    enum class KanaLayout { FLICK, QWERTY }

    /** How the 12-key kana keys read a flick. */
    enum class KanaFlickStyle { FLICK, TURN }

    val raw: SharedPreferences =
        context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    var kanaLayout: KanaLayout
        get() = if (raw.getString(KEY_KANA_LAYOUT, "flick") == "qwerty") KanaLayout.QWERTY else KanaLayout.FLICK
        set(value) = raw.edit().putString(KEY_KANA_LAYOUT, if (value == KanaLayout.QWERTY) "qwerty" else "flick").apply()

    /**
     * Alphabet word variants (英字候補): while typing an alphabet word, offer its
     * forms (Capitalized, UPPER, lower, full-width) in the candidate bar.
     */
    var latinVariants: Boolean
        get() = raw.getBoolean(KEY_LATIN_VARIANTS, true)
        set(value) = raw.edit().putBoolean(KEY_LATIN_VARIANTS, value).apply()

    /**
     * Commit undo (確定アンドゥ): right after a kana conversion is committed, the
     * candidate bar starts with "↶ 戻す", which takes the commit back (Mozc's UNDO).
     */
    var commitUndo: Boolean
        get() = raw.getBoolean(KEY_COMMIT_UNDO, true)
        set(value) = raw.edit().putBoolean(KEY_COMMIT_UNDO, value).apply()

    /**
     * The 空白 key on the kana keyboards when nothing is composed: full-width (default)
     * or half-width. Stored as "full" / "half"; anything else reads as full-width.
     */
    var spaceWidth: SpaceWidth
        get() = SpaceWidth.fromStored(runCatching { raw.getString(KEY_SPACE_WIDTH, null) }.getOrNull())
        set(value) = raw.edit().putString(KEY_SPACE_WIDTH, value.stored).apply()

    /** Long-press detection time for flick keys, 200-1000 ms. */
    var longPressMsec: Int
        get() = raw.getInt(KEY_LONG_PRESS, 500).coerceIn(200, 1000)
        set(value) = raw.edit().putInt(KEY_LONG_PRESS, value.coerceIn(200, 1000)).apply()

    /** Extra delay before live conversion is applied, 0-300 ms. */
    var liveConversionDelayMsec: Int
        get() = raw.getInt(KEY_LIVE_DELAY, 0).coerceIn(0, 300)
        set(value) = raw.edit().putInt(KEY_LIVE_DELAY, value.coerceIn(0, 300)).apply()

    var liveConversion: Boolean
        get() = raw.getBoolean(KEY_LIVE_CONVERSION, true)
        set(value) = raw.edit().putBoolean(KEY_LIVE_CONVERSION, value).apply()

    var zenz: Boolean
        get() = raw.getBoolean(KEY_ZENZ, true)
        set(value) = raw.edit().putBoolean(KEY_ZENZ, value).apply()

    /** Per-request budget for Zenz. Phones are slower than the desktop default of 180 ms. */
    var zenzTimeoutMsec: Int
        get() = raw.getInt(KEY_ZENZ_TIMEOUT, DEFAULT_ZENZ_TIMEOUT_MSEC).coerceIn(100, 3000)
        set(value) = raw.edit().putInt(KEY_ZENZ_TIMEOUT, value.coerceIn(100, 3000)).apply()

    var haptic: Boolean
        get() = raw.getBoolean(KEY_HAPTIC, true)
        set(value) = raw.edit().putBoolean(KEY_HAPTIC, value).apply()

    /**
     * Keyboard height in percent of the default key height, remembered
     * per screen class (cover / main, see SizeAdjust) so a foldable
     * keeps each screen's size. A screen with no value of its own
     * falls back to the pre-per-screen [KEY_KEYBOARD_HEIGHT] value,
     * so an existing install keeps its height on both screens until
     * one of them is adjusted; the legacy key itself is no longer
     * written.
     */
    fun keyboardHeightPercent(screen: ScreenClass): Int {
        val key = SizeAdjust.keyFor(KEY_KEYBOARD_HEIGHT, screen)
        val value = if (raw.contains(key)) {
            runCatching { raw.getInt(key, DEFAULT_KEYBOARD_HEIGHT_PERCENT) }
                .getOrDefault(DEFAULT_KEYBOARD_HEIGHT_PERCENT)
        } else {
            runCatching { raw.getInt(KEY_KEYBOARD_HEIGHT, DEFAULT_KEYBOARD_HEIGHT_PERCENT) }
                .getOrDefault(DEFAULT_KEYBOARD_HEIGHT_PERCENT)
        }
        return SizeAdjust.clampHeight(value)
    }

    fun setKeyboardHeightPercent(screen: ScreenClass, value: Int) {
        raw.edit()
            .putInt(SizeAdjust.keyFor(KEY_KEYBOARD_HEIGHT, screen), SizeAdjust.clampHeight(value))
            .apply()
    }

    /**
     * Side dock: where the candidate bar and keyboard sit across the screen.
     * Stored as "left" / "center" / "right"; anything else reads as center (full width).
     * Kept on every screen width, including narrow ones (owner's decision).
     */
    var keyboardDock: KeyboardDock
        get() = KeyboardDock.fromStored(runCatching { raw.getString(KEY_KEYBOARD_DOCK, null) }.getOrNull())
        set(value) = raw.edit().putString(KEY_KEYBOARD_DOCK, value.stored).apply()

    /**
     * Width of the docked input view in percent of the screen width,
     * remembered per screen class like the height (unused when
     * centered). Falls back to the legacy [KEY_KEYBOARD_DOCK_WIDTH]
     * value until the screen has its own.
     */
    fun keyboardDockWidthPercent(screen: ScreenClass): Int {
        val key = SizeAdjust.keyFor(KEY_KEYBOARD_DOCK_WIDTH, screen)
        val value = if (raw.contains(key)) {
            runCatching { raw.getInt(key, DEFAULT_DOCK_WIDTH_PERCENT) }
                .getOrDefault(DEFAULT_DOCK_WIDTH_PERCENT)
        } else {
            runCatching { raw.getInt(KEY_KEYBOARD_DOCK_WIDTH, DEFAULT_DOCK_WIDTH_PERCENT) }
                .getOrDefault(DEFAULT_DOCK_WIDTH_PERCENT)
        }
        return SizeAdjust.clampDockWidth(value)
    }

    fun setKeyboardDockWidthPercent(screen: ScreenClass, value: Int) {
        raw.edit()
            .putInt(SizeAdjust.keyFor(KEY_KEYBOARD_DOCK_WIDTH, screen), SizeAdjust.clampDockWidth(value))
            .apply()
    }

    /**
     * Width (layout weight) of the split layout's central blank,
     * remembered per screen class (only the main screen can show the
     * split layout, but the value is kept the same way). Default 2.5
     * is the historical fixed spacer.
     */
    fun splitSpacerWeight(screen: ScreenClass): Float {
        val key = SizeAdjust.keyFor(KEY_SPLIT_SPACER_WEIGHT, screen)
        val value = runCatching { raw.getFloat(key, SizeAdjust.DEFAULT_SPACER_WEIGHT) }
            .getOrDefault(SizeAdjust.DEFAULT_SPACER_WEIGHT)
        return SizeAdjust.clampSpacer(value)
    }

    fun setSplitSpacerWeight(screen: ScreenClass, value: Float) {
        raw.edit()
            .putFloat(SizeAdjust.keyFor(KEY_SPLIT_SPACER_WEIGHT, screen), SizeAdjust.roundSpacer(value))
            .apply()
    }

    /**
     * Size-adjust mode: the adjust bar (height / width handles, split
     * toggle) shown above the candidate bar. Toggled from the settings
     * screen and by long-pressing the あa1 cycle key on the keyboard;
     * persisted so both stay in step.
     */
    var sizeAdjustMode: Boolean
        get() = raw.getBoolean(KEY_SIZE_ADJUST_MODE, false)
        set(value) = raw.edit().putBoolean(KEY_SIZE_ADJUST_MODE, value).apply()

    /**
     * Rows of the candidate bar (1–3). More rows wrap the candidates and make the
     * bar taller (1 row 44 dp; 2–3 rows [candidateRowHeightDp] each).
     */
    var candidateRows: Int
        get() = runCatching { raw.getInt(KEY_CANDIDATE_ROWS, DEFAULT_CANDIDATE_ROWS) }
            .getOrDefault(DEFAULT_CANDIDATE_ROWS)
            .coerceIn(MIN_CANDIDATE_ROWS, MAX_CANDIDATE_ROWS)
        set(value) = raw.edit().putInt(
            KEY_CANDIDATE_ROWS,
            value.coerceIn(MIN_CANDIDATE_ROWS, MAX_CANDIDATE_ROWS),
        ).apply()

    /** Text size of the candidates in sp (12–24), for every number of rows. */
    var candidateFontSizeSp: Int
        get() = runCatching { raw.getInt(KEY_CANDIDATE_FONT_SIZE, DEFAULT_CANDIDATE_FONT_SIZE_SP) }
            .getOrDefault(DEFAULT_CANDIDATE_FONT_SIZE_SP)
            .coerceIn(MIN_CANDIDATE_FONT_SIZE_SP, MAX_CANDIDATE_FONT_SIZE_SP)
        set(value) = raw.edit().putInt(
            KEY_CANDIDATE_FONT_SIZE,
            value.coerceIn(MIN_CANDIDATE_FONT_SIZE_SP, MAX_CANDIDATE_FONT_SIZE_SP),
        ).apply()

    /**
     * Height of each row in dp (32–56) when the candidate bar has 2 or 3 rows;
     * the bar is rows × this. One row ignores it and stays 44 dp.
     */
    var candidateRowHeightDp: Int
        get() = runCatching { raw.getInt(KEY_CANDIDATE_ROW_HEIGHT, DEFAULT_CANDIDATE_ROW_HEIGHT_DP) }
            .getOrDefault(DEFAULT_CANDIDATE_ROW_HEIGHT_DP)
            .coerceIn(MIN_CANDIDATE_ROW_HEIGHT_DP, MAX_CANDIDATE_ROW_HEIGHT_DP)
        set(value) = raw.edit().putInt(
            KEY_CANDIDATE_ROW_HEIGHT,
            value.coerceIn(MIN_CANDIDATE_ROW_HEIGHT_DP, MAX_CANDIDATE_ROW_HEIGHT_DP),
        ).apply()

    /** Shows the flick targets around a pressed flick key. */
    var flickPreview: Boolean
        get() = raw.getBoolean(KEY_FLICK_PREVIEW, true)
        set(value) = raw.edit().putBoolean(KEY_FLICK_PREVIEW, value).apply()

    /**
     * How far a finger has to move before a touch counts as a flick, in dp.
     * A larger value makes flicks harder to trigger. Always one of [FLICK_THRESHOLDS_DP].
     */
    var flickThresholdDp: Int
        // An earlier unreleased build stored a String here; treat anything unreadable as the default.
        get() = nearestFlickThreshold(
            runCatching { raw.getInt(KEY_FLICK_SENSITIVITY, DEFAULT_FLICK_THRESHOLD_DP) }
                .getOrDefault(DEFAULT_FLICK_THRESHOLD_DP),
        )
        set(value) = raw.edit().putInt(KEY_FLICK_SENSITIVITY, nearestFlickThreshold(value)).apply()

    /**
     * Plain flick, or turn flick (voiced / semi-voiced / small kana by turning the
     * flick). Stored as "flick" / "turn"; anything else reads as the plain flick.
     */
    var kanaFlickStyle: KanaFlickStyle
        get() = if (runCatching { raw.getString(KEY_KANA_FLICK_STYLE, STYLE_FLICK) }.getOrNull() == STYLE_TURN) {
            KanaFlickStyle.TURN
        } else {
            KanaFlickStyle.FLICK
        }
        set(value) = raw.edit()
            .putString(KEY_KANA_FLICK_STYLE, if (value == KanaFlickStyle.TURN) STYLE_TURN else STYLE_FLICK)
            .apply()

    /**
     * Trim flick: a flick from the keyboard's outer edge (function keys, candidate
     * bar) into the character keys types "っ". Only used with the turn flick style.
     */
    var trimFlick: Boolean
        get() = raw.getBoolean(KEY_TRIM_FLICK, true)
        set(value) = raw.edit().putBoolean(KEY_TRIM_FLICK, value).apply()

    /**
     * Turn flick digits: after a down flick, the key's digit on the left (2 on か).
     * Only used with the turn flick style.
     */
    var turnNumbers: Boolean
        get() = raw.getBoolean(KEY_TURN_NUMBERS, true)
        set(value) = raw.edit().putBoolean(KEY_TURN_NUMBERS, value).apply()

    /** One of the Theme.ID_* values. */
    var keyboardTheme: String
        get() = raw.getString(KEY_KEYBOARD_THEME, DEFAULT_KEYBOARD_THEME) ?: DEFAULT_KEYBOARD_THEME
        set(value) = raw.edit().putString(KEY_KEYBOARD_THEME, value).apply()

    /** Draws a key shape behind every key; off gives a flat, borderless keyboard. */
    var keyBorders: Boolean
        get() = raw.getBoolean(KEY_KEY_BORDERS, true)
        set(value) = raw.edit().putBoolean(KEY_KEY_BORDERS, value).apply()

    var incognito: Boolean
        get() = raw.getBoolean(KEY_INCOGNITO, false)
        set(value) = raw.edit().putBoolean(KEY_INCOGNITO, value).apply()

    /** Offers phrases committed before as candidates, matched by reading prefix. */
    var phraseHistory: Boolean
        get() = raw.getBoolean(KEY_PHRASE_HISTORY, true)
        set(value) = raw.edit().putBoolean(KEY_PHRASE_HISTORY, value).apply()

    /** Split (two-thumb) layout on wide screens; only applies above 600dp width. */
    var splitKeyboard: Boolean
        get() = raw.getBoolean(KEY_SPLIT_KEYBOARD, true)
        set(value) = raw.edit().putBoolean(KEY_SPLIT_KEYBOARD, value).apply()

    /** Shows the key that switches to another input method (the globe key). */
    var showImeSwitchKey: Boolean
        get() = raw.getBoolean(KEY_SHOW_IME_SWITCH_KEY, true)
        set(value) = raw.edit().putBoolean(KEY_SHOW_IME_SWITCH_KEY, value).apply()

    /**
     * Recently used emoji for the picker's recent tab, newest first, as one
     * string joined by the unit separator (see RecentEmojis). Not a user
     * setting; it is only stored here because this is the app's store.
     */
    var recentEmojiText: String
        get() = runCatching { raw.getString(KEY_RECENT_EMOJI, "") }.getOrNull() ?: ""
        set(value) = raw.edit().putString(KEY_RECENT_EMOJI, value).apply()

    /**
     * Recently used symbols for the symbol picker's recent category,
     * newest first, same format as [recentEmojiText]. Not a user setting.
     */
    var recentSymbolText: String
        get() = runCatching { raw.getString(KEY_RECENT_SYMBOL, "") }.getOrNull() ?: ""
        set(value) = raw.edit().putString(KEY_RECENT_SYMBOL, value).apply()

    /**
     * Clipboard history (see ClipboardHistory for the format), on the
     * device only. Normal items expire after an hour; pinned ones stay.
     */
    var clipboardHistoryText: String
        get() = runCatching { raw.getString(KEY_CLIPBOARD_HISTORY, "") }.getOrNull() ?: ""
        set(value) = raw.edit().putString(KEY_CLIPBOARD_HISTORY, value).apply()

    companion object {
        private const val FILE = "mozkey"
        const val KEY_KANA_LAYOUT = "kana_layout"
        const val KEY_LATIN_VARIANTS = "latin_variants"
        const val KEY_SPACE_WIDTH = "space_width"
        const val KEY_LONG_PRESS = "long_press_msec"
        const val KEY_LIVE_DELAY = "live_conversion_delay_msec"
        const val KEY_LIVE_CONVERSION = "live_conversion"
        const val KEY_COMMIT_UNDO = "commit_undo"
        const val KEY_ZENZ = "zenz"
        const val KEY_ZENZ_TIMEOUT = "zenz_timeout_msec"
        const val KEY_HAPTIC = "haptic"
        const val KEY_INCOGNITO = "incognito"
        const val KEY_PHRASE_HISTORY = "phrase_history"
        const val KEY_SHOW_IME_SWITCH_KEY = "show_ime_switch_key"
        const val KEY_SPLIT_KEYBOARD = "split_keyboard"
        const val KEY_KEYBOARD_HEIGHT = "keyboard_height_percent"
        const val KEY_FLICK_PREVIEW = "flick_preview"
        const val KEY_FLICK_SENSITIVITY = "flick_sensitivity"
        const val KEY_KANA_FLICK_STYLE = "kana_flick_style"
        const val STYLE_FLICK = "flick"
        const val STYLE_TURN = "turn"
        const val KEY_TRIM_FLICK = "trim_flick"
        const val KEY_TURN_NUMBERS = "turn_numbers"
        const val KEY_RECENT_EMOJI = "recent_emoji"
        const val KEY_RECENT_SYMBOL = "recent_symbol"
        const val KEY_CLIPBOARD_HISTORY = "clipboard_history"
        const val KEY_KEYBOARD_THEME = "keyboard_theme"
        const val KEY_KEY_BORDERS = "key_borders"
        const val DEFAULT_KEYBOARD_THEME = "system"
        const val DEFAULT_ZENZ_TIMEOUT_MSEC = 400
        const val DEFAULT_KEYBOARD_HEIGHT_PERCENT = 100
        const val MIN_KEYBOARD_HEIGHT_PERCENT = 70
        const val MAX_KEYBOARD_HEIGHT_PERCENT = 150
        const val KEY_KEYBOARD_DOCK = "keyboard_dock"
        const val KEY_KEYBOARD_DOCK_WIDTH = "keyboard_dock_width_percent"
        const val KEY_SPLIT_SPACER_WEIGHT = "split_spacer_weight"
        const val KEY_SIZE_ADJUST_MODE = "size_adjust_mode"

        /** Every key that can change the keyboard's size, legacy and per-screen alike. */
        val KEYBOARD_SIZE_KEYS: Set<String> = buildSet {
            add(KEY_KEYBOARD_HEIGHT)
            add(KEY_KEYBOARD_DOCK_WIDTH)
            add(KEY_SPLIT_SPACER_WEIGHT)
            for (screen in ScreenClass.entries) {
                add(SizeAdjust.keyFor(KEY_KEYBOARD_HEIGHT, screen))
                add(SizeAdjust.keyFor(KEY_KEYBOARD_DOCK_WIDTH, screen))
                add(SizeAdjust.keyFor(KEY_SPLIT_SPACER_WEIGHT, screen))
            }
        }
        const val DEFAULT_DOCK_WIDTH_PERCENT = 75
        const val MIN_DOCK_WIDTH_PERCENT = 30
        const val MAX_DOCK_WIDTH_PERCENT = 90
        const val KEY_CANDIDATE_ROWS = "candidate_rows"
        const val DEFAULT_CANDIDATE_ROWS = 1
        const val MIN_CANDIDATE_ROWS = 1
        const val MAX_CANDIDATE_ROWS = 3
        const val KEY_CANDIDATE_FONT_SIZE = "candidate_font_size_sp"
        const val DEFAULT_CANDIDATE_FONT_SIZE_SP = 18
        const val MIN_CANDIDATE_FONT_SIZE_SP = 12
        const val MAX_CANDIDATE_FONT_SIZE_SP = 24
        const val KEY_CANDIDATE_ROW_HEIGHT = "candidate_row_height_dp"
        const val DEFAULT_CANDIDATE_ROW_HEIGHT_DP = 40
        const val MIN_CANDIDATE_ROW_HEIGHT_DP = 32
        const val MAX_CANDIDATE_ROW_HEIGHT_DP = 56

        /**
         * Selectable flick thresholds in dp, smallest (most sensitive) first. Steps grow with the
         * distance so each one feels like a similar change. Below ~8 dp ordinary finger jitter
         * on a tap may already count as a flick; near 40 dp a flick needs over half a key width.
         */
        val FLICK_THRESHOLDS_DP = intArrayOf(6, 8, 10, 12, 15, 18, 22, 27, 33, 40)
        const val DEFAULT_FLICK_THRESHOLD_DP = 18

        fun nearestFlickThreshold(dp: Int): Int =
            FLICK_THRESHOLDS_DP.minBy { kotlin.math.abs(it - dp) }
    }
}
