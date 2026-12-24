package red.quart.androidskk.core

enum class SoftKeyType {
    CHAR, SPACE, SHIFT, CTRL, ESCAPE, BACKSPACE, ENTER, LEFT, RIGHT,

    /** 入力方式の切り替え。 */
    METHOD,

    /** Ctrl+J。 */
    KANA,

    /** 数字用の配列と通常の配列の切り替え。 */
    NUMBER_TOGGLE,
    HIDE,
}

/**
 * 画面キーボードのキー。
 *
 * @property shifted Shift を付けたときの文字。なければ null。
 * @property scanCode 物理キーボードで同じ位置にあるキーのスキャンコード。
 * @property width 幅。[SoftKeyLayout.columns] を行全体とする。
 * @property rows 高さ（行数）。
 */
data class SoftKey(
    val type: SoftKeyType,
    val width: Float = 1f,
    val char: Char? = null,
    val shifted: Char? = null,
    val scanCode: Int = 0,
    val rows: Int = 1,
) {
    /** 物理キーボードで打ったときと同じ [KeyInput] にする。文字を持たないキーでは null。 */
    fun toKeyInput(shift: Boolean, ctrl: Boolean): KeyInput? {
        when (type) {
            SoftKeyType.ESCAPE -> return KeyInput.ESCAPE
            SoftKeyType.BACKSPACE -> return KeyInput.BACKSPACE
            SoftKeyType.ENTER -> return KeyInput.ENTER
            SoftKeyType.LEFT, SoftKeyType.RIGHT -> return KeyInput.OTHER
            SoftKeyType.KANA -> return KeyInput.ctrl('j')
            else -> {}
        }
        val base = char ?: return null
        val c = if (shift) shifted ?: base else base
        return KeyInput(char = if (ctrl) c.lowercaseChar() else c, ctrl = ctrl, shift = shift, scanCode = scanCode)
    }
}

class SoftKeyLayout(val columns: Float, val rows: List<List<SoftKey>>) {
    companion object {
        /** JIS 配列。 */
        val STANDARD = standard(arabic = false, numberField = false)

        /** 1 の左に ذ を置き、^ と ¥ を省いた配列。 */
        val ARABIC = standard(arabic = true, numberField = false)

        /** 数字欄で記号を打つための配列。 */
        val STANDARD_IN_NUMBER_FIELD = standard(arabic = false, numberField = true)

        /** US 配列。 */
        val US = us(numberField = false)

        /** 数字欄で記号を打つための US 配列。 */
        val US_IN_NUMBER_FIELD = us(numberField = true)

        val NUMBER = SoftKeyLayout(
            4f,
            listOf(
                chars("123", "   ", 2) + SoftKey(SoftKeyType.BACKSPACE),
                chars("456-", "    ", 5),
                chars("789.", "    ", 8),
                chars("*0#", "   ", 0) + SoftKey(SoftKeyType.ENTER),
                listOf(
                    SoftKey(SoftKeyType.NUMBER_TOGGLE),
                    SoftKey(SoftKeyType.LEFT),
                    SoftKey(SoftKeyType.RIGHT),
                    SoftKey(SoftKeyType.HIDE),
                ),
            ),
        )

        private fun standard(arabic: Boolean, numberField: Boolean): SoftKeyLayout {
            val digits = chars("1234567890-", "!\"#\$%&'() =", 2)
            val first = if (arabic) {
                listOf(SoftKey(SoftKeyType.CHAR, char = '`', shifted = '~', scanCode = 41)) + digits +
                    SoftKey(SoftKeyType.BACKSPACE, 3f)
            } else {
                digits + char('^', '~', 13) + char('¥', '|', 124) + SoftKey(SoftKeyType.BACKSPACE, 2f)
            }
            return SoftKeyLayout(
                15f,
                listOf(
                    first,
                    listOf(SoftKey(SoftKeyType.ESCAPE, 1.5f)) + letters("qwertyuiop", 16) + char('@', '`', 26) +
                        char('[', '{', 27).copy(width = 1.25f) + SoftKey(SoftKeyType.ENTER, 1.25f, rows = 2),
                    listOf(SoftKey(SoftKeyType.CTRL, 1.75f)) + letters("asdfghjkl", 30) + char(';', '+', 39) +
                        char(':', '*', 40) + char(']', '}', 43),
                    listOf(SoftKey(SoftKeyType.SHIFT, 2.25f)) + letters("zxcvbnm", 44) + char(',', '<', 51) +
                        char('.', '>', 52) + char('/', '?', 53) + char('\\', '_', 89) +
                        SoftKey(SoftKeyType.SHIFT, 1.75f),
                    bottomRow(numberField),
                ),
            )
        }

        private fun us(numberField: Boolean) = SoftKeyLayout(
            15f,
            listOf(
                listOf(char('`', '~', 41)) + chars("1234567890-=", "!@#\$%^&*()_+", 2) +
                    SoftKey(SoftKeyType.BACKSPACE, 2f),
                listOf(SoftKey(SoftKeyType.ESCAPE, 1.5f)) + letters("qwertyuiop", 16) + char('[', '{', 26) +
                    char(']', '}', 27) + char('\\', '|', 43).copy(width = 1.5f),
                listOf(SoftKey(SoftKeyType.CTRL, 1.75f)) + letters("asdfghjkl", 30) + char(';', ':', 39) +
                    char('\'', '"', 40) + SoftKey(SoftKeyType.ENTER, 2.25f),
                listOf(SoftKey(SoftKeyType.SHIFT, 2.25f)) + letters("zxcvbnm", 44) + char(',', '<', 51) +
                    char('.', '>', 52) + char('/', '?', 53) + SoftKey(SoftKeyType.SHIFT, 2.75f),
                bottomRow(numberField),
            ),
        )

        private fun bottomRow(numberField: Boolean) = listOf(
            SoftKey(if (numberField) SoftKeyType.NUMBER_TOGGLE else SoftKeyType.METHOD, 1.5f),
            SoftKey(SoftKeyType.KANA, 1.75f),
            SoftKey(SoftKeyType.SPACE, 7.25f, char = ' ', scanCode = 57),
            SoftKey(SoftKeyType.LEFT, 1.25f),
            SoftKey(SoftKeyType.RIGHT, 1.25f),
            SoftKey(SoftKeyType.HIDE, 2f),
        )

        private fun char(base: Char, shifted: Char?, scanCode: Int) =
            SoftKey(SoftKeyType.CHAR, char = base, shifted = shifted, scanCode = scanCode)

        /** [shifted] の空白は、Shift を付けた文字がないことを表す。 */
        private fun chars(base: String, shifted: String, firstScanCode: Int) =
            base.mapIndexed { i, c -> char(c, shifted[i].takeIf { it != ' ' }, firstScanCode + i) }

        private fun letters(keys: String, firstScanCode: Int) =
            keys.mapIndexed { i, c -> char(c, c.uppercaseChar(), firstScanCode + i) }
    }
}

/** キーに表示する文字。[sub] は隅に小さく表示する。 */
data class SoftKeyLabel(val main: String, val sub: String = "")

enum class SoftKeyLabels {
    LATIN {
        override fun of(key: SoftKey, shift: Boolean): SoftKeyLabel {
            val base = key.char ?: return SoftKeyLabel("")
            val shifted = key.shifted ?: return SoftKeyLabel(base.toString())
            return when {
                shift -> SoftKeyLabel(shifted.toString())
                base.isLetter() -> SoftKeyLabel(base.toString())
                else -> SoftKeyLabel(base.toString(), shifted.toString())
            }
        }
    },
    ARABIC {
        override fun of(key: SoftKey, shift: Boolean): SoftKeyLabel {
            if (key.char == null) return SoftKeyLabel("")
            val main = mark(output(ArabicEngine(), key, shift))
            val sub = if (shift) "" else mark(output(ArabicEngine(), key, true))
            return SoftKeyLabel(main, if (sub == main) "" else sub)
        }
    }, ;

    abstract fun of(key: SoftKey, shift: Boolean): SoftKeyLabel

    /** キーを打ったときに入る文字列。 */
    protected fun output(engine: InputEngine, key: SoftKey, shift: Boolean): String {
        val input = key.toKeyInput(shift, ctrl = false) ?: return ""
        val result = engine.handle(input)
        return if (result.consumed) result.commit else input.char.toString()
    }

    /** 単独では見えない母音記号に、点線の円を付ける。 */
    protected fun mark(text: String): String =
        if (text.isNotEmpty() && text[0].category == CharCategory.NON_SPACING_MARK) "\u25CC$text" else text
}
