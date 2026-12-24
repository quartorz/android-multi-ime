package red.quart.androidskk.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class CtrlJTest {
    private val user = UserDictionary()
    private val engine = SkkEngine(user, user)
    private val ctrlJ = KeyInput.ctrl('j')

    private fun type(s: String) = s.forEach { engine.handle(KeyInput.of(it)) }

    @Test fun isConsumedInHiraganaMode() {
        val result = engine.handle(ctrlJ)
        assertTrue(result.consumed)
        assertEquals("", result.commit)
        assertEquals(InputMode.HIRAGANA, engine.mode)
    }

    @Test fun finishesRegistration() {
        type("Hoge ")
        type("ho")
        val result = engine.handle(ctrlJ)
        assertEquals("ほ", result.commit)
        assertFalse(engine.isComposing)
        assertEquals(listOf("ほ"), user.lookup("ほげ").map { it.word })
    }

    @Test fun returnsToHiraganaInsideRegistration() {
        type("Hoge ")
        type("qho")
        assertEquals("", engine.handle(ctrlJ).commit)
        type("ge")
        assertEquals("ホげ", engine.handle(ctrlJ).commit)
    }
}
