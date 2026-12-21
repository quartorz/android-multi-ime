package io.github.quartorz.androidskk.core

import java.io.BufferedReader
import java.io.StringReader
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class DictionaryTest {
    private val source = """
        ;; -*- coding: utf-8 -*-
        ;; okuri-ari entries.
        かk /書/描;絵を描く/[く/書/]/
        つかt /使/遣/
        ;; okuri-nasi entries.
        かんじ /漢字/感じ/幹事;manager/
        あ /亜/阿/
        gnu /(concat "http:\057\057www.gnu.org")/(foo bar)/
        a /エー/
    """.trimIndent()

    private fun dict() = CompactDictionary.load(CompactDictionary.build(BufferedReader(StringReader(source))))

    @Test fun lookup() {
        val d = dict()
        assertEquals(listOf("漢字", "感じ", "幹事"), d.lookup("かんじ").map { it.word })
        assertEquals("manager", d.lookup("かんじ")[2].annotation)
        assertEquals(listOf("亜", "阿"), d.lookup("あ").map { it.word })
        assertEquals(listOf("エー"), d.lookup("a").map { it.word })
        assertTrue(d.lookup("かん").isEmpty())
        assertTrue(d.lookup("かんじゃ").isEmpty())
        assertTrue(d.lookup("ん").isEmpty())
    }

    @Test fun okuriBlocksAreSkipped() {
        assertEquals(listOf("書", "描"), dict().lookup("かk").map { it.word })
    }

    @Test fun concatIsEvaluatedAndOtherExpressionsAreDropped() {
        assertEquals(listOf("http://www.gnu.org"), dict().lookup("gnu").map { it.word })
    }

    @Test fun userDictionaryRoundTrip() {
        val u = UserDictionary()
        u.record("かk", "書")
        u.record("かんじ", "感じ")
        u.record("かんじ", "漢字")
        u.record("すらっしゅ", "a/b")
        val text = u.toSkkJisyo()
        val restored = UserDictionary.parse(text)
        assertEquals(listOf("漢字", "感じ"), restored.lookup("かんじ").map { it.word })
        assertEquals(listOf("書"), restored.lookup("かk").map { it.word })
        assertEquals(listOf("a/b"), restored.lookup("すらっしゅ").map { it.word })
        assertTrue(text.indexOf("かk") < text.indexOf(";; okuri-nasi"))
    }

    @Test fun combinedPutsUserEntriesFirstAndKeepsAnnotations() {
        val u = UserDictionary()
        u.record("かんじ", "幹事")
        val d = dict()
        val combined = CombinedDictionary(u) { d }
        val result = combined.lookup("かんじ")
        assertEquals(listOf("幹事", "漢字", "感じ"), result.map { it.word })
        assertEquals("manager", result[0].annotation)
    }
}

class UserDictionaryMergeTest {
    @Test fun mergeKeepsExistingOrderAndAppendsNewWords() {
        val a = UserDictionary()
        a.record("かんじ", "漢字")
        val b = UserDictionary()
        b.record("かんじ", "感じ")
        b.record("かんじ", "漢字")
        b.record("あ", "亜")
        a.mergeFrom(b)
        assertEquals(listOf("漢字", "感じ"), a.lookup("かんじ").map { it.word })
        assertEquals(listOf("亜"), a.lookup("あ").map { it.word })
    }
}
