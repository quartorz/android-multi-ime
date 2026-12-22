package red.quart.androidskk.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class RemoteLookupTest {
    private val user = UserDictionary()
    private val engine = SkkEngine(CombinedDictionary(user) { EmptyDictionary }, user, remoteLookupEnabled = { true })
    private val committed = StringBuilder()

    private fun key(k: KeyInput) = engine.handle(k).also { committed.append(it.commit) }.consumed
    private fun type(s: String) = s.forEach { key(KeyInput.of(it)) }
    private fun deliver(vararg words: String) {
        committed.append(engine.deliverRemote(engine.remoteQuery!!, words.toList())!!.commit)
    }

    @Test fun candidatesAreShownAndLearned() {
        type("Hoge ")
        assertEquals("ほげ", engine.remoteQuery!!.text)
        assertEquals("▽ほげ", engine.composingText)
        deliver("ほげ", "保毛", "ホゲ")
        assertEquals("▼保毛", engine.composingText)
        key(KeyInput.ENTER)
        assertEquals("保毛", committed.toString())
        type("Hoge ")
        assertNull(engine.remoteQuery)
        assertEquals("▼保毛", engine.composingText)
    }

    @Test fun okuriIsSentAndStripped() {
        type("HasiRu")
        assertEquals("はしる", engine.remoteQuery!!.text)
        deliver("走る", "はしる", "ハシル")
        assertEquals("▼走る", engine.composingText)
        key(KeyInput.ENTER)
        assertEquals(listOf("走"), user.lookup("はしr").map { it.word })
    }

    @Test fun emptyResultStartsRegistration() {
        type("Hoge ")
        deliver()
        assertEquals("[ほげ]", engine.composingText)
    }

    @Test fun keysTypedWhileWaitingAreReplayed() {
        type("Hoge wo")
        assertEquals("", committed.toString())
        deliver("保毛")
        assertEquals("保毛を", committed.toString())
    }

    @Test fun cancelledQueryIsIgnored() {
        type("Hoge ")
        val query = assertNotNull(engine.remoteQuery)
        key(KeyInput.ctrl('g'))
        assertEquals("▽ほげ", engine.composingText)
        assertNull(engine.remoteQuery)
        assertNull(engine.deliverRemote(query, listOf("保毛")))
        assertEquals("▽ほげ", engine.composingText)
    }

    @Test fun enterCommitsReadingWhileWaiting() {
        type("Hoge ")
        key(KeyInput.ENTER)
        assertEquals("ほげ", committed.toString())
        assertFalse(engine.isComposing)
    }

    @Test fun worksInsideRegistration() {
        type("Hoge ")
        deliver()
        type("Huga ")
        assertEquals("ふが", engine.remoteQuery!!.text)
        deliver("風雅")
        assertEquals("[ほげ]▼風雅", engine.composingText)
        key(KeyInput.ENTER)
        key(KeyInput.ENTER)
        assertEquals("風雅", committed.toString())
    }

    @Test fun segmentsAreJoined() {
        assertEquals(
            listOf("今日は", "京は", "今日葉"),
            RemoteCandidates.joinSegments(listOf(listOf("今日", "京"), listOf("は", "葉"))),
        )
        assertEquals(emptyList(), RemoteCandidates.joinSegments(emptyList()))
    }
}
