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
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/**
 * The symbol picker that replaces the keyboard area (the candidate bar
 * stays above it, so the input view's total height does not change),
 * opened by the !?# key of the left-number split layout, like Gboard's
 * symbol selection: ← (back) and the category name on top with ⌫ at the
 * right, the category list down the left side, and the symbol grid on
 * the right. The grid's column count follows its width, so the split
 * (wide) screen shows more per row.
 */
class SymbolPickerView(context: Context) : LinearLayout(context) {

    var onSymbol: ((String) -> Unit)? = null
    var onBackspace: (() -> Unit)? = null
    var onBack: (() -> Unit)? = null
    var hapticEnabled = true

    private val theme = Theme.from(context)
    private val timer = Handler(Looper.getMainLooper())

    /** Category ids in order: recent first, then the bundled categories. */
    private val categoryIds = listOf(SymbolData.RECENT_ID) + SymbolData.categories.map { it.id }
    private var selectedId: String = SymbolData.categories.first().id
    private var recentItems: List<String> = emptyList()

    private val categoryViews = ArrayList<TextView>()
    private val grid: GridView
    private val adapter = SymbolAdapter()
    private val titleLabel: TextView

    private val repeatBackspace = object : Runnable {
        override fun run() {
            onBackspace?.invoke()
            timer.postDelayed(this, REPEAT_INTERVAL_MS)
        }
    }

    init {
        orientation = VERTICAL
        setBackgroundColor(theme.background)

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
        titleLabel = TextView(context).apply {
            textSize = 15f
            setTextColor(theme.text)
            gravity = Gravity.CENTER
        }
        top.addView(titleLabel, LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f))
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
                    onBackspace?.invoke()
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
        top.addView(backspace, LayoutParams(dp(72f).toInt(), ViewGroup.LayoutParams.MATCH_PARENT))
        addView(top, LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(40f).toInt()))

        val body = LinearLayout(context).apply { orientation = HORIZONTAL }
        val categoryList = LinearLayout(context).apply { orientation = VERTICAL }
        for (id in categoryIds) {
            val item = TextView(context).apply {
                text = labelOf(id)
                textSize = 14f
                gravity = Gravity.CENTER
                isClickable = true
                contentDescription = labelOf(id)
                setOnClickListener {
                    if (hapticEnabled) performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                    select(id)
                }
            }
            categoryViews.add(item)
            categoryList.addView(item, LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(40f).toInt()))
        }
        val categoryScroll = ScrollView(context).apply {
            isVerticalScrollBarEnabled = false
            addView(categoryList, ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        }
        body.addView(categoryScroll, LayoutParams(dp(CATEGORY_WIDTH_DP).toInt(), ViewGroup.LayoutParams.MATCH_PARENT))

        grid = GridView(context).apply {
            // Never leave this at GridView's AUTO_FIT default: with no
            // column width set that measures as a single column, and on
            // the first open (the picker starts GONE, so show() runs at
            // width 0) nothing corrected it before the first layout.
            // Start at the minimum and refine in onMeasure, before the
            // grid itself is measured. (Same fix as EmojiPickerView.)
            numColumns = MIN_COLUMNS
            adapter = this@SymbolPickerView.adapter
            verticalSpacing = dp(2f).toInt()
            horizontalSpacing = dp(2f).toInt()
            setPadding(dp(4f).toInt(), dp(2f).toInt(), dp(4f).toInt(), dp(2f).toInt())
            clipToPadding = false
            setOnItemClickListener { _, _, position, _ ->
                val item = this@SymbolPickerView.adapter.items.getOrNull(position)
                    ?: return@setOnItemClickListener
                if (hapticEnabled) performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                onSymbol?.invoke(item)
            }
        }
        body.addView(grid, LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f))
        addView(body, LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
    }

    override fun onDetachedFromWindow() {
        timer.removeCallbacks(repeatBackspace)
        super.onDetachedFromWindow()
    }

    /**
     * Shows the picker with the current [recent] list. The first open (and
     * any open while the recent category would be empty) lands on a
     * category with something in it; later opens keep the category the
     * user left.
     */
    fun show(recent: List<String>) {
        recentItems = recent
        if (selectedId == SymbolData.RECENT_ID && recent.isEmpty()) {
            selectedId = SymbolData.categories.first().id
        }
        refresh()
    }

    /** Re-reads the recent list after a symbol was used, without moving. */
    fun updateRecent(recent: List<String>) {
        recentItems = recent
        if (selectedId == SymbolData.RECENT_ID) refresh()
    }

    private fun select(id: String) {
        if (selectedId == id) return
        selectedId = id
        refresh()
        grid.setSelection(0)
    }

    private fun refresh() {
        categoryViews.forEachIndexed { index, item ->
            val selected = categoryIds[index] == selectedId
            item.setTextColor(if (selected) theme.onAccent else theme.text)
            item.typeface = if (selected) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
            item.background = if (selected) {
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
        updateColumns(grid.width)
        titleLabel.text = when {
            selectedId == SymbolData.RECENT_ID && recentItems.isEmpty() ->
                "最近使った記号はありません"
            else -> labelOf(selectedId)
        }
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        // Settle the column count from the width we are about to be
        // measured at (minus the category column), so the grid's first
        // measure already uses the real column count.
        updateColumns(MeasureSpec.getSize(widthMeasureSpec) - dp(CATEGORY_WIDTH_DP).toInt())
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        // Not grid.width: children are laid out after onSizeChanged, so
        // on the first open grid.width is still its old value (0).
        updateColumns(w - dp(CATEGORY_WIDTH_DP).toInt())
    }

    /** More columns on a wide (split) screen. */
    private fun updateColumns(gridWidthPx: Int) {
        if (gridWidthPx <= 0) return
        val widthDp = gridWidthPx / resources.displayMetrics.density
        val columns = columnsForWidthDp(widthDp)
        if (grid.numColumns != columns) grid.numColumns = columns
    }

    private fun labelOf(id: String): String = when (id) {
        SymbolData.RECENT_ID -> "最近"
        else -> SymbolData.categories.firstOrNull { it.id == id }?.label ?: id
    }

    private fun itemsOf(id: String): List<String> = when (id) {
        SymbolData.RECENT_ID -> recentItems
        else -> SymbolData.categories.firstOrNull { it.id == id }?.items ?: emptyList()
    }

    private fun dp(value: Float): Float =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value, resources.displayMetrics)

    private inner class SymbolAdapter : BaseAdapter() {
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
            cell.textSize = 22f
            cell.height = dp(44f).toInt()
            cell.contentDescription = item
            return cell
        }
    }

    companion object {
        const val MIN_COLUMNS = 5
        const val CATEGORY_WIDTH_DP = 84f

        /** Column count for a symbol grid [widthDp] wide. */
        internal fun columnsForWidthDp(widthDp: Float): Int =
            (widthDp / 52f).toInt().coerceIn(MIN_COLUMNS, 16)

        const val REPEAT_DELAY_MS = 400L

        /** Same repeat cadence as the keyboard's ⌫ key. */
        const val REPEAT_INTERVAL_MS = 55L
    }
}
