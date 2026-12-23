package red.quart.androidskk

import android.annotation.SuppressLint
import android.content.Context
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.os.Build
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets

/**
 * 画面キーボードの入れ物。
 * 固定のときはキーボードだけを画面の下に置く。
 * 浮かせるときは画面全体に広がり、帯とキーボードをまとめて好きな位置に置く。
 */
@SuppressLint("ViewConstructor")
class KeyboardContainer(
    context: Context,
    private val keyboard: SoftKeyboardView,
    private val handwritingPad: View,
    val bar: StripBar,
    private val settings: KeyboardSettings,
) : ViewGroup(context) {

    private val density = resources.displayMetrics.density
    private val dark = (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
        Configuration.UI_MODE_NIGHT_YES
    private val borderPaint = Paint().apply {
        style = Paint.Style.STROKE
        strokeWidth = density
        color = if (dark) Color.rgb(0x66, 0x66, 0x66) else Color.rgb(0x99, 0x99, 0x99)
    }
    private val topHandle = Handle(resizable = false)
    private val bottomHandle = Handle(resizable = true)

    private var navigationBarHeight = 0

    /** ドラッグ中の位置と大きさ。 */
    private var dragged: KeyboardSettings.Placement? = null

    /** 浮かせたキーボードの範囲。 */
    val panel = Rect()

    /** キーボードの代わりに手書き欄を表示するか。 */
    var showHandwriting = false
        set(value) {
            field = value
            keyboard.visibility = if (value) INVISIBLE else VISIBLE
            handwritingPad.visibility = if (value) VISIBLE else INVISIBLE
        }

    var floating = false
        set(value) {
            field = value
            keyboard.floating = value
            for (view in listOf(topHandle, bar, bottomHandle)) view.visibility = if (value) VISIBLE else GONE
            requestLayout()
            invalidate()
        }

    init {
        setWillNotDraw(false)
        addView(topHandle)
        addView(bar)
        addView(keyboard)
        addView(handwritingPad)
        addView(bottomHandle)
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
        floating = settings.floating
        showHandwriting = false
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val width = MeasureSpec.getSize(widthMeasureSpec)
        if (!floating) {
            keyboard.measure(exactly(width), MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED))
            measureHandwritingPad(navigationBarHeight)
            setMeasuredDimension(width, keyboard.measuredHeight)
            return
        }
        val height = if (MeasureSpec.getMode(heightMeasureSpec) == MeasureSpec.UNSPECIFIED) {
            resources.displayMetrics.heightPixels
        } else {
            MeasureSpec.getSize(heightMeasureSpec)
        }
        setMeasuredDimension(width, height)
        val placement = placementFor(width, height)
        val panelWidth = px(placement.width)
        topHandle.measure(exactly(panelWidth), exactly(px(HANDLE_DP)))
        bar.measure(exactly(panelWidth), exactly(px(BAR_DP)))
        keyboard.measure(exactly(panelWidth), exactly(px(placement.keysHeight)))
        measureHandwritingPad(0)
        bottomHandle.measure(exactly(panelWidth), exactly(px(HANDLE_DP)))
        val x = px(placement.x)
        val y = px(placement.y)
        panel.set(x, y, x + panelWidth, y + px(placement.keysHeight) + px(BAR_DP) + 2 * px(HANDLE_DP))
    }

    /** 手書き欄はキーボードと同じ大きさにする。 */
    private fun measureHandwritingPad(bottomPadding: Int) {
        handwritingPad.setPadding(0, 0, 0, bottomPadding)
        handwritingPad.measure(exactly(keyboard.measuredWidth), exactly(keyboard.measuredHeight))
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        if (!floating) {
            keyboard.layout(0, 0, r - l, b - t)
            handwritingPad.layout(0, 0, r - l, b - t)
            return
        }
        var y = panel.top
        for (view in listOf(topHandle, bar, keyboard, bottomHandle)) {
            view.layout(panel.left, y, panel.right, y + view.measuredHeight)
            y += view.measuredHeight
        }
        handwritingPad.layout(keyboard.left, keyboard.top, keyboard.right, keyboard.bottom)
    }

    override fun dispatchDraw(canvas: Canvas) {
        super.dispatchDraw(canvas)
        if (floating) canvas.drawRect(panel, borderPaint)
    }

    /** 画面に収まる位置と大きさ。 */
    private fun placementFor(width: Int, height: Int): KeyboardSettings.Placement {
        val availableWidth = width / density
        val availableHeight = (height - navigationBarHeight) / density
        val chrome = BAR_DP + 2 * HANDLE_DP
        val placement = dragged ?: settings.placement(width > height)
        val panelWidth = (placement?.width ?: DEFAULT_WIDTH_DP).atMost(availableWidth, MIN_WIDTH_DP)
        val keysHeight = (placement?.keysHeight ?: DEFAULT_KEYS_HEIGHT_DP)
            .atMost(availableHeight - chrome, MIN_KEYS_HEIGHT_DP)
        val maxX = maxOf(0f, availableWidth - panelWidth)
        val maxY = maxOf(0f, availableHeight - chrome - keysHeight)
        return KeyboardSettings.Placement(
            x = (placement?.x ?: (maxX / 2)).coerceIn(0f, maxX),
            y = (placement?.y ?: (maxY - DEFAULT_MARGIN_DP)).coerceIn(0f, maxY),
            width = panelWidth,
            keysHeight = keysHeight,
        )
    }

    private fun Float.atMost(limit: Float, minimum: Float) = coerceIn(minOf(minimum, limit), maxOf(1f, limit))

    private fun exactly(size: Int) = MeasureSpec.makeMeasureSpec(size, MeasureSpec.EXACTLY)

    private fun px(dp: Float) = (dp * density).toInt()

    /** ドラッグで動かすためのつまみ。[resizable] なら右端で大きさを変えられる。 */
    @SuppressLint("ViewConstructor")
    private inner class Handle(private val resizable: Boolean) : View(context) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (dark) Color.rgb(0x99, 0x99, 0x99) else Color.rgb(0x77, 0x77, 0x77)
            strokeWidth = 2 * density
            strokeCap = Paint.Cap.ROUND
        }
        private var resizing = false
        private var downX = 0f
        private var downY = 0f
        private lateinit var start: KeyboardSettings.Placement

        init {
            setBackgroundColor(if (dark) Color.rgb(0x22, 0x22, 0x22) else Color.rgb(0xE4, 0xE6, 0xEA))
            contentDescription = if (resizable) "キーボードの大きさを変える" else "キーボードを動かす"
        }

        override fun onDraw(canvas: Canvas) {
            if (resizable) {
                val right = width - 5 * density
                val bottom = height - 5 * density
                for (length in listOf(14, 8)) {
                    canvas.drawLine(right - length * density, bottom, right, bottom - length * density, paint)
                }
            } else {
                val y = height / 2f
                canvas.drawLine(width / 2f - 20 * density, y, width / 2f + 20 * density, y, paint)
            }
        }

        @SuppressLint("ClickableViewAccessibility")
        override fun onTouchEvent(event: MotionEvent): Boolean {
            val container = this@KeyboardContainer
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    resizing = resizable && event.x > width - RESIZE_WIDTH_DP * density
                    downX = event.rawX
                    downY = event.rawY
                    start = placementFor(container.width, container.height)
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (event.rawX - downX) / density
                    val dy = (event.rawY - downY) / density
                    dragged = if (resizing) {
                        start.copy(
                            width = (start.width + dx).atMost(container.width / density - start.x, MIN_WIDTH_DP),
                            keysHeight = (start.keysHeight + dy).atMost(
                                (container.height - navigationBarHeight) / density - start.y - BAR_DP - 2 * HANDLE_DP,
                                MIN_KEYS_HEIGHT_DP,
                            ),
                        )
                    } else {
                        start.copy(x = start.x + dx, y = start.y + dy)
                    }
                    container.requestLayout()
                    container.invalidate()
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    if (dragged != null) {
                        settings.setPlacement(
                            container.width > container.height,
                            placementFor(container.width, container.height),
                        )
                        dragged = null
                    }
                }
            }
            return true
        }
    }

    companion object {
        private const val HANDLE_DP = 24f
        private const val BAR_DP = StripBar.HEIGHT_DP.toFloat()
        private const val RESIZE_WIDTH_DP = 64
        private const val MIN_WIDTH_DP = 360f
        private const val MIN_KEYS_HEIGHT_DP = 160f
        private const val DEFAULT_WIDTH_DP = 680f
        private const val DEFAULT_KEYS_HEIGHT_DP = 230f
        private const val DEFAULT_MARGIN_DP = 24f
    }
}
