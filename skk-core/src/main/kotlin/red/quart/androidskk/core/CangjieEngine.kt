package red.quart.androidskk.core

/**
 * 倉頡入力。
 * スペースで変換し、候補が 1 つなら確定する。複数なら SKK と同じ操作で選ぶ。
 * スペースで次、x で前の候補に移り、5 個目からは一覧にして asdfjkl で選ぶ。
 *
 * @param table 字の表。読み込み中は null を返す。
 */
class CangjieEngine(private val table: () -> CangjieTable?) : InputEngine {
    private val code = StringBuilder()
    private var candidates: List<String> = emptyList()
    private var index = 0
    private var selecting = false

    override val modeLabel = "倉頡"
    override val isComposing get() = code.isNotEmpty()

    override val composingText: String
        get() = if (selecting) candidates[index] else code.map { RADICALS[it - 'a'] }.joinToString("")

    override fun stripState() = StripState(
        modeLabel = modeLabel,
        candidates = candidates.map { Candidate(it) },
        selectedIndex = if (selecting) index else -1,
        labels = if (inListPhase()) {
            currentPage().mapIndexed { i, candidateIndex -> candidateIndex to LABELS[i].uppercaseChar() }.toMap()
        } else {
            emptyMap()
        },
        message = when {
            table() == null -> "倉頡の表を読み込み中です"
            isComposing && candidates.isEmpty() -> "該当する字がありません"
            else -> null
        },
    )

    override fun reset() {
        code.setLength(0)
        candidates = emptyList()
        index = 0
        selecting = false
    }

    override fun selectCandidate(candidateIndex: Int): HandleResult {
        val word = candidates.getOrNull(candidateIndex) ?: return HandleResult(true, "")
        reset()
        return HandleResult(true, word)
    }

    override fun handle(key: KeyInput): HandleResult {
        val c = key.char
        if (key.ctrl) {
            if (!isComposing) return PASS
            if (c == 'g') cancel()
            return CONSUMED
        }
        when (key.special) {
            SpecialKey.BACKSPACE -> {
                if (!isComposing) return PASS
                if (selecting) {
                    cancel()
                } else {
                    code.setLength(code.length - 1)
                    updateCandidates()
                }
                return CONSUMED
            }
            SpecialKey.ESCAPE -> {
                if (!isComposing) return PASS
                cancel()
                return CONSUMED
            }
            SpecialKey.ENTER -> {
                if (!isComposing) return PASS
                if (selecting) return selectCandidate(index)
                val raw = code.toString()
                reset()
                return HandleResult(true, raw)
            }
            SpecialKey.OTHER -> return HandleResult(false, takeCurrent())
            null -> {}
        }
        c ?: return PASS

        if (selecting) {
            if (inListPhase()) {
                val page = currentPage()
                val labelIndex = LABELS.indexOf(c.lowercaseChar())
                if (labelIndex in page.indices) return selectCandidate(page[labelIndex])
                if (c != ' ' && c != 'x') return CONSUMED
            }
            when (c) {
                ' ' -> {
                    val next = if (index < INLINE_COUNT) index + 1 else index + PAGE_SIZE
                    if (next < candidates.size) index = next
                    return CONSUMED
                }
                'x' -> {
                    when {
                        index == 0 -> cancel()
                        index <= INLINE_COUNT -> index--
                        else -> index -= PAGE_SIZE
                    }
                    return CONSUMED
                }
            }
        } else if (isComposing) {
            when (c) {
                ' ' -> {
                    if (candidates.size == 1) return selectCandidate(0)
                    selecting = candidates.isNotEmpty()
                    return CONSUMED
                }
                in 'a'..'z' -> {
                    if (code.length < MAX_CODE_LENGTH) {
                        code.append(c)
                        updateCandidates()
                    }
                    return CONSUMED
                }
            }
        }

        // 選択中の候補を確定してから、そのキーを新しい入力として扱う
        val commit = takeCurrent()
        if (c in 'a'..'z') {
            code.append(c)
            updateCandidates()
            return HandleResult(true, commit)
        }
        val punctuation = PUNCTUATION[c] ?: return HandleResult(false, commit)
        return HandleResult(true, commit + punctuation)
    }

    /** 候補の選択中なら符号の入力に戻り、そうでなければ入力を捨てる。 */
    private fun cancel() {
        if (selecting) {
            selecting = false
            index = 0
        } else {
            reset()
        }
    }

    private fun inListPhase() = selecting && index >= INLINE_COUNT

    private fun currentPage() = (index until minOf(index + PAGE_SIZE, candidates.size)).toList()

    /** 選択中または先頭の候補を取り出し、入力を終える。候補がなければ空文字列。 */
    private fun takeCurrent(): String {
        val word = candidates.getOrNull(index).orEmpty()
        reset()
        return word
    }

    private fun updateCandidates() {
        candidates = table()?.lookup(code.toString()).orEmpty()
        index = 0
    }

    companion object {
        private const val INLINE_COUNT = SkkEngine.INLINE_COUNT
        private const val PAGE_SIZE = SkkEngine.PAGE_SIZE
        private const val LABELS = SkkEngine.LABELS
        const val MAX_CODE_LENGTH = 5
        private const val RADICALS = "日月金木水火土竹戈十大中一弓人心手口尸廿山女田難卜重"
        private val PASS = HandleResult(false, "")
        private val CONSUMED = HandleResult(true, "")
        private val PUNCTUATION = mapOf(
            ',' to "，", '.' to "。", '?' to "？", '!' to "！", ':' to "：", ';' to "；",
            '(' to "（", ')' to "）", '[' to "「", ']' to "」", '{' to "『", '}' to "』",
            '<' to "《", '>' to "》", '\\' to "、",
        )
    }
}
