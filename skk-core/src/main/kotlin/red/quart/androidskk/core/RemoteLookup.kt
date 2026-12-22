package red.quart.androidskk.core

/** 辞書にない語の外部への問い合わせ。[text] は送り仮名も含めた読み。 */
class RemoteQuery(val text: String, val okuri: String)

object RemoteCandidates {
    const val MAX_CANDIDATES = 25

    /**
     * 文節ごとの候補を、語全体の候補にまとめる。
     * 各文節の第 1 候補をつないだものを先頭に、1 文節ずつほかの候補に替えたものを続ける。
     */
    fun joinSegments(segments: List<List<String>>): List<String> {
        if (segments.isEmpty() || segments.any { it.isEmpty() }) return emptyList()
        val result = mutableListOf(segments.joinToString("") { it.first() })
        for (i in segments.indices) {
            for (alternative in segments[i].drop(1)) {
                result += segments.mapIndexed { j, s -> if (j == i) alternative else s.first() }.joinToString("")
            }
        }
        return result.distinct().take(MAX_CANDIDATES)
    }

    /** 読みと同じものを除き、送りありなら語尾の送り仮名を取り除いて辞書の候補と同じ形にする。 */
    fun toDictionaryWords(query: RemoteQuery, words: List<String>): List<String> =
        words.filter { it != query.text && it.endsWith(query.okuri) }
            .map { it.removeSuffix(query.okuri) }
            .filter { it.isNotEmpty() }
            .distinct()
            .take(MAX_CANDIDATES)
}
