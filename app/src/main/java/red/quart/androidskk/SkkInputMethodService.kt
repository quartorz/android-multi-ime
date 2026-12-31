package red.quart.androidskk

import android.content.res.Configuration
import android.inputmethodservice.InputMethodService
import android.text.InputType
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.CursorAnchorInfo
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputMethodManager
import android.view.inputmethod.InputMethodSubtype
import red.quart.androidskk.core.ArabicEngine
import red.quart.androidskk.core.AsciiToggleEngine
import red.quart.androidskk.core.CangjieEngine
import red.quart.androidskk.core.CombinedDictionary
import red.quart.androidskk.core.EmptyDictionary
import red.quart.androidskk.core.HandleResult
import red.quart.androidskk.core.InputEngine
import red.quart.androidskk.core.InputMode
import red.quart.androidskk.core.KeyInput
import red.quart.androidskk.core.RemoteQuery
import red.quart.androidskk.core.Shortcut
import red.quart.androidskk.core.SkkEngine
import red.quart.androidskk.core.SpecialKey
import red.quart.androidskk.core.StripState

class SkkInputMethodService : InputMethodService() {

    private lateinit var skk: SkkEngine
    private val cangjie = AsciiToggleEngine(CangjieEngine { CangjieRepository.table })
    private val arabic = AsciiToggleEngine(ArabicEngine())

    private var method = InputMethodKind.SKK

    /** URL 欄など、入力方式にかかわらず SKK の英数モードで始める欄にいるか。 */
    private var asciiField = false

    private val engine: InputEngine
        get() = when {
            asciiField -> skk
            method == InputMethodKind.CANGJIE -> cangjie
            method == InputMethodKind.ARABIC -> arabic
            else -> skk
        }

    private var strip: CandidateStripView? = null
    private var stripShown = false

    /** システムからの要求を受けて IME を表示しているか。 */
    private var shownBySystem = false

    /** 数字欄などで SKK を通さずにキーをそのまま渡す。 */
    private var passThrough = false

    /** 英数を強制する欄に入る前の入力モード。 */
    private var modeBeforeAsciiField: InputMode? = null

    /** いま入力欄に出している未確定文字列。 */
    private var shownComposing = ""

    /** onKeyDown で消費したキー。対応する onKeyUp も消費する。 */
    private val consumedKeys = HashSet<Int>()

    private lateinit var modeIndicator: ModeIndicator
    private val ctrlHint = CtrlHint { updateStrip() }

    private val softKeyboard = SoftKeyboard(this, object : SoftKeyboard.Host {
        private val service = this@SkkInputMethodService
        override val engine get() = service.engine
        override val method get() = service.method
        override val passThrough get() = service.passThrough
        override val stripShown get() = service.stripShown
        override val handwritingAllowed get() = service.stripShown && !service.passThrough && !passwordField
        override val privateMode get() = service.privateMode
        override fun finishComposing() {
            apply(engine.handle(KeyInput.OTHER))
            clearComposing()
        }
        override fun refreshStrip() = updateStrip()
        override fun createStrip() = service.createStrip()
        override fun switchToNextMethod() = switchMethod(service.method.next())
        override fun togglePrivateMode() = service.togglePrivateMode()
        override fun handleKey(key: KeyInput): HandleResult {
            val modeBefore = engine.modeLabel
            val result = engine.handle(key)
            apply(result)
            if (engine.modeLabel != modeBefore) strip?.let { modeIndicator.show(it, engine.modeLabel) }
            return result
        }
    })

    /** 物理キーボードの有無。 */
    private var lastHardKeyboard: Pair<Int, Int>? = null

    private lateinit var settings: SkkSettings
    private val googleLookup = GoogleLookup()

    /** 問い合わせ中のもの。 */
    private var runningQuery: RemoteQuery? = null

    /** 読みを外部に送ってよい欄か。 */
    private var remoteAllowed = false

    private var passwordField = false

    /** シークレットモードなど、アプリが学習を禁止している欄か。 */
    private var noLearningField = false

    /** プライベートモードを解除できない欄か。 */
    private val privateModeLocked: Boolean
        get() = passwordField || (noLearningField && settings.lockNoLearningField)

    private val privateMode: Boolean
        get() = privateModeLocked ||
            if (noLearningField) settings.privateModeInNoLearningField else settings.privateMode

    private val dictionaryListener: () -> Unit = {
        if (appliedRomajiTable !== DictionaryRepository.romajiTable) {
            appliedRomajiTable = DictionaryRepository.romajiTable
            clearComposing()
            skk.setRomajiTable(appliedRomajiTable)
        }
        updateStrip()
    }
    private var appliedRomajiTable: Map<String, String> = emptyMap()

    override fun onCreate() {
        super.onCreate()
        DictionaryRepository.init(this)
        DictionaryRepository.addListener(dictionaryListener)
        settings = SkkSettings(this)
        appliedRomajiTable = DictionaryRepository.romajiTable
        skk = SkkEngine(
            CombinedDictionary(DictionaryRepository.user) { DictionaryRepository.system ?: EmptyDictionary },
            DictionaryRepository.user,
            romajiTable = appliedRomajiTable,
            remoteLookupEnabled = { remoteAllowed && !privateMode && settings.googleInput },
            learningEnabled = { !privateMode },
        )
        modeIndicator = ModeIndicator(this)
        lastHardKeyboard = resources.configuration.let { it.keyboard to it.hardKeyboardHidden }
        CangjieRepository.onLoaded = {
            clearComposing()
            updateStrip()
        }
        getSystemService(InputMethodManager::class.java).currentInputMethodSubtype?.let {
            selectMethod(InputMethodKind.fromLanguageTag(it.languageTag) ?: method)
        }
    }

    override fun onDestroy() {
        ctrlHint.hide()
        googleLookup.shutdown()
        softKeyboard.close()
        DictionaryRepository.removeListener(dictionaryListener)
        CangjieRepository.onLoaded = null
        DictionaryRepository.flushUser()
        super.onDestroy()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        val hardKeyboard = newConfig.keyboard to newConfig.hardKeyboardHidden
        if (hardKeyboard != lastHardKeyboard) softKeyboard.resetShown()
        lastHardKeyboard = hardKeyboard
        super.onConfigurationChanged(newConfig)
    }

    override fun onEvaluateFullscreenMode(): Boolean = false

    override fun onCreateCandidatesView(): View =
        softKeyboard.createDockedBar().also {
            strip = it.strip
            updateStrip()
            updateStripPadding()
        }

    private fun createStrip(): CandidateStripView =
        CandidateStripView(
            this,
            onModeLabelClick = ::togglePrivateMode,
            onCandidateSelected = { index ->
                if (!softKeyboard.selectHandwriting(index)) apply(engine.selectCandidate(index))
            },
        )

    private fun togglePrivateMode() {
        if (!privateModeLocked) {
            if (noLearningField) {
                settings.privateModeInNoLearningField = !settings.privateModeInNoLearningField
            } else {
                settings.privateMode = !settings.privateMode
            }
        }
        updateStrip()
        val label = engine.stripState().modeLabel
        strip?.let { modeIndicator.show(it, if (privateMode) "🔒$label" else label) }
    }

    /** Ctrl+Shift+J。 */
    private fun isPrivateModeKey(event: KeyEvent): Boolean =
        event.keyCode == KeyEvent.KEYCODE_J && event.isCtrlPressed && event.isShiftPressed &&
            !event.isAltPressed && !event.isMetaPressed

    override fun onCreateInputView(): View = softKeyboard.createView().also { updateStrip() }

    override fun onEvaluateInputViewShown(): Boolean =
        softKeyboard.evaluateShown(super.onEvaluateInputViewShown())

    override fun onStartInput(attribute: EditorInfo, restarting: Boolean) {
        super.onStartInput(attribute, restarting)
        if (!restarting) {
            softKeyboard.cancelHandwriting()
            ctrlHint.hide()
        }
        engine.reset()
        shownComposing = ""
        consumedKeys.clear()

        val inputClass = attribute.inputType and InputType.TYPE_MASK_CLASS
        val variation = attribute.inputType and InputType.TYPE_MASK_VARIATION
        passThrough = inputClass != InputType.TYPE_CLASS_TEXT
        asciiField = inputClass == InputType.TYPE_CLASS_TEXT && variation in ASCII_VARIATIONS
        remoteAllowed = !asciiField
        passwordField = variation in PASSWORD_VARIATIONS && inputClass == InputType.TYPE_CLASS_TEXT
        noLearningField = attribute.imeOptions and EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING != 0
        if (asciiField) {
            if (modeBeforeAsciiField == null) modeBeforeAsciiField = skk.mode
            skk.setMode(InputMode.ASCII)
        } else {
            modeBeforeAsciiField?.let { skk.setMode(it) }
            modeBeforeAsciiField = null
        }

        // 数字欄などでも、画面キーボードを出し入れするボタンのために帯を出す
        setStripShown(!passThrough || inputClass in SoftKeyboard.NUMBER_CLASSES)
        updateStrip()
        modeIndicator.clearCursor()
        currentInputConnection?.requestCursorUpdates(
            InputConnection.CURSOR_UPDATE_IMMEDIATE or InputConnection.CURSOR_UPDATE_MONITOR,
        )
    }

    override fun onUpdateCursorAnchorInfo(cursorAnchorInfo: CursorAnchorInfo) {
        modeIndicator.updateCursor(cursorAnchorInfo)
    }

    override fun onFinishInput() {
        ctrlHint.hide()
        clearComposing()
        modeIndicator.clearCursor()
        setStripShown(false)
        super.onFinishInput()
    }

    override fun onWindowShown() {
        super.onWindowShown()
        updateStripPadding()
    }

    override fun onWindowHidden() {
        super.onWindowHidden()
        shownBySystem = false
    }

    override fun onStartInputView(info: EditorInfo, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        if (restarting) softKeyboard.update() else softKeyboard.startField()
        updateStripPadding()
    }

    // 次の 2 つの既定の動作は未確定文字列を確定してしまう。
    // IME が隠れても入力は続くので、super を呼ばない。
    override fun onFinishInputView(finishingInput: Boolean) {
        updateStripPadding()
    }

    override fun onFinishCandidatesView(finishingInput: Boolean) = Unit

    /** 物理キーボード使用時も、帯を表示するための要求は受け付ける。 */
    override fun onShowInputRequested(flags: Int, configChange: Boolean): Boolean {
        val accepted = super.onShowInputRequested(flags, configChange) || stripShown
        if (accepted) shownBySystem = true
        return accepted
    }

    override fun updateInputViewShown() {
        super.updateInputViewShown()
        updateStripPadding()
    }

    override fun onComputeInsets(outInsets: InputMethodService.Insets) {
        super.onComputeInsets(outInsets)
        // アプリの表示を帯の上までにする
        if (stripShown) outInsets.contentTopInsets = outInsets.visibleTopInsets
        softKeyboard.computeInsets(outInsets)
    }

    /** システムの言語切り替えに合わせる。 */
    override fun onCurrentInputMethodSubtypeChanged(newSubtype: InputMethodSubtype) {
        super.onCurrentInputMethodSubtypeChanged(newSubtype)
        InputMethodKind.fromLanguageTag(newSubtype.languageTag)?.let { switchMethod(it) }
    }

    private fun selectMethod(newMethod: InputMethodKind) {
        method = newMethod
        if (newMethod == InputMethodKind.CANGJIE) CangjieRepository.load(this)
    }

    /** 入力途中の内容を確定してから、入力方式を切り替える。 */
    private fun switchMethod(newMethod: InputMethodKind) {
        if (newMethod == method && !asciiField) return
        apply(engine.handle(KeyInput.OTHER))
        clearComposing()
        asciiField = false
        selectMethod(newMethod)
        updateStrip()
        strip?.let { modeIndicator.show(it, engine.modeLabel) }
    }

    /** Shift+Space と Ctrl+Space。 */
    private fun isSwitchKey(event: KeyEvent): Boolean =
        event.keyCode == KeyEvent.KEYCODE_SPACE &&
            event.isShiftPressed != event.isCtrlPressed &&
            !event.isAltPressed && !event.isMetaPressed

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        if (currentInputConnection == null) return super.onKeyDown(keyCode, event)
        if (passThrough) {
            if (isTypingKey(event)) {
                softKeyboard.hideOnTyping()
                restoreHiddenStrip()
            }
            return super.onKeyDown(keyCode, event)
        }
        ctrlHint.onKeyEvent(event)
        if (isSwitchKey(event)) {
            if (event.repeatCount == 0) {
                restoreHiddenStrip()
                switchMethod(method.next())
            }
            consumedKeys += keyCode
            return true
        }
        if (isPrivateModeKey(event)) {
            if (event.repeatCount == 0) {
                restoreHiddenStrip()
                togglePrivateMode()
            }
            consumedKeys += keyCode
            return true
        }
        if (!isModifierOrLockKey(keyCode) && keyCode != KeyEvent.KEYCODE_BACK) softKeyboard.commitHandwriting()
        if (isTypingKey(event)) softKeyboard.hideOnTyping()
        val key = toKeyInput(event) ?: return super.onKeyDown(keyCode, event)
        val modeBefore = engine.modeLabel
        val result = engine.handle(key)
        if (result.consumed || (event.isPrintingKey && !event.isCtrlPressed)) restoreHiddenStrip()
        apply(result)
        if (engine.modeLabel != modeBefore) strip?.let { modeIndicator.show(it, engine.modeLabel) }
        if (result.consumed) {
            consumedKeys += keyCode
            return true
        }
        return super.onKeyDown(keyCode, event)
    }

    override fun onKeyUp(keyCode: Int, event: KeyEvent): Boolean {
        ctrlHint.onKeyEvent(event)
        if (consumedKeys.remove(keyCode)) return true
        return super.onKeyUp(keyCode, event)
    }

    private fun apply(result: HandleResult) {
        val ic = currentInputConnection ?: return
        val composing = engine.composingText
        ic.beginBatchEdit()
        if (result.commit.isNotEmpty()) {
            ic.commitText(result.commit, 1)
        } else if (composing.isEmpty() && shownComposing.isNotEmpty()) {
            ic.commitText("", 1)
        }
        if (composing.isNotEmpty() && (composing != shownComposing || result.commit.isNotEmpty())) {
            ic.setComposingText(composing, 1)
        }
        ic.endBatchEdit()
        shownComposing = composing
        updateStrip()
        startRemoteLookup()
    }

    private fun startRemoteLookup() {
        val query = skk.remoteQuery ?: return
        if (query === runningQuery) return
        runningQuery = query
        googleLookup.lookup(query, settings.googleSuggest) { words ->
            skk.deliverRemote(query, words)?.let { apply(it) }
        }
    }

    /** 未確定文字列を入力欄から消し、エンジンの状態も捨てる。 */
    private fun clearComposing() {
        if (shownComposing.isNotEmpty()) currentInputConnection?.commitText("", 1)
        shownComposing = ""
        engine.reset()
        updateStrip()
    }

    private fun setStripShown(shown: Boolean) {
        stripShown = shown
        setCandidatesViewShown(shown)
        updateStripPadding()
    }

    /**
     * 戻る操作やアプリの要求で隠された帯を出し直す。
     * システムが IME を隠していても isInputViewShown が true のことがある。
     * その状態では帯が画面に出ず、戻る操作も届かないので、ウィンドウを閉じてから開き直す。
     */
    private fun restoreHiddenStrip() {
        if (!stripShown || shownBySystem) return
        if (isInputViewShown) setCandidatesViewShown(false)
        setStripShown(true)
        shownBySystem = true
        requestShowSelf(0)
    }

    /** 帯だけを表示するとき（画面の一番下にあるとき）は、ナビゲーションバーの分の余白を取る。 */
    private fun updateStripPadding() {
        softKeyboard.updateLayout()
        val view = strip ?: return
        view.padForNavigationBar = !isInputAreaVisible()
        view.requestApplyInsets()
    }

    /**
     * 画面キーボードの領域が表示されているか。
     * isInputViewShown は帯だけを表示しているときも true になるので、この判定には使えない。
     */
    private fun isInputAreaVisible(): Boolean =
        window?.window?.findViewById<View>(android.R.id.inputArea)?.visibility == View.VISIBLE

    private fun updateStrip() {
        softKeyboard.update()
        var state = engine.stripState()
        if (engine === skk && DictionaryRepository.system == null && state.message == null && state.candidates.isEmpty()) {
            state = state.copy(message = "辞書が未設定です（アプリから設定）")
        }
        softKeyboard.handwritingState()?.let { state = it }
        shortcuts().let { if (it.isNotEmpty()) state = StripState(state.modeLabel, shortcuts = it) }
        strip?.update(state, privateMode)
        softKeyboard.updateStrip(state, privateMode)
    }

    /** いま押している修飾キーと一緒に使えるショートカット。 */
    private fun shortcuts(): List<Shortcut> = buildList {
        if (!ctrlHint.visible) return@buildList
        if (!ctrlHint.shiftHeld) {
            when (val current = engine) {
                is SkkEngine -> addAll(CtrlHint.skkShortcuts(current))
                is AsciiToggleEngine -> if (current.isComposing) {
                    add(CtrlHint.COMMIT)
                    add(CtrlHint.CANCEL)
                } else {
                    add(Shortcut("J", current.toggleLabel))
                }
            }
        }
        if (!privateModeLocked) add(CtrlHint.privateModeShortcut(privateMode, ctrlHint.shiftHeld))
        if (!ctrlHint.shiftHeld) add(Shortcut("Space", "次の入力方式"))
    }

    /** 物理キーボードで文字を打つキーか。ショートカットやカーソル移動は含まない。 */
    private fun isTypingKey(event: KeyEvent): Boolean {
        if (event.isCtrlPressed || event.isAltPressed || event.isMetaPressed) return false
        if (event.flags and KeyEvent.FLAG_SOFT_KEYBOARD != 0) return false
        return event.isPrintingKey || event.keyCode in TYPING_KEYS
    }

    /** 単独で押しても入力に影響しないキーか。KeyEvent.isModifierKey はロックキーを含まない。 */
    private fun isModifierOrLockKey(keyCode: Int): Boolean =
        KeyEvent.isModifierKey(keyCode) || keyCode in LOCK_KEYS

    private fun toKeyInput(event: KeyEvent): KeyInput? {
        if (event.isSystem || event.isAltPressed || event.isMetaPressed || event.isFunctionPressed) return null
        when (event.keyCode) {
            KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER -> return KeyInput.ENTER
            KeyEvent.KEYCODE_DEL -> return KeyInput.BACKSPACE
            KeyEvent.KEYCODE_ESCAPE -> return KeyInput.ESCAPE
        }
        if (isModifierOrLockKey(event.keyCode)) return null
        if (event.isCtrlPressed) {
            val unicode = event.getUnicodeChar(event.metaState and KeyEvent.META_CTRL_MASK.inv())
            if (unicode == 0 || unicode and KeyCharacterMapCombining != 0) return null
            return KeyInput(
                char = unicode.toChar().lowercaseChar(),
                ctrl = true,
                shift = event.isShiftPressed,
                scanCode = event.scanCode,
            )
        }
        val ignoredMeta = if ((engine as? SkkEngine)?.ignoresCapsLock == true) KeyEvent.META_CAPS_LOCK_ON else 0
        val unicode = event.getUnicodeChar(event.metaState and ignoredMeta.inv())
        if (unicode == 0 || unicode and KeyCharacterMapCombining != 0) return KeyInput(special = SpecialKey.OTHER)
        val c = unicode.toChar()
        if (c == '\t' || c.isISOControl()) return KeyInput(special = SpecialKey.OTHER)
        return KeyInput(char = c, shift = event.isShiftPressed, scanCode = event.scanCode)
    }

    companion object {
        private const val KeyCharacterMapCombining = android.view.KeyCharacterMap.COMBINING_ACCENT

        /** 文字の出るキーのほかに、[isTypingKey] に含めるキー。 */
        private val TYPING_KEYS = setOf(
            KeyEvent.KEYCODE_SPACE,
            KeyEvent.KEYCODE_ENTER,
            KeyEvent.KEYCODE_NUMPAD_ENTER,
            KeyEvent.KEYCODE_DEL,
        )

        private val LOCK_KEYS = setOf(
            KeyEvent.KEYCODE_CAPS_LOCK,
            KeyEvent.KEYCODE_NUM_LOCK,
            KeyEvent.KEYCODE_SCROLL_LOCK,
        )

        private val PASSWORD_VARIATIONS = setOf(
            InputType.TYPE_TEXT_VARIATION_PASSWORD,
            InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD,
            InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD,
        )

        private val ASCII_VARIATIONS = PASSWORD_VARIATIONS + setOf(
            InputType.TYPE_TEXT_VARIATION_URI,
            InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS,
            InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS,
        )
    }
}
