package red.quart.androidskk.core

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

    @Test fun zenkakuSymbolsWithZ() = assertEquals("　！？（）", convert("z z!z?z(z)"))
    @Test fun existingZRulesTakePriority() = assertEquals("・…〜", convert("z/z.z-"))
    @Test fun zStillStartsZaRow() = assertEquals("ざじ", convert("zazi"))

    @Test fun foreignSounds() =
        assertEquals("うぉうぃうぇくぁぐぁとぅどぅふぁふゅゔゅ", convert("whowhiwhekwagwatwudwuhwafyuvyu"))
    @Test fun oldAndAinuKana() = assertEquals("ゐゑをゔぁㇰㇷ゚か゚", convert("xwixwexwoxvaxkuxpuxnga"))

    @Test fun plainKatakanaWithXnn() = assertEquals("セツトセ\u309A", convert("xnnsexnntuxnntoxnse"))

    @Test fun customTable() {
        val r = RomajiConverter(RomajiTable.parse("# comment\nka\tカ\n\\s\t_\n"))
        assertEquals("カ", r.input('k') + r.input('a'))
        assertEquals("_", r.input(' '))
    }

    @Test fun invalidTableIsRejected() {
        kotlin.test.assertFailsWith<IllegalArgumentException> { RomajiTable.parse("ka か") }
        kotlin.test.assertFailsWith<IllegalArgumentException> { RomajiTable.parse("# empty") }
        kotlin.test.assertFailsWith<IllegalArgumentException> { RomajiTable.parse("Ka\tか") }
    }

    @Test fun backspace() {
        val r = RomajiConverter()
        r.input('k'); r.input('y')
        r.backspace()
        assertEquals("k", r.pending)
        assertEquals("か", r.input('a'))
    }
}
