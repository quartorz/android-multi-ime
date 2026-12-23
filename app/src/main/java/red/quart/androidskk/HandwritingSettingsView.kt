package red.quart.androidskk

import android.annotation.SuppressLint
import android.content.Context
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast

/** 手書き認識のモデルをダウンロード・削除する欄。 */
@SuppressLint("ViewConstructor")
class HandwritingSettingsView(context: Context) : LinearLayout(context) {
    init {
        orientation = VERTICAL
        val pad = (16 * resources.displayMetrics.density).toInt()
        addView(TextView(context).apply {
            text = "手書き入力\n" +
                "言語ごとにモデル（約 20 MB）をダウンロードすると使えます。" +
                "認識には Google の ML Kit を使い、端末内で行います。書いた字と認識結果は送信しません。" +
                "端末の情報、アプリの名前とバージョン、インストールごとの ID、処理時間、エラー、使う言語などの利用状況は、" +
                "ML Kit から Google に送信されます。"
            setPadding(0, pad, 0, pad / 2)
        })
        for (language in HandwritingLanguage.entries) addView(Row(language))
        val settings = KeyboardSettings(context)
        addView(Switch(context).apply {
            text = "次の字を書き始めたら確定する"
            isChecked = settings.commitOnNextStroke
            setPadding(0, pad / 2, 0, pad / 2)
            setOnCheckedChangeListener { _, checked -> settings.commitOnNextStroke = checked }
        })
    }

    @SuppressLint("ViewConstructor")
    private inner class Row(private val language: HandwritingLanguage) : LinearLayout(context) {
        private val status = TextView(context)
        private val button = Button(context).apply { isAllCaps = false }

        init {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(status, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
            addView(button)
            refresh()
        }

        private fun refresh() {
            button.isEnabled = false
            HandwritingModels.isDownloaded(context, language) { downloaded ->
                status.text = "${language.label}: ${if (downloaded) "ダウンロード済み" else "未設定"}"
                button.text = if (downloaded) "削除" else "ダウンロード"
                button.isEnabled = true
                button.setOnClickListener { change(downloaded) }
            }
        }

        private fun change(downloaded: Boolean) {
            button.isEnabled = false
            status.text = "${language.label}: ${if (downloaded) "削除中…" else "ダウンロード中…"}"
            val done: (String?) -> Unit = { error ->
                if (error != null) Toast.makeText(context, "失敗しました: $error", Toast.LENGTH_LONG).show()
                refresh()
            }
            if (downloaded) {
                HandwritingModels.delete(context, language, done)
            } else {
                HandwritingModels.download(context, language, done)
            }
        }
    }
}
