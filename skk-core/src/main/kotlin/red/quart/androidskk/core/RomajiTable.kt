package red.quart.androidskk.core

/**
 * ローマ字かな変換表。1 行に「入力<TAB>出力」を書いたテキストで表す。
 * 入力のスペースは \s と書く。# で始まる行と空行は無視する。
 */
object RomajiTable {
    private const val RESOURCE = "default_rules.tsv"

    /** 組み込みの変換表のテキスト。 */
    val DEFAULT_TEXT: String by lazy {
        val stream = RomajiTable::class.java.getResourceAsStream(RESOURCE)
            ?: error("$RESOURCE not found")
        stream.use { String(it.readBytes(), Charsets.UTF_8) }
    }

    val DEFAULT: Map<String, String> by lazy { parse(DEFAULT_TEXT) }

    /** @throws IllegalArgumentException 書式が正しくない行があるとき */
    fun parse(text: String): Map<String, String> {
        val table = LinkedHashMap<String, String>()
        text.lineSequence().forEachIndexed { i, rawLine ->
            val line = rawLine.removeSuffix("\r")
            if (line.isEmpty() || line.startsWith("#")) return@forEachIndexed
            val tab = line.indexOf('\t')
            require(tab > 0 && tab < line.length - 1) { "${i + 1} 行目: 入力と出力をタブで区切ってください" }
            val input = line.substring(0, tab).replace("\\s", " ")
            require(input.none { it in 'A'..'Z' }) { "${i + 1} 行目: 入力に大文字は使えません" }
            table[input] = line.substring(tab + 1)
        }
        require(table.isNotEmpty()) { "規則が 1 つもありません" }
        return table
    }
}
