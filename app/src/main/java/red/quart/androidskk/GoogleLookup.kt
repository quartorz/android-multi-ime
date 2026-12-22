package red.quart.androidskk

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import org.json.JSONArray
import red.quart.androidskk.core.RemoteCandidates
import red.quart.androidskk.core.RemoteQuery
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import java.util.concurrent.Future
import java.util.concurrent.TimeUnit

/** Google Japanese Input と Google Suggest から変換候補を取得する。 */
class GoogleLookup {
    private val executor = Executors.newCachedThreadPool()
    private val mainHandler = Handler(Looper.getMainLooper())

    /** 結果を [callback] にメインスレッドで渡す。失敗や時間切れなら、取れた分だけを渡す。 */
    fun lookup(query: RemoteQuery, useSuggest: Boolean, callback: (List<String>) -> Unit) {
        executor.execute {
            val deadline = SystemClock.elapsedRealtime() + TIMEOUT_MS
            val input = executor.submit(Callable { fetchInput(query.text) })
            // 検索語の候補なので、送り仮名のある語には使わない
            val suggest = if (useSuggest && query.okuri.isEmpty()) {
                executor.submit(Callable { fetchSuggest(query.text) })
            } else {
                null
            }
            val words = await(input, deadline) + (suggest?.let { await(it, deadline) } ?: emptyList())
            mainHandler.post { callback(words) }
        }
    }

    fun shutdown() {
        executor.shutdownNow()
        mainHandler.removeCallbacksAndMessages(null)
    }

    private fun await(future: Future<List<String>>, deadline: Long): List<String> = try {
        future.get(maxOf(0, deadline - SystemClock.elapsedRealtime()), TimeUnit.MILLISECONDS)
    } catch (e: Exception) {
        future.cancel(true)
        Log.w(TAG, "Lookup failed: ${e.javaClass.simpleName}")
        emptyList()
    }

    /** 応答は [["文節の読み", ["候補", ...]], ...] の形。 */
    private fun fetchInput(text: String): List<String> {
        val json = JSONArray(get("https://www.google.com/transliterate?langpair=ja-Hira%7Cja&text=" + encode(text)))
        return RemoteCandidates.joinSegments(
            List(json.length()) { json.getJSONArray(it).getJSONArray(1).toStrings() },
        )
    }

    /** 応答は ["検索語", ["候補", ...], ...] の形。 */
    private fun fetchSuggest(text: String): List<String> {
        val url = "https://www.google.com/complete/search?client=firefox&hl=ja&ie=utf8&oe=utf8&q=" + encode(text)
        return JSONArray(get(url)).getJSONArray(1).toStrings()
    }

    private fun JSONArray.toStrings() = List(length()) { getString(it) }

    private fun encode(text: String) = URLEncoder.encode(text, "UTF-8")

    private fun get(url: String): String {
        val connection = URL(url).openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = TIMEOUT_MS.toInt()
            connection.readTimeout = TIMEOUT_MS.toInt()
            connection.setRequestProperty("User-Agent", "Mozilla/5.0")
            if (connection.responseCode != HttpURLConnection.HTTP_OK) error("HTTP ${connection.responseCode}")
            return connection.inputStream.use { String(it.readBytes(), Charsets.UTF_8) }
        } finally {
            connection.disconnect()
        }
    }

    companion object {
        private const val TAG = "GoogleLookup"
        private const val TIMEOUT_MS = 1500L
    }
}
