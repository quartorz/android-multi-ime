package red.quart.androidskk

import android.content.Context

class SkkSettings(context: Context) {
    private val preferences =
        context.applicationContext.getSharedPreferences("settings", Context.MODE_PRIVATE)

    /** 辞書に候補がないとき、Google Japanese Input に問い合わせるか。 */
    var googleInput: Boolean
        get() = preferences.getBoolean("google_input", false)
        set(value) = preferences.edit().putBoolean("google_input", value).apply()

    /** [googleInput] に加えて、Google Suggest の結果も候補にするか。 */
    var googleSuggest: Boolean
        get() = preferences.getBoolean("google_suggest", false)
        set(value) = preferences.edit().putBoolean("google_suggest", value).apply()
}
