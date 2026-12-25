package red.quart.androidskk

import android.content.Context

class SkkSettings(context: Context) {
    private val preferences =
        context.applicationContext.getSharedPreferences("settings", Context.MODE_PRIVATE)

    /** 変換を学習せず、読みを外部にも送らないモードか。 */
    var privateMode: Boolean
        get() = preferences.getBoolean("private_mode", false)
        set(value) = preferences.edit().putBoolean("private_mode", value).apply()

    /** アプリが学習を禁止している欄での [privateMode]。 */
    var privateModeInNoLearningField: Boolean
        get() = preferences.getBoolean("private_mode_in_no_learning_field", true)
        set(value) = preferences.edit().putBoolean("private_mode_in_no_learning_field", value).apply()

    /** アプリが学習を禁止している欄では、プライベートモードを解除できないようにするか。 */
    var lockNoLearningField: Boolean
        get() = preferences.getBoolean("lock_no_learning_field", false)
        set(value) = preferences.edit().putBoolean("lock_no_learning_field", value).apply()

    /** 辞書に候補がないとき、Google Japanese Input に問い合わせるか。 */
    var googleInput: Boolean
        get() = preferences.getBoolean("google_input", false)
        set(value) = preferences.edit().putBoolean("google_input", value).apply()

    /** [googleInput] に加えて、Google Suggest の結果も候補にするか。 */
    var googleSuggest: Boolean
        get() = preferences.getBoolean("google_suggest", false)
        set(value) = preferences.edit().putBoolean("google_suggest", value).apply()
}
