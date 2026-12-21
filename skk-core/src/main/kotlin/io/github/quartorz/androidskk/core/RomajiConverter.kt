package io.github.quartorz.androidskk.core

/**
 * ローマ字をひらがなに変換する。入力途中のローマ字は [pending] に保持する。
 */
class RomajiConverter(private val table: Map<String, String> = DEFAULT_TABLE) {

    private val prefixes: Set<String> =
        table.keys.flatMap { k -> (1..k.length).map { k.substring(0, it) } }.toSet()
    private val hasLongerKey: Set<String> =
        table.keys.filter { k -> table.keys.any { it.length > k.length && it.startsWith(k) } }.toSet()

    var pending: String = ""
        private set

    /** [c] が入力途中のローマ字の続きとして受け付けられるか。 */
    fun accepts(c: Char): Boolean = (pending + c.lowercaseChar()) in prefixes

    /** 1 文字入力し、確定したかなを返す。 */
    fun input(c: Char): String {
        val out = StringBuilder()
        feed(c.lowercaseChar(), out)
        return out.toString()
    }

    /** 入力途中のローマ字を確定させる。"n" は「ん」になり、それ以外は捨てる。 */
    fun flush(): String {
        val result = if (pending == "n") "ん" else ""
        pending = ""
        return result
    }

    fun clear() {
        pending = ""
    }

    /** 入力途中のローマ字を 1 文字消す。消すものがなければ false。 */
    fun backspace(): Boolean {
        if (pending.isEmpty()) return false
        pending = pending.dropLast(1)
        return true
    }

    private fun feed(c: Char, out: StringBuilder) {
        val candidate = pending + c
        if (candidate in prefixes) {
            val value = table[candidate]
            if (value != null && candidate !in hasLongerKey) {
                out.append(value)
                pending = ""
            } else {
                pending = candidate
            }
            return
        }
        when {
            pending.isEmpty() -> out.append(c)
            pending == "n" -> {
                out.append('ん')
                pending = ""
                feed(c, out)
            }
            pending.length == 1 && pending[0] == c && c in CONSONANTS -> {
                out.append('っ')
                pending = ""
                feed(c, out)
            }
            else -> {
                pending = ""
                feed(c, out)
            }
        }
    }

    companion object {
        private const val CONSONANTS = "bcdfghjkmpqrstvwxyz"

        val DEFAULT_TABLE: Map<String, String> = buildMap {
            fun row(prefix: String, kana: String) {
                val vowels = "aiueo"
                val list = kana.split(' ')
                for (i in vowels.indices) if (list[i] != "-") put(prefix + vowels[i], list[i])
            }
            row("", "あ い う え お")
            row("k", "か き く け こ")
            row("s", "さ し す せ そ")
            row("t", "た ち つ て と")
            row("n", "な に ぬ ね の")
            row("h", "は ひ ふ へ ほ")
            row("m", "ま み む め も")
            row("y", "や - ゆ いぇ よ")
            row("r", "ら り る れ ろ")
            row("w", "わ うぃ う うぇ を")
            row("g", "が ぎ ぐ げ ご")
            row("z", "ざ じ ず ぜ ぞ")
            row("d", "だ ぢ づ で ど")
            row("b", "ば び ぶ べ ぼ")
            row("p", "ぱ ぴ ぷ ぺ ぽ")
            row("f", "ふぁ ふぃ ふ ふぇ ふぉ")
            row("v", "ゔぁ ゔぃ ゔ ゔぇ ゔぉ")
            row("j", "じゃ じ じゅ じぇ じょ")
            row("ky", "きゃ きぃ きゅ きぇ きょ")
            row("sy", "しゃ しぃ しゅ しぇ しょ")
            row("sh", "しゃ し しゅ しぇ しょ")
            row("ty", "ちゃ ちぃ ちゅ ちぇ ちょ")
            row("ch", "ちゃ ち ちゅ ちぇ ちょ")
            row("cy", "ちゃ ちぃ ちゅ ちぇ ちょ")
            row("ny", "にゃ にぃ にゅ にぇ にょ")
            row("hy", "ひゃ ひぃ ひゅ ひぇ ひょ")
            row("my", "みゃ みぃ みゅ みぇ みょ")
            row("ry", "りゃ りぃ りゅ りぇ りょ")
            row("gy", "ぎゃ ぎぃ ぎゅ ぎぇ ぎょ")
            row("zy", "じゃ じぃ じゅ じぇ じょ")
            row("jy", "じゃ じぃ じゅ じぇ じょ")
            row("dy", "ぢゃ ぢぃ ぢゅ ぢぇ ぢょ")
            row("by", "びゃ びぃ びゅ びぇ びょ")
            row("py", "ぴゃ ぴぃ ぴゅ ぴぇ ぴょ")
            row("th", "てゃ てぃ てゅ てぇ てょ")
            row("dh", "でゃ でぃ でゅ でぇ でょ")
            row("ts", "つぁ つぃ つ つぇ つぉ")
            row("x", "ぁ ぃ ぅ ぇ ぉ")
            put("xya", "ゃ"); put("xyu", "ゅ"); put("xyo", "ょ")
            put("xtu", "っ"); put("xtsu", "っ"); put("xwa", "ゎ")
            put("xka", "ゕ"); put("xke", "ゖ")
            put("nn", "ん"); put("n'", "ん")
            put("-", "ー"); put(",", "、"); put(".", "。")
            put("[", "「"); put("]", "」")
            put("z,", "‥"); put("z-", "〜"); put("z.", "…"); put("z/", "・")
            put("zh", "←"); put("zj", "↓"); put("zk", "↑"); put("zl", "→")
            put("z[", "『"); put("z]", "』")
        }
    }
}
