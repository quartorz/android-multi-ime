package io.github.quartorz.androidskk.core

data class Candidate(val word: String, val annotation: String? = null)

object CandidateParser {

    /** SKK 辞書の候補部分 ("/書/描;絵を描く/[く/書/]/") を解析する。 */
    fun parse(field: String): List<Candidate> {
        val result = mutableListOf<Candidate>()
        var inOkuriBlock = false
        for (token in field.split('/')) {
            if (inOkuriBlock) {
                if (token == "]") inOkuriBlock = false
                continue
            }
            if (token.startsWith("[")) {
                inOkuriBlock = true
                continue
            }
            if (token.isEmpty()) continue
            parseCandidate(token)?.let { c -> if (result.none { it.word == c.word }) result += c }
        }
        return result
    }

    private fun parseCandidate(token: String): Candidate? {
        val semicolon = token.indexOf(';')
        val rawWord = if (semicolon >= 0) token.substring(0, semicolon) else token
        val rawAnnotation = if (semicolon >= 0) token.substring(semicolon + 1) else null
        val word = evaluate(rawWord) ?: return null
        if (word.isEmpty()) return null
        val annotation = rawAnnotation?.let { evaluate(it) ?: it }?.takeIf { it.isNotEmpty() }
        return Candidate(word, annotation)
    }

    /** (concat "...") だけを評価する。それ以外の式は null。式でなければそのまま返す。 */
    private fun evaluate(s: String): String? {
        if (!s.startsWith("(")) return s
        if (!s.startsWith("(concat ") || !s.endsWith(")")) return null
        val out = StringBuilder()
        var i = "(concat ".length
        val end = s.length - 1
        while (i < end) {
            val c = s[i]
            when {
                c == ' ' -> i++
                c == '"' -> {
                    i++
                    while (i < end && s[i] != '"') {
                        if (s[i] == '\\' && i + 1 < end) {
                            val octal = s.substring(i + 1, minOf(i + 4, end))
                            if (octal.length == 3 && octal.all { it in '0'..'7' }) {
                                out.append(octal.toInt(8).toChar())
                                i += 4
                            } else {
                                out.append(s[i + 1])
                                i += 2
                            }
                        } else {
                            out.append(s[i])
                            i++
                        }
                    }
                    if (i >= end) return null
                    i++
                }
                else -> return null
            }
        }
        return out.toString()
    }
}
