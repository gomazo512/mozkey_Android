package org.mozkey.inputmethod.keyboard

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.view.MotionEvent
import android.view.View
import org.mozkey.inputmethod.settings.SizeAdjust

/**
 * The size-adjust bar shown above the candidate bar while size-adjust
 * mode is on (approved mock, ATOK's 高さ調節バー equivalent):
 *
 *   [▦ 分割 ON/OFF] [◀ 中央幅/幅 ▶] [━━ 高さ] [完了]
 *
 * Drag the center handle up/down for the keyboard height, drag the
 * width handle left/right for the width (the split layout's central
 * blank when split, the dock width when docked to a side). The 分割
 * button toggles the split (tablet) layout from the keyboard, and
 * 完了 leaves adjust mode. Sizes are saved per screen automatically
 * when a drag ends; there is no separate save step.
 *
 * The bar only reports drags; the service owns the values, applies
 * them live while dragging, and saves them when the finger lifts.
 */
class SizeAdjustBarView(context: Context) : View(context) {

    interface Listener {
        fun onDragStart(handle: SizeAdjust.Handle)
        /** Cumulative movement from the drag start, in pixels. */
        fun onDrag(handle: SizeAdjust.Handle, dxPx: Float, dyPx: Float)
        fun onDragEnd(handle: SizeAdjust.Handle)
        fun onToggleSplit()
        fun onClose()
    }

    var listener: Listener? = null

    /** Current values, e.g. "高さ 110%・幅 75%". Set by the service. */
    var valueText: String = ""
        set(value) {
            if (field != value) {
                field = value
                invalidate()
            }
        }

    /** Split (tablet) layout setting, for the 分割 button label. */
    var splitOn: Boolean = true
        set(value) {
            if (field != value) {
                field = value
                invalidate()
            }
        }

    /**
     * Width handle label: "◀ 中央幅 ▶" while split (the central blank),
     * "◀ 幅 ▶" otherwise (the dock width).
     */
    var widthLabel: String = "◀ 幅 ▶"
        set(value) {
            if (field != value) {
                field = value
                invalidate()
            }
        }

    /**
     * False while a QWERTY mode is shown non-split: QWERTY is always
     * full width, so the dock-width handle is greyed and inert (the
     * split central-width handle stays enabled).
     */
    var widthEnabled: Boolean = true
        set(value) {
            if (field != value) {
                field = value
                invalidate()
            }
        }

    private val theme = Theme.from(context)
    private val density = resources.displayMetrics.density

    private fun dp(value: Float): Float = value * density

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
    }

    private enum class Target { SPLIT, WIDTH, CENTER, DONE, NONE }

    private var activeTarget = Target.NONE
    // Drag origin in raw screen coordinates: the bar itself moves as
    // the keyboard height/width changes, so view-relative coordinates
    // would feed the movement back into the drag amount and make the
    // height oscillate (ブルブル) under a still finger.
    private var downRawX = 0f
    private var downRawY = 0f
    private var dragging = false

    init {
        contentDescription =
            "サイズ調整バー: 中央を上下で高さ、幅ハンドルを左右で幅を調整。完了で終了"
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        setMeasuredDimension(
            MeasureSpec.getSize(widthMeasureSpec),
            dp(BAR_HEIGHT_DP).toInt(),
        )
    }

    // Zone boundaries in px, left to right: split button, width
    // handle, center height handle, done button.
    private fun splitZoneEnd(): Float = dp(SPLIT_ZONE_DP)
    private fun widthZoneEnd(): Float = splitZoneEnd() + dp(WIDTH_ZONE_DP)
    private fun doneZoneStart(): Float = width - dp(DONE_ZONE_DP)
    private fun centerZoneStart(): Float = widthZoneEnd()
    private fun centerZoneEnd(): Float = doneZoneStart()

    private fun targetAt(x: Float): Target = when {
        x < splitZoneEnd() -> Target.SPLIT
        x < widthZoneEnd() -> Target.WIDTH
        x >= doneZoneStart() -> Target.DONE
        x in centerZoneStart()..centerZoneEnd() -> Target.CENTER
        else -> Target.NONE
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                activeTarget = targetAt(event.x)
                if (activeTarget == Target.WIDTH && !widthEnabled) {
                    activeTarget = Target.NONE
                }
                downRawX = event.rawX
                downRawY = event.rawY
                dragging = false
                if (activeTarget == Target.NONE) return false
                parent?.requestDisallowInterceptTouchEvent(true)
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                val handle = handleOf(activeTarget) ?: return true
                if (!dragging) {
                    dragging = true
                    listener?.onDragStart(handle)
                }
                listener?.onDrag(handle, event.rawX - downRawX, event.rawY - downRawY)
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                val target = activeTarget
                val wasDragging = dragging
                activeTarget = Target.NONE
                dragging = false
                if (event.actionMasked == MotionEvent.ACTION_UP && !wasDragging) {
                    when (target) {
                        Target.SPLIT -> listener?.onToggleSplit()
                        Target.DONE -> listener?.onClose()
                        else -> Unit
                    }
                }
                handleOf(target)?.let { if (wasDragging) listener?.onDragEnd(it) }
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    private fun handleOf(target: Target): SizeAdjust.Handle? = when (target) {
        // The width handle is a slider: right is wider, left narrower.
        Target.WIDTH -> SizeAdjust.Handle.RIGHT
        Target.CENTER -> SizeAdjust.Handle.CENTER
        else -> null
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val centerY = height / 2f
        paint.style = Paint.Style.FILL
        paint.color = theme.background
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), paint)
        paint.color = theme.divider
        canvas.drawRect(0f, height - dp(1f), width.toFloat(), height.toFloat(), paint)

        textPaint.textAlign = Paint.Align.CENTER

        // Split toggle button (left).
        textPaint.color = if (splitOn) theme.accent else theme.hintText
        textPaint.textSize = dp(13f)
        canvas.drawText(
            if (splitOn) "▦ 分割 ON" else "▦ 分割 OFF",
            splitZoneEnd() / 2, centerY + dp(4.5f), textPaint,
        )

        // Width handle: ◀ 中央幅 ▶ (split) / ◀ 幅 ▶ (docked).
        textPaint.color = if (widthEnabled) theme.accent else theme.hintText
        textPaint.textSize = dp(13f)
        canvas.drawText(
            widthLabel,
            (splitZoneEnd() + widthZoneEnd()) / 2, centerY + dp(4.5f), textPaint,
        )

        // Center height handle: a horizontal bar, with the current
        // values in small text under it.
        val centerX = (centerZoneStart() + centerZoneEnd()) / 2
        paint.color = theme.accent
        val halfBar = dp(22f)
        canvas.drawRoundRect(
            centerX - halfBar, centerY - dp(9f),
            centerX + halfBar, centerY - dp(4f),
            dp(2.5f), dp(2.5f), paint,
        )
        textPaint.color = theme.hintText
        textPaint.textSize = dp(10.5f)
        canvas.drawText(valueText, centerX, centerY + dp(13f), textPaint)

        // Done button (right): leaves adjust mode; sizes are already
        // saved per screen at each drag end.
        textPaint.color = theme.accent
        textPaint.textSize = dp(14f)
        canvas.drawText("完了", (doneZoneStart() + width) / 2, centerY + dp(5f), textPaint)
    }

    companion object {
        const val BAR_HEIGHT_DP = 42f
        private const val SPLIT_ZONE_DP = 92f
        private const val WIDTH_ZONE_DP = 104f
        private const val DONE_ZONE_DP = 64f
    }
}
