package red.quart.androidskk

import android.inputmethodservice.InputMethodService
import android.os.Build
import android.text.InputType
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.WindowInsets
import android.view.inputmethod.CursorAnchorInfo
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import red.quart.androidskk.core.CombinedDictionary
import red.quart.androidskk.core.EmptyDictionary
import red.quart.androidskk.core.HandleResult
import red.quart.androidskk.core.InputMode
import red.quart.androidskk.core.KeyInput
import red.quart.androidskk.core.RemoteQuery
import red.quart.androidskk.core.Shortcut
import red.quart.androidskk.core.SkkEngine
import red.quart.androidskk.core.SpecialKey
import red.quart.androidskk.core.StripState

class SkkInputMethodService : InputMethodService() {

    private lateinit var engine: SkkEngine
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
            engine.setRomajiTable(appliedRomajiTable)
            clearComposing()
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
        engine = SkkEngine(
            CombinedDictionary(DictionaryRepository.user) { DictionaryRepository.system ?: EmptyDictionary },
            DictionaryRepository.user,
            romajiTable = appliedRomajiTable,
            remoteLookupEnabled = { remoteAllowed && !privateMode && settings.googleInput },
            learningEnabled = { !privateMode },
        )
        modeIndicator = ModeIndicator(this)
    }

    override fun onDestroy() {
        ctrlHint.hide()
        googleLookup.shutdown()
        DictionaryRepository.removeListener(dictionaryListener)
        DictionaryRepository.flushUser()
        super.onDestroy()
    }

    override fun onEvaluateFullscreenMode(): Boolean = false

    override fun onCreateCandidatesView(): View =
        CandidateStripView(
            this,
            onModeLabelClick = ::togglePrivateMode,
            onCandidateSelected = { index -> apply(engine.selectCandidate(index)) },
        ).also { strip = it }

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

    override fun onCreateInputView(): View {
        val density = resources.displayMetrics.density
        val pad = (8 * density).toInt()

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad, pad, pad)
        }
        root.addView(TextView(this).apply {
            text = "画面キーボードは未対応です。物理キーボードをつないで使ってください。"
            gravity = Gravity.CENTER
        })
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        row.addView(button("⌫") { handleKey(KeyInput.BACKSPACE) { sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL) } })
        row.addView(button("改行") { handleKey(KeyInput.ENTER) { sendDefaultEditorAction(true) } })
        row.addView(button("次のIME") { switchToNextInputMethod(false) })
        root.addView(row)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            root.setOnApplyWindowInsetsListener { v, insets ->
                val bottom = insets.getInsets(WindowInsets.Type.navigationBars()).bottom
                v.setPadding(pad, pad, pad, pad + bottom)
                insets
            }
        }
        return root
    }

    override fun onStartInput(attribute: EditorInfo, restarting: Boolean) {
        super.onStartInput(attribute, restarting)
        if (!restarting) ctrlHint.hide()
        engine.reset()
        shownComposing = ""
        consumedKeys.clear()

        val inputClass = attribute.inputType and InputType.TYPE_MASK_CLASS
        val variation = attribute.inputType and InputType.TYPE_MASK_VARIATION
        passThrough = inputClass != InputType.TYPE_CLASS_TEXT
        val asciiField = inputClass == InputType.TYPE_CLASS_TEXT && variation in ASCII_VARIATIONS
        remoteAllowed = !asciiField
        passwordField = variation in PASSWORD_VARIATIONS && inputClass == InputType.TYPE_CLASS_TEXT
        noLearningField = attribute.imeOptions and EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING != 0
        if (asciiField) {
            if (modeBeforeAsciiField == null) modeBeforeAsciiField = engine.mode
            engine.setMode(InputMode.ASCII)
        } else {
            modeBeforeAsciiField?.let { engine.setMode(it) }
            modeBeforeAsciiField = null
        }

        setStripShown(!passThrough)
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
        // 物理キーボード使用時（帯だけを表示するとき）も、アプリの表示を帯の上までにする
        if (!isInputAreaVisible() && stripShown) outInsets.contentTopInsets = outInsets.visibleTopInsets
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        if (passThrough || currentInputConnection == null) return super.onKeyDown(keyCode, event)
        ctrlHint.onKeyEvent(event)
        if (isPrivateModeKey(event)) {
            if (event.repeatCount == 0) {
                restoreHiddenStrip()
                togglePrivateMode()
            }
            consumedKeys += keyCode
            return true
        }
        val key = toKeyInput(event) ?: return super.onKeyDown(keyCode, event)
        val modeBefore = engine.mode
        val result = engine.handle(key)
        if (result.consumed || (event.isPrintingKey && !event.isCtrlPressed)) restoreHiddenStrip()
        apply(result)
        if (engine.mode != modeBefore) strip?.let { modeIndicator.show(it, engine.mode.label) }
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

    private fun handleKey(key: KeyInput, fallback: () -> Unit) {
        val result = engine.handle(key)
        apply(result)
        if (!result.consumed) fallback()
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
        val query = engine.remoteQuery ?: return
        if (query === runningQuery) return
        runningQuery = query
        googleLookup.lookup(query, settings.googleSuggest) { words ->
            engine.deliverRemote(query, words)?.let { apply(it) }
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
        val view = strip ?: return
        val state = engine.stripState()
        val shortcuts = shortcuts()
        if (shortcuts.isNotEmpty()) {
            view.update(StripState(state.modeLabel, shortcuts = shortcuts), privateMode)
            return
        }
        view.update(
            if (DictionaryRepository.system == null && state.message == null && state.candidates.isEmpty()) {
                state.copy(message = "辞書が未設定です（アプリから設定）")
            } else {
                state
            },
            privateMode,
        )
    }

    /** いま押している修飾キーと一緒に使えるショートカット。 */
    private fun shortcuts(): List<Shortcut> = buildList {
        if (!ctrlHint.visible) return@buildList
        if (!ctrlHint.shiftHeld) addAll(CtrlHint.skkShortcuts(engine))
        if (!privateModeLocked) add(CtrlHint.privateModeShortcut(privateMode, ctrlHint.shiftHeld))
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
            return KeyInput.ctrl(unicode.toChar().lowercaseChar())
        }
        val ignoredMeta = if (engine.ignoresCapsLock) KeyEvent.META_CAPS_LOCK_ON else 0
        val unicode = event.getUnicodeChar(event.metaState and ignoredMeta.inv())
        if (unicode == 0 || unicode and KeyCharacterMapCombining != 0) return KeyInput(special = SpecialKey.OTHER)
        val c = unicode.toChar()
        if (c == '\t' || c.isISOControl()) return KeyInput(special = SpecialKey.OTHER)
        return KeyInput.of(c)
    }

    private fun button(label: String, onClick: () -> Unit): Button =
        Button(this).apply {
            text = label
            isAllCaps = false
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            setOnClickListener { onClick() }
        }

    companion object {
        private const val KeyCharacterMapCombining = android.view.KeyCharacterMap.COMBINING_ACCENT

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
