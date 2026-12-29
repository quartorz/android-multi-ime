package red.quart.androidskk.core

/**
 * ローマ字をひらがなに変換する。入力途中のローマ字は [pending] に保持する。
 */
class RomajiConverter(private val table: Map<String, String> = RomajiTable.DEFAULT) {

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

    /** [next] の直前で区切るために [flush] する。[next] と同じ子音なら「っ」になる。 */
    fun flushBefore(next: Char): String {
        val c = next.lowercaseChar()
        if (pending != c.toString() || c !in CONSONANTS) return flush()
        pending = ""
        return "っ"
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
    }
}
