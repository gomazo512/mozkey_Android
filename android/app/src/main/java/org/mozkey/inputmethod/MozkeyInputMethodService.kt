package org.mozkey.inputmethod

import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.SharedPreferences
import android.content.res.Configuration
import android.inputmethodservice.InputMethodService
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.text.SpannableString
import android.text.Spanned
import android.text.style.BackgroundColorSpan
import android.text.style.UnderlineSpan
import android.util.TypedValue
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.ExtractedTextRequest
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputMethodManager
import android.view.inputmethod.TextAttribute
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.PopupWindow
import android.widget.TextView
import org.mozc.android.inputmethod.japanese.protobuf.ProtoCommands.Context as MozcContext
import org.mozc.android.inputmethod.japanese.protobuf.ProtoCommands.KeyEvent as MozcKeyEvent
import org.mozc.android.inputmethod.japanese.protobuf.ProtoCommands.Output
import org.mozc.android.inputmethod.japanese.protobuf.ProtoCommands.Preedit
import org.mozc.android.inputmethod.japanese.protobuf.ProtoCommands.Result
import org.mozc.android.inputmethod.japanese.protobuf.ProtoCommands.SessionCommand
import org.mozc.android.inputmethod.japanese.protobuf.ProtoConfig.Config
import org.mozkey.inputmethod.engine.ArrowMove
import org.mozkey.inputmethod.engine.AsIsInput
import org.mozkey.inputmethod.engine.BracketPairState
import org.mozkey.inputmethod.engine.CandidateSource
import org.mozkey.inputmethod.engine.CommitUndoState
import org.mozkey.inputmethod.engine.Diagnostics
import org.mozkey.inputmethod.engine.EnterLongPress
import org.mozkey.inputmethod.engine.LeftNumberState
import org.mozkey.inputmethod.engine.MozcEngine
import org.mozkey.inputmethod.engine.MozcMessages
import org.mozkey.inputmethod.engine.PhraseHistory
import org.mozkey.inputmethod.engine.SpaceKey
import org.mozkey.inputmethod.keyboard.CandidateBarView
import org.mozkey.inputmethod.keyboard.CandidatePacking
import org.mozkey.inputmethod.keyboard.ClipboardHistory
import org.mozkey.inputmethod.keyboard.ClipboardHistoryView
import org.mozkey.inputmethod.keyboard.CursorExpectation
import org.mozkey.inputmethod.keyboard.EmojiPickerView
import org.mozkey.inputmethod.keyboard.FunctionKey
import org.mozkey.inputmethod.keyboard.KeyAction
import org.mozkey.inputmethod.keyboard.KeyboardLayout
import org.mozkey.inputmethod.keyboard.KeyboardLayouts
import org.mozkey.inputmethod.keyboard.KeyboardMode
import org.mozkey.inputmethod.keyboard.isDockDisabled
import org.mozkey.inputmethod.keyboard.isQwerty
import org.mozkey.inputmethod.keyboard.KeyboardView
import org.mozkey.inputmethod.keyboard.LatinVariants
import org.mozkey.inputmethod.keyboard.LatinWordTracker
import org.mozkey.inputmethod.keyboard.RecentEmojis
import org.mozkey.inputmethod.keyboard.SizeAdjustBarView
import org.mozkey.inputmethod.keyboard.SymbolPickerView
import org.mozkey.inputmethod.keyboard.Theme
import org.mozkey.inputmethod.settings.KeyboardDock
import org.mozkey.inputmethod.settings.Prefs
import org.mozkey.inputmethod.settings.ScreenClass
import org.mozkey.inputmethod.settings.SizeAdjust
import org.mozkey.inputmethod.zenz.ZenzManager
import java.io.File

/**
 * Mozkey for Android: an InputMethodService on top of libmozc.so.
 *
 * Kana input is composed by the Mozc session (key events in, preedit /
 * candidates / result out). Alphabet and symbol keyboards commit text directly.
 * Live conversion and Zenz correction are driven by the session itself: the
 * service only has to honor `Output.callback`, which asks it to send a follow-up
 * session command after a delay.
 */
class MozkeyInputMethodService :
    InputMethodService(),
    KeyboardView.Listener,
    SizeAdjustBarView.Listener,
    SharedPreferences.OnSharedPreferenceChangeListener {

    private enum class ShiftState { OFF, ONCE, LOCKED }

    private lateinit var prefs: Prefs
    private lateinit var engine: MozcEngine
    private lateinit var zenz: ZenzManager
    private val main = Handler(Looper.getMainLooper())

    private var keyboardView: KeyboardView? = null
    private var candidateBar: CandidateBarView? = null
    private var sizeAdjustBar: SizeAdjustBarView? = null
    private var candidateBarHeightPx = 0
    private var emojiPicker: EmojiPickerView? = null
    private var symbolPicker: SymbolPickerView? = null
    private var clipboardPanel: ClipboardHistoryView? = null

    /** What stands in for the keyboard area (same height), if anything. */
    private enum class Panel { NONE, EMOJI, CLIPBOARD, SYMBOLS }

    private var panelState = Panel.NONE

    private var clipboardManager: ClipboardManager? = null

    /** Records copies into the clipboard history as they happen. */
    private val clipListener = ClipboardManager.OnPrimaryClipChangedListener {
        recordCurrentClip()
    }

    /** Left space, panel (candidate bar + keyboard) and right space of the input view. */
    private var dockViews: Array<View>? = null

    /**
     * The last window insets applied to the input view root (navigation bar
     * clearance etc.). A rebuild while the keyboard is showing (candidate
     * bar settings changed from the settings screen's trial field) creates
     * a fresh root that the system does not necessarily redeliver insets
     * to, so the new root starts from these values; without them the
     * bottom key row sinks into the navigation bar area.
     */
    private var lastInsetsLeft = 0
    private var lastInsetsRight = 0
    private var lastInsetsBottom = 0

    private var mode = KeyboardMode.KANA_FLICK
    private var shift = ShiftState.OFF

    /**
     * Split kana flick with the left block swapped for a number pad (the ↔
     * toggle in the hidden 🌐 slot, like Gboard). Only ever shown where
     * that key exists; reset when leaving kana mode or the field.
     */
    private var kanaLeftNumber = false

    private var enterLabel = KeyboardLayouts.LABEL_ENTER

    // Size-adjust drag preview: values applied live while a handle is
    // dragged, saved to Prefs (for the current screen class) when the
    // finger lifts. Null outside a drag.
    private var previewHeightPercent: Int? = null
    private var previewDock: KeyboardDock? = null
    private var previewDockWidthPercent: Int? = null
    private var previewSpacerWeight: Float? = null
    private var dragStartHeightPercent = 0
    private var dragStartDock = KeyboardDock.CENTER
    private var dragStartDockWidthPercent = 0
    private var dragStartSpacerWeight = SizeAdjust.DEFAULT_SPACER_WEIGHT

    /** True while the editor shows a Mozc preedit. Updated when an output is rendered. */
    private var hasComposition = false

    /**
     * A full-width bracket pair shown as composing text (the left-number
     * layout's right-edge keys), waiting for ⏎ to confirm it with the caret
     * between the brackets. Any other input commits it as ordinary text
     * first (BracketPairState). Never set together with a Mozc composition:
     * putting the pair in abandons that, and other input resolves the pair
     * before Mozc sees it.
     */
    private var pendingBracket: BracketPairState.Pending? = null

    /** Commands sent to the engine whose output has not been rendered yet. */
    private var inFlight = 0

    /**
     * Bumped whenever the composition is abandoned on the UI side. Outputs that
     * were requested under an older epoch are dropped instead of being rendered.
     */
    private var epoch = 0

    /** Start of the composing region in the editor, as last reported by the app. */
    private var composingStart = -1

    /** Surrounding text captured when the current composition started. */
    private var compositionContext: MozcContext? = null

    /** App-layer phrase history: phrases committed before, offered again by reading prefix. */
    private lateinit var phraseHistory: PhraseHistory

    /** Reading (concatenated preedit keys) of the composition in the last rendered output. */
    private var lastReading = ""

    /** History phrases currently shown in the candidate bar, by their reserved negative id. */
    private var historyById: Map<Int, PhraseHistory.Entry> = emptyMap()

    private var pendingCallback: Runnable? = null
    private var fieldIncognito = false
    private var fieldIsPassword = false

    /** Raw input (TYPE_NULL): no text model to compose in (AsIsInput). */
    private var fieldIsRawInput = false

    /** Number / phone / datetime class: digits commit directly (AsIsInput). */
    private var fieldIsNumericClass = false

    /**
     * False where the IME must not rewrite text it committed before (the alphabet
     * word variants, the commit undo): password fields (nothing typed there is
     * remembered, and the text cannot be seen) and editors without a text model
     * (TYPE_NULL, such as terminals), where the text before the cursor cannot be trusted.
     */
    private var fieldAllowsTextRewrite = false

    /** The word being typed on an alphabet keyboard (plan B', design notes §11). */
    private val latinWord = LatinWordTracker()

    /** Tells the cursor reports of our own direct edits from foreign cursor moves. */
    private val cursorExpectation = CursorExpectation()

    /** Word variants currently shown in the candidate bar, by their reserved negative id. */
    private var variantById: Map<Int, String> = emptyMap()

    /** Commits of kana conversions that Mozc's UNDO may take back (commit undo). */
    private val commitUndo = CommitUndoState()

    /** `status.undo_available` of the last rendered output. */
    private var lastUndoAvailable = false

    /** The part of the shown preedit left of the cursor (empty when nothing is composed). */
    private var preeditBeforeCursor = ""

    /** The candidates of the last rendered output, without the undo chip. */
    private var candidateBase: List<CandidateBarView.Candidate> = emptyList()
    private var candidateBaseFocused = -1

    /** True while the candidate bar starts with the undo chip. */
    private var undoChipShown = false

    private val isKanaMode: Boolean
        get() = mode == KeyboardMode.KANA_FLICK || mode == KeyboardMode.KANA_QWERTY

    // ---------------------------------------------------------------- lifecycle

    override fun onCreate() {
        super.onCreate()
        prefs = Prefs(this)
        prefs.raw.registerOnSharedPreferenceChangeListener(this)
        clipboardManager = getSystemService(ClipboardManager::class.java)
        clipboardManager?.addPrimaryClipChangedListener(clipListener)
        zenz = ZenzManager(applicationContext)
        ZenzManager.current = zenz
        engine = MozcEngine(this)
        MozcEngine.current = engine
        phraseHistory = PhraseHistory(File(filesDir, PHRASE_HISTORY_FILE))
        engine.initialize { ok ->
            Diagnostics.engineReady = ok
            if (ok) {
                engine.setRequest(MozcMessages.mobileRequest(prefs.kanaLayout))
                applyConfig()
                maybeLoadZenz()
            }
        }
    }

    override fun onDestroy() {
        clipboardManager?.removePrimaryClipChangedListener(clipListener)
        prefs.raw.unregisterOnSharedPreferenceChangeListener(this)
        cancelPendingCallback()
        engine.syncData()
        phraseHistory.flush()
        if (MozcEngine.current === engine) MozcEngine.current = null
        if (ZenzManager.current === zenz) ZenzManager.current = null
        super.onDestroy()
    }

    override fun onEvaluateFullscreenMode(): Boolean = false

    override fun onCreateInputView(): View {
        val theme = Theme.from(this)
        // Side dock: the candidate bar and the keyboard live in one vertical panel,
        // placed in a horizontal row between two spacers. Weights share out the
        // width in percent (see applyDock), so rotation, folding and split screen
        // need no pixel math. The spacers show the root's background.
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setBackgroundColor(theme.background)
            weightSum = 100f
            isBaselineAligned = false
            // Lets the flick guide extend over the candidate bar and the bottom padding.
            clipChildren = false
            clipToPadding = false
        }
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            clipChildren = false
            clipToPadding = false
        }
        val spaceLeft = View(this)
        val spaceRight = View(this)
        root.addView(spaceLeft, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 0f))
        root.addView(panel, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 100f))
        root.addView(spaceRight, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 0f))

        val candidateRows = prefs.candidateRows
        val candidateRowHeightDp = prefs.candidateRowHeightDp.toFloat()
        val bar = CandidateBarView(
            this, candidateRows, prefs.candidateFontSizeSp.toFloat(), candidateRowHeightDp,
        )
        bar.onCandidateSelected = { candidate ->
            // A candidate tap is other input for a pending bracket pair
            // (none are shown then, but the bar can lag a rebuild).
            resolveBracketPair(BracketPairState.Event.OTHER_INPUT)
            val variant = variantById[candidate.id]
            val entry = historyById[candidate.id]
            when {
                candidate.id == UNDO_ID -> requestCommitUndo()
                variant != null -> replaceLatinWord(variant)
                entry != null -> commitHistoryPhrase(entry)
                else -> sendSessionCommand(MozcMessages.submitCandidate(candidate.id))
            }
        }
        // Fixed for the number of rows, however many candidates there are, so the
        // window does not resize while typing.
        val barHeight = TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            CandidatePacking.barHeightDp(candidateRows, candidateRowHeightDp),
            resources.displayMetrics,
        ).toInt()
        // Size-adjust bar above the candidate bar, shown only in
        // size-adjust mode (settings toggle / あa1 long-press).
        val adjustBar = SizeAdjustBarView(this)
        adjustBar.listener = this
        adjustBar.visibility = View.GONE
        panel.addView(
            adjustBar,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                TypedValue.applyDimension(
                    TypedValue.COMPLEX_UNIT_DIP,
                    SizeAdjustBarView.BAR_HEIGHT_DP,
                    resources.displayMetrics,
                ).toInt(),
            ),
        )
        candidateBarHeightPx = barHeight
        panel.addView(bar, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, barHeight))

        val keyboard = KeyboardView(this)
        keyboard.listener = this
        keyboard.hapticEnabled = prefs.haptic
        keyboard.longPressMs = prefs.longPressMsec.toLong()
        keyboard.heightScale = effectiveHeightPercent() / 100f
        keyboard.flickPreviewEnabled = prefs.flickPreview
        keyboard.flickThresholdDp = prefs.flickThresholdDp.toFloat()
        keyboard.turnFlickEnabled = prefs.kanaFlickStyle == Prefs.KanaFlickStyle.TURN
        keyboard.trimFlickEnabled = prefs.trimFlick
        keyboard.turnNumbersEnabled = prefs.turnNumbers
        bar.onClipboardClick = { openClipboardPanel() }
        bar.setClipboardEnabled(!fieldIsPassword)
        // Trim flicks that start on the candidate bar are recognized by the keyboard.
        bar.trimTarget = keyboard
        keyboard.overflowTop = barHeight.toFloat()
        panel.addView(
            keyboard,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT),
        )

        // The emoji picker takes the keyboard's place at exactly the
        // keyboard's height (220 dp x the height setting, plus its
        // padding), under the same candidate bar, so opening it never
        // moves the app content above.
        val picker = EmojiPickerView(this)
        picker.hapticEnabled = prefs.haptic
        picker.onEmoji = { commitEmoji(it) }
        picker.onBackspace = { onFunctionKey(FunctionKey.BACKSPACE) }
        picker.onBack = { closeEmojiPicker() }
        picker.visibility = View.GONE
        panel.addView(
            picker,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, keyboardAreaHeightPx()),
        )

        // The symbol picker stands in at the same height too.
        val symbols = SymbolPickerView(this)
        symbols.hapticEnabled = prefs.haptic
        symbols.onSymbol = { commitSymbol(it) }
        symbols.onBackspace = { onFunctionKey(FunctionKey.BACKSPACE) }
        symbols.onBack = { closePanel() }
        symbols.visibility = View.GONE
        panel.addView(
            symbols,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, keyboardAreaHeightPx()),
        )

        // The clipboard history panel stands in at the same height too.
        val clipboard = ClipboardHistoryView(this)
        clipboard.hapticEnabled = prefs.haptic
        clipboard.onPaste = { pasteClipboard(it) }
        clipboard.onTogglePin = { updateClipboardHistory { entries, now ->
            ClipboardHistory.togglePin(entries, it, now)
        } }
        clipboard.onDelete = { updateClipboardHistory { entries, _ ->
            ClipboardHistory.remove(entries, it)
        } }
        clipboard.onClearAll = { updateClipboardHistory { _, _ -> emptyList() } }
        clipboard.onBack = { closePanel() }
        clipboard.visibility = View.GONE
        panel.addView(
            clipboard,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, keyboardAreaHeightPx()),
        )

        // Since Android 15 an IME that targets API 35+ draws edge to edge, so the
        // keyboard has to keep its keys clear of the navigation bar and cutouts.
        // Some apps hide the navigation bar, which drops the visible bottom inset
        // to zero and leaves the bottom key row inside the system's gesture area,
        // where its touches are swallowed. Keep the clearance the bar would take
        // if it were shown, so the bottom row always stays clear of that area.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM) {
            // Start from the last insets seen: on a rebuild while showing,
            // fresh insets may not be delivered to the new root at all.
            root.setPadding(lastInsetsLeft, 0, lastInsetsRight, lastInsetsBottom)
            keyboard.overflowBottom = lastInsetsBottom.toFloat()
            root.setOnApplyWindowInsetsListener { view, insets ->
                val bars = insets.getInsets(
                    WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout()
                )
                val navBottom = insets.getInsetsIgnoringVisibility(
                    WindowInsets.Type.navigationBars()
                ).bottom
                val bottom = maxOf(bars.bottom, navBottom)
                lastInsetsLeft = bars.left
                lastInsetsRight = bars.right
                lastInsetsBottom = bottom
                view.setPadding(bars.left, 0, bars.right, bottom)
                keyboard.overflowBottom = bottom.toFloat()
                insets
            }
        }

        keyboardView = keyboard
        candidateBar = bar
        sizeAdjustBar = adjustBar
        emojiPicker = picker
        symbolPicker = symbols
        clipboardPanel = clipboard
        dockViews = arrayOf(spaceLeft, panel, spaceRight)
        applyDock()
        // A rebuild (theme / candidate bar settings) keeps the panel open.
        when (panelState) {
            Panel.EMOJI -> picker.show(RecentEmojis.parse(prefs.recentEmojiText))
            Panel.SYMBOLS -> symbols.show(RecentEmojis.parse(prefs.recentSymbolText))
            Panel.CLIPBOARD -> clipboard.show(clipboardEntries())
            Panel.NONE -> Unit
        }
        applyPanelVisibility()
        refreshSizeAdjustBar()
        updateKeyboard()
        // A rebuild keeps the candidates that were showing.
        applyCandidateBar()
        return root
    }

    /**
     * Rebuilds the input view in place (theme / candidate bar settings).
     * Replacing the content view of the showing IME window does not by
     * itself guarantee a window resize or a fresh insets delivery, so ask
     * for both explicitly: the window height wraps the new content (a
     * taller candidate bar grows the window upward instead of pushing
     * the keyboard off the bottom) and the insets are re-applied.
     */
    private fun rebuildInputView() {
        val view = onCreateInputView()
        setInputView(view)
        view.requestApplyInsets()
        window?.window?.apply {
            setLayout(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            )
            decorView.requestLayout()
        }
        view.requestLayout()
    }

    /** The split (two-thumb) layout is in effect: wide screen and the setting on. */
    private fun splitActive(): Boolean =
        prefs.splitKeyboard && resources.configuration.screenWidthDp > 600

    // ------------------------------------------------------------ size adjust

    /** Cover screen (600 dp or less) or main screen, for per-screen size memory. */
    private fun screenClass(): ScreenClass =
        SizeAdjust.screenClass(resources.configuration.screenWidthDp)

    private fun effectiveHeightPercent(): Int =
        previewHeightPercent ?: prefs.keyboardHeightPercent(screenClass())

    private fun effectiveDock(): KeyboardDock = previewDock ?: prefs.keyboardDock

    private fun effectiveDockWidthPercent(): Int =
        previewDockWidthPercent ?: prefs.keyboardDockWidthPercent(screenClass())

    private fun effectiveSpacerWeight(): Float =
        previewSpacerWeight ?: prefs.splitSpacerWeight(screenClass())

    private fun applyHeight() {
        keyboardView?.heightScale = effectiveHeightPercent() / 100f
        refreshPanelHeights()
    }

    /**
     * Shows/hides the size-adjust bar and refreshes its labels. The
     * bar stands down while a picker panel is open (the panel takes
     * the keyboard's place at the same height).
     */
    private fun refreshSizeAdjustBar() {
        val bar = sizeAdjustBar ?: return
        val visible = prefs.sizeAdjustMode && panelState == Panel.NONE
        bar.visibility = if (visible) View.VISIBLE else View.GONE
        // The flick guide may extend over the candidate bar and the
        // adjust bar above it.
        if (candidateBar != null) {
            val adjustPx = if (visible) {
                TypedValue.applyDimension(
                    TypedValue.COMPLEX_UNIT_DIP,
                    SizeAdjustBarView.BAR_HEIGHT_DP,
                    resources.displayMetrics,
                )
            } else {
                0f
            }
            keyboardView?.overflowTop = candidateBarHeightPx.toFloat() + adjustPx
        }
        if (!visible) return
        bar.splitOn = prefs.splitKeyboard
        val widthText = when {
            splitActive() -> "中央 %.2f".format(effectiveSpacerWeight())
            mode.isQwerty -> "全幅（QWERTY）"
            mode.isDockDisabled -> "全幅（記号）"
            effectiveDock() == KeyboardDock.CENTER -> "全幅"
            else -> "幅 ${effectiveDockWidthPercent()}%"
        }
        bar.valueText = "高さ ${effectiveHeightPercent()}%・$widthText"
        bar.widthLabel = if (splitActive()) "◀ 中央幅 ▶" else "◀ 幅 ▶"
        // QWERTY and symbol modes are always full width (no side dock),
        // so the dock-width handle stands down there; split central
        // width stays adjustable.
        bar.widthEnabled = splitActive() || !mode.isDockDisabled
    }

    override fun onDragStart(handle: SizeAdjust.Handle) {
        dragStartHeightPercent = effectiveHeightPercent()
        dragStartDock = effectiveDock()
        dragStartDockWidthPercent = effectiveDockWidthPercent()
        dragStartSpacerWeight = effectiveSpacerWeight()
    }

    override fun onDrag(handle: SizeAdjust.Handle, dxPx: Float, dyPx: Float) {
        val density = resources.displayMetrics.density
        when (handle) {
            SizeAdjust.Handle.CENTER -> {
                val percent =
                    SizeAdjust.heightFromDrag(dragStartHeightPercent, dyPx / density)
                if (percent != previewHeightPercent) {
                    previewHeightPercent = percent
                    applyHeight()
                }
            }
            SizeAdjust.Handle.LEFT, SizeAdjust.Handle.RIGHT -> {
                val panelWidth = (dockViews?.get(1)?.width ?: 0).coerceAtLeast(1)
                if (splitActive()) {
                    val spacer = SizeAdjust.spacerFromDrag(
                        dragStartSpacerWeight, handle, dxPx / panelWidth,
                    )
                    if (spacer != previewSpacerWeight) {
                        previewSpacerWeight = spacer
                        updateKeyboard()
                    }
                } else if (!mode.isDockDisabled) {
                    val screenWidth = resources.displayMetrics.widthPixels.coerceAtLeast(1)
                    val result = SizeAdjust.dockFromWidthDrag(
                        dragStartDock, dragStartDockWidthPercent,
                        dxPx / screenWidth * 100f,
                    )
                    if (result.dock != previewDock ||
                        result.widthPercent != previewDockWidthPercent
                    ) {
                        previewDock = result.dock
                        previewDockWidthPercent = result.widthPercent
                        applyDock()
                    }
                }
            }
        }
        refreshSizeAdjustBar()
    }

    override fun onDragEnd(handle: SizeAdjust.Handle) {
        // Save for the screen the drag happened on; the preference
        // listener reapplies the same values, so nothing jumps.
        val screen = screenClass()
        previewHeightPercent?.let { prefs.setKeyboardHeightPercent(screen, it) }
        previewDock?.let { if (it != prefs.keyboardDock) prefs.keyboardDock = it }
        previewDockWidthPercent?.let { prefs.setKeyboardDockWidthPercent(screen, it) }
        previewSpacerWeight?.let { prefs.setSplitSpacerWeight(screen, it) }
        previewHeightPercent = null
        previewDock = null
        previewDockWidthPercent = null
        previewSpacerWeight = null
        refreshSizeAdjustBar()
    }

    override fun onToggleSplit() {
        prefs.splitKeyboard = !prefs.splitKeyboard
    }

    override fun onClose() {
        prefs.sizeAdjustMode = false
    }

    /**
     * Applies the side dock setting to the current input view: only the layout
     * weights change, so the views are kept (no rebuild) and a change from the
     * settings screen shows at once. While the split layout is in effect it
     * wins and the dock is ignored (the panel, candidate bar included, stays
     * full width); the dock applies again as soon as the screen narrows or
     * the split setting is turned off. QWERTY modes (kana romaji and
     * alphabet) and the symbol pages are likewise always full width, so
     * the setting is kept but ignored until a flick / number mode returns.
     */
    private fun applyDock() {
        val views = dockViews ?: return
        val dock = if (splitActive() || mode.isDockDisabled) {
            KeyboardDock.CENTER
        } else {
            effectiveDock()
        }
        val weights = dock.weights(effectiveDockWidthPercent())
        views.forEachIndexed { index, view ->
            val params = view.layoutParams as LinearLayout.LayoutParams
            if (params.weight != weights[index]) {
                params.weight = weights[index]
                view.layoutParams = params
            }
        }
    }

    override fun onStartInputView(info: EditorInfo, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        abandonComposition(finishInEditor = false)

        val inputClass = info.inputType and InputType.TYPE_MASK_CLASS
        val variation = info.inputType and InputType.TYPE_MASK_VARIATION
        fieldIsPassword = inputClass == InputType.TYPE_CLASS_TEXT && (
            variation == InputType.TYPE_TEXT_VARIATION_PASSWORD ||
                variation == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD ||
                variation == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD
            ) || inputClass == InputType.TYPE_CLASS_NUMBER &&
            variation == InputType.TYPE_NUMBER_VARIATION_PASSWORD
        fieldIncognito = info.imeOptions and EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING != 0
        fieldIsRawInput = info.inputType == InputType.TYPE_NULL
        fieldIsNumericClass = inputClass == InputType.TYPE_CLASS_NUMBER ||
            inputClass == InputType.TYPE_CLASS_PHONE ||
            inputClass == InputType.TYPE_CLASS_DATETIME
        fieldAllowsTextRewrite = !fieldIsPassword && info.inputType != InputType.TYPE_NULL
        resetLatinWord()
        cursorExpectation.sync(info.initialSelStart, info.initialSelEnd)

        mode = when {
            inputClass == InputType.TYPE_CLASS_NUMBER ||
                inputClass == InputType.TYPE_CLASS_PHONE ||
                inputClass == InputType.TYPE_CLASS_DATETIME -> KeyboardMode.NUMBER
            fieldIsPassword ||
                variation == InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS ||
                variation == InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS ||
                variation == InputType.TYPE_TEXT_VARIATION_URI -> KeyboardMode.ALPHABET
            else -> kanaMode()
        }
        shift = ShiftState.OFF
        // The left-number variant is the keyboard the user switched to;
        // it survives field switches and the あa1 cycle (LeftNumberState).
        kanaLeftNumber = LeftNumberState.next(kanaLeftNumber, LeftNumberState.Event.FIELD_SWITCH)
        panelState = Panel.NONE
        candidateBar?.setClipboardEnabled(!fieldIsPassword)
        // A copy made while this service was not running is picked up
        // here; the same clip seen again does not refresh its expiry.
        recordCurrentClip()

        enterLabel = if (info.imeOptions and EditorInfo.IME_FLAG_NO_ENTER_ACTION != 0) {
            KeyboardLayouts.LABEL_ENTER
        } else when (info.imeOptions and EditorInfo.IME_MASK_ACTION) {
            EditorInfo.IME_ACTION_GO -> "実行"
            EditorInfo.IME_ACTION_SEARCH -> "検索"
            EditorInfo.IME_ACTION_SEND -> "送信"
            EditorInfo.IME_ACTION_NEXT -> "次へ"
            EditorInfo.IME_ACTION_DONE -> "完了"
            else -> KeyboardLayouts.LABEL_ENTER
        }

        applyConfig()
        maybeLoadZenz()
        applyHeight()
        applyDock()
        refreshSizeAdjustBar()
        updateKeyboard()
    }

    override fun onFinishInputView(finishingInput: Boolean) {
        panelState = Panel.NONE
        applyPanelVisibility()
        abandonComposition(finishInEditor = true)
        resetLatinWord()
        engine.syncData()
        phraseHistory.flush()
        super.onFinishInputView(finishingInput)
    }

    override fun onFinishInput() {
        abandonComposition(finishInEditor = false)
        resetLatinWord()
        super.onFinishInput()
    }

    override fun onUpdateSelection(
        oldSelStart: Int, oldSelEnd: Int,
        newSelStart: Int, newSelEnd: Int,
        candidatesStart: Int, candidatesEnd: Int,
    ) {
        super.onUpdateSelection(oldSelStart, oldSelEnd, newSelStart, newSelEnd, candidatesStart, candidatesEnd)
        composingStart = candidatesStart
        // Plan B': a cursor move that is not one of our own edits (a tap in the text,
        // a selection, the app changing it) ends the remembered word.
        if (!cursorExpectation.report(newSelStart, newSelEnd)) resetLatinWord()
        // Commit undo: Mozc does not see a tap in the text, a selection or the app
        // moving the cursor, so the IME stops offering the undo after any of them.
        if (commitUndo.depth > 0) {
            commitUndo.onCursorReport(newSelStart, newSelEnd, composing = candidatesStart >= 0)
            if (commitUndo.depth == 0 && undoChipShown) applyCandidateBar()
            updateCommitUndoKey()
        }
        // The user (or the app) moved the cursor out of the text being composed:
        // leave that text as it is and start over. A report without a composing
        // region is ignored on purpose, because reports arrive asynchronously and
        // one for an earlier commit can still be in transit after the next
        // composition has started.
        if (hasComposition && candidatesStart >= 0 &&
            (newSelStart != newSelEnd || newSelStart < candidatesStart || newSelStart > candidatesEnd)
        ) {
            abandonComposition(finishInEditor = true)
        }
        // The same for a pending bracket pair: the cursor was tapped out of
        // it, so the pair is ordinary text now and ⏎ must not pull the caret
        // back between the brackets. The composing span is left to the
        // editor (finishing it here could move the caret the user just put
        // down); the next edit replaces it.
        if (pendingBracket != null && candidatesStart >= 0 &&
            (newSelStart != newSelEnd || newSelStart < candidatesStart || newSelStart > candidatesEnd)
        ) {
            pendingBracket = null
            updateDynamicLabels()
        }
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        // Android 17 enforces per-app memory limits. The Zenz model is the largest
        // allocation in this process and is cheap to reload, so give it back first.
        if (level >= TRIM_MEMORY_BACKGROUND) {
            releaseZenz()
            engine.syncData()
        }
    }

    override fun onLowMemory() {
        super.onLowMemory()
        releaseZenz()
    }

    // ----------------------------------------------------------- configuration

    private fun kanaMode(): KeyboardMode =
        if (prefs.kanaLayout == Prefs.KanaLayout.QWERTY) KeyboardMode.KANA_QWERTY else KeyboardMode.KANA_FLICK

    private fun applyConfig() {
        val liveConversion = prefs.liveConversion
        val zenzActive = liveConversion && prefs.zenz && zenz.isLoaded
        val timeout = prefs.zenzTimeoutMsec
        val incognito = prefs.incognito || fieldIncognito || fieldIsPassword
        Diagnostics.configLiveConversion = liveConversion
        Diagnostics.configZenz = zenzActive
        Diagnostics.configZenzTimeoutMsec = timeout
        engine.updateConfig { config ->
            config.sessionKeymap = Config.SessionKeymap.MOBILE
            config.useLiveConversion = liveConversion
            config.useZenzLiveCorrection = zenzActive
            config.zenzLiveCorrectionTimeoutMsec = timeout
            config.incognitoMode = incognito
            // 空白 with nothing composed (SpaceKey): only Precomposition's InsertSpace reads it.
            config.spaceCharacterForm = when (SpaceKey.mozcForm(prefs.spaceWidth)) {
                SpaceKey.MozcForm.FOLLOW_INPUT_MODE -> Config.FundamentalCharacterForm.FUNDAMENTAL_INPUT_MODE
                SpaceKey.MozcForm.HALF_WIDTH -> Config.FundamentalCharacterForm.FUNDAMENTAL_HALF_WIDTH
            }
        }
    }

    private fun maybeLoadZenz() {
        if (!engine.isReady || !prefs.zenz || !prefs.liveConversion) return
        if (zenz.state != ZenzManager.State.UNLOADED) return
        zenz.loadAsync { main.post { applyConfig() } }
    }

    private fun releaseZenz() {
        if (!zenz.isLoaded) return
        // Stop the session from scheduling Zenz requests before the model goes away.
        engine.updateConfig { it.useZenzLiveCorrection = false }
        zenz.unloadAsync()
    }

    override fun onSharedPreferenceChanged(sharedPreferences: SharedPreferences?, key: String?) {
        when (key) {
            Prefs.KEY_KANA_LAYOUT -> {
                kanaLeftNumber = LeftNumberState.next(
                    kanaLeftNumber, LeftNumberState.Event.KANA_LAYOUT_CHANGED)
                abandonComposition(finishInEditor = true)
                if (engine.isReady) engine.setRequest(MozcMessages.mobileRequest(prefs.kanaLayout))
                if (isKanaMode) mode = kanaMode()
                updateKeyboard()
            }
            Prefs.KEY_LATIN_VARIANTS -> resetLatinWord()
            Prefs.KEY_COMMIT_UNDO -> dropCommitUndo()
            Prefs.KEY_HAPTIC -> {
                keyboardView?.hapticEnabled = prefs.haptic
                emojiPicker?.hapticEnabled = prefs.haptic
                clipboardPanel?.hapticEnabled = prefs.haptic
            }
            Prefs.KEY_LONG_PRESS -> keyboardView?.longPressMs = prefs.longPressMsec.toLong()
            // Colors are read when the views are created, so build them again.
            // The candidate rows, row height and text size change the bar's height
            // and content, so likewise.
            Prefs.KEY_KEYBOARD_THEME, Prefs.KEY_KEY_BORDERS, Prefs.KEY_CANDIDATE_ROWS,
            Prefs.KEY_CANDIDATE_ROW_HEIGHT, Prefs.KEY_CANDIDATE_FONT_SIZE ->
                rebuildInputView()
            Prefs.KEY_FLICK_PREVIEW -> keyboardView?.flickPreviewEnabled = prefs.flickPreview
            Prefs.KEY_FLICK_SENSITIVITY ->
                keyboardView?.flickThresholdDp = prefs.flickThresholdDp.toFloat()
            Prefs.KEY_KANA_FLICK_STYLE ->
                keyboardView?.turnFlickEnabled = prefs.kanaFlickStyle == Prefs.KanaFlickStyle.TURN
            Prefs.KEY_TRIM_FLICK -> keyboardView?.trimFlickEnabled = prefs.trimFlick
            Prefs.KEY_TURN_NUMBERS -> keyboardView?.turnNumbersEnabled = prefs.turnNumbers
            Prefs.KEY_SHOW_IME_SWITCH_KEY -> {
                // The ↔ toggle lives in the hidden 🌐 slot; showing 🌐
                // again drops the left-number variant with it.
                if (prefs.showImeSwitchKey) kanaLeftNumber = LeftNumberState.next(
                    kanaLeftNumber, LeftNumberState.Event.IME_SWITCH_KEY_SHOWN)
                updateKeyboard()
            }
            Prefs.KEY_SPLIT_KEYBOARD -> {
                updateKeyboard()
                applyDock()
                refreshSizeAdjustBar()
            }
            Prefs.KEY_SIZE_ADJUST_MODE -> refreshSizeAdjustBar()
            in Prefs.KEYBOARD_SIZE_KEYS -> {
                // Height / dock width / spacer, legacy or per-screen:
                // reapply whatever the current screen resolves to.
                applyHeight()
                applyDock()
                updateKeyboard()
                refreshSizeAdjustBar()
            }
            Prefs.KEY_KEYBOARD_DOCK -> {
                applyDock()
                refreshSizeAdjustBar()
            }
            Prefs.KEY_ZENZ, Prefs.KEY_LIVE_CONVERSION -> {
                if (prefs.zenz && prefs.liveConversion) maybeLoadZenz() else releaseZenz()
                applyConfig()
            }
            else -> applyConfig()
        }
    }

    // ------------------------------------------------------------------- input

    override fun onKey(action: KeyAction) {
        // Any key but a function key is other input for a pending bracket
        // pair: it commits as ordinary text, caret after it, and this key
        // follows after the pair. Function keys classify themselves in
        // onFunctionKey (⏎ confirms the pair instead).
        if (action !is KeyAction.Function && action !is KeyAction.BracketPair) {
            resolveBracketPair(BracketPairState.Event.OTHER_INPUT)
        }
        when (action) {
            is KeyAction.MozcChar -> {
                // Shift on the kana QWERTY layout (split, Gboard-style)
                // sends the romaji letter uppercase; a one-shot Shift
                // is spent by that letter, like the alphabet layout.
                val shifted = shift != ShiftState.OFF && mode == KeyboardMode.KANA_QWERTY
                val code = KeyboardLayouts.mozcCodeWithShift(action.code, shifted)
                sendMozcKey(MozcMessages.charKey(code), isCharacter = true)
                if (shifted && code != action.code && shift == ShiftState.ONCE) {
                    shift = ShiftState.OFF
                    updateKeyboard()
                }
            }
            // Turn flick outputs: each code goes through Mozc in order, exactly as if typed.
            is KeyAction.MozcSequence ->
                for (code in action.codes) sendMozcKey(MozcMessages.charKey(code), isCharacter = true)
            // Turn flick digits and the left-number block: into the
            // composition as is, half-width (design notes §16.1), unless
            // the field must not compose (AsIsInput).
            is KeyAction.MozcAsIs -> sendAsIsText(action.text)
            is KeyAction.Text -> commitDirect(action.text)
            is KeyAction.BracketPair -> insertBracketPair(action)
            is KeyAction.Function -> onFunctionKey(action.key)
        }
    }

    override fun onLongPress(action: KeyAction): Boolean {
        if (action !is KeyAction.Function) return false
        return when (action.key) {
            FunctionKey.SWITCH_IME -> {
                resolveBracketPair(BracketPairState.Event.ABANDON)
                getSystemService(InputMethodManager::class.java)?.showInputMethodPicker()
                true
            }
            // ⏎ held while composing: every segment left at once (EnterLongPress).
            // Not composing: not taken, so ⏎ fires on release as a tap would.
            FunctionKey.ENTER -> if (pendingBracket != null) {
                // Held ⏎ confirms the pair like a tap: caret between.
                resolveBracketPair(BracketPairState.Event.CONFIRM)
                true
            } else when (EnterLongPress.action(hasComposition || inFlight > 0, engine.isReady)) {
                EnterLongPress.Action.COMMIT_ALL -> {
                    Diagnostics.commitAllSent.incrementAndGet()
                    sendSessionCommand(MozcMessages.command(SessionCommand.CommandType.SUBMIT))
                    true
                }
                EnterLongPress.Action.NONE -> false
            }
            // あa1 held: the size menu (size-adjust mode and the split
            // toggle), so both can be switched from the keyboard; the
            // settings screen has the same toggles.
            FunctionKey.MODE_CYCLE -> {
                showSizeMenu()
                true
            }
            else -> false
        }
    }

    /**
     * The あa1 long-press menu: 「↕ サイズ調整」 and
     * 「▦ タブレット分割 ON/OFF」 (approved mock). Shown above the
     * keyboard; tapping an item toggles it and closes the menu.
     */
    private fun showSizeMenu() {
        val keyboard = keyboardView ?: return
        val theme = Theme.from(this)
        val density = resources.displayMetrics.density
        fun dp(value: Float): Int = (value * density).toInt()
        lateinit var popup: PopupWindow
        fun item(
            label: String,
            enabled: Boolean = true,
            action: () -> Unit,
        ): TextView = TextView(this).apply {
            text = label
            textSize = 16f
            setTextColor(if (enabled) theme.text else theme.hintText)
            setPadding(dp(20f), dp(14f), dp(28f), dp(14f))
            isClickable = enabled
            if (enabled) {
                setOnClickListener {
                    popup.dismiss()
                    action()
                }
            }
        }
        val menu = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply {
                cornerRadius = dp(12f).toFloat()
                setColor(theme.key)
                setStroke(dp(1f), theme.divider)
            }
            addView(item(
                if (prefs.sizeAdjustMode) "↕ サイズ調整：ON" else "↕ サイズ調整",
            ) { prefs.sizeAdjustMode = !prefs.sizeAdjustMode })
            addView(item(
                if (prefs.splitKeyboard) "▦ タブレット分割：ON" else "▦ タブレット分割：OFF",
            ) { prefs.splitKeyboard = !prefs.splitKeyboard })
            // Dock side cycles 左寄せ → 中央 → 右寄せ on each tap, in
            // sync with the settings screen (same preference). QWERTY
            // and symbol modes are always full width, so the item stands
            // down there (greyed, setting kept for the other modes).
            addView(item(
                if (mode.isDockDisabled) {
                    if (mode.isQwerty) "⇤ 左右寄せ：無効（QWERTY）" else "⇤ 左右寄せ：無効（記号）"
                } else {
                    "⇤ 左右寄せ：" + when (prefs.keyboardDock) {
                        KeyboardDock.LEFT -> "左寄せ"
                        KeyboardDock.CENTER -> "中央"
                        KeyboardDock.RIGHT -> "右寄せ"
                    }
                },
                enabled = !mode.isDockDisabled,
            ) {
                prefs.keyboardDock = when (prefs.keyboardDock) {
                    KeyboardDock.LEFT -> KeyboardDock.CENTER
                    KeyboardDock.CENTER -> KeyboardDock.RIGHT
                    KeyboardDock.RIGHT -> KeyboardDock.LEFT
                }
            })
        }
        popup = PopupWindow(
            menu,
            ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
            true,
        )
        popup.elevation = dp(8f).toFloat()
        // Above the keyboard's bottom-left, where the あa1 key sits in
        // most layouts. Clamp so the whole menu stays on screen even
        // when the keyboard is tall (height scale up / adjust bar on).
        menu.measure(
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
        )
        val screenHeight = resources.displayMetrics.heightPixels
        val yOffset = minOf(
            keyboard.height + dp(8f),
            (screenHeight - menu.measuredHeight).coerceAtLeast(0),
        )
        popup.showAtLocation(
            keyboard, Gravity.BOTTOM or Gravity.START, dp(8f), yOffset,
        )
    }

    private fun onFunctionKey(key: FunctionKey) {
        // A pending bracket pair (BracketPairState): ⏎ confirms it with the
        // caret between the brackets and does nothing else. Opening a picker
        // keeps it (← comes back to it; tapping an emoji / symbol / paste
        // commits it as ordinary text first, in commitDirect). Every other
        // function key is other input or a mode / IME change: the pair is
        // committed as ordinary text, caret after it, then the key acts as
        // usual — ⌫ then deletes the closing bracket, ← steps between them.
        if (pendingBracket != null) {
            when (key) {
                FunctionKey.ENTER -> {
                    resolveBracketPair(BracketPairState.Event.CONFIRM)
                    return
                }
                FunctionKey.MODE_EMOJI, FunctionKey.MODE_SYMBOLS,
                FunctionKey.SHIFT, FunctionKey.COMMIT_UNDO,
                FunctionKey.TOGGLE_LEFT_NUMBER, FunctionKey.NONE -> Unit
                FunctionKey.SWITCH_IME ->
                    resolveBracketPair(BracketPairState.Event.ABANDON)
                else -> resolveBracketPair(BracketPairState.Event.OTHER_INPUT)
            }
        }
        val composing = hasComposition || inFlight > 0
        when (key) {
            FunctionKey.BACKSPACE ->
                if (isKanaMode && engine.isReady) {
                    sendMozcKey(MozcMessages.specialKey(MozcKeyEvent.SpecialKey.BACKSPACE))
                } else {
                    dropCommitUndo()
                    sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL)
                    // One character before the cursor (a selection would already have
                    // ended the word and made the cursor unknown).
                    cursorExpectation.edit(-1)
                    latinWord.backspace()
                    showLatinVariants()
                }
            // Composing: Mozc converts / moves to the next candidate. Nothing composed:
            // Mozc inserts the space in the width of the setting (config, SpaceKey);
            // a half-width one comes back unconsumed and handleUnconsumed commits it.
            FunctionKey.SPACE -> when (SpaceKey.route(isKanaMode, engine.isReady)) {
                SpaceKey.Route.MOZC -> sendMozcKey(MozcMessages.specialKey(MozcKeyEvent.SpecialKey.SPACE))
                SpaceKey.Route.DIRECT_HALF -> commitDirect(" ")
            }
            FunctionKey.ENTER ->
                if (composing) sendMozcKey(MozcMessages.specialKey(MozcKeyEvent.SpecialKey.VIRTUAL_ENTER))
                else {
                    // Straight to the editor: Mozc never sees it, so its undo stack
                    // would outlive the change. The same for the arrows below.
                    dropCommitUndo()
                    endLatinWordAtUnknownCursor()
                    sendKeyChar('\n')
                }
            FunctionKey.LEFT ->
                if (composing) sendMozcKey(MozcMessages.specialKey(MozcKeyEvent.SpecialKey.VIRTUAL_LEFT))
                else sendArrowKey(ArrowMove.Direction.LEFT)
            FunctionKey.RIGHT ->
                if (composing) sendMozcKey(MozcMessages.specialKey(MozcKeyEvent.SpecialKey.VIRTUAL_RIGHT))
                else sendArrowKey(ArrowMove.Direction.RIGHT)
            FunctionKey.MODE_EMOJI -> openEmojiPicker()
            FunctionKey.MODE_SYMBOLS -> openSymbolPicker()
            FunctionKey.MODE_KANA -> switchMode(kanaMode())
            FunctionKey.MODE_ALPHABET -> switchMode(KeyboardMode.ALPHABET)
            FunctionKey.MODE_SYMBOL -> switchMode(KeyboardMode.SYMBOL_1)
            FunctionKey.MODE_NUMBER -> switchMode(KeyboardMode.NUMBER)
            // あa1 cycle: kana -> alphabet -> number -> kana, except
            // while the left-number split variant is on show, where it
            // only toggles kana (left-number) <-> alphabet. The label
            // stays あa1 either way.
            FunctionKey.MODE_CYCLE -> switchMode(
                KeyboardLayouts.cycleTarget(
                    current = mode,
                    kanaMode = kanaMode(),
                    leftNumberActive = kanaLeftNumber && splitActive() &&
                        !prefs.showImeSwitchKey,
                )
            )
            FunctionKey.SYMBOL_PAGE ->
                switchMode(if (mode == KeyboardMode.SYMBOL_1) KeyboardMode.SYMBOL_2 else KeyboardMode.SYMBOL_1)
            FunctionKey.SHIFT -> {
                shift = when (shift) {
                    ShiftState.OFF -> ShiftState.ONCE
                    ShiftState.ONCE -> ShiftState.LOCKED
                    ShiftState.LOCKED -> ShiftState.OFF
                }
                updateKeyboard()
            }
            FunctionKey.SWITCH_IME ->
                if (!switchToNextInputMethod(false)) {
                    getSystemService(InputMethodManager::class.java)?.showInputMethodPicker()
                }
            // The split kana layout's ↩ key (in the hidden 🌐 slot): the same
            // undo as the candidate bar's chip. requestCommitUndo rechecks
            // every condition, so an inactive tap that slips through is inert.
            FunctionKey.COMMIT_UNDO -> requestCommitUndo()
            // The ↔ key is 小゛゜ while composing, so this only fires with
            // no composition; the guard keeps that true if a tap slips
            // through mid-composition.
            FunctionKey.TOGGLE_LEFT_NUMBER -> if (!composing) {
                kanaLeftNumber = LeftNumberState.next(kanaLeftNumber, LeftNumberState.Event.TOGGLE)
                updateKeyboard()
            }
            FunctionKey.NONE -> Unit
        }
    }

    /**
     * ← / → straight to the editor (nothing composing). A DPAD key the editor
     * cannot use — empty field, cursor already at that end — is not consumed
     * and Android turns it into a focus move, so it is not sent at all
     * (ArrowMove). A selection still collapses as usual. Each long-press
     * repeat passes through here, so holding an arrow stops at the end
     * instead of walking the focus away.
     */
    private fun sendArrowKey(direction: ArrowMove.Direction) {
        val connection = currentInputConnection
        if (connection != null) {
            val extracted = connection.getExtractedText(ExtractedTextRequest(), 0)
            val movable = ArrowMove.shouldSend(
                direction,
                selectionStart = extracted?.selectionStart ?: -1,
                selectionEnd = extracted?.selectionEnd ?: -1,
                hasTextBefore = connection.getTextBeforeCursor(1, 0)?.isNotEmpty(),
                hasTextAfter = connection.getTextAfterCursor(1, 0)?.isNotEmpty(),
            )
            // Nothing changes in the editor, so the commit undo stays valid.
            if (!movable) return
        }
        dropCommitUndo()
        endLatinWordAtUnknownCursor()
        sendDownUpKeyEvents(
            if (direction == ArrowMove.Direction.LEFT) KeyEvent.KEYCODE_DPAD_LEFT
            else KeyEvent.KEYCODE_DPAD_RIGHT,
        )
    }

    private fun switchMode(newMode: KeyboardMode) {
        panelState = Panel.NONE
        applyPanelVisibility()
        if (mode == newMode) return
        // The left-number variant survives mode switches: cycling あa1
        // through alphabet and number back to kana returns to it, and
        // only ↔ (or the settings in LeftNumberState) drops it.
        kanaLeftNumber = LeftNumberState.next(kanaLeftNumber, LeftNumberState.Event.MODE_SWITCH)
        resetLatinWord()
        val leavingKana = isKanaMode
        mode = newMode
        if (leavingKana && !isKanaMode) {
            // Direct-input keyboards bypass Mozc, so nothing may stay half composed.
            abandonComposition(finishInEditor = true)
        }
        shift = ShiftState.OFF
        updateKeyboard()
    }

    /**
     * AS_IS text (left-number block, turn flick digits): typed into the
     * composition so consecutive taps pile up as one composition, confirmed
     * by ⏎ or a candidate. Sent one code point at a time so multi-character
     * keys (:-)) extend the composition character by character. Where the
     * field must not compose — password, raw input, numeric classes — or
     * the engine is not ready, the text commits directly instead
     * (AsIsInput); commitDirect first finishes any composition and any
     * pending bracket pair as ordinary text, so the order is kept. A
     * pending bracket pair has already been resolved as other input in
     * onKey before this runs, exactly as for direct text.
     */
    private fun sendAsIsText(text: String) {
        if (!AsIsInput.shouldCompose(
                engineReady = engine.isReady,
                isPassword = fieldIsPassword,
                isRawInput = fieldIsRawInput,
                isNumericClass = fieldIsNumericClass,
            )
        ) {
            commitDirect(text)
            return
        }
        var index = 0
        while (index < text.length) {
            val codePoint = text.codePointAt(index)
            sendMozcKey(
                MozcMessages.asIsKey(String(Character.toChars(codePoint))),
                isCharacter = true,
            )
            index += Character.charCount(codePoint)
        }
    }

    /**
     * Commits text without involving Mozc (alphabet and symbol keyboards).
     * [exact] commits the text as given (emoji, clipboard paste): no
     * shift upper-casing and no alphabet word tracking.
     */
    private fun commitDirect(text: String, exact: Boolean = false) {
        val connection = currentInputConnection ?: return
        // Direct text is other input for a pending bracket pair: the pair
        // commits as ordinary text and this text follows after it.
        resolveBracketPair(BracketPairState.Event.OTHER_INPUT)
        if (hasComposition || inFlight > 0) abandonComposition(finishInEditor = true)
        dropCommitUndo()
        val shifted = !exact && shift != ShiftState.OFF && mode == KeyboardMode.ALPHABET
        val committed = if (shifted) text.uppercase() else text
        val variants = !exact && latinVariantsActive()
        // A word that goes on from text already in the editor (the cursor was put
        // inside a word) cannot be followed from its start: not offered.
        val joinsText = variants && committed.firstOrNull()?.let(latinWord::startsWord) == true &&
            LatinVariants.continuesWord(connection.getTextBeforeCursor(1, 0))
        connection.commitText(committed, 1)
        cursorExpectation.edit(committed.length)
        if (variants) {
            latinWord.commit(committed)
            if (joinsText) latinWord.suspend()
            showLatinVariants()
        } else {
            resetLatinWord()
        }
        if (!exact && shift == ShiftState.ONCE) {
            shift = ShiftState.OFF
            updateKeyboard()
        }
    }

    // ------------------------------------------------------- bracket pairs

    /**
     * Puts a full-width bracket pair in as composing text (the left-number
     * layout's right-edge keys). ⏎ then confirms it with the caret between
     * the brackets; any other input commits it as ordinary text first
     * (BracketPairState). A pair already pending, or a Mozc composition, is
     * finished as ordinary text before the new pair goes in.
     */
    private fun insertBracketPair(action: KeyAction.BracketPair) {
        val connection = currentInputConnection ?: return
        resolveBracketPair(BracketPairState.Event.OTHER_INPUT)
        if (hasComposition || inFlight > 0) abandonComposition(finishInEditor = true)
        dropCommitUndo()
        resetLatinWord()
        // Where the pair starts, for the caret-between move on confirm; a
        // selection is replaced by the pair, so its start is the pair's.
        val extracted = connection.getExtractedText(ExtractedTextRequest(), 0)
        val start = if (extracted != null && extracted.selectionStart >= 0 &&
            extracted.selectionEnd >= 0
        ) {
            // ExtractedText offsets are into its (possibly partial) text.
            extracted.startOffset +
                minOf(extracted.selectionStart, extracted.selectionEnd)
        } else {
            -1
        }
        val pending = BracketPairState.Pending(action.open, action.close, start)
        val styled = SpannableString(pending.pair)
        styled.setSpan(UnderlineSpan(), 0, styled.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        connection.beginBatchEdit()
        // Caret after the pair while it is composing; confirming moves it
        // between the brackets, other input leaves it after the pair.
        connection.setComposingText(styled, 1)
        connection.endBatchEdit()
        pendingBracket = pending
        if (start >= 0) cursorExpectation.sync(pending.caretAfter, pending.caretAfter)
        updateDynamicLabels()
    }

    /**
     * Finishes a pending bracket pair for [event] (BracketPairState):
     * CONFIRM puts the caret between the brackets, anything else leaves the
     * pair as ordinary text with the caret after it. No-op when no pair is
     * pending, so callers on other-input paths can call it unconditionally.
     */
    private fun resolveBracketPair(event: BracketPairState.Event) {
        val pending = pendingBracket ?: return
        val (_, effect) = BracketPairState.resolve(pending, event)
        pendingBracket = null
        val connection = currentInputConnection
        if (connection != null) {
            connection.beginBatchEdit()
            connection.finishComposingText()
            if (effect == BracketPairState.Effect.CONFIRM_BETWEEN) {
                if (pending.caretBetween >= 0) {
                    connection.setSelection(pending.caretBetween, pending.caretBetween)
                    cursorExpectation.sync(pending.caretBetween, pending.caretBetween)
                } else {
                    // Start unknown: the caret sits after the pair, so one
                    // step left lands between the brackets. The closing
                    // bracket is before the caret, so the editor consumes it.
                    sendDownUpKeyEvents(KeyEvent.KEYCODE_DPAD_LEFT)
                    endLatinWordAtUnknownCursor()
                }
            } else if (pending.caretAfter >= 0) {
                cursorExpectation.sync(pending.caretAfter, pending.caretAfter)
            }
            connection.endBatchEdit()
        }
        updateDynamicLabels()
    }

    // ------------------------------------------------- alphabet word variants

    /** Plan B' is on: an alphabet keyboard, the setting, and a field that allows it. */
    private fun latinVariantsActive(): Boolean =
        mode == KeyboardMode.ALPHABET && fieldAllowsTextRewrite && prefs.latinVariants

    /** Forgets the remembered word and takes its variants off the candidate bar. */
    private fun resetLatinWord() {
        latinWord.reset()
        if (variantById.isNotEmpty()) {
            variantById = emptyMap()
            candidateBar?.setCandidates(emptyList(), -1)
        }
    }

    /**
     * Enter and the arrow keys end the word. Where the cursor lands is up to the app
     * (an editor action, a line end), so it is unknown until the next report.
     */
    private fun endLatinWordAtUnknownCursor() {
        resetLatinWord()
        cursorExpectation.sync(-1, -1)
    }

    /** Shows the variants of the remembered word, or clears them when there are none. */
    private fun showLatinVariants() {
        val word = latinWord.word
        val forms = if (word.isEmpty() || !latinVariantsActive()) emptyList() else LatinVariants.variants(word)
        if (forms.isEmpty() && variantById.isEmpty()) return
        variantById = forms.mapIndexed { index, form -> variantId(index) to form }.toMap()
        candidateBar?.setCandidates(
            forms.mapIndexed { index, form -> CandidateBarView.Candidate(variantId(index), form, null) },
            -1,
        )
    }

    /**
     * Replaces the remembered word before the cursor with [variant] (a trailing ' or -
     * stays). Only when the editor really has that word right before the cursor:
     * otherwise (the app changed the text, or cannot tell) nothing is deleted.
     */
    private fun replaceLatinWord(variant: String) {
        val connection = currentInputConnection
        val word = latinWord.word
        val suffix = latinWord.suffix
        val typed = word + suffix
        if (connection == null || word.isEmpty() || !latinVariantsActive()) {
            resetLatinWord()
            return
        }
        // The word itself, and no word character in front of it (it must be whole).
        val before = connection.getTextBeforeCursor(typed.length + 1, 0)?.toString()
        if (before == null || !before.endsWith(typed) ||
            LatinVariants.continuesWord(before.substring(0, before.length - typed.length))
        ) {
            resetLatinWord()
            return
        }
        connection.beginBatchEdit()
        connection.deleteSurroundingText(typed.length, 0)
        connection.commitText(variant + suffix, 1)
        connection.endBatchEdit()
        cursorExpectation.edit(variant.length - word.length)
        // Remembered in the chosen form: another form can be chosen, and typing goes on from it.
        latinWord.replaceWord(variant)
        showLatinVariants()
    }

    private fun sendMozcKey(key: MozcKeyEvent, isCharacter: Boolean = false) {
        if (!engine.isReady) return
        cancelPendingCallback()
        if (isCharacter && !hasComposition && inFlight == 0) {
            compositionContext = captureContext()
        }
        val sentEpoch = epoch
        inFlight++
        Diagnostics.keysSent.incrementAndGet()
        engine.sendKey(key, compositionContext) { output ->
            if (sentEpoch != epoch) return@sendKey
            inFlight--
            render(output)
            if (!output.consumed && key.hasSpecialKey()) handleUnconsumed(key.specialKey)
        }
    }

    /** [undoOf]: the command is an UNDO taking back that commit (checked when it answers). */
    private fun sendSessionCommand(command: SessionCommand, undoOf: CommitUndoState.Commit? = null) {
        if (!engine.isReady) return
        cancelPendingCallback()
        val sentEpoch = epoch
        inFlight++
        engine.sendCommand(command, compositionContext) { output ->
            if (sentEpoch != epoch) return@sendCommand
            inFlight--
            if (undoOf != null) renderUndo(output, undoOf) else render(output)
        }
    }

    /**
     * Reads the text around the cursor once, at the start of a composition. Mozc
     * uses it for history-aware prediction and Zenz uses it as left/right context.
     * Password fields never expose their content to the engine.
     */
    private fun captureContext(): MozcContext? {
        val builder = MozcContext.newBuilder()
        if (fieldIsPassword) {
            return builder.setInputFieldType(MozcContext.InputFieldType.PASSWORD).build()
        }
        builder.inputFieldType = MozcContext.InputFieldType.NORMAL
        val connection = currentInputConnection ?: return builder.build()
        connection.getTextBeforeCursor(CONTEXT_CHARS, 0)?.let { builder.precedingText = it.toString() }
        connection.getTextAfterCursor(CONTEXT_CHARS, 0)?.let { builder.followingText = it.toString() }
        return builder.build()
    }

    /** A special key Mozc did not handle (no composition): apply it to the editor. */
    private fun handleUnconsumed(key: MozcKeyEvent.SpecialKey) {
        when (key) {
            // The arrows keep the same guard as a direct tap (sendArrowKey
            // drops the commit undo itself, only when the key goes out).
            MozcKeyEvent.SpecialKey.VIRTUAL_LEFT -> sendArrowKey(ArrowMove.Direction.LEFT)
            MozcKeyEvent.SpecialKey.VIRTUAL_RIGHT -> sendArrowKey(ArrowMove.Direction.RIGHT)
            else -> {
                // The editor changes without Mozc: its undo stack no longer matches.
                dropCommitUndo()
                when (key) {
                    MozcKeyEvent.SpecialKey.BACKSPACE -> sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL)
                    MozcKeyEvent.SpecialKey.SPACE -> currentInputConnection?.commitText(" ", 1)
                    MozcKeyEvent.SpecialKey.VIRTUAL_ENTER, MozcKeyEvent.SpecialKey.ENTER -> sendKeyChar('\n')
                    else -> {}
                }
            }
        }
    }

    // ------------------------------------------------------------------ output

    private fun render(output: Output) {
        val connection = currentInputConnection
        val hasPreedit = output.hasPreedit() && output.preedit.segmentCount > 0
        val committed = output.hasResult() && output.result.type == Result.ResultType.STRING
        // Phrase history learns from commits. The reading of the part that was
        // just committed precedes the reading of what is still being composed.
        val remainingReading =
            if (hasPreedit) output.preedit.segmentList.joinToString("") { it.key } else ""
        val recordedReading = if (committed) recordPhrase(output.result.value, remainingReading) else null
        lastReading = remainingReading

        // Commit undo: a commit Mozc can take back is remembered; an output without
        // undo_available (typing, ⌫, a reset...) means nothing can be taken back.
        lastUndoAvailable = output.hasStatus() && output.status.undoAvailable
        commitUndo.onOutput(lastUndoAvailable, if (committed) output.result.value else null, recordedReading)

        preeditBeforeCursor = ""
        if (connection != null) {
            connection.beginBatchEdit()
            if (output.hasDeletionRange()) {
                val range = output.deletionRange
                // Mozc counts the range from the start of the preedit (commands.proto
                // DeletionRange), the editor from the cursor: the preedit goes first.
                // The lengths are in Unicode characters (Util::CharsLen), so code
                // points, or a surrogate pair (emoji, 𠮷) would be cut in half.
                if (hasComposition) connection.setComposingText("", 1)
                connection.deleteSurroundingTextInCodePoints(
                    (-range.offset).coerceAtLeast(0), (range.length + range.offset).coerceAtLeast(0),
                )
                commitUndo.expectCursorMove()
            }
            if (committed) {
                connection.commitText(output.result.value, 1)
            }
            if (hasPreedit) {
                preeditBeforeCursor = showPreedit(connection, output.preedit)
            } else if (hasComposition && !committed) {
                connection.setComposingText("", 1)
            }
            connection.endBatchEdit()
        }

        hasComposition = hasPreedit
        if (committed || !hasPreedit) {
            // The text around the cursor changed; read it again for the next composition.
            compositionContext = null
        }

        showCandidates(output)
        candidateBar?.setStatus(
            when {
                !hasPreedit -> CandidateBarView.Status.NONE
                output.zenzLiveCorrectionApplied -> CandidateBarView.Status.ZENZ_APPLIED
                output.zenzLiveCorrectionPending -> CandidateBarView.Status.ZENZ_PENDING
                else -> CandidateBarView.Status.NONE
            }
        )
        if (output.zenzLiveCorrectionPending) Diagnostics.zenzPendingOutputs.incrementAndGet()
        if (output.zenzLiveCorrectionApplied) Diagnostics.zenzAppliedOutputs.incrementAndGet()
        updateDynamicLabels()
        scheduleCallback(output)
    }

    /** Shows [preedit] in the editor. Returns the part of it left of the cursor. */
    private fun showPreedit(connection: InputConnection, preedit: Preedit): String {
        val text = StringBuilder()
        val spans = ArrayList<Triple<Int, Int, Boolean>>()
        var converted = false
        for (segment in preedit.segmentList) {
            val start = text.length
            text.append(segment.value)
            val highlighted = segment.annotation == Preedit.Segment.Annotation.HIGHLIGHT
            if (highlighted) converted = true
            spans.add(Triple(start, text.length, highlighted))
        }
        val styled = SpannableString(text)
        val focusColor = Theme.from(this).candidateFocus
        for ((start, end, highlighted) in spans) {
            if (start == end) continue
            styled.setSpan(UnderlineSpan(), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            if (highlighted) {
                styled.setSpan(BackgroundColorSpan(focusColor), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val attribute = TextAttribute.Builder()
            if (Build.VERSION.SDK_INT >= API_ANDROID_17) {
                // Android 17 accessibility: tell screen readers whether this text is
                // a chosen conversion candidate or still the raw reading.
                attribute.setTextSuggestionSelected(converted)
            }
            connection.setComposingText(styled, 1, attribute.build())
        } else {
            connection.setComposingText(styled, 1)
        }

        // Mozc reports the caret in Unicode characters from the start of the preedit.
        val length = text.codePointCount(0, text.length)
        val cursor = preedit.cursor
        if (cursor in 0 until length && composingStart >= 0) {
            val inPreedit = text.offsetByCodePoints(0, cursor)
            val offset = composingStart + inPreedit
            connection.setSelection(offset, offset)
            return text.substring(0, inPreedit)
        }
        // setComposingText(..., 1) leaves the cursor at the end of the preedit.
        return text.toString()
    }

    /**
     * Mozc's answer to an UNDO for [commit]. It is applied only when it deletes
     * exactly that commit (checked against the editor before the UNDO was sent).
     * Otherwise Mozc's stack held something else (a commit Mozc did not record,
     * such as the Enter on a Zenz correction): the editor is left as it is and
     * the session starts over.
     */
    private fun renderUndo(output: Output, commit: CommitUndoState.Commit) {
        val range = if (output.hasDeletionRange()) output.deletionRange else null
        if (!CommitUndoState.deletionMatches(range != null, range?.offset ?: 0, range?.length ?: 0, commit.text)) {
            Diagnostics.commitUndoRejected.incrementAndGet()
            abandonComposition(finishInEditor = true)
            return
        }
        // The undone commit is no longer a phrase the user chose.
        commit.recordedReading?.let { phraseHistory.unrecord(it, commit.text) }
        // The composing region moves with the deletion; let the next report say where.
        composingStart = -1
        render(output)
    }

    private fun showCandidates(output: Output) {
        val bar = candidateBar ?: return
        val list = ArrayList<CandidateBarView.Candidate>()
        var focused = -1
        // During live conversion only candidate_window holds ids Mozc accepts for
        // SUBMIT_CANDIDATE; all_candidate_words is then the hidden conversion list.
        val source = CandidateSource.pick(
            liveConversion = output.liveConversion,
            liveConversionPending = output.liveConversionPending,
            hasAllCandidateWords = output.hasAllCandidateWords() && output.allCandidateWords.candidatesCount > 0,
            hasCandidateWindow = output.hasCandidateWindow() && output.candidateWindow.candidateCount > 0,
        )
        if (source == CandidateSource.Source.ALL_CANDIDATE_WORDS) {
            val words = output.allCandidateWords
            for (word in words.candidatesList) {
                list.add(
                    CandidateBarView.Candidate(
                        word.id, word.value,
                        if (word.hasAnnotation() && word.annotation.hasDescription()) word.annotation.description else null,
                    )
                )
            }
            if (words.hasFocusedIndex()) focused = words.focusedIndex
        } else if (source == CandidateSource.Source.CANDIDATE_WINDOW) {
            val window = output.candidateWindow
            for (candidate in window.candidateList) {
                list.add(
                    CandidateBarView.Candidate(
                        candidate.id, candidate.value,
                        if (candidate.hasAnnotation() && candidate.annotation.hasDescription()) {
                            candidate.annotation.description
                        } else null,
                    )
                )
            }
            if (window.hasFocusedIndex()) focused = window.focusedIndex
        }
        // History phrases go first: they are what the user most likely wants
        // to type again, and they never carry the conversion focus.
        val history = historySuggestions(output)
        historyById = if (history.isEmpty()) {
            emptyMap()
        } else {
            history.mapIndexed { index, entry -> historyId(index) to entry }.toMap()
        }
        if (history.isNotEmpty()) {
            val chips = history.mapIndexed { index, entry ->
                CandidateBarView.Candidate(historyId(index), entry.value, HISTORY_DESCRIPTION)
            }
            list.addAll(0, chips)
            if (focused >= 0) focused += chips.size
        }
        candidateBase = list
        candidateBaseFocused = focused
        applyCandidateBar(bar)
    }

    /** Whether a commit undo is on offer right now (chip and ↩ key alike). */
    private fun commitUndoOffered(): Boolean = CommitUndoState.shouldOfferChip(
        enabled = prefs.commitUndo,
        kanaMode = isKanaMode,
        fieldAllowsRewrite = fieldAllowsTextRewrite,
        undoAvailable = lastUndoAvailable,
        depth = commitUndo.depth,
    )

    /** Lights or greys the split kana layout's ↩ key, in step with the chip. */
    private fun updateCommitUndoKey() {
        keyboardView?.setCommitUndoActive(commitUndoOffered())
    }

    /**
     * Shows the candidates of the last output, led by the undo chip while a commit
     * can be taken back. Called again (without a new output) when the undo ends.
     */
    private fun applyCandidateBar(bar: CandidateBarView? = candidateBar) {
        val offer = commitUndoOffered()
        undoChipShown = offer
        keyboardView?.setCommitUndoActive(offer)
        if (bar == null) return
        if (offer) {
            val list = ArrayList<CandidateBarView.Candidate>(candidateBase.size + 1)
            list.add(CandidateBarView.Candidate(UNDO_ID, UNDO_LABEL, null))
            list.addAll(candidateBase)
            bar.setCandidates(list, if (candidateBaseFocused >= 0) candidateBaseFocused + 1 else -1)
        } else {
            bar.setCandidates(candidateBase, candidateBaseFocused)
        }
    }

    // ------------------------------------------------------------ commit undo

    /** Stops offering the commit undo (Mozc's stack is left alone: no command is sent). */
    private fun dropCommitUndo() {
        commitUndo.invalidate()
        if (undoChipShown) applyCandidateBar() else updateCommitUndoKey()
    }

    /**
     * The undo chip was tapped. UNDO goes to Mozc only when the editor still shows
     * the commit right before the composition (or the cursor), with nothing
     * selected (design notes §6.3); otherwise the undo just ends.
     */
    private fun requestCommitUndo() {
        val commit = commitUndo.top
        val connection = currentInputConnection
        val offered = commitUndoOffered()
        // A tap while a command is on its way (a quick second tap on the chip) is
        // ignored: the answer may still change what the next UNDO would take back.
        if (inFlight > 0) return
        if (commit == null || connection == null || !offered || !engine.isReady) {
            dropCommitUndo()
            return
        }
        val preedit = if (hasComposition) preeditBeforeCursor else ""
        val before = connection.getTextBeforeCursor(commit.text.length + preedit.length + 1, 0)
        val selected = connection.getSelectedText(0)
        if (!CommitUndoState.matchesEditor(before, selected, commit.text, preedit)) {
            dropCommitUndo()
            return
        }
        commitUndo.popForUndo()
        Diagnostics.commitUndoSent.incrementAndGet()
        sendSessionCommand(MozcMessages.command(SessionCommand.CommandType.UNDO), undoOf = commit)
    }

    // --------------------------------------------------------- phrase history

    /** Phrase history is learned and offered only where Mozc itself would learn. */
    private fun phraseLearningAllowed(): Boolean =
        prefs.phraseHistory && !prefs.incognito && !fieldIncognito && !fieldIsPassword

    /**
     * Records one committed conversion in the phrase history. [remainingReading]
     * is the reading of the part still being composed after the commit (empty
     * when the commit finished the composition); the committed part's reading
     * is what precedes it in [lastReading]. Returns the reading it was recorded
     * under, or null when nothing was recorded.
     */
    private fun recordPhrase(value: String, remainingReading: String): String? {
        if (!phraseLearningAllowed()) return null
        val committedReading = when {
            remainingReading.isEmpty() -> lastReading
            lastReading.endsWith(remainingReading) ->
                lastReading.dropLast(remainingReading.length)
            else -> return null
        }
        if (committedReading.isEmpty()) return null
        return if (phraseHistory.record(committedReading, value)) committedReading else null
    }

    /**
     * Previously committed phrases whose reading starts with the current one.
     * Only in the plain suggestion state: once a segment is highlighted, the
     * bar belongs to the conversion candidates.
     */
    private fun historySuggestions(output: Output): List<PhraseHistory.Entry> {
        if (!phraseLearningAllowed()) return emptyList()
        if (!output.hasPreedit() || output.preedit.segmentCount == 0) return emptyList()
        if (output.preedit.segmentList.any {
                it.annotation == Preedit.Segment.Annotation.HIGHLIGHT
            }
        ) return emptyList()
        val reading = output.preedit.segmentList.joinToString("") { it.key }
        if (reading.isEmpty()) return emptyList()
        return phraseHistory.suggest(reading)
    }

    /** Commits a history phrase directly, replacing the current composition. */
    private fun commitHistoryPhrase(entry: PhraseHistory.Entry) {
        // Count the reuse under the phrase's own reading, not the typed prefix.
        phraseHistory.record(entry.reading, entry.value)
        val connection = currentInputConnection
        abandonComposition(finishInEditor = false)
        connection?.commitText(entry.value, 1)
    }

    /**
     * Live conversion and Zenz correction are asynchronous on the session side.
     * The session asks for a follow-up command (apply the debounced conversion,
     * poll the Zenz result) through `Output.callback`; stale callbacks carry a
     * generation number and are rejected by the session itself.
     */
    private fun scheduleCallback(output: Output) {
        cancelPendingCallback()
        if (!output.hasCallback() || !output.callback.hasSessionCommand()) return
        val command = output.callback.sessionCommand
        when (command.type) {
            SessionCommand.CommandType.APPLY_LIVE_CONVERSION ->
                Diagnostics.liveConversionCallbacks.incrementAndGet()
            SessionCommand.CommandType.APPLY_ZENZ_LIVE_CORRECTION ->
                Diagnostics.zenzCallbacks.incrementAndGet()
            else -> {}
        }
        var delay = output.callback.delayMillisec.toLong().coerceIn(0L, 10_000L)
        if (command.type == SessionCommand.CommandType.APPLY_LIVE_CONVERSION) {
            delay += prefs.liveConversionDelayMsec
        }
        val runnable = Runnable {
            pendingCallback = null
            sendSessionCommand(command)
        }
        pendingCallback = runnable
        main.postDelayed(runnable, delay)
    }

    private fun cancelPendingCallback() {
        pendingCallback?.let { main.removeCallbacks(it) }
        pendingCallback = null
    }

    /**
     * Drops the current composition. With [finishInEditor] the visible preedit is
     * kept as plain text; either way the session context is reset and every output
     * that is still on its way is ignored.
     */
    private fun abandonComposition(finishInEditor: Boolean) {
        cancelPendingCallback()
        // A pending bracket pair is left as ordinary text (caret after it
        // when finished here); on a field change the editor is another one
        // already, so the state is only dropped.
        val hadBracket = pendingBracket != null
        pendingBracket = null
        val hadWork = hasComposition || inFlight > 0
        if (finishInEditor && (hadWork || hadBracket)) {
            currentInputConnection?.finishComposingText()
        }
        epoch++
        inFlight = 0
        hasComposition = false
        compositionContext = null
        composingStart = -1
        lastReading = ""
        historyById = emptyMap()
        latinWord.reset()
        variantById = emptyMap()
        // RESET_CONTEXT below empties Mozc's undo stack too.
        commitUndo.invalidate()
        lastUndoAvailable = false
        preeditBeforeCursor = ""
        candidateBase = emptyList()
        candidateBaseFocused = -1
        undoChipShown = false
        if (engine.isReady) {
            // RESET_CONTEXT cancels any composition and confirms pending learning.
            // REVERT must not be used here: with no composition it undoes the
            // learning of the last committed conversion.
            engine.sendCommand(MozcMessages.command(SessionCommand.CommandType.RESET_CONTEXT))
        }
        candidateBar?.setCandidates(emptyList(), -1)
        candidateBar?.setStatus(CandidateBarView.Status.NONE)
        updateDynamicLabels()
    }

    // ---------------------------------------------------------------------- UI

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        // Fold open/close and rotation change the width the split layout
        // keys off, and the screen class whose size is remembered.
        applyHeight()
        updateKeyboard()
        applyDock()
        refreshSizeAdjustBar()
    }

    // ------------------------------------------------------------ emoji picker

    /**
     * The keyboard area's height in pixels: the same formula KeyboardView
     * measures itself with (total height x landscape shrink x the height
     * setting, plus its 4 dp padding top and bottom), so the picker can
     * stand in for it without the input view changing height.
     */
    private fun keyboardAreaHeightPx(): Int {
        val screenHeightDp = resources.configuration.screenHeightDp
        val shrink = if (screenHeightDp in 1 until 480) 0.78f else 1f
        val heightDp = KeyboardLayout.TOTAL_HEIGHT_DP * shrink *
            (effectiveHeightPercent() / 100f) + 8f
        return TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP, heightDp, resources.displayMetrics,
        ).toInt()
    }

    private fun refreshPanelHeights() {
        val height = keyboardAreaHeightPx()
        for (panel in listOf<View?>(emojiPicker, symbolPicker, clipboardPanel)) {
            val params = panel?.layoutParams ?: continue
            if (params.height != height) {
                params.height = height
                panel.layoutParams = params
            }
        }
    }

    private fun applyPanelVisibility() {
        keyboardView?.visibility = if (panelState == Panel.NONE) View.VISIBLE else View.GONE
        refreshSizeAdjustBar()
        emojiPicker?.visibility = if (panelState == Panel.EMOJI) View.VISIBLE else View.GONE
        symbolPicker?.visibility = if (panelState == Panel.SYMBOLS) View.VISIBLE else View.GONE
        clipboardPanel?.visibility =
            if (panelState == Panel.CLIPBOARD) View.VISIBLE else View.GONE
    }

    private fun openEmojiPicker() {
        // The composition (if any) stays: ← comes back to it, and
        // tapping an emoji commits it first (commitDirect).
        panelState = Panel.EMOJI
        emojiPicker?.show(RecentEmojis.parse(prefs.recentEmojiText))
        applyPanelVisibility()
    }

    private fun closeEmojiPicker() {
        closePanel()
    }

    private fun openSymbolPicker() {
        // The composition (if any) stays, as with the emoji picker:
        // ← comes back to it, tapping a symbol commits it first.
        panelState = Panel.SYMBOLS
        symbolPicker?.show(RecentEmojis.parse(prefs.recentSymbolText))
        applyPanelVisibility()
    }

    private fun closePanel() {
        panelState = Panel.NONE
        applyPanelVisibility()
        updateKeyboard()
    }

    // ------------------------------------------------------- clipboard history

    /** The stored history with expired normal items dropped (and saved). */
    private fun clipboardEntries(): List<ClipboardHistory.Entry> {
        val entries = ClipboardHistory.parse(prefs.clipboardHistoryText)
        val pruned = ClipboardHistory.prune(entries, System.currentTimeMillis())
        if (pruned != entries) {
            prefs.clipboardHistoryText = ClipboardHistory.serialize(pruned)
        }
        return pruned
    }

    private fun updateClipboardHistory(
        change: (List<ClipboardHistory.Entry>, Long) -> List<ClipboardHistory.Entry>,
    ) {
        val now = System.currentTimeMillis()
        val entries = change(ClipboardHistory.parse(prefs.clipboardHistoryText), now)
        prefs.clipboardHistoryText = ClipboardHistory.serialize(entries)
        clipboardPanel?.show(ClipboardHistory.prune(entries, now))
    }

    /**
     * Records the current clipboard text, if it may be recorded. Quietly
     * does nothing where the clip cannot be read (this IME is not the
     * default, no focus), in password fields, and in incognito mode.
     * Pasting never changes the clipboard, and re-copying the same text
     * only moves it to the front, so the history cannot churn.
     */
    private fun recordCurrentClip() {
        if (!::prefs.isInitialized) return
        if (fieldIsPassword || prefs.incognito || fieldIncognito) return
        val clip = try {
            clipboardManager?.primaryClip
        } catch (e: SecurityException) {
            null
        } ?: return
        if (clip.itemCount == 0) return
        val text = clip.getItemAt(0).text?.toString()
        val description = clip.description
        val sensitive = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            description.extras?.getBoolean(ClipDescription.EXTRA_IS_SENSITIVE, false) == true
        if (!ClipboardHistory.shouldRecord(text, sensitive)) return
        val now = System.currentTimeMillis()
        val entries = ClipboardHistory.parse(prefs.clipboardHistoryText)
        val updated = ClipboardHistory.add(entries, text!!, description.timestamp, now)
        if (updated != entries) {
            prefs.clipboardHistoryText = ClipboardHistory.serialize(updated)
            if (panelState == Panel.CLIPBOARD) clipboardPanel?.show(updated)
        }
    }

    private fun openClipboardPanel() {
        // Password fields: the history neither opens nor pastes there.
        if (fieldIsPassword) return
        panelState = Panel.CLIPBOARD
        clipboardPanel?.show(clipboardEntries())
        applyPanelVisibility()
    }

    private fun pasteClipboard(text: String) {
        if (fieldIsPassword || currentInputConnection == null) return
        commitDirect(text, exact = true)
        closePanel()
    }

    /** An emoji (or kaomoji) tapped in the picker: committed as-is. */
    private fun commitEmoji(text: String) {
        if (currentInputConnection == null) return
        commitDirect(text, exact = true)
        val recent = RecentEmojis.updated(RecentEmojis.parse(prefs.recentEmojiText), text)
        prefs.recentEmojiText = RecentEmojis.serialize(recent)
        emojiPicker?.updateRecent(recent)
    }

    /** A symbol tapped in the picker: committed as-is, like an emoji. */
    private fun commitSymbol(text: String) {
        if (currentInputConnection == null) return
        commitDirect(text, exact = true)
        val recent = RecentEmojis.updated(RecentEmojis.parse(prefs.recentSymbolText), text)
        prefs.recentSymbolText = RecentEmojis.serialize(recent)
        symbolPicker?.updateRecent(recent)
    }

    private fun updateKeyboard() {
        val keyboard = keyboardView ?: return
        // Rotation / folding can change the landscape shrink.
        refreshPanelHeights()
        applyPanelVisibility()
        val split = splitActive()
        keyboard.setLayout(
            KeyboardLayouts.forMode(
                mode, prefs.showImeSwitchKey, split, kanaLeftNumber, effectiveSpacerWeight(),
            ))
        keyboard.setShifted(shift != ShiftState.OFF)
        keyboard.setCycleSegment(KeyboardLayouts.cycleSegmentFor(mode))
        // Entering/leaving a QWERTY mode toggles the side dock.
        applyDock()
        refreshSizeAdjustBar()
        updateDynamicLabels()
    }

    private fun updateDynamicLabels() {
        val keyboard = keyboardView ?: return
        // A pending bracket pair is composing text too: ⏎ reads 確定 and
        // the split kana ↔ slot shows 小゛゜ (other input for the pair).
        val composingShown = hasComposition || pendingBracket != null
        keyboard.setEnterLabel(if (composingShown) "確定" else enterLabel)
        // Split kana: the right 🌐 is 小゛゜ while composing, 🌐 again after commit.
        keyboard.setComposing(composingShown)
        keyboard.setSpaceLabel(if (hasComposition && isKanaMode) "変換" else null)
        // The ↩ key follows the same offer as the undo chip; this runs on
        // every output, abandon and layout change.
        keyboard.setCommitUndoActive(commitUndoOffered())
    }

    companion object {
        /** Characters of surrounding text handed to the engine on each side. */
        private const val CONTEXT_CHARS = 64

        /** File in the app's private storage holding the phrase history. */
        private const val PHRASE_HISTORY_FILE = "phrase_history.tsv"

        /** Candidate-bar description shown on history phrases. */
        private const val HISTORY_DESCRIPTION = "履歴"

        /** History candidates use reserved negative ids; Mozc's own ids are never negative. */
        private const val HISTORY_ID_BASE = -1_000_000

        private fun historyId(index: Int): Int = HISTORY_ID_BASE - index

        /** Alphabet word variants use their own reserved range, apart from the history ids. */
        private const val VARIANT_ID_BASE = -2_000_000

        private fun variantId(index: Int): Int = VARIANT_ID_BASE - index

        /** The commit undo chip, in a reserved id of its own (apart from the history and variant ranges). */
        private const val UNDO_ID = -3_000_000

        /**
         * Label of the undo chip. The candidate bar draws only a candidate's value
         * (a description is read out, not shown), so "戻す" is part of the label.
         */
        private const val UNDO_LABEL = "↶ 戻す"

        /** Build.VERSION_CODES for Android 17. */
        private const val API_ANDROID_17 = 37
    }
}
