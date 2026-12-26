package red.quart.androidskk.core

object Kana {
    /** ひらがなをカタカナにする。ひらがな以外はそのまま。 */
    fun toKatakana(s: CharSequence): String = buildString(s.length) {
        for (c in s) append(if (c in 'ぁ'..'ゖ') c + 0x60 else c)
    }

    /** かなと、かなに伴う記号を半角カナにする。濁点・半濁点は別の文字になる。対応するものがない文字はそのまま。 */
    fun toHankakuKatakana(s: CharSequence): String = buildString(s.length) {
        for (c in toKatakana(s)) append(HANKAKU[c] ?: c)
    }

    private val HANKAKU: Map<Char, String> = buildMap {
        "。「」、・ヲァィゥェォャュョッーアイウエオカキクケコサシスセソタチツテトナニヌネノハヒフヘホマミムメモヤユヨラリルレロワン゛゜"
            .forEachIndexed { i, c -> put(c, ('\uFF61' + i).toString()) }
        "ガギグゲゴザジズゼゾダヂヅデド".zip("カキクケコサシスセソタチツテト")
            .forEach { (voiced, base) -> put(voiced, getValue(base) + 'ﾞ') }
        "バビブベボ".zip("ハヒフヘホ").forEach { (voiced, base) -> put(voiced, getValue(base) + 'ﾞ') }
        "パピプペポ".zip("ハヒフヘホ").forEach { (voiced, base) -> put(voiced, getValue(base) + 'ﾟ') }
        put('ヴ', "ｳﾞ")
        put('\u3099', "ﾞ")
        put('\u309A', "ﾟ")
        put('！', "!")
        put('？', "?")
        "ヮヰヱヵヶ".zip("ワイエカケ").forEach { (c, base) -> put(c, getValue(base)) }
    }

    /** ASCII の印字可能文字を全角にする。 */
    fun toZenkaku(c: Char): Char = when (c) {
        ' ' -> '　'
        in '!'..'~' -> c + 0xFEE0
        else -> c
    }
}
