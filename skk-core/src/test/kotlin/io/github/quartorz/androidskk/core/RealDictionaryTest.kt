package io.github.quartorz.androidskk.core

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** 環境変数 SKK_JISYO_L に SKK-JISYO.L（EUC-JP）のパスがあるときだけ実行する。 */
class RealDictionaryTest {
    @Test fun skkJisyoL() {
        val path = System.getenv("SKK_JISYO_L") ?: return
        val start = System.nanoTime()
        val blob = File(path).inputStream().use { CompactDictionary.build(it, charset("EUC-JP")) }
        val dict = CompactDictionary.load(blob)
        val ms = (System.nanoTime() - start) / 1_000_000
        println("entries=${dict.size} bytes=${blob.size} build+load=${ms}ms")
        assertTrue(dict.size > 100_000)
        assertEquals("漢字", dict.lookup("かんじ").first().word)
        assertEquals("書", dict.lookup("かk").first().word)
        assertEquals("使", dict.lookup("つかt").first().word)
    }
}
