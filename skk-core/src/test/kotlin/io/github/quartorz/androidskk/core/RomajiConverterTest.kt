package io.github.quartorz.androidskk.core

import kotlin.test.Test
import kotlin.test.assertEquals

class RomajiConverterTest {
    private fun convert(input: String): String {
        val r = RomajiConverter()
        return input.map { r.input(it) }.joinToString("") + r.flush()
    }

    @Test fun basic() = assertEquals("かんじ", convert("kanji"))
    @Test fun doubleConsonant() = assertEquals("がっこう", convert("gakkou"))
    @Test fun nBeforeConsonant() = assertEquals("せんせい", convert("sensei"))
    @Test fun nn() = assertEquals("こんにちは", convert("konnnitiha"))
    @Test fun nApostrophe() = assertEquals("きんえん", convert("kin'en"))
    @Test fun nAtEnd() = assertEquals("ほん", convert("hon"))
    @Test fun youon() = assertEquals("きょうしゅう", convert("kyoushuu"))
    @Test fun symbols() = assertEquals("ー、。「」・", convert("-,.[]z/"))
    @Test fun digitsPassThrough() = assertEquals("1", convert("1"))
    @Test fun invalidSequenceIsDropped() = assertEquals("ぁ", convert("kxa"))

    @Test fun backspace() {
        val r = RomajiConverter()
        r.input('k'); r.input('y')
        r.backspace()
        assertEquals("k", r.pending)
        assertEquals("か", r.input('a'))
    }
}
