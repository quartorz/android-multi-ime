package red.quart.androidskk.core

/** キー入力を受け取り、確定文字列・未確定文字列・候補を返す入力方式。 */
interface InputEngine {
    val composingText: String
    val isComposing: Boolean

    /** 帯とカーソル近くに表示するモード名。 */
    val modeLabel: String

    fun handle(key: KeyInput): HandleResult
    fun selectCandidate(candidateIndex: Int): HandleResult
    fun stripState(): StripState

    /** 入力途中の状態を捨てる。入力モードは保つ。 */
    fun reset()
}

/** Ctrl+J で [inner] と英数入力を切り替えられるようにする。入力途中なら確定だけを行う。 */
class AsciiToggleEngine(private val inner: InputEngine) : InputEngine {
    private var ascii = false

    override val composingText get() = inner.composingText
    override val isComposing get() = inner.isComposing
    override val modeLabel get() = if (ascii) InputMode.ASCII.label else inner.modeLabel

    /** Ctrl+J での切り替え先。 */
    val toggleLabel get() = if (ascii) inner.modeLabel else InputMode.ASCII.label

    override fun handle(key: KeyInput): HandleResult {
        if (key.ctrl && key.char == 'j') {
            if (inner.isComposing) return HandleResult(true, inner.handle(KeyInput.OTHER).commit)
            ascii = !ascii
            return HandleResult(true, "")
        }
        return if (ascii) HandleResult(false, "") else inner.handle(key)
    }

    override fun selectCandidate(candidateIndex: Int) = inner.selectCandidate(candidateIndex)
    override fun stripState() = if (ascii) StripState(modeLabel) else inner.stripState()
    override fun reset() = inner.reset()
}
