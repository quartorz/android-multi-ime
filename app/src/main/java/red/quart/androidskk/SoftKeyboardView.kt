package red.quart.androidskk

import android.annotation.SuppressLint
import android.content.Context
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewTreeObserver
import android.view.WindowInsets
import red.quart.androidskk.core.SoftKey
import red.quart.androidskk.core.SoftKeyLabel
import red.quart.androidskk.core.SoftKeyLabels
import red.quart.androidskk.core.SoftKeyLayout
import red.quart.androidskk.core.SoftKeyType
import kotlin.math.abs

/**
 * 画面キーボード。
 * 文字のキーは上にフリックすると Shift 付きになる。
 */
@SuppressLint("ViewConstructor")
class SoftKeyboardView(
    context: Context,
    private val onKey: (key: SoftKey, shift: Boolean, ctrl: Boolean) -> Unit,
    private val onLongPress: (key: SoftKey) -> Unit,
) : View(context) {

    private enum class ShiftState { OFF, ONCE, LOCKED }

    private class PlacedKey(val key: SoftKey, val rect: RectF)

    private class Touch(val placed: PlacedKey, val downX: Float, val downY: Float) {
        var flicked = false

        /** すでに入力を送ったか。 */
        var done = false
        var repeat: Runnable? = null
    }

    private val density = resources.displayMetrics.density
    private val dark = (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
        Configuration.UI_MODE_NIGHT_YES
    private val backgroundColor = if (dark) Color.rgb(0x18, 0x18, 0x18) else Color.rgb(0xD8, 0xDB, 0xE0)
    private val charKeyColor = if (dark) Color.rgb(0x3A, 0x3A, 0x3A) else Color.WHITE
    private val functionKeyColor = if (dark) Color.rgb(0x2A, 0x2A, 0x2A) else Color.rgb(0xBC, 0xC2, 0xCB)
    private val pressedKeyColor = if (dark) Color.rgb(0x5A, 0x5A, 0x5A) else Color.rgb(0x9C, 0xA6, 0xB4)
    private val activeKeyColor = if (dark) Color.rgb(0x44, 0x66, 0xAA) else Color.rgb(0x8A, 0xB0, 0xF0)
    private val textColor = if (dark) Color.rgb(0xEE, 0xEE, 0xEE) else Color.rgb(0x22, 0x22, 0x22)
    private val subTextColor = if (dark) Color.rgb(0xAA, 0xAA, 0xAA) else Color.rgb(0x66, 0x66, 0x66)

    private val keyPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }

    private val handler = Handler(Looper.getMainLooper())
    private val touches = HashMap<Int, Touch>()

    private var labels = SoftKeyLabels.LATIN
    private var numberField = false
    private var numberLayout = false
    private var usLayout = false
    private var layout = SoftKeyLayout.STANDARD
    private var placedKeys: List<PlacedKey> = emptyList()

    private var shiftState = ShiftState.OFF
    private var shiftTapTime = 0L

    /** Shift・Ctrl を押したまま、ほかのキーを打ったか。 */
    private var shiftChorded = false
    private var ctrlChorded = false
    private var ctrlOnce = false

    private var navigationBarHeight = 0

    /** 画面の下に固定せず、親が決めた大きさで表示するか。 */
    var floating = false
        set(value) {
            if (field == value) return
            field = value
            releaseAll()
            requestLayout()
        }

    private val bottomPadding get() = if (floating) 0 else navigationBarHeight

    private var kanaLabel = ""

    /** 画面上の位置が変わると、ナビゲーションバーとの重なりも変わる。 */
    private val location = IntArray(2)
    private val preDrawListener = ViewTreeObserver.OnPreDrawListener {
        val y = location[1]
        getLocationOnScreen(location)
        if (location[1] != y) requestApplyInsets()
        true
    }

    private val shiftActive get() = shiftState != ShiftState.OFF || isHeld(SoftKeyType.SHIFT)
    private val ctrlActive get() = ctrlOnce || isHeld(SoftKeyType.CTRL)

    init {
        setBackgroundColor(backgroundColor)
        setOnApplyWindowInsetsListener { _, insets ->
            val bottom = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                insets.getInsets(WindowInsets.Type.navigationBars()).bottom
            } else {
                @Suppress("DEPRECATION")
                insets.systemWindowInsetBottom
            }
            if (bottom != navigationBarHeight) {
                navigationBarHeight = bottom
                requestLayout()
            }
            insets
        }
    }

    /** 入力方式と欄に合わせて表示を変える。 */
    fun update(labels: SoftKeyLabels, numberField: Boolean, kanaLabel: String, usLayout: Boolean) {
        if (kanaLabel != this.kanaLabel) {
            this.kanaLabel = kanaLabel
            invalidate()
        }
        if (labels == this.labels && numberField == this.numberField && usLayout == this.usLayout) return
        this.labels = labels
        this.usLayout = usLayout
        if (numberField != this.numberField) {
            this.numberField = numberField
            numberLayout = numberField
        }
        applyLayout()
    }

    /** 新しい欄に移ったとき、押しかけの状態を捨てる。 */
    fun startField() {
        releaseAll()
        shiftState = ShiftState.OFF
        ctrlOnce = false
        numberLayout = numberField
        applyLayout()
    }

    private fun applyLayout() {
        val newLayout = when {
            numberLayout -> SoftKeyLayout.NUMBER
            numberField -> if (usLayout) SoftKeyLayout.US_IN_NUMBER_FIELD else SoftKeyLayout.STANDARD_IN_NUMBER_FIELD
            usLayout -> SoftKeyLayout.US
            labels == SoftKeyLabels.ARABIC -> SoftKeyLayout.ARABIC
            else -> SoftKeyLayout.STANDARD
        }
        if (newLayout !== layout) {
            releaseAll()
            layout = newLayout
            placeKeys()
        }
        invalidate()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        viewTreeObserver.addOnPreDrawListener(preDrawListener)
        requestApplyInsets()
    }

    override fun onDetachedFromWindow() {
        releaseAll()
        viewTreeObserver.removeOnPreDrawListener(preDrawListener)
        super.onDetachedFromWindow()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        if (MeasureSpec.getMode(heightMeasureSpec) == MeasureSpec.EXACTLY) {
            setMeasuredDimension(MeasureSpec.getSize(widthMeasureSpec), MeasureSpec.getSize(heightMeasureSpec))
            return
        }
        val rowHeight = minOf(ROW_HEIGHT_DP * density, resources.displayMetrics.heightPixels * MAX_HEIGHT_RATIO / ROWS)
        setMeasuredDimension(
            MeasureSpec.getSize(widthMeasureSpec),
            (rowHeight * ROWS + 2 * PADDING_DP * density).toInt() + bottomPadding,
        )
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        releaseAll()
        placeKeys()
    }

    private fun placeKeys() {
        val padding = PADDING_DP * density
        val rowHeight = (height - bottomPadding - 2 * padding) / ROWS
        val available = width - 2 * padding
        val keyboardWidth = if (layout === SoftKeyLayout.NUMBER) {
            minOf(available, NUMBER_WIDTH_DP * density)
        } else {
            available
        }
        val left = (width - keyboardWidth) / 2
        val unit = keyboardWidth / layout.columns
        placedKeys = layout.rows.flatMapIndexed { i, row ->
            var x = left
            val top = padding + i * rowHeight
            row.map { key ->
                val rect = RectF(x, top, x + key.width * unit, top + key.rows * rowHeight)
                x = rect.right
                PlacedKey(key, rect)
            }
        }
    }

    // ---- 描画 ----

    override fun onDraw(canvas: Canvas) {
        val gap = GAP_DP * density
        val radius = 6 * density
        for (placed in placedKeys) {
            val key = placed.key
            val touch = touches.values.firstOrNull { it.placed === placed && !it.done }
            keyPaint.color = when {
                key.type == SoftKeyType.SHIFT && shiftActive -> activeKeyColor
                key.type == SoftKeyType.CTRL && ctrlActive -> activeKeyColor
                touch != null -> pressedKeyColor
                key.char != null -> charKeyColor
                else -> functionKeyColor
            }
            val r = placed.rect
            canvas.drawRoundRect(r.left + gap, r.top + gap, r.right - gap, r.bottom - gap, radius, radius, keyPaint)
            drawLabel(canvas, r, key, labelOf(key, touch?.flicked == true))
        }
    }

    private fun labelOf(key: SoftKey, flicked: Boolean): SoftKeyLabel = when (key.type) {
        SoftKeyType.CHAR -> (if (numberField) SoftKeyLabels.LATIN else labels).of(key, shiftActive || flicked)
        SoftKeyType.SPACE -> SoftKeyLabel("")
        SoftKeyType.SHIFT -> SoftKeyLabel(if (shiftState == ShiftState.LOCKED) "⇪ Shift" else "Shift")
        SoftKeyType.CTRL -> SoftKeyLabel("Ctrl")
        SoftKeyType.ESCAPE -> SoftKeyLabel("Esc")
        SoftKeyType.BACKSPACE -> SoftKeyLabel("⌫")
        SoftKeyType.ENTER -> SoftKeyLabel("⏎")
        SoftKeyType.LEFT -> SoftKeyLabel("←")
        SoftKeyType.RIGHT -> SoftKeyLabel("→")
        SoftKeyType.METHOD -> SoftKeyLabel("方式")
        SoftKeyType.KANA -> SoftKeyLabel(kanaLabel)
        SoftKeyType.NUMBER_TOGGLE -> SoftKeyLabel(if (numberLayout) "記号" else "123")
        SoftKeyType.HIDE -> SoftKeyLabel("閉じる")
    }

    private fun drawLabel(canvas: Canvas, rect: RectF, key: SoftKey, label: SoftKeyLabel) {
        val scale = minOf(
            1f,
            rect.height() / key.rows / (ROW_HEIGHT_DP * density),
            rect.width() / key.width / (MIN_UNIT_WIDTH_DP * density),
        )
        textPaint.color = textColor
        val isWord = key.char == null && label.main.length > 1
        textPaint.textSize = (if (isWord) 14 * maxOf(scale, 0.85f) else 22 * scale) * density
        val maxWidth = rect.width() - 4 * GAP_DP * density
        val textWidth = textPaint.measureText(label.main)
        if (textWidth > maxWidth) textPaint.textSize *= maxWidth / textWidth
        val y = rect.centerY() - (textPaint.ascent() + textPaint.descent()) / 2
        canvas.drawText(label.main, rect.centerX(), y, textPaint)
        if (label.sub.isNotEmpty()) {
            textPaint.color = subTextColor
            textPaint.textSize = 15 * density * scale
            canvas.drawText(label.sub, rect.right - 14 * density * scale, rect.top + 18 * density * scale, textPaint)
        }
    }

    // ---- タッチ ----

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        val i = event.actionIndex
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                // 前のキーを離す前に次のキーを押したときは、前のキーを先に入力する
                touches.values.toList().forEach { finish(it) }
                press(event.getPointerId(i), event.getX(i), event.getY(i))
            }
            MotionEvent.ACTION_MOVE -> for (p in 0 until event.pointerCount) {
                touches[event.getPointerId(p)]?.let { updateFlick(it, event.getX(p), event.getY(p)) }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> {
                val id = event.getPointerId(i)
                touches[id]?.let {
                    updateFlick(it, event.getX(i), event.getY(i))
                    finish(it)
                    touches.remove(id)
                    release(it.placed.key)
                }
            }
            MotionEvent.ACTION_CANCEL -> releaseAll()
        }
        invalidate()
        return true
    }

    private fun press(pointerId: Int, x: Float, y: Float) {
        val placed = placedKeys.firstOrNull { it.rect.contains(x, y) } ?: return
        performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
        val touch = Touch(placed, x, y)
        touches[pointerId] = touch
        when (placed.key.type) {
            SoftKeyType.SHIFT -> {
                touch.done = true
                shiftChorded = false
            }
            SoftKeyType.CTRL -> {
                touch.done = true
                ctrlChorded = false
            }
            SoftKeyType.BACKSPACE, SoftKeyType.LEFT, SoftKeyType.RIGHT -> {
                touch.done = true
                send(placed.key, flicked = false)
                schedule(touch, REPEAT_START_MS) { repeat(touch) }
            }
            SoftKeyType.METHOD -> schedule(touch, LONG_PRESS_MS) {
                touch.done = true
                performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                invalidate()
                onLongPress(placed.key)
            }
            else -> {}
        }
    }

    private fun schedule(touch: Touch, delay: Long, action: () -> Unit) {
        val runnable = Runnable(action)
        touch.repeat = runnable
        handler.postDelayed(runnable, delay)
    }

    private fun repeat(touch: Touch) {
        onKey(touch.placed.key, false, false)
        // 入力の結果、配列が変わって指が離れた扱いになっていることがある
        if (touches.containsValue(touch)) schedule(touch, REPEAT_MS) { repeat(touch) }
    }

    private fun updateFlick(touch: Touch, x: Float, y: Float) {
        if (touch.done || touch.placed.key.type != SoftKeyType.CHAR) return
        val up = touch.downY - y
        touch.flicked = up > FLICK_DP * density && up > abs(x - touch.downX)
    }

    private fun finish(touch: Touch) {
        cancelTimer(touch)
        if (touch.done) return
        touch.done = true
        send(touch.placed.key, touch.flicked)
    }

    private fun send(key: SoftKey, flicked: Boolean) {
        if (key.type == SoftKeyType.NUMBER_TOGGLE) {
            numberLayout = !numberLayout
            applyLayout()
            return
        }
        val shift = shiftActive || flicked
        val ctrl = ctrlActive
        shiftChorded = true
        ctrlChorded = true
        if (shiftState == ShiftState.ONCE) shiftState = ShiftState.OFF
        ctrlOnce = false
        onKey(key, shift, ctrl)
    }

    /** Shift・Ctrl は、単独で押して離したときに次の 1 打への指定になる。 */
    private fun release(key: SoftKey) {
        when (key.type) {
            SoftKeyType.SHIFT -> if (!shiftChorded) {
                val now = SystemClock.uptimeMillis()
                shiftState = when (shiftState) {
                    ShiftState.OFF -> ShiftState.ONCE
                    ShiftState.ONCE ->
                        if (now - shiftTapTime < DOUBLE_TAP_MS) ShiftState.LOCKED else ShiftState.OFF
                    ShiftState.LOCKED -> ShiftState.OFF
                }
                shiftTapTime = now
            }
            SoftKeyType.CTRL -> if (!ctrlChorded) ctrlOnce = !ctrlOnce
            else -> {}
        }
    }

    private fun isHeld(type: SoftKeyType) = touches.values.any { it.placed.key.type == type }

    private fun cancelTimer(touch: Touch) {
        touch.repeat?.let { handler.removeCallbacks(it) }
        touch.repeat = null
    }

    private fun releaseAll() {
        touches.values.forEach { cancelTimer(it) }
        touches.clear()
    }

    companion object {
        private const val ROWS = 5
        private const val ROW_HEIGHT_DP = 54
        private const val MIN_UNIT_WIDTH_DP = 50
        private const val MAX_HEIGHT_RATIO = 0.45f
        private const val PADDING_DP = 4
        private const val GAP_DP = 2.5f
        private const val NUMBER_WIDTH_DP = 480
        private const val FLICK_DP = 20
        private const val REPEAT_START_MS = 400L
        private const val REPEAT_MS = 50L
        private const val LONG_PRESS_MS = 500L
        private const val DOUBLE_TAP_MS = 350L
    }
}
