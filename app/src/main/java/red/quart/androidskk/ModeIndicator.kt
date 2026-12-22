package red.quart.androidskk

import android.content.Context
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.CursorAnchorInfo
import android.widget.PopupWindow
import android.widget.TextView

/**
 * 入力モードを切り替えたときに、カーソルの近くにモード名を少しの間だけ表示する。
 * カーソルの位置はアプリから CursorAnchorInfo で受け取る。受け取れないアプリでは表示しない。
 */
class ModeIndicator(private val context: Context) {
    private val density = context.resources.displayMetrics.density
    private val handler = Handler(Looper.getMainLooper())
    private val dismissRunnable = Runnable { popup?.dismiss() }
    private var popup: PopupWindow? = null

    /** カーソル下端の画面上の座標。不明なら null。 */
    private var cursorX = Float.NaN
    private var cursorBottom = Float.NaN

    fun updateCursor(info: CursorAnchorInfo) {
        val x = info.insertionMarkerHorizontal
        val bottom = info.insertionMarkerBottom
        if (x.isNaN() || bottom.isNaN()) {
            cursorX = Float.NaN
            cursorBottom = Float.NaN
            return
        }
        val point = floatArrayOf(x, bottom)
        val matrix = Matrix(info.matrix)
        matrix.mapPoints(point)
        cursorX = point[0]
        cursorBottom = point[1]
    }

    fun clearCursor() {
        cursorX = Float.NaN
        cursorBottom = Float.NaN
        hide()
    }

    /** [anchor] は IME のウィンドウに表示中のビュー。 */
    fun show(anchor: View, label: String) {
        if (cursorX.isNaN() || !anchor.isAttachedToWindow) return
        val window = popup ?: createPopup().also { popup = it }
        (window.contentView as TextView).text = label

        // ポップアップの座標は IME ウィンドウ基準なので、画面座標から変換する
        val origin = IntArray(2)
        anchor.rootView.getLocationOnScreen(origin)
        val x = (cursorX - origin[0]).toInt()
        val y = (cursorBottom - origin[1] + 4 * density).toInt()
        if (window.isShowing) {
            window.update(x, y, -1, -1)
        } else {
            window.showAtLocation(anchor, Gravity.TOP or Gravity.START, x, y)
        }
        handler.removeCallbacks(dismissRunnable)
        handler.postDelayed(dismissRunnable, SHOW_MS)
    }

    fun hide() {
        handler.removeCallbacks(dismissRunnable)
        popup?.dismiss()
    }

    private fun createPopup(): PopupWindow {
        val dark = (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES
        val label = TextView(context).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            setTextColor(if (dark) Color.BLACK else Color.WHITE)
            val h = (8 * density).toInt()
            val v = (3 * density).toInt()
            setPadding(h, v, h, v)
            background = GradientDrawable().apply {
                cornerRadius = 6 * density
                setColor(if (dark) Color.argb(0xE0, 0xEE, 0xEE, 0xEE) else Color.argb(0xE0, 0x33, 0x33, 0x33))
            }
        }
        return PopupWindow(
            label,
            ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
            false,
        ).apply {
            isTouchable = false
            isClippingEnabled = false
        }
    }

    companion object {
        private const val SHOW_MS = 1200L
    }
}
