package red.quart.androidskk

import android.content.Context
import com.google.mlkit.common.MlKit
import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.common.model.RemoteModelManager
import com.google.mlkit.vision.digitalink.recognition.DigitalInkRecognition
import com.google.mlkit.vision.digitalink.recognition.DigitalInkRecognitionModel
import com.google.mlkit.vision.digitalink.recognition.DigitalInkRecognitionModelIdentifier
import com.google.mlkit.vision.digitalink.recognition.DigitalInkRecognizer
import com.google.mlkit.vision.digitalink.recognition.DigitalInkRecognizerOptions
import com.google.mlkit.vision.digitalink.recognition.Ink
import com.google.mlkit.vision.digitalink.recognition.RecognitionContext
import com.google.mlkit.vision.digitalink.recognition.WritingArea

/** 手書きで使う言語。[tag] は ML Kit のモデルの名前。 */
/** [shortLabel] は帯に出す名前。 */
enum class HandwritingLanguage(val tag: String, val label: String, val shortLabel: String = label) {
    JAPANESE("ja", "日本語"),
    CHINESE("zh-Hani-TW", "中国語（台湾）", "中文"),
    ARABIC("ar", "アラビア語", "عربي"), ;

    companion object {
        fun of(method: InputMethodKind) = when (method) {
            InputMethodKind.SKK -> JAPANESE
            InputMethodKind.CANGJIE -> CHINESE
            InputMethodKind.ARABIC -> ARABIC
        }
    }
}

class InkPoint(val x: Float, val y: Float, val time: Long)

/** 手書き認識のモデルの管理。結果はメインスレッドで返す。 */
object HandwritingModels {
    private var initialized = false

    private fun manager(context: Context): RemoteModelManager {
        initialize(context)
        return RemoteModelManager.getInstance()
    }

    /** ML Kit は、手書きの機能を使うまで初期化しない。 */
    fun initialize(context: Context) {
        if (initialized) return
        initialized = true
        MlKit.initialize(context.applicationContext)
    }

    fun model(language: HandwritingLanguage): DigitalInkRecognitionModel =
        DigitalInkRecognitionModel.builder(
            DigitalInkRecognitionModelIdentifier.fromLanguageTag(language.tag)!!,
        ).build()

    fun isDownloaded(context: Context, language: HandwritingLanguage, callback: (Boolean) -> Unit) {
        manager(context).isModelDownloaded(model(language))
            .addOnCompleteListener { callback(it.isSuccessful && it.result) }
    }

    /** [callback] には、失敗したときの内容を渡す。成功なら null。 */
    fun download(context: Context, language: HandwritingLanguage, callback: (String?) -> Unit) {
        manager(context).download(model(language), DownloadConditions.Builder().build())
            .addOnCompleteListener { callback(if (it.isSuccessful) null else it.exception?.message ?: "不明なエラー") }
    }

    fun delete(context: Context, language: HandwritingLanguage, callback: (String?) -> Unit) {
        manager(context).deleteDownloadedModel(model(language))
            .addOnCompleteListener { callback(if (it.isSuccessful) null else it.exception?.message ?: "不明なエラー") }
    }
}

class HandwritingRecognizer(private val context: Context) {
    private var language: HandwritingLanguage? = null
    private var recognizer: DigitalInkRecognizer? = null

    /** 候補をよい順に返す。失敗したときは null を返す。 */
    fun recognize(
        language: HandwritingLanguage,
        strokes: List<List<InkPoint>>,
        width: Float,
        height: Float,
        preContext: String,
        callback: (List<String>?) -> Unit,
    ) {
        val ink = Ink.builder().apply {
            for (stroke in strokes) {
                addStroke(
                    Ink.Stroke.builder().apply {
                        for (point in stroke) addPoint(Ink.Point.create(point.x, point.y, point.time))
                    }.build(),
                )
            }
        }.build()
        val recognitionContext = RecognitionContext.builder()
            .setPreContext(preContext)
            .setWritingArea(WritingArea(width, height))
            .build()
        recognizerFor(language).recognize(ink, recognitionContext).addOnCompleteListener { task ->
            callback(if (task.isSuccessful) task.result.candidates.map { it.text }.distinct() else null)
        }
    }

    private fun recognizerFor(newLanguage: HandwritingLanguage): DigitalInkRecognizer {
        recognizer?.let { if (language == newLanguage) return it }
        close()
        HandwritingModels.initialize(context)
        return DigitalInkRecognition.getClient(
            DigitalInkRecognizerOptions.builder(HandwritingModels.model(newLanguage)).build(),
        ).also {
            language = newLanguage
            recognizer = it
        }
    }

    fun close() {
        recognizer?.close()
        recognizer = null
    }
}
