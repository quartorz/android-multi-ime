package red.quart.androidskk

import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.view.View
import red.quart.androidskk.core.Candidate
import red.quart.androidskk.core.StripState

/** 手書き入力。書いた字を認識して候補を出し、選ばれた候補を確定する。 */
class Handwriting(private val context: Context, private val host: Host) {

    interface Host {
        /** カーソルの前の文字列。使えない欄では空文字列。 */
        fun textBeforeCursor(length: Int): String
        fun commit(text: String)

        /** ほかの入力方式の入力途中の内容を確定する。 */
        fun finishComposing()

        /** 帯の表示を更新する。 */
        fun refresh()
        fun onPadKey(key: PadKey)
    }

    private val handler = Handler(Looper.getMainLooper())
    private val recognizer = HandwritingRecognizer(context)
    private val recognizeRunnable = Runnable { recognize() }
    private var pad: HandwritingPad? = null
    private var candidates: List<String> = emptyList()
    private var failed = false
    private var language: HandwritingLanguage? = null

    /** 古い認識結果を捨てるための番号。 */
    private var generation = 0

    fun createView(): View =
        HandwritingPad(context, ::onStrokeStart, ::onStrokeEnd, ::onKey, ::openSettings).also {
            cancel()
            pad = it
            language = null
        }

    fun stripState() = StripState(
        modeLabel = "手書き",
        candidates = candidates.map { Candidate(it) },
        selectedIndex = if (candidates.isEmpty()) -1 else 0,
        message = if (failed) "認識できませんでした" else null,
    )

    /** 手書き欄を表示するとき。[recheck] ならモデルの有無を確かめ直す。 */
    fun show(newLanguage: HandwritingLanguage, recheck: Boolean) {
        val pad = pad ?: return
        if (newLanguage == language && !recheck) return
        if (newLanguage != language) cancel()
        language = newLanguage
        HandwritingModels.isDownloaded(context, newLanguage) { downloaded ->
            if (language == newLanguage) {
                pad.message = if (downloaded) {
                    null
                } else {
                    "${newLanguage.label}のモデルがありません。\nここを押して、アプリの設定からダウンロードしてください。"
                }
            }
        }
    }

    /** 書いた字と候補を捨てる。 */
    fun cancel() {
        generation++
        handler.removeCallbacks(recognizeRunnable)
        pad?.clear()
        candidates = emptyList()
        failed = false
    }

    fun select(index: Int) {
        val text = candidates.getOrNull(index) ?: return
        cancel()
        host.commit(text)
        host.refresh()
    }

    /** 候補が出ていれば、先頭の候補で確定する。 */
    fun commitPending() = select(0)

    fun close() {
        cancel()
        recognizer.close()
    }

    private fun onStrokeStart() {
        commitPending()
        if (pad?.strokes?.isEmpty() == true) host.finishComposing()
        generation++
        handler.removeCallbacks(recognizeRunnable)
        failed = false
    }

    private fun onStrokeEnd() {
        if (pad?.strokes?.isNotEmpty() == true) handler.postDelayed(recognizeRunnable, RECOGNIZE_DELAY_MS)
    }

    private fun recognize() {
        handler.removeCallbacks(recognizeRunnable)
        val pad = pad ?: return
        val language = language ?: return
        if (pad.strokes.isEmpty()) return
        val current = ++generation
        recognizer.recognize(
            language,
            pad.strokes,
            pad.inkWidth,
            pad.inkHeight,
            host.textBeforeCursor(PRE_CONTEXT_LENGTH),
        ) { result ->
            if (current == generation) {
                candidates = result.orEmpty()
                failed = candidates.isEmpty()
                host.refresh()
            }
        }
    }

    private fun onKey(key: PadKey) {
        val writing = pad?.strokes?.isNotEmpty() == true
        when (key) {
            PadKey.UNDO -> {
                candidates = emptyList()
                failed = false
                generation++
                pad?.undo()
                if (pad?.strokes?.isNotEmpty() == true) recognize()
                host.refresh()
            }
            PadKey.CLEAR -> discard()
            PadKey.BACKSPACE -> if (writing) discard() else host.onPadKey(key)
            PadKey.ENTER, PadKey.SPACE -> when {
                candidates.isNotEmpty() -> {
                    commitPending()
                    if (key == PadKey.SPACE) host.onPadKey(key)
                }
                writing -> recognize()
                else -> host.onPadKey(key)
            }
            PadKey.METHOD, PadKey.KEYBOARD -> {
                commitPending()
                cancel()
                host.onPadKey(key)
            }
        }
    }

    private fun discard() {
        cancel()
        host.refresh()
    }

    private fun openSettings() {
        context.startActivity(
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }

    companion object {
        private const val RECOGNIZE_DELAY_MS = 600L
        private const val PRE_CONTEXT_LENGTH = 20
    }
}
