package red.quart.androidskk

import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.view.View
import red.quart.androidskk.core.Candidate
import red.quart.androidskk.core.StripState

/** 手書き入力。書いた字を認識して候補を出し、選ばれた候補を確定する。 */
class Handwriting(
    private val context: Context,
    private val host: Host,
    /** 候補が出ているとき、次の字を書き始めたら確定するか。 */
    private val commitOnNextStroke: () -> Boolean,
) {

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
    private var selected = 0
    private var failed = false

    /** 認識が終わったら先頭の候補で確定するか。 */
    private var commitWhenRecognized = false

    /** 1 画戻した直後か。次の画は同じ字の続きとして扱う。 */
    private var undone = false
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
        selectedIndex = if (candidates.isEmpty()) -1 else selected,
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
        invalidateResult()
        undone = false
        pad?.clear()
        pad?.writing = false
    }

    /** 書いた字が変わったので、認識結果を捨てる。 */
    private fun invalidateResult() {
        generation++
        handler.removeCallbacks(recognizeRunnable)
        candidates = emptyList()
        selected = 0
        failed = false
        commitWhenRecognized = false
    }

    fun select(index: Int) {
        val text = candidates.getOrNull(index) ?: return
        cancel()
        host.commit(text)
        host.refresh()
    }

    /** 候補が出ていれば、選択中の候補で確定する。 */
    fun commitPending() = select(selected)

    fun close() {
        cancel()
        recognizer.close()
    }

    private fun onStrokeStart() {
        if (commitOnNextStroke() && !undone) commitPending()
        undone = false
        if (pad?.strokes?.isEmpty() == true) host.finishComposing()
        val hadResult = candidates.isNotEmpty() || failed
        invalidateResult()
        pad?.writing = true
        if (hadResult) host.refresh()
    }

    private fun onStrokeEnd() {
        pad?.writing = pad?.strokes?.isNotEmpty() == true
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
                selected = 0
                failed = candidates.isEmpty()
                if (commitWhenRecognized && !failed) commitPending() else host.refresh()
                commitWhenRecognized = false
            }
        }
    }

    private fun onKey(key: PadKey) {
        val writing = pad?.strokes?.isNotEmpty() == true
        when (key) {
            PadKey.UNDO -> {
                invalidateResult()
                pad?.undo()
                undone = pad?.strokes?.isNotEmpty() == true
                pad?.writing = undone
                if (undone) recognize()
                host.refresh()
            }
            PadKey.CLEAR -> discard()
            PadKey.BACKSPACE -> if (writing) discard() else host.onPadKey(key)
            PadKey.ENTER -> when {
                candidates.isNotEmpty() -> commitPending()
                writing -> {
                    commitWhenRecognized = true
                    recognize()
                }
                else -> host.onPadKey(key)
            }
            PadKey.SPACE -> when {
                candidates.isNotEmpty() -> {
                    selected = (selected + 1) % candidates.size
                    host.refresh()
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
