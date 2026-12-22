package red.quart.androidskk.core

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class CangjieEngineTest {
    private val table = CangjieTable.parse(
        (listOf("NAME = x", "BEGIN_TABLE", "ab\t明\t500", "hqi\t牫\t400", "hqi\t我\t500\t### note", ",\t，\t900") +
            (1..12).map { "z\t字$it\t1" } + "END_TABLE").joinToString("\n").reader().buffered(),
    )
    private val engine = CangjieEngine { table }
    private val committed = StringBuilder()

    private fun key(k: KeyInput) = engine.handle(k).also { committed.append(it.commit) }.consumed
    private fun type(s: String) = s.forEach { key(KeyInput.of(it)) }

    @Test fun radicalsAreShownWhileTyping() {
        type("ab")
        assertEquals("日月", engine.composingText)
    }

    @Test fun singleCandidateIsCommittedBySpace() {
        type("ab ")
        assertEquals("明", committed.toString())
        assertFalse(engine.isComposing)
    }

    @Test fun spaceAndXMoveBetweenCandidates() {
        type("hqi ")
        assertEquals("我", engine.composingText)
        type(" ")
        assertEquals("牫", engine.composingText)
        type(" ")
        assertEquals("牫", engine.composingText)
        type("x")
        assertEquals("我", engine.composingText)
        type("x")
        assertEquals("竹手戈", engine.composingText)
    }

    @Test fun nextCodeCommitsSelection() {
        type("hqi ab ")
        assertEquals("我明", committed.toString())
    }

    @Test fun fifthCandidateStartsLabelledList() {
        type("z    ")
        assertEquals(emptyMap(), engine.stripState().labels)
        type(" ")
        assertEquals("ASDFJKL", engine.stripState().labels.values.joinToString(""))
        type("s")
        assertEquals("字6", committed.toString())
    }

    @Test fun listPaging() {
        type("z      ")
        assertEquals(mapOf(11 to 'A'), engine.stripState().labels)
        type("xx")
        assertEquals("字4", engine.composingText)
        type("  A")
        assertEquals("字12", committed.toString())
    }

    @Test fun unknownCodeStaysAndCanBeCorrected() {
        type("abq ")
        assertEquals("日月手", engine.composingText)
        key(KeyInput.BACKSPACE)
        type(" ")
        assertEquals("明", committed.toString())
    }

    @Test fun punctuationCommitsAndIsFullWidth() {
        type("ab,")
        assertEquals("明，", committed.toString())
    }

    @Test fun enterCommitsLetters() {
        type("ab")
        assertTrue(key(KeyInput.ENTER))
        assertEquals("ab", committed.toString())
    }

    @Test fun idleKeysPassThrough() {
        for (k in listOf(KeyInput.ENTER, KeyInput.BACKSPACE, KeyInput.OTHER, KeyInput.of(' '), KeyInput.of('A'), KeyInput.of('1'))) {
            assertFalse(key(k))
        }
    }

    @Test fun ctrlJTogglesAscii() {
        val toggle = AsciiToggleEngine(engine)
        type("ab")
        assertEquals("明", toggle.handle(KeyInput.ctrl('j')).commit)
        toggle.handle(KeyInput.ctrl('j'))
        assertFalse(toggle.handle(KeyInput.of('a')).consumed)
        toggle.handle(KeyInput.ctrl('j'))
        assertTrue(toggle.handle(KeyInput.of('a')).consumed)
    }

    @Test fun bundledTables() {
        for (version in listOf(3, 5)) {
            val file = File("../app/src/main/assets/cangjie/cangjie$version.txt")
            val bundled = file.bufferedReader().use { CangjieTable.parse(it) }
            for ((code, word) in listOf("ab" to "明", "etlo" to "漢", "oiar" to "倉", "grmbc" to "頡", "hqi" to "我")) {
                assertEquals(word, bundled.lookup(code).first(), "v$version $code")
            }
        }
    }
}

class ArabicEngineTest {
    private val engine = ArabicEngine()
    private fun press(scanCode: Int, shift: Boolean = false) =
        engine.handle(KeyInput(char = 'x', shift = shift, scanCode = scanCode)).commit

    @Test fun baseLayer() {
        assertEquals("ض", press(16))
        assertEquals("د", press(27))
        assertEquals("ط", press(40))
        assertEquals("ذ", press(41))
        assertEquals("لا", press(48))
        assertEquals("ظ", press(53))
    }

    @Test fun shiftLayer() {
        assertEquals("\u0651", press(41, shift = true))
        assertEquals("آ", press(49, shift = true))
        assertEquals("؟", press(53, shift = true))
        assertEquals(")", press(10, shift = true))
    }

    @Test fun digitsSpaceAndShortcutsPassThrough() {
        assertFalse(engine.handle(KeyInput(char = '1', scanCode = 2)).consumed)
        assertFalse(engine.handle(KeyInput(char = ' ', scanCode = 57)).consumed)
        assertFalse(engine.handle(KeyInput(char = 'c', ctrl = true, scanCode = 46)).consumed)
    }
}
