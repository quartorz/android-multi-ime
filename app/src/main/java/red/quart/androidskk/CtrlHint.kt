package red.quart.androidskk

import android.os.Handler
import android.os.Looper
import android.view.KeyEvent
import red.quart.androidskk.core.InputMode
import red.quart.androidskk.core.SkkEngine

/** 物理キーボードの Ctrl だけを押し続けている間、ショートカットの一覧を出すかを決める。 */
class CtrlHint(private val onChanged: () -> Unit) {
    private val handler = Handler(Looper.getMainLooper())
    private val showRunnable = Runnable {
        visible = true
        onChanged()
    }

    var visible = false
        private set

    fun onKeyDown(event: KeyEvent) {
        when {
            isCtrl(event.keyCode) -> if (event.repeatCount == 0 && !visible) {
                handler.removeCallbacks(showRunnable)
                handler.postDelayed(showRunnable, DELAY_MS)
            }
            !KeyEvent.isModifierKey(event.keyCode) -> hide()
        }
    }

    fun onKeyUp(keyCode: Int) {
        if (isCtrl(keyCode)) hide()
    }

    fun hide() {
        handler.removeCallbacks(showRunnable)
        if (!visible) return
        visible = false
        onChanged()
    }

    private fun isCtrl(keyCode: Int) =
        keyCode == KeyEvent.KEYCODE_CTRL_LEFT || keyCode == KeyEvent.KEYCODE_CTRL_RIGHT

    companion object {
        private const val DELAY_MS = 500L

        /** いまの状態で使える SKK のショートカット。 */
        fun skkShortcuts(engine: SkkEngine): List<String> = when {
            engine.isComposing -> listOf("J 確定", "G 取消", "Q 半ｶﾅ")
            engine.mode == InputMode.HIRAGANA -> listOf("Q 半ｶﾅ")
            engine.mode == InputMode.KATAKANA -> listOf("J かな", "Q 半ｶﾅ")
            else -> listOf("J かな")
        }

        fun privateModeShortcut(privateMode: Boolean): String =
            if (privateMode) "Shift+J 🔒解除" else "Shift+J 🔒"

        fun message(shortcuts: List<String>): String = "Ctrl+  " + shortcuts.joinToString("　")
    }
}
