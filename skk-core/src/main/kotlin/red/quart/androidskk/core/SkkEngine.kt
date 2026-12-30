package red.quart.androidskk.core

enum class InputMode(val label: String) {
    HIRAGANA("かな"),
    KATAKANA("カナ"),
    HANKAKU_KATAKANA("半ｶﾅ"),
    ASCII("英数"),
    ZENKAKU("全英"),
}

enum class SpecialKey { ENTER, BACKSPACE, ESCAPE, OTHER }

/**
 * キー入力。[char] は Shift を反映した文字（大文字なら Shift 付き）。
 * Ctrl 付きのときは [char] に小文字を入れ、[ctrl] を true にする。
 * [scanCode] は Linux のキーコードで、キーの物理的な位置を表す。不明なら 0。
 */
data class KeyInput(
    val char: Char? = null,
    val special: SpecialKey? = null,
    val ctrl: Boolean = false,
    val shift: Boolean = false,
    val scanCode: Int = 0,
) {
    companion object {
        fun of(c: Char) = KeyInput(char = c)
        fun ctrl(c: Char) = KeyInput(char = c, ctrl = true)
        val ENTER = KeyInput(special = SpecialKey.ENTER)
        val BACKSPACE = KeyInput(special = SpecialKey.BACKSPACE)
        val ESCAPE = KeyInput(special = SpecialKey.ESCAPE)
        val OTHER = KeyInput(special = SpecialKey.OTHER)
    }
}

/**
 * @property consumed false ならキーをアプリにそのまま渡す。
 * @property commit 確定した文字列。キーをアプリに渡す場合は、渡す前に確定させる。
 */
data class HandleResult(val consumed: Boolean, val commit: String)

/** 入力モードと変換候補の表示用の状態。 */
data class StripState(
    val modeLabel: String,
    val candidates: List<Candidate> = emptyList(),
    val selectedIndex: Int = -1,
    /** 候補の位置と、それを選ぶキー。 */
    val labels: Map<Int, Char> = emptyMap(),
    val message: String? = null,
    val shortcuts: List<Shortcut> = emptyList(),
)

/** [keys] を同時に押したときの動作。 */
data class Shortcut(val keys: List<String>, val action: String) {
    constructor(key: String, action: String) : this(listOf(key), action)
}

class SkkEngine(
    private val dictionary: SkkDictionary,
    private val userDictionary: UserDictionary,
    initialMode: InputMode = InputMode.HIRAGANA,
    private var romajiTable: Map<String, String> = RomajiTable.DEFAULT,
    /** 辞書に候補がないとき、[remoteQuery] で外部に問い合わせるか。 */
    private val remoteLookupEnabled: () -> Boolean = { false },
    /** 確定・登録した語をユーザー辞書に記録するか。 */
    private val learningEnabled: () -> Boolean = { true },
) : InputEngine {
    private enum class Phase { NORMAL, PREEDIT, SEARCH, CONVERT, REGISTER }

    var mode: InputMode = initialMode
        private set

    private var phase = Phase.NORMAL
    private var romaji = RomajiConverter(romajiTable)
    private val out = StringBuilder()

    // ▽
    private val reading = StringBuilder()
    private var abbrev = false
    private var okuriConsonant: Char? = null
    private val okuriKana = StringBuilder()

    // ▼
    private var convKey = ""
    private var convReading = ""
    private var convOkuri = ""
    private var candidates: List<Candidate> = emptyList()
    private var index = 0

    // 外部への問い合わせ
    private var ownQuery: RemoteQuery? = null
    private val queuedKeys = mutableListOf<KeyInput>()

    // 辞書登録
    private var child: SkkEngine? = null
    private val registeringWord = StringBuilder()

    override val modeLabel: String get() = mode.label

    override val isComposing: Boolean
        get() = phase != Phase.NORMAL || romaji.pending.isNotEmpty()

    /** 大文字が ▽ や送り仮名の始まりを表すため、Caps Lock を無視して文字を決めるべき状態か。 */
    val ignoresCapsLock: Boolean
        get() = child?.ignoresCapsLock ?: (mode != InputMode.ASCII && mode != InputMode.ZENKAKU)

    override fun handle(key: KeyInput): HandleResult {
        out.setLength(0)
        val consumed = when (phase) {
            Phase.NORMAL -> handleNormal(key)
            Phase.PREEDIT -> handlePreedit(key)
            Phase.SEARCH -> handleSearch(key)
            Phase.CONVERT -> handleConvert(key)
            Phase.REGISTER -> handleRegister(key)
        }
        return HandleResult(consumed, out.toString())
    }

    /** 候補一覧から [candidateIndex] 番目を選んで確定する（タップ用）。 */
    override fun selectCandidate(candidateIndex: Int): HandleResult {
        out.setLength(0)
        when (phase) {
            Phase.CONVERT -> if (candidateIndex in candidates.indices) {
                index = candidateIndex
                commitCandidate()
            }
            Phase.REGISTER -> registeringWord.append(child!!.selectCandidate(candidateIndex).commit)
            else -> {}
        }
        return HandleResult(true, out.toString())
    }

    /** 結果を待っている問い合わせ。なければ null。 */
    val remoteQuery: RemoteQuery?
        get() = child?.remoteQuery ?: ownQuery

    /**
     * [query] の結果を渡す。候補がなければ辞書登録に移る。
     * 待っている間に打たれたキーは、ここで処理する。すでに待っていない問い合わせなら null。
     */
    fun deliverRemote(query: RemoteQuery, words: List<String>): HandleResult? {
        if (phase == Phase.REGISTER) {
            val result = child!!.deliverRemote(query, words) ?: return null
            registeringWord.append(result.commit)
            return HandleResult(true, "")
        }
        if (phase != Phase.SEARCH || query !== ownQuery) return null
        val keys = queuedKeys.toList()
        clearSearch()
        candidates = RemoteCandidates.toDictionaryWords(query, words).map { Candidate(it) }
        if (candidates.isEmpty()) startRegistration() else phase = Phase.CONVERT

        val commit = StringBuilder()
        for (key in keys) {
            val result = handle(key)
            commit.append(result.commit)
            if (!result.consumed && key.char != null) commit.append(key.char)
        }
        return HandleResult(true, commit.toString())
    }

    /** 入力途中の状態をすべて捨てる。入力モードは保つ。 */
    override fun reset() {
        phase = Phase.NORMAL
        romaji.clear()
        clearPreedit()
        clearSearch()
        candidates = emptyList()
        child = null
        registeringWord.setLength(0)
    }

    fun setRomajiTable(table: Map<String, String>) {
        reset()
        romajiTable = table
        romaji = RomajiConverter(table)
    }

    fun setMode(newMode: InputMode) {
        reset()
        mode = newMode
    }

    override val composingText: String
        get() = when (phase) {
            Phase.NORMAL -> romaji.pending
            Phase.PREEDIT -> buildString {
                append('▽')
                append(if (abbrev) reading else kana(reading))
                if (okuriConsonant != null) append('*').append(kana(okuriKana))
                append(romaji.pending)
            }
            Phase.SEARCH -> "▽" + registrationTitle()
            Phase.CONVERT -> "▼" + candidates[index].word + kana(convOkuri)
            Phase.REGISTER -> "[" + registrationTitle() + "]" + registeringWord + child!!.composingText
        }

    override fun stripState(): StripState = when (phase) {
        Phase.REGISTER -> {
            val childState = child!!.stripState()
            childState.copy(message = childState.message ?: "辞書登録: ${registrationTitle()}")
        }
        Phase.CONVERT -> StripState(
            modeLabel = mode.label,
            candidates = candidates,
            selectedIndex = index,
            labels = if (inListPhase()) {
                currentPage().mapIndexed { i, candidateIndex -> candidateIndex to LABELS[i].uppercaseChar() }.toMap()
            } else {
                emptyMap()
            },
        )
        Phase.SEARCH -> StripState(modeLabel = mode.label, message = "問い合わせ中…")
        Phase.PREEDIT -> StripState(modeLabel = if (abbrev) "abbrev" else mode.label)
        Phase.NORMAL -> StripState(modeLabel = mode.label)
    }

    // ---- 通常 ----

    private fun handleNormal(key: KeyInput): Boolean {
        val c = key.char
        when (mode) {
            InputMode.ASCII -> {
                if (key.ctrl && c == 'j') {
                    mode = InputMode.HIRAGANA
                    return true
                }
                return false
            }
            InputMode.ZENKAKU -> {
                if (key.ctrl && c == 'j') {
                    mode = InputMode.HIRAGANA
                    return true
                }
                if (c != null && !key.ctrl) {
                    out.append(Kana.toZenkaku(c))
                    return true
                }
                return false
            }
            InputMode.HIRAGANA, InputMode.KATAKANA, InputMode.HANKAKU_KATAKANA -> {}
        }

        if (key.ctrl) {
            when {
                c == 'j' -> {
                    out.append(kana(romaji.flush()))
                    mode = InputMode.HIRAGANA
                }
                c == 'q' -> {
                    out.append(kana(romaji.flush()))
                    mode = if (mode == InputMode.HANKAKU_KATAKANA) InputMode.HIRAGANA else InputMode.HANKAKU_KATAKANA
                }
                c == 'g' && romaji.pending.isNotEmpty() -> romaji.clear()
                else -> return false
            }
            return true
        }
        when (key.special) {
            SpecialKey.BACKSPACE -> return romaji.backspace()
            SpecialKey.ESCAPE -> {
                if (romaji.pending.isEmpty()) return false
                romaji.clear()
                return true
            }
            SpecialKey.ENTER, SpecialKey.OTHER -> {
                out.append(kana(romaji.flush()))
                return false
            }
            null -> {}
        }
        c ?: return false

        if (c == 'L') {
            romaji.clear()
            mode = InputMode.ZENKAKU
            return true
        }
        if (c == 'Q' && !romaji.accepts(c)) {
            out.append(kana(romaji.flush()))
            startPreedit(abbrev = false)
            return true
        }
        if (c in 'A'..'Z') {
            // 続きになるローマ字（"kA" の "k" など）は ▽ に引き継ぎ、そうでなければ確定させる
            if (!romaji.accepts(c)) out.append(kana(romaji.flushBefore(c)))
            startPreedit(abbrev = false)
            reading.append(romaji.input(c))
            return true
        }
        if (!romaji.accepts(c)) {
            when (c) {
                'l' -> {
                    romaji.clear()
                    mode = InputMode.ASCII
                    return true
                }
                'q' -> {
                    romaji.clear()
                    mode = if (mode == InputMode.HIRAGANA) InputMode.KATAKANA else InputMode.HIRAGANA
                    return true
                }
                '/' -> {
                    romaji.clear()
                    startPreedit(abbrev = true)
                    return true
                }
            }
        }
        // z! と z? は半角カナ入力でも全角にする
        val zenkaku = romaji.pending == "z" && c in "!?"
        val text = romaji.input(c)
        out.append(if (zenkaku) text else kana(text))
        return true
    }

    // ---- ▽ ----

    private fun startPreedit(abbrev: Boolean) {
        clearPreedit()
        phase = Phase.PREEDIT
        this.abbrev = abbrev
    }

    private fun clearPreedit() {
        reading.setLength(0)
        abbrev = false
        okuriConsonant = null
        okuriKana.setLength(0)
    }

    private fun handlePreedit(key: KeyInput): Boolean {
        val c = key.char
        if (key.ctrl) {
            when (c) {
                'j' -> commitPreedit()
                'g' -> cancelPreedit()
                'q' -> {
                    val target = if (okuriConsonant != null) okuriKana else reading
                    target.append(romaji.flush())
                    out.append(Kana.toHankakuKatakana(reading)).append(Kana.toHankakuKatakana(okuriKana))
                    endPreedit()
                }
            }
            return true
        }
        when (key.special) {
            SpecialKey.ENTER -> {
                commitPreedit()
                return true
            }
            SpecialKey.ESCAPE -> {
                cancelPreedit()
                return true
            }
            SpecialKey.BACKSPACE -> {
                preeditBackspace()
                return true
            }
            SpecialKey.OTHER -> {
                commitPreedit()
                return false
            }
            null -> {}
        }
        c ?: return true

        if (abbrev) {
            if (c == ' ') {
                convertPreedit()
            } else {
                reading.append(c)
            }
            return true
        }
        if (okuriConsonant != null) {
            feedOkuri(c.lowercaseChar())
            return true
        }
        if (!romaji.accepts(c)) {
            when (c) {
                ' ' -> {
                    convertPreedit()
                    return true
                }
                AFFIX -> {
                    reading.append(romaji.flush())
                    if (!reading.endsWith(AFFIX)) reading.append(AFFIX)
                    // 読みがあれば接頭辞として変換し、なければ接尾辞の入力を始める
                    if (reading.length > 1) convertPreedit()
                    return true
                }
                'Q' -> if (reading.isEmpty()) {
                    romaji.clear()
                    return true
                }
                'q' -> {
                    reading.append(romaji.flush())
                    out.append(if (mode == InputMode.HIRAGANA) Kana.toKatakana(reading) else reading)
                    endPreedit()
                    return true
                }
                'l' -> {
                    commitPreedit()
                    mode = InputMode.ASCII
                    return true
                }
                'L' -> {
                    commitPreedit()
                    mode = InputMode.ZENKAKU
                    return true
                }
            }
        }
        if (c in 'A'..'Z' && reading.isNotEmpty()) {
            startOkuri(c)
            return true
        }
        reading.append(romaji.input(c))
        return true
    }

    /** 大文字の [c] から送り仮名を始める。 */
    private fun startOkuri(c: Char) {
        val pending = romaji.pending
        val next = c.lowercaseChar()
        // 「KakU」「TorYa」のように途中から大文字なら、打ちかけのローマ字から送り仮名にする。「nN」は「ん」で区切る
        if (pending.isNotEmpty() && romaji.accepts(c) && pending + next != "nn") {
            okuriConsonant = pending[0]
        } else {
            reading.append(romaji.flushBefore(c))
            okuriConsonant = next
        }
        feedOkuri(next)
    }

    private fun feedOkuri(c: Char) {
        okuriKana.append(romaji.input(c))
        // 「っ」だけでは送り仮名が決まらないので、次のかなを待つ
        if (romaji.pending.isEmpty() && okuriKana.isNotEmpty() && okuriKana.last() != 'っ') {
            startConversion(
                key = reading.toString() + okuriConsonant,
                readingPart = reading.toString(),
                okuri = okuriKana.toString(),
            )
        }
    }

    private fun convertPreedit() {
        if (!abbrev) reading.append(romaji.flush())
        if (reading.isEmpty()) {
            endPreedit()
            return
        }
        startConversion(key = reading.toString(), readingPart = reading.toString(), okuri = "")
    }

    private fun preeditBackspace() {
        if (okuriConsonant != null) {
            if (!romaji.backspace() && okuriKana.isNotEmpty()) okuriKana.setLength(okuriKana.length - 1)
            if (romaji.pending.isEmpty() && okuriKana.isEmpty()) okuriConsonant = null
            return
        }
        if (romaji.backspace()) return
        if (reading.isNotEmpty()) {
            reading.setLength(reading.length - 1)
            return
        }
        endPreedit()
    }

    private fun commitPreedit() {
        if (abbrev) {
            out.append(reading)
        } else {
            reading.append(romaji.flush())
            out.append(kana(reading)).append(kana(okuriKana))
        }
        endPreedit()
    }

    private fun cancelPreedit() {
        romaji.clear()
        endPreedit()
    }

    private fun endPreedit() {
        romaji.clear()
        clearPreedit()
        phase = Phase.NORMAL
    }

    // ---- ▼ ----

    private fun startConversion(key: String, readingPart: String, okuri: String) {
        romaji.clear()
        convKey = key
        convReading = readingPart
        convOkuri = okuri
        candidates = dictionary.lookup(key)
        index = 0
        when {
            candidates.isNotEmpty() -> phase = Phase.CONVERT
            remoteLookupEnabled() -> {
                phase = Phase.SEARCH
                val text = if (abbrev) readingPart else readingPart.trim(AFFIX)
                ownQuery = RemoteQuery(text = text + okuri, okuri = okuri)
            }
            else -> startRegistration()
        }
    }

    // ---- 問い合わせ中 ----

    private fun handleSearch(key: KeyInput): Boolean {
        val cancelled = key.special == SpecialKey.ESCAPE || key.special == SpecialKey.BACKSPACE ||
            (key.ctrl && key.char == 'g')
        val committed = key.special == SpecialKey.ENTER || key.special == SpecialKey.OTHER ||
            (key.ctrl && key.char == 'j')
        when {
            key.ctrl && key.char == 'q' -> commitReadingAsHankaku()
            cancelled -> backToPreedit()
            committed -> {
                val text = convReading + convOkuri
                out.append(if (abbrev) text else kana(text))
                finishConversion()
                return key.special != SpecialKey.OTHER
            }
            !key.ctrl && key.char != null -> queuedKeys += key
        }
        return true
    }

    private fun clearSearch() {
        ownQuery = null
        queuedKeys.clear()
    }

    private fun handleConvert(key: KeyInput): Boolean {
        val c = key.char
        if (key.ctrl) {
            when (c) {
                'j' -> commitCandidate()
                'g' -> backToPreedit()
                'q' -> commitReadingAsHankaku()
            }
            return true
        }
        when (key.special) {
            SpecialKey.ENTER -> {
                commitCandidate()
                return true
            }
            SpecialKey.ESCAPE, SpecialKey.BACKSPACE -> {
                backToPreedit()
                return true
            }
            SpecialKey.OTHER -> {
                commitCandidate()
                return false
            }
            null -> {}
        }
        c ?: return true

        if (inListPhase()) {
            val page = currentPage()
            val labelIndex = LABELS.indexOf(c.lowercaseChar())
            if (labelIndex >= 0) {
                if (labelIndex < page.size) {
                    index = page[labelIndex]
                    commitCandidate()
                }
                return true
            }
        }
        when (c) {
            ' ' -> {
                val next = if (index < INLINE_COUNT) {
                    index + 1
                } else {
                    index - (index - INLINE_COUNT) % PAGE_SIZE + PAGE_SIZE
                }
                if (next >= candidates.size) startRegistration() else index = next
            }
            'x' -> when {
                index == 0 -> backToPreedit()
                index <= INLINE_COUNT -> index--
                else -> index = maxOf(INLINE_COUNT, index - PAGE_SIZE)
            }
            else -> {
                if (inListPhase()) return true
                // 候補を確定し、そのキーを通常の入力として扱う
                commitCandidate()
                if (c == AFFIX) {
                    startPreedit(abbrev = false)
                    reading.append(AFFIX)
                    return true
                }
                return handleNormal(key)
            }
        }
        return true
    }

    private fun inListPhase() = index >= INLINE_COUNT

    private fun currentPage(): List<Int> = (index until minOf(index + PAGE_SIZE, candidates.size)).toList()

    private fun commitCandidate() {
        val word = candidates[index].word
        if (learningEnabled()) userDictionary.record(convKey, word)
        out.append(word).append(kana(convOkuri))
        finishConversion()
    }

    /** 候補ではなく、読みを半角カナで確定する。 */
    private fun commitReadingAsHankaku() {
        out.append(Kana.toHankakuKatakana(convReading + convOkuri))
        finishConversion()
    }

    private fun backToPreedit() {
        val wasAbbrev = abbrev
        val restored = convReading + convOkuri
        finishConversion()
        startPreedit(wasAbbrev)
        reading.append(restored)
    }

    private fun finishConversion() {
        clearSearch()
        candidates = emptyList()
        index = 0
        child = null
        registeringWord.setLength(0)
        endPreedit()
    }

    // ---- 辞書登録 ----

    private fun startRegistration() {
        phase = Phase.REGISTER
        child = SkkEngine(
            dictionary,
            userDictionary,
            romajiTable = romajiTable,
            remoteLookupEnabled = remoteLookupEnabled,
            learningEnabled = learningEnabled,
        )
        registeringWord.setLength(0)
    }

    private fun registrationTitle(): String =
        (if (abbrev) convReading else kana(convReading)) +
            (if (convOkuri.isNotEmpty()) "*" + kana(convOkuri) else "")

    private fun handleRegister(key: KeyInput): Boolean {
        val c = child!!
        if (!c.isComposing) {
            when {
                key.special == SpecialKey.ENTER ||
                    (key.ctrl && key.char == 'j' && c.mode == InputMode.HIRAGANA) -> {
                    finishRegistration()
                    return true
                }
                key.special == SpecialKey.ESCAPE || (key.ctrl && key.char == 'g') -> {
                    cancelRegistration()
                    return true
                }
                key.special == SpecialKey.BACKSPACE -> {
                    if (registeringWord.isNotEmpty()) registeringWord.setLength(registeringWord.length - 1)
                    return true
                }
            }
        }
        val result = c.handle(key)
        registeringWord.append(result.commit)
        if (!result.consumed && !key.ctrl && key.char != null) registeringWord.append(key.char)
        return true
    }

    private fun finishRegistration() {
        val word = registeringWord.toString()
        if (word.isEmpty()) {
            cancelRegistration()
            return
        }
        if (learningEnabled()) userDictionary.record(convKey, word)
        out.append(word).append(kana(convOkuri))
        finishConversion()
    }

    private fun cancelRegistration() {
        child = null
        registeringWord.setLength(0)
        if (candidates.isNotEmpty()) {
            phase = Phase.CONVERT
        } else {
            backToPreedit()
        }
    }

    private fun kana(s: CharSequence): String = when (mode) {
        InputMode.KATAKANA -> Kana.toKatakana(s)
        InputMode.HANKAKU_KATAKANA -> Kana.toHankakuKatakana(s)
        else -> s.toString()
    }

    companion object {
        /** スペースで 1 つずつ入力欄に出す候補の数。これを超えると一覧から選ぶ。 */
        /** 接頭辞の読みの末尾、または接尾辞の読みの先頭に付く記号。 */
        private const val AFFIX = '>'

        const val INLINE_COUNT = 4
        const val PAGE_SIZE = 7
        const val LABELS = "asdfjkl"
    }
}
