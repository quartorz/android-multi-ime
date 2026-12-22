package red.quart.androidskk.core

import kotlin.test.Test
import kotlin.test.assertEquals

class PrivateModeTest {
    private val user = UserDictionary().apply {
        record("かんじ", "幹事")
        record("かんじ", "漢字")
    }
    private var learning = false
    private val engine = SkkEngine(user, user, learningEnabled = { learning })
    private val committed = StringBuilder()

    private fun key(k: KeyInput) = committed.append(engine.handle(k).commit)
    private fun type(s: String) = s.forEach { key(KeyInput.of(it)) }

    @Test fun selectionIsNotLearned() {
        type("Kanji  ")
        key(KeyInput.ENTER)
        assertEquals("幹事", committed.toString())
        assertEquals("漢字", user.lookup("かんじ").first().word)

        learning = true
        type("Kanji  ")
        key(KeyInput.ENTER)
        assertEquals("幹事", user.lookup("かんじ").first().word)
    }

    @Test fun registeredWordIsCommittedButNotSaved() {
        type("Hoge Kanji ")
        key(KeyInput.ENTER)
        key(KeyInput.ENTER)
        assertEquals("漢字", committed.toString())
        assertEquals(emptyList(), user.lookup("ほげ"))
    }
}
