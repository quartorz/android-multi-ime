package red.quart.androidskk

import android.inputmethodservice.InputMethodService
import android.os.SystemClock
import android.text.InputType
import android.view.KeyCharacterMap
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.InputMethodManager
import red.quart.androidskk.core.HandleResult
import red.quart.androidskk.core.InputEngine
import red.quart.androidskk.core.InputMode
import red.quart.androidskk.core.KeyInput
import red.quart.androidskk.core.SoftKey
import red.quart.androidskk.core.SoftKeyLabels
import red.quart.androidskk.core.SoftKeyType

/** 画面キーボードのキーを、物理キーと同じ形で入力方式に渡す。 */
class SoftKeyboard(private val service: InputMethodService, private val host: Host) {

    interface Host {
        val engine: InputEngine
        val method: InputMethodKind

        /** 入力方式を通さずに、キーをそのまま渡す欄か。 */
        val passThrough: Boolean

        fun handleKey(key: KeyInput): HandleResult
        fun switchToNextMethod()
        fun togglePrivateMode()
    }

    private var view: SoftKeyboardView? = null

    fun createView(): View =
        SoftKeyboardView(service, ::onKey, ::onLongPress).also {
            view = it
            update()
        }

    /** 新しい入力欄で表示を始めるとき。 */
    fun startField() {
        update()
        view?.startField()
    }

    /** 入力方式やモードの変化を表示に反映する。 */
    fun update() {
        val inputClass = service.currentInputEditorInfo?.inputType?.and(InputType.TYPE_MASK_CLASS)
        view?.update(
            labels = when {
                host.passThrough || host.engine.modeLabel == InputMode.ASCII.label -> SoftKeyLabels.LATIN
                host.method == InputMethodKind.ARABIC -> SoftKeyLabels.ARABIC
                else -> SoftKeyLabels.LATIN
            },
            numberField = inputClass in NUMBER_CLASSES,
        )
    }

    private fun onLongPress(key: SoftKey) {
        if (key.type == SoftKeyType.METHOD) {
            service.getSystemService(InputMethodManager::class.java).showInputMethodPicker()
        }
    }

    private fun onKey(key: SoftKey, shift: Boolean, ctrl: Boolean) {
        when (key.type) {
            SoftKeyType.HIDE -> {
                service.requestHideSelf(0)
                return
            }
            SoftKeyType.METHOD -> {
                if (!host.passThrough) host.switchToNextMethod()
                return
            }
            else -> {}
        }
        val input = key.toKeyInput(shift, ctrl) ?: return
        if (!host.passThrough) {
            if (key.type == SoftKeyType.SPACE && shift != ctrl) {
                host.switchToNextMethod()
                return
            }
            if (input.char == 'j' && ctrl && shift) {
                host.togglePrivateMode()
                return
            }
            if (host.handleKey(input).consumed) return
        }
        sendToApp(key, input)
    }

    /** 入力方式が使わなかったキーをアプリに渡す。 */
    private fun sendToApp(key: SoftKey, input: KeyInput) {
        when (key.type) {
            SoftKeyType.KANA -> {}
            SoftKeyType.ENTER ->
                if (!service.sendDefaultEditorAction(true)) service.sendDownUpKeyEvents(KeyEvent.KEYCODE_ENTER)
            SoftKeyType.BACKSPACE -> service.sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL)
            SoftKeyType.ESCAPE -> service.sendDownUpKeyEvents(KeyEvent.KEYCODE_ESCAPE)
            SoftKeyType.LEFT -> service.sendDownUpKeyEvents(KeyEvent.KEYCODE_DPAD_LEFT)
            SoftKeyType.RIGHT -> service.sendDownUpKeyEvents(KeyEvent.KEYCODE_DPAD_RIGHT)
            else -> {
                val c = input.char ?: return
                if (input.ctrl) {
                    sendWithCtrl(key.char ?: c, input.shift)
                } else if (service.currentInputEditorInfo?.inputType == InputType.TYPE_NULL) {
                    service.sendKeyChar(c)
                } else {
                    service.currentInputConnection?.commitText(c.toString(), 1)
                }
            }
        }
    }

    private fun sendWithCtrl(c: Char, shift: Boolean) {
        val ic = service.currentInputConnection ?: return
        val keyCode = KeyCharacterMap.load(KeyCharacterMap.VIRTUAL_KEYBOARD)
            .getEvents(charArrayOf(c))?.firstOrNull { !KeyEvent.isModifierKey(it.keyCode) }?.keyCode ?: return
        var meta = KeyEvent.META_CTRL_ON or KeyEvent.META_CTRL_LEFT_ON
        if (shift) meta = meta or KeyEvent.META_SHIFT_ON or KeyEvent.META_SHIFT_LEFT_ON
        val now = SystemClock.uptimeMillis()
        for (action in intArrayOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP)) {
            ic.sendKeyEvent(
                KeyEvent(
                    now, now, action, keyCode, 0, meta, KeyCharacterMap.VIRTUAL_KEYBOARD, 0,
                    KeyEvent.FLAG_SOFT_KEYBOARD or KeyEvent.FLAG_KEEP_TOUCH_MODE,
                ),
            )
        }
    }

    companion object {
        private val NUMBER_CLASSES = setOf(
            InputType.TYPE_CLASS_NUMBER,
            InputType.TYPE_CLASS_PHONE,
            InputType.TYPE_CLASS_DATETIME,
        )
    }
}
