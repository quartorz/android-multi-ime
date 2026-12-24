package red.quart.androidskk

import android.os.Handler
import android.os.Looper
import android.view.KeyEvent
import red.quart.androidskk.core.InputMode
import red.quart.androidskk.core.Shortcut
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

        val COMMIT = Shortcut("J", "確定")
        val CANCEL = Shortcut("G", "取消")
        private val HIRAGANA = Shortcut("J", "ひらがな")
        private val HANKAKU = Shortcut("Q", "半角カナ")

        /** いまの状態で Ctrl と一緒に使える SKK のショートカット。 */
        fun skkShortcuts(engine: SkkEngine): List<Shortcut> = when {
            engine.isComposing -> listOf(COMMIT, CANCEL, Shortcut("Q", "半角カナで確定"))
            engine.mode == InputMode.HIRAGANA -> listOf(HANKAKU)
            engine.mode == InputMode.KATAKANA -> listOf(HIRAGANA, HANKAKU)
            else -> listOf(HIRAGANA)
        }

        fun privateModeShortcut(privateMode: Boolean) =
            Shortcut(listOf("Shift", "J"), if (privateMode) "🔒解除" else "🔒")
    }
}
