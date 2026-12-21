package io.github.quartorz.androidskk.core

object Kana {
    /** ひらがなをカタカナにする。ひらがな以外はそのまま。 */
    fun toKatakana(s: CharSequence): String = buildString(s.length) {
        for (c in s) append(if (c in 'ぁ'..'ゖ') c + 0x60 else c)
    }

    /** ASCII の印字可能文字を全角にする。 */
    fun toZenkaku(c: Char): Char = when (c) {
        ' ' -> '　'
        in '!'..'~' -> c + 0xFEE0
        else -> c
    }
}
