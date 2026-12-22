package red.quart.androidskk

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.AtomicFile
import android.util.Log
import red.quart.androidskk.core.CompactDictionary
import red.quart.androidskk.core.RomajiTable
import red.quart.androidskk.core.SkkDictionary
import red.quart.androidskk.core.UserDictionary
import java.io.File
import java.io.InputStream
import java.nio.charset.Charset
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executors

/**
 * システム辞書とユーザー辞書をアプリ全体で共有する。
 * ユーザー辞書の読み書きはメインスレッドで行う。
 */
object DictionaryRepository {
    private const val TAG = "DictionaryRepository"
    private const val SYSTEM_FILE = "system.dic"
    private const val USER_FILE = "user.dic"
    private const val ROMAJI_FILE = "romaji.tsv"
    private const val SAVE_DELAY_MS = 1000L

    @Volatile
    var system: SkkDictionary? = null
        private set

    @Volatile
    var systemEntryCount: Int = 0
        private set

    lateinit var user: UserDictionary
        private set

    /** ローマ字かな変換表。利用者が読み込んだものがなければ組み込みのもの。 */
    @Volatile
    var romajiTable: Map<String, String> = RomajiTable.DEFAULT
        private set

    private val executor = Executors.newSingleThreadExecutor()
    private val mainHandler = Handler(Looper.getMainLooper())
    private val listeners = CopyOnWriteArrayList<() -> Unit>()
    private lateinit var filesDir: File
    private var initialized = false

    private val saveUserRunnable = Runnable { saveUser() }

    fun init(context: Context) {
        if (initialized) return
        initialized = true
        filesDir = context.applicationContext.filesDir
        user = loadUser()
        loadRomaji()
        user.onChanged = {
            mainHandler.removeCallbacks(saveUserRunnable)
            mainHandler.postDelayed(saveUserRunnable, SAVE_DELAY_MS)
        }
        executor.execute { loadSystem() }
    }

    fun addListener(listener: () -> Unit) = listeners.add(listener)

    fun removeListener(listener: () -> Unit) = listeners.remove(listener)

    /** SKK 辞書形式のテキストからシステム辞書を作り直す。バックグラウンドスレッドで呼ぶ。 */
    fun installSystem(input: InputStream, charset: Charset) {
        val blob = CompactDictionary.build(input, charset)
        val dict = CompactDictionary.load(blob)
        writeAtomically(File(filesDir, SYSTEM_FILE), blob)
        system = dict
        systemEntryCount = dict.size
        notifyChanged()
    }

    /** 現在の変換表のテキスト。 */
    fun romajiText(): String {
        val file = File(filesDir, ROMAJI_FILE)
        return if (file.exists()) String(AtomicFile(file).readFully(), Charsets.UTF_8) else RomajiTable.DEFAULT_TEXT
    }

    /** 変換表を置き換える。書式が正しくなければ IllegalArgumentException。 */
    fun installRomaji(text: String) {
        val table = RomajiTable.parse(text)
        writeAtomically(File(filesDir, ROMAJI_FILE), text.toByteArray(Charsets.UTF_8))
        romajiTable = table
        notifyChanged()
    }

    fun resetRomaji() {
        AtomicFile(File(filesDir, ROMAJI_FILE)).delete()
        romajiTable = RomajiTable.DEFAULT
        notifyChanged()
    }

    /** ユーザー辞書をすぐに保存する。 */
    fun flushUser() {
        mainHandler.removeCallbacks(saveUserRunnable)
        saveUser()
    }

    private fun loadSystem() {
        val file = File(filesDir, SYSTEM_FILE)
        if (!file.exists()) return
        try {
            val dict = CompactDictionary.load(file.readBytes())
            system = dict
            systemEntryCount = dict.size
            notifyChanged()
        } catch (e: Exception) {
            Log.e(TAG, "Failed to load system dictionary", e)
        }
    }

    private fun loadRomaji() {
        val file = File(filesDir, ROMAJI_FILE)
        if (!file.exists()) return
        try {
            romajiTable = RomajiTable.parse(String(AtomicFile(file).readFully(), Charsets.UTF_8))
        } catch (e: Exception) {
            Log.e(TAG, "Failed to load romaji table; using the default", e)
        }
    }

    private fun loadUser(): UserDictionary {
        val file = AtomicFile(File(filesDir, USER_FILE))
        return try {
            UserDictionary.parse(String(file.readFully(), Charsets.UTF_8))
        } catch (e: java.io.FileNotFoundException) {
            UserDictionary()
        } catch (e: Exception) {
            Log.e(TAG, "Failed to load user dictionary", e)
            UserDictionary()
        }
    }

    private fun saveUser() {
        val text = user.toSkkJisyo()
        executor.execute {
            try {
                writeAtomically(File(filesDir, USER_FILE), text.toByteArray(Charsets.UTF_8))
            } catch (e: Exception) {
                Log.e(TAG, "Failed to save user dictionary", e)
            }
        }
    }

    private fun writeAtomically(file: File, bytes: ByteArray) {
        val atomic = AtomicFile(file)
        val out = atomic.startWrite()
        try {
            out.write(bytes)
            atomic.finishWrite(out)
        } catch (e: Exception) {
            atomic.failWrite(out)
            throw e
        }
    }

    private fun notifyChanged() {
        mainHandler.post { listeners.forEach { it() } }
    }
}
