package red.quart.androidskk.core

import kotlin.test.Test
import kotlin.test.assertEquals

class OkuriStartTest {
    private val user = UserDictionary().apply {
        record("さっs", "察")
        record("やっt", "八")
        record("かk", "書")
        record("とr", "取")
        record("しn", "死")
        record("かんj", "感")
        record("こんn", "婚")
        record("たt", "立")
    }

    private fun composing(input: String): String {
        val engine = SkkEngine(user, UserDictionary())
        return input.map { engine.handle(KeyInput.of(it)).commit }.joinToString("") + engine.composingText
    }

    @Test fun doubledConsonantBecomesSokuonInReading() {
        assertEquals("▽さっ*s", composing("SasS"))
        assertEquals("▼察す", composing("SasSu"))
        assertEquals("▼察しゃ", composing("SasSya"))
    }

    @Test fun uppercaseInTheMiddleOfSyllableStartsOkuri() {
        assertEquals("▼書く", composing("KakU"))
        assertEquals("▼取りゃ", composing("TorYa"))
        assertEquals("▼八つ", composing("YattU"))
        assertEquals("▼死ぬ", composing("SinU"))
    }

    @Test fun existingWaysStillWork() {
        assertEquals("▼書く", composing("KaKu"))
        assertEquals("▼立った", composing("TaTta"))
        assertEquals("▼感じ", composing("KanJi"))
        assertEquals("▼婚な", composing("KonNa"))
        assertEquals("▽きょう", composing("KYou"))
    }

    @Test fun sokuonBeforePreeditIsCommitted() = assertEquals("あっ▽さ", composing("asSa"))
}
