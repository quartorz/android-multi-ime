package io.github.quartorz.androidskk.core

import java.io.BufferedReader
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.nio.charset.Charset

interface SkkDictionary {
    fun lookup(key: String): List<Candidate>
}

object EmptyDictionary : SkkDictionary {
    override fun lookup(key: String): List<Candidate> = emptyList()
}

/**
 * 見出し語でソートした "見出し /候補/.../\n" の UTF-8 バイト列を、そのまま二分探索する辞書。
 * 文字列オブジェクトを大量に作らないので、大きな辞書でもメモリ消費が少ない。
 */
class CompactDictionary private constructor(
    private val data: ByteArray,
    private val lineStarts: IntArray,
) : SkkDictionary {

    val size: Int get() = lineStarts.size

    override fun lookup(key: String): List<Candidate> {
        val keyBytes = key.toByteArray(Charsets.UTF_8)
        var lo = 0
        var hi = lineStarts.size - 1
        while (lo <= hi) {
            val mid = (lo + hi) ushr 1
            val cmp = compareKey(lineStarts[mid], keyBytes)
            when {
                cmp < 0 -> lo = mid + 1
                cmp > 0 -> hi = mid - 1
                else -> {
                    val start = lineStarts[mid] + keyBytes.size + 1
                    var end = start
                    while (end < data.size && data[end] != NEWLINE) end++
                    return CandidateParser.parse(String(data, start, end - start, Charsets.UTF_8))
                }
            }
        }
        return emptyList()
    }

    /** 行頭の見出し語と [key] を比較する。 */
    private fun compareKey(lineStart: Int, key: ByteArray): Int {
        var i = 0
        while (true) {
            val p = lineStart + i
            val lineEnded = data[p] == SPACE
            if (i == key.size) return if (lineEnded) 0 else 1
            if (lineEnded) return -1
            val a = data[p].toInt() and 0xFF
            val b = key[i].toInt() and 0xFF
            if (a != b) return a - b
            i++
        }
    }

    companion object {
        private const val SPACE = ' '.code.toByte()
        private const val NEWLINE = '\n'.code.toByte()

        fun load(data: ByteArray): CompactDictionary {
            val starts = ArrayList<Int>()
            var lineStart = 0
            for (i in data.indices) {
                if (data[i] == NEWLINE) {
                    if (i > lineStart) starts += lineStart
                    lineStart = i + 1
                }
            }
            return CompactDictionary(data, starts.toIntArray())
        }

        /** SKK 辞書形式のテキストから、[load] で読める形式のバイト列を作る。 */
        fun build(reader: BufferedReader): ByteArray {
            val entries = HashMap<String, String>()
            reader.forEachLine { line ->
                if (line.isEmpty() || line.startsWith(";")) return@forEachLine
                val sep = line.indexOf(" /")
                if (sep <= 0) return@forEachLine
                val key = line.substring(0, sep)
                if (key.contains('\n')) return@forEachLine
                val candidates = line.substring(sep + 1)
                entries[key] = entries[key]?.let { it + candidates.removePrefix("/") } ?: candidates
            }
            val sorted = entries.entries
                .map { it.key.toByteArray(Charsets.UTF_8) to it.value }
                .sortedWith { a, b -> compareBytes(a.first, b.first) }
            val out = ByteArrayOutputStream()
            for ((key, candidates) in sorted) {
                out.write(key)
                out.write(SPACE.toInt())
                out.write(candidates.toByteArray(Charsets.UTF_8))
                out.write(NEWLINE.toInt())
            }
            return out.toByteArray()
        }

        fun build(input: InputStream, charset: Charset): ByteArray =
            input.bufferedReader(charset).use { build(it) }

        private fun compareBytes(a: ByteArray, b: ByteArray): Int {
            val n = minOf(a.size, b.size)
            for (i in 0 until n) {
                val x = a[i].toInt() and 0xFF
                val y = b[i].toInt() and 0xFF
                if (x != y) return x - y
            }
            return a.size - b.size
        }
    }
}

/**
 * 変換結果を学習するユーザー辞書。最近使った候補ほど前に並ぶ。
 */
class UserDictionary : SkkDictionary {
    private val entries = LinkedHashMap<String, MutableList<String>>()

    /** 内容が変わったときに呼ばれる。保存のきっかけに使う。 */
    var onChanged: (() -> Unit)? = null

    override fun lookup(key: String): List<Candidate> =
        entries[key].orEmpty().map { Candidate(it) }

    fun record(key: String, word: String) {
        val list = entries.getOrPut(key) { mutableListOf() }
        if (list.firstOrNull() == word) return
        list.remove(word)
        list.add(0, word)
        onChanged?.invoke()
    }

    fun remove(key: String, word: String) {
        val list = entries[key] ?: return
        if (list.remove(word)) {
            if (list.isEmpty()) entries.remove(key)
            onChanged?.invoke()
        }
    }

    /** [other] の語のうち、まだないものを後ろに加える。 */
    fun mergeFrom(other: UserDictionary) {
        var changed = false
        for ((key, words) in other.entries) {
            val list = entries.getOrPut(key) { mutableListOf() }
            for (w in words) if (w !in list) {
                list += w
                changed = true
            }
        }
        if (changed) onChanged?.invoke()
    }

    val size: Int get() = entries.size

    /** SKK 辞書形式のテキストにする。 */
    fun toSkkJisyo(): String = buildString {
        val (okuriAri, okuriNasi) = entries.entries.partition { isOkuriAri(it.key) }
        append(";; okuri-ari entries.\n")
        for ((key, words) in okuriAri) appendEntry(key, words)
        append(";; okuri-nasi entries.\n")
        for ((key, words) in okuriNasi) appendEntry(key, words)
    }

    private fun StringBuilder.appendEntry(key: String, words: List<String>) {
        append(key).append(" /")
        for (w in words) append(escape(w)).append('/')
        append('\n')
    }

    companion object {
        fun parse(text: String): UserDictionary {
            val dict = UserDictionary()
            for (line in text.lineSequence()) {
                if (line.isEmpty() || line.startsWith(";")) continue
                val sep = line.indexOf(" /")
                if (sep <= 0) continue
                val words = CandidateParser.parse(line.substring(sep + 1)).map { it.word }
                if (words.isNotEmpty()) dict.entries[line.substring(0, sep)] = words.toMutableList()
            }
            return dict
        }

        /** 「かk」のように、かなの後に英小文字 1 字が付く見出しは送りあり。 */
        fun isOkuriAri(key: String): Boolean =
            key.length >= 2 && key.last() in 'a'..'z' && key[key.length - 2] !in '!'..'~'

        /** "/" と ";" を含む語は (concat) で表す。 */
        private fun escape(word: String): String {
            if (!word.contains('/') && !word.contains(';') && !word.startsWith("(")) return word
            val body = buildString {
                for (c in word) when (c) {
                    '/' -> append("\\057")
                    ';' -> append("\\073")
                    '"' -> append("\\042")
                    '\\' -> append("\\134")
                    else -> append(c)
                }
            }
            return "(concat \"$body\")"
        }
    }
}

/** ユーザー辞書を優先し、システム辞書の候補を後ろにつなげる。 */
class CombinedDictionary(
    private val user: UserDictionary,
    private val system: () -> SkkDictionary,
) : SkkDictionary {
    override fun lookup(key: String): List<Candidate> {
        val systemCandidates = system().lookup(key)
        val result = mutableListOf<Candidate>()
        for (c in user.lookup(key)) {
            result += systemCandidates.firstOrNull { it.word == c.word } ?: c
        }
        for (c in systemCandidates) if (result.none { it.word == c.word }) result += c
        return result
    }
}
