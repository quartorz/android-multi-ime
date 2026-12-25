package red.quart.androidskk.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull

class HankakuKanaTest {
    private val user = UserDictionary().apply { record("がっこう", "学校"); record("はしr", "走") }
    private var remote = false
    private val engine = SkkEngine(user, user, remoteLookupEnabled = { remote })
    private val committed = StringBuilder()
    private val ctrlQ = KeyInput.ctrl('q')

    private fun key(k: KeyInput) = engine.handle(k).also { committed.append(it.commit) }.consumed
    private fun type(s: String) = s.forEach { key(KeyInput.of(it)) }

    @Test fun conversionTable() {
        assertEquals("ｶﾞｯｺｳﾊﾟｰﾃｨｳﾞｦﾝ｡｢｣､･", Kana.toHankakuKatakana("がっこうぱーてぃゔをん。「」、・"))
        assertEquals("ｱﾝﾜﾛﾞﾟ漢字a", Kana.toHankakuKatakana("アンわろ゛゜漢字a"))
    }

    @Test fun directInput() {
        key(ctrlQ)
        assertEquals("半ｶﾅ", engine.mode.label)
        type("gakkou.")
        key(ctrlQ)
        type("a")
        assertEquals("ｶﾞｯｺｳ｡あ", committed.toString())
    }

    @Test fun exclamationAndQuestionMarks() {
        type("a?n!qa?")
        key(ctrlQ)
        type("a?!z?z!")
        key(KeyInput.ctrl('j'))
        type("Hoge?")
        key(ctrlQ)
        type("l")
        assertFalse(key(KeyInput.of('?')))
        assertEquals("あ？ん！ア？ｱ?!？！ﾎｹﾞ?", committed.toString())
    }

    @Test fun ctrlJReturnsToHiragana() {
        type("n")
        key(ctrlQ)
        type("n")
        key(KeyInput.ctrl('j'))
        assertEquals("んﾝ", committed.toString())
        assertEquals(InputMode.HIRAGANA, engine.mode)
    }

    @Test fun preeditIsCommittedInHankaku() {
        type("Pan")
        key(ctrlQ)
        assertEquals("ﾊﾟﾝ", committed.toString())
        assertEquals(InputMode.HIRAGANA, engine.mode)
        assertFalse(engine.isComposing)
    }

    @Test fun candidateIsReplacedByReading() {
        type("Gakkou ")
        assertEquals("▼学校", engine.composingText)
        key(ctrlQ)
        type("HasiRu")
        key(ctrlQ)
        assertEquals("ｶﾞｯｺｳﾊｼﾙ", committed.toString())
        assertFalse(engine.isComposing)
    }

    @Test fun waitingQueryIsDropped() {
        remote = true
        type("Hoge ")
        key(ctrlQ)
        assertEquals("ﾎｹﾞ", committed.toString())
        assertNull(engine.remoteQuery)
    }

    @Test fun worksInsideRegistration() {
        type("Hoge ")
        type("Pan")
        key(ctrlQ)
        key(KeyInput.ENTER)
        assertEquals("ﾊﾟﾝ", committed.toString())
    }

    @Test fun alphabetModesPassThrough() {
        type("l")
        assertFalse(key(ctrlQ))
        key(KeyInput.ctrl('j'))
        type("L")
        assertFalse(key(ctrlQ))
    }
}
