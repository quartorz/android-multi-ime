package red.quart.androidskk.core

import java.io.BufferedReader

/** 倉頡の符号から字を引く表。 */
class CangjieTable private constructor(private val entries: Map<String, List<String>>) {

    fun lookup(code: String): List<String> = entries[code].orEmpty()

    companion object {
        /** ibus-table 形式の表を読む。候補は頻度の高い順、同じなら表の順に並べる。 */
        fun parse(reader: BufferedReader): CangjieTable {
            val rows = HashMap<String, MutableList<Pair<String, Int>>>()
            var inTable = false
            reader.forEachLine { line ->
                when {
                    line == "BEGIN_TABLE" -> inTable = true
                    line == "END_TABLE" -> inTable = false
                    inTable -> {
                        val columns = line.split('\t')
                        if (columns.size >= 3 && columns[0].all { it in 'a'..'z' }) {
                            rows.getOrPut(columns[0]) { ArrayList(1) } +=
                                columns[1] to (columns[2].trim().toIntOrNull() ?: 0)
                        }
                    }
                }
            }
            require(rows.isNotEmpty()) { "倉頡の表が空です" }
            return CangjieTable(rows.mapValues { (_, v) -> v.sortedByDescending { it.second }.map { it.first }.distinct() })
        }
    }
}
