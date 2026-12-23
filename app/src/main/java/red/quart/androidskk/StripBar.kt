package red.quart.androidskk

import android.annotation.SuppressLint
import android.content.Context
import android.content.res.Configuration
import android.graphics.Color
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout

/** 帯の右端に、画面キーボードを操作するボタンを付けたもの。 */
@SuppressLint("ViewConstructor")
class StripBar(
    context: Context,
    val strip: CandidateStripView,
    onToggleKeyboard: () -> Unit,
    onToggleFloating: () -> Unit,
    onToggleHandwriting: () -> Unit,
) : LinearLayout(context) {
    private val density = resources.displayMetrics.density
    private val dark = (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
        Configuration.UI_MODE_NIGHT_YES
    private val handwritingButton = button(onToggleHandwriting)
    private val floatingButton = button(onToggleFloating)
    private val keyboardButton = button(onToggleKeyboard)

    init {
        orientation = HORIZONTAL
        setBackgroundColor(if (dark) Color.rgb(0x22, 0x22, 0x22) else Color.rgb(0xF4, 0xF4, 0xF4))
        addView(strip, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
        addView(handwritingButton, LayoutParams(dp(48), dp(HEIGHT_DP)))
        addView(floatingButton, LayoutParams(dp(48), dp(HEIGHT_DP)))
        addView(keyboardButton, LayoutParams(dp(48), dp(HEIGHT_DP)))
    }

    /** @param handwriting 手書き欄を選んでいるか。手書きを使えない欄では null。 */
    fun updateButtons(keyboardVisible: Boolean, floating: Boolean, handwriting: Boolean?) {
        val writing = keyboardVisible && handwriting == true
        handwritingButton.visibility = if (handwriting == null) View.GONE else View.VISIBLE
        handwritingButton.setImageResource(if (writing) R.drawable.ic_keyboard_show else R.drawable.ic_handwriting)
        handwritingButton.contentDescription = if (writing) "キーボードに戻る" else "手書き入力"
        keyboardButton.setImageResource(
            if (keyboardVisible) R.drawable.ic_keyboard_hide else R.drawable.ic_keyboard_show,
        )
        keyboardButton.contentDescription = if (keyboardVisible) "画面キーボードを隠す" else "画面キーボードを表示"
        floatingButton.visibility = if (keyboardVisible) View.VISIBLE else View.GONE
        floatingButton.setImageResource(if (floating) R.drawable.ic_keyboard_dock else R.drawable.ic_keyboard_float)
        floatingButton.contentDescription = if (floating) "画面の下に固定" else "浮かせる"
    }

    private fun button(onClick: () -> Unit) = ImageView(context).apply {
        scaleType = ImageView.ScaleType.CENTER
        setColorFilter(if (dark) Color.rgb(0xEE, 0xEE, 0xEE) else Color.rgb(0x44, 0x44, 0x44))
        setOnClickListener { onClick() }
    }

    private fun dp(v: Int) = (v * density).toInt()

    companion object {
        const val HEIGHT_DP = 40
    }
}
