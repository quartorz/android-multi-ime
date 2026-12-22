package red.quart.androidskk

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import red.quart.androidskk.core.CangjieTable
import java.util.concurrent.Executors

/** 同梱の倉頡の表を、最初に使うときに読み込む。メインスレッドで使う。 */
object CangjieRepository {
    private const val TAG = "CangjieRepository"
    private const val PREFERENCES = "settings"
    private const val KEY_VERSION = "cangjie_version"
    private const val DEFAULT_VERSION = 5

    private val executor = Executors.newSingleThreadExecutor()
    private val mainHandler = Handler(Looper.getMainLooper())
    private var requestedVersion = 0

    var table: CangjieTable? = null
        private set

    /** 表の読み込みが終わったときに呼ばれる。 */
    var onLoaded: (() -> Unit)? = null

    /** 倉頡の版。3 か 5。 */
    fun version(context: Context): Int = preferences(context).getInt(KEY_VERSION, DEFAULT_VERSION)

    fun setVersion(context: Context, version: Int) {
        preferences(context).edit().putInt(KEY_VERSION, version).apply()
        if (requestedVersion != 0) load(context)
    }

    fun load(context: Context) {
        val version = version(context)
        if (requestedVersion == version) return
        requestedVersion = version
        table = null
        val assets = context.applicationContext.assets
        executor.execute {
            val loaded = runCatching {
                assets.open("cangjie/cangjie$version.txt").bufferedReader().use { CangjieTable.parse(it) }
            }.onFailure { Log.e(TAG, "Failed to load Cangjie table", it) }.getOrNull()
            mainHandler.post {
                if (requestedVersion == version) {
                    table = loaded
                    onLoaded?.invoke()
                }
            }
        }
    }

    private fun preferences(context: Context) =
        context.applicationContext.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
}
