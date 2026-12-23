package red.quart.androidskk

import android.graphics.Rect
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
import red.quart.androidskk.core.SkkEngine
import red.quart.androidskk.core.SoftKey
import red.quart.androidskk.core.SoftKeyLabels
import red.quart.androidskk.core.SoftKeyType
import red.quart.androidskk.core.StripState

/** 画面キーボードのキーを、物理キーと同じ形で入力方式に渡す。 */
class SoftKeyboard(private val service: InputMethodService, private val host: Host) {

    interface Host {
        val engine: InputEngine
        val method: InputMethodKind

        /** 入力方式を通さずに、キーをそのまま渡す欄か。 */
        val passThrough: Boolean

        /** 帯を表示する欄か。 */
        val stripShown: Boolean

        fun handleKey(key: KeyInput): HandleResult
        fun createStrip(): CandidateStripView
        fun switchToNextMethod()
        fun togglePrivateMode()
    }

    private val settings by lazy { KeyboardSettings(service) }
    private var view: SoftKeyboardView? = null
    private var container: KeyboardContainer? = null

    /** 画面の下に置く帯。 */
    private var dockedBar: StripBar? = null

    /** 利用者が帯のボタンで選んだ表示・非表示。選んでいなければ null。 */
    private var userShown: Boolean? = null

    fun createView(): View {
        val keyboard = SoftKeyboardView(service, ::onKey, ::onLongPress)
        view = keyboard
        update()
        val bar = createBar().apply { strip.padForNavigationBar = false }
        return KeyboardContainer(service, keyboard, bar, settings).also { container = it }
    }

    fun createDockedBar(): StripBar = createBar().also { dockedBar = it }

    private fun createBar() = StripBar(service, host.createStrip(), ::toggleShown, ::toggleFloating)

    /** 画面キーボードを表示するか。[default] はシステムの判断。 */
    fun evaluateShown(default: Boolean): Boolean = when (userShown) {
        true -> true
        // 帯のない欄で隠すと、出し直すボタンもなくなる
        false -> default && !host.stripShown
        null -> default
    }

    /** 物理キーボードの有無が変わったとき。 */
    fun resetShown() {
        userShown = null
    }

    private fun toggleShown() {
        userShown = !service.isKeyboardVisible()
        service.updateInputViewShown()
    }

    private fun toggleFloating() {
        settings.floating = !settings.floating
        container?.floating = settings.floating
        updateLayout()
        service.updateInputViewShown()
    }

    /** 帯の置き場所とボタンを、画面キーボードの状態に合わせる。 */
    fun updateLayout() {
        val visible = service.isKeyboardVisible()
        val floating = settings.floating
        dockedBar?.let {
            it.visibility = if (visible && floating) View.GONE else View.VISIBLE
            it.updateButtons(visible, floating)
        }
        container?.bar?.let {
            it.strip.visibility = if (host.stripShown) View.VISIBLE else View.INVISIBLE
            it.updateButtons(visible, floating)
        }
    }

    fun updateStrip(state: StripState, privateMode: Boolean) {
        container?.bar?.strip?.update(state, privateMode)
    }

    /** 浮かせているときは、アプリの表示を縮めず、キーボードの外のタップをアプリに渡す。 */
    fun computeInsets(outInsets: InputMethodService.Insets) {
        val container = container ?: return
        if (!settings.floating || !service.isKeyboardVisible() || !container.isAttachedToWindow) return
        val height = container.rootView.height
        outInsets.contentTopInsets = height
        outInsets.visibleTopInsets = height
        outInsets.touchableInsets = InputMethodService.Insets.TOUCHABLE_INSETS_REGION
        val location = IntArray(2)
        container.getLocationInWindow(location)
        outInsets.touchableRegion.set(Rect(container.panel).apply { offset(location[0], location[1]) })
    }

    private fun InputMethodService.isKeyboardVisible(): Boolean =
        window?.window?.findViewById<View>(android.R.id.inputArea)?.visibility == View.VISIBLE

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
            kanaLabel = kanaLabel(),
        )
    }

    /** ひらがなで入力途中でなければ、英数に切り替えるキーになる。 */
    private fun kanaKeySwitchesToAscii() =
        host.engine.modeLabel == InputMode.HIRAGANA.label && !host.engine.isComposing

    /** 押したときの切り替え先。 */
    private fun kanaLabel(): String {
        val engine = host.engine
        val ascii = engine.modeLabel == InputMode.ASCII.label
        return when {
            host.passThrough -> ""
            engine.isComposing -> "確定"
            engine is SkkEngine -> if (kanaKeySwitchesToAscii()) "英数" else "かな"
            !ascii -> "英数"
            host.method == InputMethodKind.CANGJIE -> "倉頡"
            else -> "عربي"
        }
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
        val input = if (key.type == SoftKeyType.KANA && kanaKeySwitchesToAscii()) {
            KeyInput.of('l')
        } else {
            key.toKeyInput(shift, ctrl) ?: return
        }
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
