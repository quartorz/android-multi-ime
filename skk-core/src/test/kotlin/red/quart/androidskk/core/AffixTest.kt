package red.quart.androidskk.core

import kotlin.test.Test
import kotlin.test.assertEquals

class AffixTest {
    private val dictionary = UserDictionary().apply {
        record("ちょう>", "超")
        record("しん>", "新")
        record(">てき", "的")
        record("こ", "個")
        for (i in 1..12) record("き", "木$i")
    }
    private val user = UserDictionary()
    private var remote = false
    private val engine = SkkEngine(dictionary, user, remoteLookupEnabled = { remote })
    private val committed = StringBuilder()

    private fun type(s: String) = s.forEach { c ->
        val result = engine.handle(KeyInput.of(c))
        committed.append(result.commit)
        if (!result.consumed) committed.append(c)
    }

    @Test fun prefixIsConvertedImmediately() {
        type("Tyou>")
        assertEquals("▼超", engine.composingText)
        type("Ko ")
        assertEquals("超", committed.toString())
        assertEquals("▼個", engine.composingText)
        assertEquals(listOf("超"), user.lookup("ちょう>").map { it.word })
    }

    @Test fun prefixEndingWithN() {
        type("Sin>")
        assertEquals("▼新", engine.composingText)
    }

    @Test fun prefixCanBeConvertedAgainAfterCancel() {
        type("Tyou>")
        engine.handle(KeyInput.ctrl('g'))
        assertEquals("▽ちょう>", engine.composingText)
        type(">")
        assertEquals("▼超", engine.composingText)
    }

    @Test fun suffixFollowsCommittedCandidate() {
        type("Ko >")
        assertEquals("個", committed.toString())
        assertEquals("▽>", engine.composingText)
        type("teki ")
        assertEquals("▼的", engine.composingText)
    }

    @Test fun suffixFromEmptyPreedit() {
        type("Q")
        assertEquals("▽", engine.composingText)
        type("Q>>teki ")
        assertEquals("▼的", engine.composingText)
    }

    @Test fun qStartsPreeditAfterPendingN() {
        type("nQko ")
        assertEquals("ん", committed.toString())
        assertEquals("▼個", engine.composingText)
    }

    @Test fun ignoredInCandidateList() {
        type("Ki     >")
        assertEquals("", committed.toString())
        assertEquals('A', engine.stripState().labels.values.first())
    }

    @Test fun plainInputIsUnchanged() {
        type("a>z>")
        assertEquals("あ>＞", committed.toString())
        type("/a> ")
        assertEquals("[a>]", engine.composingText)
    }

    @Test fun markIsNotSentToRemote() {
        remote = true
        type("Hoge>")
        assertEquals("ほげ", engine.remoteQuery!!.text)
    }

    @Test fun affixEntriesSurviveSaving() {
        val saved = UserDictionary.parse(dictionary.toSkkJisyo())
        assertEquals("超", saved.lookup("ちょう>").first().word)
        assertEquals("的", saved.lookup(">てき").first().word)
    }
}
