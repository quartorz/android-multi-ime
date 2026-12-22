package red.quart.androidskk.core

/**
 * アラビア文字入力。配列は Windows の Arabic (101)。
 * 記号の位置が違うキーボード（JIS など）でも同じ場所で打てるよう、文字ではなくスキャンコードで引く。
 */
class ArabicEngine : InputEngine {
    override val composingText = ""
    override val isComposing = false
    override val modeLabel = "عربي"

    override fun handle(key: KeyInput): HandleResult {
        if (key.ctrl || key.char == null) return HandleResult(false, "")
        val text = (if (key.shift) SHIFTED else BASE)[key.scanCode] ?: return HandleResult(false, "")
        return HandleResult(true, text)
    }

    override fun selectCandidate(candidateIndex: Int) = HandleResult(true, "")
    override fun stripState() = StripState(modeLabel)
    override fun reset() = Unit

    companion object {
        private fun row(firstScanCode: Int, keys: String): List<Pair<Int, String>> =
            keys.split(' ').mapIndexed { i, text -> firstScanCode + i to text }

        private val BASE: Map<Int, String> = (
            row(16, "ض ص ث ق ف غ ع ه خ ح ج د") +
                row(30, "ش س ي ب ل ا ت ن م ك ط ذ") +
                row(43, "\\ ئ ء ؤ ر لا ى ة و ز ظ")
            ).toMap()

        private val SHIFTED: Map<Int, String> = (
            row(10, ") (") +
                row(16, "\u064E \u064B \u064F \u064C لإ إ ‘ ÷ × ؛ < >") +
                row(30, "\u0650 \u064D ] [ لأ أ ـ ، / : \" \u0651") +
                row(43, "| ~ \u0652 } { لآ آ ’ , . ؟")
            ).toMap()
    }
}
