package red.quart.androidskk.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class SoftKeysTest {
    private fun SoftKeyLayout.key(c: Char) = rows.flatten().first { it.char == c }

    private fun InputEngine.type(layout: SoftKeyLayout, c: Char, shift: Boolean = false) =
        handle(layout.key(c).toKeyInput(shift, ctrl = false)!!)

    @Test
    fun rowsFillTheWidth() {
        for (layout in listOf(
            SoftKeyLayout.STANDARD,
            SoftKeyLayout.ARABIC,
            SoftKeyLayout.STANDARD_IN_NUMBER_FIELD,
            SoftKeyLayout.US,
            SoftKeyLayout.US_IN_NUMBER_FIELD,
            SoftKeyLayout.NUMBER,
        )) {
            layout.rows.forEachIndexed { i, row ->
                val fromAbove = layout.rows.take(i).withIndex()
                    .sumOf { (j, r) -> r.filter { j + it.rows > i }.sumOf { it.width.toDouble() } }
                assertEquals(layout.columns.toDouble(), row.sumOf { it.width.toDouble() } + fromAbove)
            }
        }
    }

    @Test
    fun arabicKeysProduceArabicLetters() {
        val engine = ArabicEngine()
        val layout = SoftKeyLayout.ARABIC
        assertEquals("ض", engine.type(layout, 'q').commit)
        assertEquals("ط", engine.type(layout, ':').commit)
        assertEquals("ظ", engine.type(layout, '/').commit)
        assertEquals("؟", engine.type(layout, '/', shift = true).commit)
        assertEquals("ذ", engine.type(layout, '`').commit)
        assertEquals("(", engine.type(layout, '0', shift = true).commit)
        assertEquals(HandleResult(false, ""), engine.type(layout, '1'))
    }

    @Test
    fun usLayoutMatchesKeycaps() {
        val shifted = SoftKeyLayout.US.rows.flatten().filter { it.char != null }.associate { it.char to it.shifted }
        "`1234567890-=[]\\;',./".zip("~!@#\$%^&*()_+{}|:\"<>?").forEach { (base, shift) ->
            assertEquals(shift, shifted[base], "$base")
        }
    }

    @Test
    fun usLayoutProducesArabicLetters() {
        val engine = ArabicEngine()
        val layout = SoftKeyLayout.US
        assertEquals("ذ", engine.type(layout, '`').commit)
        assertEquals("ج", engine.type(layout, '[').commit)
        assertEquals("د", engine.type(layout, ']').commit)
        assertEquals("ط", engine.type(layout, '\'').commit)
        assertEquals("\\", engine.type(layout, '\\').commit)
        assertEquals("ظ", engine.type(layout, '/').commit)
        assertEquals("(", engine.type(layout, '0', shift = true).commit)
    }

    @Test
    fun shiftedLetterStartsSkkPreedit() {
        val engine = SkkEngine(EmptyDictionary, UserDictionary())
        engine.type(SoftKeyLayout.STANDARD, 'k', shift = true)
        engine.type(SoftKeyLayout.STANDARD, 'a')
        assertEquals("▽か", engine.composingText)
    }

    @Test
    fun ctrlKeepsLowercase() {
        assertEquals(
            KeyInput(char = 'j', ctrl = true, shift = true, scanCode = 36),
            SoftKeyLayout.STANDARD.key('j').toKeyInput(shift = true, ctrl = true),
        )
        assertNull(SoftKey(SoftKeyType.SHIFT).toKeyInput(shift = false, ctrl = false))
    }

    @Test
    fun labels() {
        val a = SoftKeyLayout.STANDARD.key('a')
        assertEquals(SoftKeyLabel("a"), SoftKeyLabels.LATIN.of(a, shift = false))
        assertEquals(SoftKeyLabel("A"), SoftKeyLabels.LATIN.of(a, shift = true))
        assertEquals(SoftKeyLabel("ش", "\u25CC\u0650"), SoftKeyLabels.ARABIC.of(a, shift = false))
        val comma = SoftKeyLayout.STANDARD.key(',')
        assertEquals(SoftKeyLabel(",", "<"), SoftKeyLabels.LATIN.of(comma, shift = false))
    }
}
