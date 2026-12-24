package red.quart.androidskk

import android.view.KeyEvent
import red.quart.androidskk.core.InputMode
import red.quart.androidskk.core.Shortcut
import red.quart.androidskk.core.SkkEngine

/** 物理キーボードの Ctrl を押している間、ショートカットの一覧を出すかを決める。 */
class CtrlHint(private val onChanged: () -> Unit) {
    var visible = false
        private set

    /** Shift も一緒に押しているか。 */
    var shiftHeld = false
        private set

    fun onKeyEvent(event: KeyEvent) {
        val ctrl = event.isCtrlPressed && !event.isAltPressed && !event.isMetaPressed
        set(visible = ctrl, shiftHeld = ctrl && event.isShiftPressed)
    }

    fun hide() = set(visible = false, shiftHeld = false)

    private fun set(visible: Boolean, shiftHeld: Boolean) {
        if (this.visible == visible && this.shiftHeld == shiftHeld) return
        this.visible = visible
        this.shiftHeld = shiftHeld
        onChanged()
    }

    companion object {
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

        /** すでに押している Shift は表示しない。 */
        fun privateModeShortcut(privateMode: Boolean, shiftHeld: Boolean) =
            Shortcut(if (shiftHeld) listOf("J") else listOf("Shift", "J"), if (privateMode) "🔒解除" else "🔒")
    }
}
