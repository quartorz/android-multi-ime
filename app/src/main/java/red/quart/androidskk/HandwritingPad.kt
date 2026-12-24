package red.quart.androidskk

import android.annotation.SuppressLint
import android.content.Context
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView

/** [writingLabel] は、書いた字があるときの表示。 */
enum class PadKey(val label: String, val writingLabel: String = label) {
    UNDO("1画戻す"), BACKSPACE("⌫"),
    SPACE("スペース", "次候補"), ENTER("⏎", "確定"),
    METHOD("方式"), KEYBOARD("キーボード"),
}

/** 手書き欄と、その横のキー。 */
@SuppressLint("ViewConstructor")
class HandwritingPad(
    context: Context,
    /** 1 画を書き始めるとき。 */
    private val onStrokeStart: () -> Unit,
    /** 1 画を書き終えたとき。 */
    private val onStrokeEnd: () -> Unit,
    private val onKey: (PadKey) -> Unit,
    private val onMessageClick: () -> Unit,
) : LinearLayout(context) {

    private val density = resources.displayMetrics.density
    private val dark = (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
        Configuration.UI_MODE_NIGHT_YES
    private val inkColor = if (dark) Color.rgb(0xEE, 0xEE, 0xEE) else Color.rgb(0x22, 0x22, 0x22)
    private val keyColor = if (dark) Color.rgb(0x2A, 0x2A, 0x2A) else Color.rgb(0xBC, 0xC2, 0xCB)
    private val pressedKeyColor = if (dark) Color.rgb(0x5A, 0x5A, 0x5A) else Color.rgb(0x9C, 0xA6, 0xB4)

    private val inkView = InkView()
    private val messageView = TextView(context).apply {
        gravity = Gravity.CENTER
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
        setTextColor(inkColor)
        visibility = GONE
        setOnClickListener { onMessageClick() }
    }
    private val keys = LinearLayout(context).apply { orientation = VERTICAL }

    val strokes: List<List<InkPoint>> get() = inkView.strokes
    val inkWidth get() = inkView.width.toFloat()
    val inkHeight get() = inkView.height.toFloat()

    /** 書けないときに、手書き欄の代わりに表示する文。書けるなら null。 */
    var message: String? = null
        set(value) {
            field = value
            messageView.text = value
            messageView.visibility = if (value == null) GONE else VISIBLE
        }

    private val keyViews = mutableListOf<KeyView>()

    /** キーの表示を、書いた字があるときのものにするか。 */
    var writing = false
        set(value) {
            if (field == value) return
            field = value
            for (view in keyViews) view.updateLabel()
        }

    init {
        orientation = HORIZONTAL
        setBackgroundColor(if (dark) Color.rgb(0x18, 0x18, 0x18) else Color.rgb(0xD8, 0xDB, 0xE0))
        val area = FrameLayout(context).apply {
            background = rounded(if (dark) Color.rgb(0x30, 0x30, 0x30) else Color.WHITE)
            addView(inkView)
            addView(messageView)
        }
        addView(area, LayoutParams(0, LayoutParams.MATCH_PARENT, 1f).margins(4))
        for (row in PadKey.entries.chunked(2)) {
            val rowView = LinearLayout(context)
            for (key in row) {
                val view = KeyView(key)
                keyViews += view
                rowView.addView(view, LayoutParams(0, LayoutParams.MATCH_PARENT, 1f).margins(2))
            }
            keys.addView(rowView, LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f))
        }
        addView(keys, LayoutParams(0, LayoutParams.MATCH_PARENT))
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        keys.layoutParams.width =
            minOf(KEYS_WIDTH_DP * density, MeasureSpec.getSize(widthMeasureSpec) * KEYS_MAX_RATIO).toInt()
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
    }

    fun clear() = inkView.clear()
    fun undo() = inkView.undo()

    private fun LayoutParams.margins(dp: Int) = apply {
        val size = (dp * density).toInt()
        setMargins(size, size, size, size)
    }

    private fun rounded(color: Int) = GradientDrawable().apply {
        cornerRadius = 6 * density
        setColor(color)
    }

    @SuppressLint("ViewConstructor")
    private inner class KeyView(private val key: PadKey) : TextView(context) {
        private val repeat = object : Runnable {
            override fun run() {
                onKey(key)
                postDelayed(this, REPEAT_MS)
            }
        }

        init {
            gravity = Gravity.CENTER
            maxLines = 1
            setTextColor(inkColor)
            background = rounded(keyColor)
            updateLabel()
        }

        fun updateLabel() {
            val label = if (writing) key.writingLabel else key.label
            setAutoSizeTextTypeUniformWithConfiguration(8, if (label.length == 1) 22 else 14, 1, TypedValue.COMPLEX_UNIT_SP)
            text = label
        }

        @SuppressLint("ClickableViewAccessibility")
        override fun onTouchEvent(event: MotionEvent): Boolean {
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                    background = rounded(pressedKeyColor)
                    if (key == PadKey.BACKSPACE) {
                        // 書いた字を消したときは、続けて入力済みの文字を消さない。
                        val repeats = strokes.isEmpty()
                        onKey(key)
                        if (repeats) postDelayed(repeat, REPEAT_START_MS)
                    }
                }
                MotionEvent.ACTION_UP -> {
                    release()
                    val inside = event.x in 0f..width.toFloat() && event.y in 0f..height.toFloat()
                    if (key != PadKey.BACKSPACE && inside) onKey(key)
                }
                MotionEvent.ACTION_CANCEL -> release()
            }
            return true
        }

        override fun onDetachedFromWindow() {
            release()
            super.onDetachedFromWindow()
        }

        private fun release() {
            removeCallbacks(repeat)
            background = rounded(keyColor)
        }
    }

    private inner class InkView : View(context) {
        val strokes = mutableListOf<MutableList<InkPoint>>()
        private val paths = mutableListOf<Path>()
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = inkColor
            style = Paint.Style.STROKE
            strokeWidth = 3.5f * density
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        private var activePointer = MotionEvent.INVALID_POINTER_ID

        fun clear() {
            strokes.clear()
            paths.clear()
            activePointer = MotionEvent.INVALID_POINTER_ID
            invalidate()
        }

        fun undo() {
            strokes.removeLastOrNull()
            paths.removeLastOrNull()
            invalidate()
        }

        override fun onDraw(canvas: Canvas) {
            for (path in paths) canvas.drawPath(path, paint)
        }

        @SuppressLint("ClickableViewAccessibility")
        override fun onTouchEvent(event: MotionEvent): Boolean {
            if (message != null) return false
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    onStrokeStart()
                    activePointer = event.getPointerId(0)
                    strokes += mutableListOf<InkPoint>()
                    paths += Path().apply { moveTo(event.x, event.y) }
                    addPoint(event.x, event.y, event.eventTime)
                }
                MotionEvent.ACTION_MOVE -> {
                    val i = event.findPointerIndex(activePointer)
                    if (i >= 0) {
                        for (h in 0 until event.historySize) {
                            addPoint(event.getHistoricalX(i, h), event.getHistoricalY(i, h), event.getHistoricalEventTime(h))
                        }
                        addPoint(event.getX(i), event.getY(i), event.eventTime)
                    }
                }
                MotionEvent.ACTION_POINTER_UP ->
                    if (event.getPointerId(event.actionIndex) == activePointer) endStroke()
                MotionEvent.ACTION_UP -> endStroke()
                MotionEvent.ACTION_CANCEL -> if (activePointer != MotionEvent.INVALID_POINTER_ID) {
                    undo()
                    endStroke()
                }
            }
            return true
        }

        private fun addPoint(x: Float, y: Float, time: Long) {
            strokes.last() += InkPoint(x, y, time)
            paths.last().lineTo(x, y)
            invalidate()
        }

        private fun endStroke() {
            if (activePointer == MotionEvent.INVALID_POINTER_ID) return
            activePointer = MotionEvent.INVALID_POINTER_ID
            onStrokeEnd()
        }
    }

    companion object {
        private const val KEYS_WIDTH_DP = 220
        private const val KEYS_MAX_RATIO = 0.35f
        private const val REPEAT_START_MS = 400L
        private const val REPEAT_MS = 50L
    }
}
