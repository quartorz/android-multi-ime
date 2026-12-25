package red.quart.androidskk

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import red.quart.androidskk.core.UserDictionary
import java.io.BufferedInputStream
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction
import java.nio.ByteBuffer
import java.util.concurrent.Executors

/** IME の有効化、辞書の設定、ユーザー辞書の書き出しと読み込みを行う画面。 */
class MainActivity : Activity() {

    private val executor = Executors.newSingleThreadExecutor()
    private lateinit var status: TextView
    private val buttons = mutableListOf<Button>()
    private val dictionaryListener: () -> Unit = { updateStatus() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        DictionaryRepository.init(this)
        val pad = (16 * resources.displayMetrics.density).toInt()

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad * 3, pad, pad)
        }
        root.addView(button("キーボード設定を開く") {
            startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS))
        })
        root.addView(EditText(this).apply { hint = "ここで入力を試す" })

        status = TextView(this).apply { setPadding(0, pad, 0, pad / 2) }
        root.addView(status)
        root.addView(button("SKK-JISYO.L をダウンロード") { downloadSystemDictionary() })
        root.addView(button("辞書ファイルを読み込む") {
            startActivityForResult(openDocumentIntent(), REQUEST_SYSTEM_DICTIONARY)
        })
        root.addView(button("ユーザー辞書を書き出す") {
            DictionaryRepository.flushUser()
            startActivityForResult(
                Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
                    addCategory(Intent.CATEGORY_OPENABLE)
                    type = "text/plain"
                    putExtra(Intent.EXTRA_TITLE, "skk-user-jisyo.txt")
                },
                REQUEST_EXPORT_USER,
            )
        })
        root.addView(button("ユーザー辞書を読み込む（今の内容に追加）") {
            startActivityForResult(openDocumentIntent(), REQUEST_IMPORT_USER)
        })

        val settings = SkkSettings(this)
        root.addView(TextView(this).apply {
            text = "プライベートモード"
            setPadding(0, pad, 0, pad / 2)
        })
        root.addView(Switch(this).apply {
            text = "アプリが学習を禁止している欄（シークレットモードなど）では解除できないようにする"
            isChecked = settings.lockNoLearningField
            setPadding(0, pad / 2, 0, pad / 2)
            setOnCheckedChangeListener { _, checked -> settings.lockNoLearningField = checked }
        })

        root.addView(TextView(this).apply {
            text = "辞書に候補がないとき、入力した読みを Google に送信して候補を取得します。"
            setPadding(0, pad, 0, pad / 2)
        })
        val suggestSwitch = Switch(this).apply {
            text = "Google Suggest も使う"
            isChecked = settings.googleSuggest
            isEnabled = settings.googleInput
            setPadding(0, pad / 2, 0, pad / 2)
            setOnCheckedChangeListener { _, checked -> settings.googleSuggest = checked }
        }
        root.addView(Switch(this).apply {
            text = "Google Japanese Input を使う"
            isChecked = settings.googleInput
            setPadding(0, pad / 2, 0, pad / 2)
            setOnCheckedChangeListener { _, checked ->
                settings.googleInput = checked
                suggestSwitch.isEnabled = checked
            }
        })
        root.addView(suggestSwitch)

        root.addView(TextView(this).apply {
            text = "ローマ字変換表は、書き出したファイルを編集して読み込むと置き換えられます。"
            setPadding(0, pad, 0, pad / 2)
        })
        root.addView(button("ローマ字変換表を書き出す") {
            startActivityForResult(
                Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
                    addCategory(Intent.CATEGORY_OPENABLE)
                    type = "text/plain"
                    putExtra(Intent.EXTRA_TITLE, "skk-romaji.tsv")
                },
                REQUEST_EXPORT_ROMAJI,
            )
        })
        root.addView(button("ローマ字変換表を読み込む") {
            startActivityForResult(openDocumentIntent(), REQUEST_IMPORT_ROMAJI)
        })
        root.addView(button("ローマ字変換表を組み込みのものに戻す") {
            DictionaryRepository.resetRomaji()
            toast("組み込みの変換表に戻しました")
        })

        root.addView(TextView(this).apply {
            text = "倉頡"
            setPadding(0, pad, 0, pad / 2)
        })
        lateinit var versionButton: Button
        fun versionText() = "倉頡の版: 第${if (CangjieRepository.version(this) == 3) "三" else "五"}代（押すと切り替え）"
        versionButton = button(versionText()) {
            CangjieRepository.setVersion(this, if (CangjieRepository.version(this) == 3) 5 else 3)
            versionButton.text = versionText()
        }
        root.addView(versionButton)

        root.addView(KeyboardSettingsView(this))
        root.addView(HandwritingSettingsView(this))

        setContentView(ScrollView(this).apply {
            addView(root)
            // 一番下までスクロールしたとき、ナビゲーションバーやキーボードに隠れないようにする
            clipToPadding = false
            setOnApplyWindowInsetsListener { view, insets ->
                @Suppress("DEPRECATION")
                view.setPadding(0, 0, 0, insets.systemWindowInsetBottom)
                insets
            }
        })
        DictionaryRepository.addListener(dictionaryListener)
        updateStatus()
    }

    override fun onDestroy() {
        DictionaryRepository.removeListener(dictionaryListener)
        executor.shutdown()
        super.onDestroy()
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        val uri = data?.data
        if (resultCode != RESULT_OK || uri == null) return
        when (requestCode) {
            REQUEST_SYSTEM_DICTIONARY -> installFromUri(uri)
            REQUEST_EXPORT_USER -> exportUser(uri)
            REQUEST_IMPORT_USER -> importUser(uri)
            REQUEST_EXPORT_ROMAJI -> exportRomaji(uri)
            REQUEST_IMPORT_ROMAJI -> importRomaji(uri)
        }
    }

    private fun downloadSystemDictionary() = runInBackground("ダウンロード中…") {
        val connection = URL(SKK_JISYO_L_URL).openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = 15_000
            connection.readTimeout = 30_000
            if (connection.responseCode != HttpURLConnection.HTTP_OK) {
                error("HTTP ${connection.responseCode}")
            }
            connection.inputStream.use { DictionaryRepository.installSystem(it, Charset.forName("EUC-JP")) }
        } finally {
            connection.disconnect()
        }
        "辞書を設定しました"
    }

    private fun installFromUri(uri: Uri) = runInBackground("読み込み中…") {
        val charset = contentResolver.openInputStream(uri)!!.use { detectCharset(it) }
        contentResolver.openInputStream(uri)!!.use { DictionaryRepository.installSystem(it, charset) }
        "辞書を設定しました（${charset.name()}）"
    }

    private fun exportUser(uri: Uri) {
        val text = DictionaryRepository.user.toSkkJisyo()
        runInBackground("書き出し中…") {
            contentResolver.openOutputStream(uri, "wt")!!.use { it.write(text.toByteArray(Charsets.UTF_8)) }
            "ユーザー辞書を書き出しました"
        }
    }

    private fun importUser(uri: Uri) {
        setBusy(true, "読み込み中…")
        executor.execute {
            val result = runCatching {
                val charset = contentResolver.openInputStream(uri)!!.use { detectCharset(it) }
                val text = contentResolver.openInputStream(uri)!!.use { String(it.readBytes(), charset) }
                UserDictionary.parse(text)
            }
            runOnUiThread {
                result.onSuccess {
                    DictionaryRepository.user.mergeFrom(it)
                    DictionaryRepository.flushUser()
                    toast("ユーザー辞書を読み込みました（${it.size} 件）")
                }.onFailure { toast("失敗しました: ${it.message}") }
                setBusy(false, null)
            }
        }
    }

    private fun exportRomaji(uri: Uri) = runInBackground("書き出し中…") {
        val text = DictionaryRepository.romajiText()
        contentResolver.openOutputStream(uri, "wt")!!.use { it.write(text.toByteArray(Charsets.UTF_8)) }
        "ローマ字変換表を書き出しました"
    }

    private fun importRomaji(uri: Uri) = runInBackground("読み込み中…") {
        val text = contentResolver.openInputStream(uri)!!.use { String(it.readBytes(), Charsets.UTF_8) }
        DictionaryRepository.installRomaji(text)
        "ローマ字変換表を読み込みました"
    }

    /** UTF-8 として読めれば UTF-8、そうでなければ EUC-JP とみなす。 */
    private fun detectCharset(input: InputStream): Charset {
        val head = BufferedInputStream(input).readNBytesCompat(64 * 1024)
        val decoder = Charsets.UTF_8.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
        return try {
            // 末尾で文字が途切れている場合に備えて、最後の数バイトは除く
            decoder.decode(ByteBuffer.wrap(head, 0, maxOf(0, head.size - 4)))
            Charsets.UTF_8
        } catch (e: CharacterCodingException) {
            Charset.forName("EUC-JP")
        }
    }

    private fun InputStream.readNBytesCompat(n: Int): ByteArray {
        val buffer = ByteArray(n)
        var total = 0
        while (total < n) {
            val read = read(buffer, total, n - total)
            if (read < 0) break
            total += read
        }
        return buffer.copyOf(total)
    }

    private fun runInBackground(busyMessage: String, task: () -> String) {
        setBusy(true, busyMessage)
        executor.execute {
            val result = runCatching(task)
            runOnUiThread {
                result.onSuccess { toast(it) }.onFailure { toast("失敗しました: ${it.message}") }
                setBusy(false, null)
            }
        }
    }

    private fun setBusy(busy: Boolean, message: String?) {
        buttons.forEach { it.isEnabled = !busy }
        if (message != null) status.text = message else updateStatus()
    }

    private fun updateStatus() {
        val count = DictionaryRepository.systemEntryCount
        status.text = if (DictionaryRepository.system != null) {
            "システム辞書: ${count} 見出し"
        } else {
            "システム辞書: 未設定"
        } + "\nユーザー辞書: ${DictionaryRepository.user.size} 見出し"
    }

    private fun openDocumentIntent() = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
        addCategory(Intent.CATEGORY_OPENABLE)
        type = "*/*"
    }

    private fun toast(message: String) = Toast.makeText(this, message, Toast.LENGTH_LONG).show()

    private fun button(label: String, onClick: () -> Unit): Button =
        Button(this).apply {
            text = label
            isAllCaps = false
            setOnClickListener { onClick() }
        }.also { buttons += it }

    companion object {
        private const val SKK_JISYO_L_URL = "https://raw.githubusercontent.com/skk-dev/dict/master/SKK-JISYO.L"
        private const val REQUEST_SYSTEM_DICTIONARY = 1
        private const val REQUEST_EXPORT_USER = 2
        private const val REQUEST_IMPORT_USER = 3
        private const val REQUEST_EXPORT_ROMAJI = 4
        private const val REQUEST_IMPORT_ROMAJI = 5
    }
}
