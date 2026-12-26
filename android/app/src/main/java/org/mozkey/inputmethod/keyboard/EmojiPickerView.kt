package org.mozkey.inputmethod.keyboard

import android.content.Context
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.util.TypedValue
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.GridView
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView

/**
 * The emoji picker that replaces the keyboard area (the candidate bar
 * stays above it, so the input view's total height does not change):
 * ← (back to kana) and the category tabs on top, a scrolling grid in
 * the middle, and ⌫ at the bottom, like Gboard. The grid's column
 * count follows the width, so the split (wide) screen shows more per row.
 */
class EmojiPickerView(context: Context) : LinearLayout(context) {

    var onEmoji: ((String) -> Unit)? = null
    var onBackspace: (() -> Unit)? = null
    var onBack: (() -> Unit)? = null
    var hapticEnabled = true

    private val theme = Theme.from(context)
    private val timer = Handler(Looper.getMainLooper())

    /** Tab ids in order: recent first, then the bundled categories. */
    private val tabIds = listOf(EmojiData.RECENT_ID) + EmojiData.categories.map { it.id }
    private var selectedId: String = EmojiData.categories.first().id
    private var recentItems: List<String> = emptyList()

    private val tabViews = ArrayList<TextView>()
    private val grid: GridView
    private val adapter = EmojiAdapter()
    private val centerLabel: TextView

    private val repeatBackspace = object : Runnable {
        override fun run() {
            fireBackspace()
            timer.postDelayed(this, REPEAT_INTERVAL_MS)
        }
    }

    init {
        orientation = VERTICAL
        setBackgroundColor(theme.background)

        val tabRow = LinearLayout(context).apply { orientation = HORIZONTAL }
        for (id in tabIds) {
            val tab = TextView(context).apply {
                text = labelOf(id)
                textSize = 14f
                gravity = Gravity.CENTER
                setPadding(dp(14f).toInt(), 0, dp(14f).toInt(), 0)
                isClickable = true
                contentDescription = labelOf(id)
                setOnClickListener {
                    if (hapticEnabled) performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                    select(id)
                }
            }
            tabViews.add(tab)
            tabRow.addView(tab, LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT))
        }
        val tabScroll = HorizontalScrollView(context).apply {
            isHorizontalScrollBarEnabled = false
            addView(tabRow, ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT))
        }
        val top = LinearLayout(context).apply { orientation = HORIZONTAL }
        val back = TextView(context).apply {
            text = "←"
            textSize = 20f
            setTextColor(theme.text)
            gravity = Gravity.CENTER
            isClickable = true
            contentDescription = "キーボードに戻る"
            setOnClickListener {
                if (hapticEnabled) performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                onBack?.invoke()
            }
        }
        top.addView(back, LayoutParams(dp(56f).toInt(), ViewGroup.LayoutParams.MATCH_PARENT))
        top.addView(tabScroll, LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f))
        addView(top, LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(40f).toInt()))

        grid = GridView(context).apply {
            // Never leave this at GridView's AUTO_FIT default: with no
            // column width set that measures as a single column, and on
            // the first open (the picker starts GONE, so show() runs at
            // width 0) nothing corrected it before the first layout, so
            // only one column of emoji appeared until a tab switch or a
            // reopen re-ran refresh() at a real width. Start at the
            // minimum and refine in onMeasure, before the grid itself
            // is measured.
            numColumns = MIN_COLUMNS
            adapter = this@EmojiPickerView.adapter
            verticalSpacing = dp(2f).toInt()
            horizontalSpacing = dp(2f).toInt()
            setPadding(dp(4f).toInt(), dp(2f).toInt(), dp(4f).toInt(), dp(2f).toInt())
            clipToPadding = false
            setOnItemClickListener { _, _, position, _ ->
                val item = this@EmojiPickerView.adapter.items.getOrNull(position) ?: return@setOnItemClickListener
                if (hapticEnabled) performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                onEmoji?.invoke(item)
            }
        }
        addView(grid, LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        val bottom = LinearLayout(context).apply { orientation = HORIZONTAL }
        centerLabel = TextView(context).apply {
            textSize = 13f
            setTextColor(theme.hintText)
            gravity = Gravity.CENTER
        }
        bottom.addView(centerLabel, LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f))
        val backspace = TextView(context).apply {
            text = KeyboardLayouts.LABEL_BACKSPACE
            textSize = 20f
            setTextColor(theme.text)
            gravity = Gravity.CENTER
            isClickable = true
            contentDescription = "削除"
        }
        backspace.setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    if (hapticEnabled) {
                        performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                    }
                    backspace.setBackgroundColor(theme.pressedKey)
                    fireBackspace()
                    timer.postDelayed(repeatBackspace, REPEAT_DELAY_MS)
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    timer.removeCallbacks(repeatBackspace)
                    backspace.background = null
                    true
                }
                else -> false
            }
        }
        bottom.addView(backspace, LayoutParams(dp(72f).toInt(), ViewGroup.LayoutParams.MATCH_PARENT))
        addView(bottom, LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(44f).toInt()))
    }

    private fun fireBackspace() {
        onBackspace?.invoke()
    }

    override fun onDetachedFromWindow() {
        timer.removeCallbacks(repeatBackspace)
        super.onDetachedFromWindow()
    }

    /**
     * Shows the picker with the current [recent] list. The first open (and
     * any open while the recent tab would be empty) lands on a tab with
     * something in it; later opens keep the tab the user left.
     */
    fun show(recent: List<String>) {
        recentItems = recent
        if (selectedId == EmojiData.RECENT_ID && recent.isEmpty()) {
            selectedId = EmojiData.categories.first().id
        }
        refresh()
    }

    /** Re-reads the recent list after an emoji was used, without moving tabs. */
    fun updateRecent(recent: List<String>) {
        recentItems = recent
        if (selectedId == EmojiData.RECENT_ID) refresh()
    }

    private fun select(id: String) {
        if (selectedId == id) return
        selectedId = id
        refresh()
        grid.setSelection(0)
    }

    private fun refresh() {
        tabViews.forEachIndexed { index, tab ->
            val selected = tabIds[index] == selectedId
            tab.setTextColor(if (selected) theme.onAccent else theme.text)
            tab.typeface = if (selected) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
            tab.background = if (selected) {
                GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadius = dp(18f)
                    setColor(theme.accent)
                }
            } else {
                null
            }
        }
        adapter.items = itemsOf(selectedId)
        adapter.notifyDataSetChanged()
        updateColumns(width)
        centerLabel.text = when {
            selectedId == EmojiData.RECENT_ID && recentItems.isEmpty() ->
                "最近使った絵文字はありません"
            else -> labelOf(selectedId)
        }
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        // Settle the column count from the width we are about to be
        // measured at, so the grid's first measure (first open, when
        // width is still 0 and onSizeChanged has not run) already uses
        // the real column count instead of a stale one.
        updateColumns(MeasureSpec.getSize(widthMeasureSpec))
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        updateColumns(w)
    }

    /** More columns on a wide (split) screen; kaomoji need wider cells. */
    private fun updateColumns(widthPx: Int) {
        if (widthPx <= 0) return
        val widthDp = widthPx / resources.displayMetrics.density
        val columns = columnsForWidthDp(widthDp, selectedId == EmojiData.KAOMOJI_ID)
        if (grid.numColumns != columns) grid.numColumns = columns
    }

    private fun labelOf(id: String): String = when (id) {
        EmojiData.RECENT_ID -> "最近"
        else -> EmojiData.categories.firstOrNull { it.id == id }?.label ?: id
    }

    private fun itemsOf(id: String): List<String> = when (id) {
        EmojiData.RECENT_ID -> recentItems
        else -> EmojiData.categories.firstOrNull { it.id == id }?.items ?: emptyList()
    }

    private fun dp(value: Float): Float =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value, resources.displayMetrics)

    private inner class EmojiAdapter : BaseAdapter() {
        var items: List<String> = emptyList()

        override fun getCount(): Int = items.size
        override fun getItem(position: Int): String = items[position]
        override fun getItemId(position: Int): Long = position.toLong()

        override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
            val cell = (convertView as? TextView) ?: TextView(context).apply {
                gravity = Gravity.CENTER
                setTextColor(theme.text)
            }
            val item = items[position]
            cell.text = item
            // Kaomoji (and any long text face in the recent tab) are drawn
            // smaller so they fit their cell; single emoji stay large.
            val kaomoji = selectedId == EmojiData.KAOMOJI_ID ||
                item.codePointCount(0, item.length) > 2
            cell.textSize = if (kaomoji) 14f else 26f
            cell.height = dp(if (kaomoji) 44f else 48f).toInt()
            cell.contentDescription = item
            return cell
        }
    }

    companion object {
        const val MIN_COLUMNS = 7

        /** Column count for a picker [widthDp] wide; kaomoji cells are wider. */
        internal fun columnsForWidthDp(widthDp: Float, kaomoji: Boolean): Int =
            if (kaomoji) {
                (widthDp / 110f).toInt().coerceIn(3, 6)
            } else {
                (widthDp / 52f).toInt().coerceIn(MIN_COLUMNS, 16)
            }

        const val REPEAT_DELAY_MS = 400L

        /** Same repeat cadence as the keyboard's ⌫ key. */
        const val REPEAT_INTERVAL_MS = 55L
    }
}
