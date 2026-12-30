package red.quart.androidskk.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class CapsLockTest {
    private val engine = SkkEngine(UserDictionary(), UserDictionary())

    private fun type(s: String) = s.forEach { engine.handle(KeyInput.of(it)) }

    @Test fun isIgnoredOnlyInKanaModes() {
        for (mode in InputMode.entries) {
            engine.setMode(mode)
            assertEquals(mode != InputMode.ASCII && mode != InputMode.ZENKAKU, engine.ignoresCapsLock, mode.name)
        }
    }

    @Test fun isIgnoredInAbbrev() {
        type("/a")
        assertTrue(engine.ignoresCapsLock)
    }

    @Test fun followsModeInsideRegistration() {
        type("Hoge ")
        assertTrue(engine.ignoresCapsLock)
        type("l")
        assertFalse(engine.ignoresCapsLock)
        engine.handle(KeyInput.ctrl('g'))
        assertTrue(engine.ignoresCapsLock)
    }
}
