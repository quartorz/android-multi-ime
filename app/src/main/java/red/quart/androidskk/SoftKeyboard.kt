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

        /** 帯を表示する欄か。[passThrough] の欄では、右端のボタンだけを出す。 */
        val stripShown: Boolean

        /** 手書きを使える欄か。 */
        val handwritingAllowed: Boolean
        val privateMode: Boolean

        fun handleKey(key: KeyInput): HandleResult

        /** 入力途中の内容を確定する。 */
        fun finishComposing()
        fun refreshStrip()
        fun createStrip(): CandidateStripView
        fun switchToNextMethod()
        fun togglePrivateMode()
    }

    private val settings by lazy { KeyboardSettings(service) }
    private val handwriting = Handwriting(service, HandwritingHost()) { settings.commitOnNextStroke }

    /** 利用者が手書きを選んでいるか。 */
    private var handwritingSelected = false

    /** 手書き欄を表示しているか。 */
    private var handwritingShown = false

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
        return KeyboardContainer(service, keyboard, handwriting.createView(), bar, settings).also { container = it }
    }

    fun createDockedBar(): StripBar = createBar().also { dockedBar = it }

    private fun createBar() = StripBar(service, host.createStrip(), ::toggleShown, ::toggleFloating, ::toggleHandwriting)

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

    private fun isHandwriting() =
        handwritingSelected && host.handwritingAllowed && service.isKeyboardVisible()

    private fun toggleHandwriting() {
        if (isHandwriting()) {
            handwriting.commitPending()
            handwriting.cancel()
            handwritingSelected = false
        } else {
            handwritingSelected = true
            if (!service.isKeyboardVisible()) userShown = true
        }
        service.updateInputViewShown()
        host.refreshStrip()
    }

    /** 手書きの候補が出ていれば確定する。物理キーで打ち始めたときなどに呼ぶ。 */
    fun commitHandwriting() = handwriting.commitPending()

    fun cancelHandwriting() = handwriting.cancel()

    /** 手書きの候補を選ぶ。手書き中でなければ false。 */
    fun selectHandwriting(index: Int): Boolean {
        if (handwritingState() == null) return false
        handwriting.select(index)
        return true
    }

    /** 帯に出す手書きの状態。手書き中でなければ null。 */
    fun handwritingState(): StripState? =
        if (isHandwriting() && !host.engine.isComposing) handwriting.stripState() else null

    fun close() = handwriting.close()

    private inner class HandwritingHost : Handwriting.Host {
        override fun textBeforeCursor(length: Int): String =
            if (host.privateMode) {
                ""
            } else {
                service.currentInputConnection?.getTextBeforeCursor(length, 0)?.toString().orEmpty()
            }

        override fun commit(text: String) {
            service.currentInputConnection?.commitText(text, 1)
        }

        override fun finishComposing() = host.finishComposing()
        override fun refresh() = host.refreshStrip()

        override fun onPadKey(key: PadKey) {
            val softKey = when (key) {
                PadKey.BACKSPACE -> SoftKey(SoftKeyType.BACKSPACE)
                PadKey.ENTER -> SoftKey(SoftKeyType.ENTER)
                PadKey.SPACE -> SoftKey(SoftKeyType.SPACE, char = ' ', scanCode = 57)
                PadKey.METHOD -> SoftKey(SoftKeyType.METHOD)
                PadKey.KEYBOARD -> return toggleHandwriting()
                PadKey.UNDO -> return
            }
            onKey(softKey, shift = false, ctrl = false)
        }
    }

    private fun toggleShown() = setShown(!service.isKeyboardVisible())

    private fun setShown(shown: Boolean) {
        handwriting.commitPending()
        handwriting.cancel()
        userShown = shown
        service.updateInputViewShown()
    }

    /** 物理キーで打ったとき。設定に応じて、帯のボタンで隠したのと同じ状態にする。 */
    fun hideOnTyping() {
        val hide = if (settings.floating) settings.hideFloatingOnTyping else settings.hideDockedOnTyping
        if (hide && host.stripShown && service.isKeyboardVisible()) setShown(false)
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
        val handwritingOrNull = if (host.handwritingAllowed) handwritingSelected else null
        container?.showHandwriting = isHandwriting()
        if (isHandwriting()) handwriting.show(HandwritingLanguage.of(host.method), recheck = false)
        if (isHandwriting() != handwritingShown) {
            handwritingShown = isHandwriting()
            host.refreshStrip()
        }
        val stripVisibility = if (host.stripShown && !host.passThrough) View.VISIBLE else View.INVISIBLE
        dockedBar?.let {
            it.visibility = if (visible && floating) View.GONE else View.VISIBLE
            it.strip.visibility = stripVisibility
            it.updateButtons(visible, floating, handwritingOrNull)
        }
        container?.bar?.let {
            it.strip.visibility = stripVisibility
            it.updateButtons(visible, floating, handwritingOrNull)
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
        if (isHandwriting()) handwriting.show(HandwritingLanguage.of(host.method), recheck = true)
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
            usLayout = settings.usLayout,
        )
        if (isHandwriting()) handwriting.show(HandwritingLanguage.of(host.method), recheck = false)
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
        /** テンキーを表示する欄。 */
        val NUMBER_CLASSES = setOf(
            InputType.TYPE_CLASS_NUMBER,
            InputType.TYPE_CLASS_PHONE,
            InputType.TYPE_CLASS_DATETIME,
        )
    }
}
