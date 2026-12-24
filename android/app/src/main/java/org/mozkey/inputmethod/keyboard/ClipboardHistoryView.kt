package org.mozkey.inputmethod.keyboard

import android.content.Context
import android.graphics.drawable.ColorDrawable
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView

/**
 * The clipboard history panel that replaces the keyboard area at the
 * same height (the candidate bar stays above it), like the emoji
 * picker: ← back to the keyboard at the top left (like Gboard), the
 * history list (pinned first), and 全削除. Tapping an item pastes it;
 * 📌 pins or unpins it (pinned
 * items survive the one-hour expiry); ✕ deletes it.
 */
class ClipboardHistoryView(context: Context) : LinearLayout(context) {

    var onPaste: ((String) -> Unit)? = null
    var onTogglePin: ((String) -> Unit)? = null
    var onDelete: ((String) -> Unit)? = null
    var onClearAll: (() -> Unit)? = null
    var onBack: (() -> Unit)? = null
    var hapticEnabled = true

    private val theme = Theme.from(context)
    private val adapter = HistoryAdapter()
    private val emptyLabel: TextView
    private val list: ListView

    init {
        orientation = VERTICAL
        setBackgroundColor(theme.background)

        val header = LinearLayout(context).apply { orientation = HORIZONTAL }
        header.addView(headerButton("←", "キーボードに戻る") { onBack?.invoke() },
            LayoutParams(dp(56f), ViewGroup.LayoutParams.MATCH_PARENT))
        header.addView(TextView(context).apply {
            text = "クリップボード"
            textSize = 15f
            setTextColor(theme.text)
            gravity = Gravity.CENTER
        }, LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f))
        header.addView(headerButton("全削除", "履歴をすべて削除") { onClearAll?.invoke() },
            LayoutParams(dp(84f), ViewGroup.LayoutParams.MATCH_PARENT))
        addView(header, LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(44f)))

        list = ListView(context).apply {
            adapter = this@ClipboardHistoryView.adapter
            dividerHeight = 1
            divider = ColorDrawable(theme.divider)
            setOnItemClickListener { _, _, position, _ ->
                val entry = this@ClipboardHistoryView.adapter.entries.getOrNull(position) ?: return@setOnItemClickListener
                if (hapticEnabled) performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                onPaste?.invoke(entry.text)
            }
        }
        addView(list, LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        emptyLabel = TextView(context).apply {
            text = "コピーしたテキストがここに残ります（1時間）"
            textSize = 14f
            setTextColor(theme.hintText)
            gravity = Gravity.CENTER
            visibility = View.GONE
        }
        addView(emptyLabel, LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
    }

    fun show(entries: List<ClipboardHistory.Entry>) {
        adapter.entries = entries
        adapter.notifyDataSetChanged()
        val empty = entries.isEmpty()
        list.visibility = if (empty) View.GONE else View.VISIBLE
        emptyLabel.visibility = if (empty) View.VISIBLE else View.GONE
    }

    private fun headerButton(label: String, description: String, action: () -> Unit): TextView =
        TextView(context).apply {
            text = label
            textSize = 15f
            setTextColor(theme.text)
            gravity = Gravity.CENTER
            isClickable = true
            contentDescription = description
            setOnClickListener {
                if (hapticEnabled) performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                action()
            }
        }

    private fun dp(value: Float): Int =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value, resources.displayMetrics).toInt()

    private inner class HistoryAdapter : BaseAdapter() {
        var entries: List<ClipboardHistory.Entry> = emptyList()

        override fun getCount(): Int = entries.size
        override fun getItem(position: Int): ClipboardHistory.Entry = entries[position]
        override fun getItemId(position: Int): Long = position.toLong()

        override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
            val row = (convertView as? LinearLayout) ?: buildRow()
            val entry = entries[position]
            val text = row.getChildAt(0) as TextView
            val pin = row.getChildAt(1) as TextView
            val delete = row.getChildAt(2) as TextView
            text.text = entry.text
            text.contentDescription = entry.text
            pin.alpha = if (entry.pinned) 1f else 0.3f
            pin.contentDescription = if (entry.pinned) "ピン留めを外す" else "ピン留め"
            pin.setOnClickListener {
                if (hapticEnabled) performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                onTogglePin?.invoke(entry.text)
            }
            delete.setOnClickListener {
                if (hapticEnabled) performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                onDelete?.invoke(entry.text)
            }
            return row
        }

        private fun buildRow(): LinearLayout {
            val row = LinearLayout(context).apply {
                orientation = HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                minimumHeight = dp(52f)
                setPadding(dp(16f), dp(6f), dp(4f), dp(6f))
            }
            row.addView(TextView(context).apply {
                textSize = 15f
                setTextColor(theme.text)
                maxLines = 2
                ellipsize = TextUtils.TruncateAt.END
            }, LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            row.addView(TextView(context).apply {
                text = "📌"
                textSize = 18f
                gravity = Gravity.CENTER
                isClickable = true
            }, LayoutParams(dp(48f), ViewGroup.LayoutParams.MATCH_PARENT))
            row.addView(TextView(context).apply {
                text = "✕"
                textSize = 18f
                setTextColor(theme.hintText)
                gravity = Gravity.CENTER
                isClickable = true
                contentDescription = "削除"
            }, LayoutParams(dp(48f), ViewGroup.LayoutParams.MATCH_PARENT))
            return row
        }
    }
}
