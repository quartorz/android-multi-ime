package red.quart.androidskk.core

import java.io.BufferedReader
import java.io.StringReader
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SkkEngineTest {
    private val system = CompactDictionary.load(
        CompactDictionary.build(
            BufferedReader(
                StringReader(
                    """
                    かk /書/描/
                    つかt /使/
                    しn /死/
                    かi /買/飼/
                    かんじ /漢字/感じ/幹事/監事/換字/冠辞/完治/寛治/莞爾/官寺/完爾/完児/
                    へんかん /変換/
                    にほん /日本/二本/
                    ご /語/五/
                    skk /SKK/
                    """.trimIndent(),
                ),
            ),
        ),
    )
    private lateinit var user: UserDictionary
    private lateinit var engine: SkkEngine
    private var committed = StringBuilder()

    @BeforeTest fun setUp() {
        user = UserDictionary()
        engine = SkkEngine(CombinedDictionary(user) { system }, user)
        committed = StringBuilder()
    }

    private fun key(k: KeyInput): Boolean {
        val r = engine.handle(k)
        committed.append(r.commit)
        return r.consumed
    }

    private fun type(s: String) = s.forEach { key(KeyInput.of(it)) }

    @Test fun plainHiragana() {
        type("nihongo")
        assertEquals("にほんご", committed.toString())
    }

    @Test fun pendingRomajiIsShownAsComposing() {
        type("k")
        assertEquals("k", engine.composingText)
        assertEquals("", committed.toString())
    }

    @Test fun preeditAndConvert() {
        type("Kanji")
        assertEquals("▽かんじ", engine.composingText)
        type(" ")
        assertEquals("▼漢字", engine.composingText)
        key(KeyInput.ENTER)
        assertEquals("漢字", committed.toString())
        assertFalse(engine.isComposing)
    }

    @Test fun nextAndPreviousCandidate() {
        type("Kanji  ")
        assertEquals("▼感じ", engine.composingText)
        type("x")
        assertEquals("▼漢字", engine.composingText)
        type("x")
        assertEquals("▽かんじ", engine.composingText)
    }

    @Test fun implicitCommitByTyping() {
        type("Nihon go")
        assertEquals("日本ご", committed.toString())
    }

    @Test fun nextPreeditStartsRightAfterConversion() {
        type("Nihon Go ")
        key(KeyInput.ctrl('j'))
        assertEquals("日本語", committed.toString())
    }

    @Test fun okuriAri() {
        type("KaKu")
        assertEquals("▼書く", engine.composingText)
        key(KeyInput.ENTER)
        assertEquals("書く", committed.toString())
    }

    @Test fun okuriWithSokuon() {
        type("TukaTta")
        assertEquals("▼使った", engine.composingText)
    }

    @Test fun okuriWithN() {
        type("SiNda")
        assertEquals("▼死んだ", engine.composingText)
    }

    @Test fun okuriVowel() {
        type("KaI")
        assertEquals("▼買い", engine.composingText)
    }

    @Test fun preeditShowsOkuriWhileTyping() {
        type("KaK")
        assertEquals("▽か*k", engine.composingText)
    }

    @Test fun enterCommitsPreeditAsKana() {
        type("Kanji")
        key(KeyInput.ENTER)
        assertEquals("かんじ", committed.toString())
    }

    @Test fun cancelPreedit() {
        type("Kanji")
        key(KeyInput.ctrl('g'))
        assertFalse(engine.isComposing)
        assertEquals("", committed.toString())
    }

    @Test fun backspaceInPreedit() {
        type("Kan")
        key(KeyInput.BACKSPACE)
        assertEquals("▽か", engine.composingText)
        key(KeyInput.BACKSPACE)
        key(KeyInput.BACKSPACE)
        assertFalse(engine.isComposing)
    }

    @Test fun ctrlGInConversionReturnsToPreedit() {
        type("Kanji ")
        key(KeyInput.ctrl('g'))
        assertEquals("▽かんじ", engine.composingText)
    }

    @Test fun learning() {
        type("Kanji  ")
        key(KeyInput.ENTER)
        type("Kanji ")
        assertEquals("▼感じ", engine.composingText)
    }

    @Test fun candidateListAfterInlineCandidates() {
        type("Kanji     ")
        val state = engine.stripState()
        assertEquals(4, state.selectedIndex)
        assertEquals(mapOf(4 to 'A', 5 to 'S', 6 to 'D', 7 to 'F', 8 to 'J', 9 to 'K', 10 to 'L'), state.labels)
        type("s")
        assertEquals("冠辞", committed.toString())
    }

    @Test fun candidateListPaging() {
        type("Kanji      ")
        assertEquals(mapOf(11 to 'A'), engine.stripState().labels)
        type("x")
        assertEquals(4, engine.stripState().selectedIndex)
    }

    @Test fun selectCandidateByTap() {
        type("Kanji ")
        committed.append(engine.selectCandidate(2).commit)
        assertEquals("幹事", committed.toString())
    }

    @Test fun registrationWhenNoCandidates() {
        type("Hoge ")
        assertEquals("[ほげ]", engine.composingText)
        type("Henkan ")
        assertEquals("[ほげ]▼変換", engine.composingText)
        key(KeyInput.ENTER)
        assertEquals("[ほげ]変換", engine.composingText)
        type("ho")
        key(KeyInput.ENTER)
        assertEquals("変換ほ", committed.toString())
        type("Hoge ")
        assertEquals("▼変換ほ", engine.composingText)
    }

    @Test fun registrationAfterLastCandidate() {
        type("Nihon   ")
        assertEquals("[にほん]", engine.composingText)
        key(KeyInput.ESCAPE)
        assertEquals("▼二本", engine.composingText)
    }

    @Test fun registrationWithOkuri() {
        type("HasiRu")
        assertEquals("[はし*る]", engine.composingText)
        type("hasi")
        assertEquals("[はし*る]はし", engine.composingText)
        key(KeyInput.ENTER)
        assertEquals("はしる", committed.toString())
        assertEquals(listOf("はし"), user.lookup("はしr").map { it.word })
    }

    @Test fun emptyRegistrationReturnsToPreedit() {
        type("Hoge ")
        key(KeyInput.ENTER)
        assertEquals("▽ほげ", engine.composingText)
    }

    @Test fun preeditStartsWithForeignSound() {
        for (input in listOf("Who", "WHO")) {
            type(input)
            assertEquals("▽うぉ", engine.composingText)
            engine.reset()
        }
    }

    @Test fun katakanaMode() {
        type("qkana")
        assertEquals("カナ", committed.toString())
        assertEquals(InputMode.KATAKANA, engine.mode)
    }

    @Test fun ctrlJReturnsFromKatakanaToHiragana() {
        type("q")
        assertTrue(key(KeyInput.ctrl('j')))
        assertEquals(InputMode.HIRAGANA, engine.mode)
        type("ka")
        assertEquals("か", committed.toString())
    }

    @Test fun zenkakuSpaceInPreedit() {
        type("Az ")
        assertEquals("▽あ　", engine.composingText)
    }

    @Test fun qInPreeditCommitsKatakana() {
        type("Kanaq")
        assertEquals("カナ", committed.toString())
        assertEquals(InputMode.HIRAGANA, engine.mode)
    }

    @Test fun asciiModeAndBack() {
        type("l")
        assertEquals(InputMode.ASCII, engine.mode)
        assertFalse(key(KeyInput.of('a')))
        assertTrue(key(KeyInput.ctrl('j')))
        assertEquals(InputMode.HIRAGANA, engine.mode)
    }

    @Test fun zenkakuMode() {
        type("Labc")
        assertEquals("ａｂｃ", committed.toString())
    }

    @Test fun abbrev() {
        type("/skk ")
        assertEquals("▼SKK", engine.composingText)
    }

    @Test fun pendingNIsCommittedBeforePreedit() {
        type("honKa")
        assertEquals("ほん", committed.toString())
        assertEquals("▽か", engine.composingText)
    }

    @Test fun enterPassesThroughInNormalMode() {
        assertFalse(key(KeyInput.ENTER))
    }

    @Test fun otherKeyCommitsConversionAndPassesThrough() {
        type("Kanji ")
        assertFalse(key(KeyInput.OTHER))
        assertEquals("漢字", committed.toString())
    }
}
