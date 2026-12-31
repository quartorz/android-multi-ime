package red.quart.androidskk

import android.content.Context

/** 画面キーボードの表示方法。 */
class KeyboardSettings(context: Context) {
    /** 位置と大きさ。単位は dp。[keysHeight] はキーの部分だけの高さ。 */
    data class Placement(val x: Float, val y: Float, val width: Float, val keysHeight: Float)

    private val preferences =
        context.applicationContext.getSharedPreferences("keyboard", Context.MODE_PRIVATE)

    var floating: Boolean
        get() = preferences.getBoolean("floating", false)
        set(value) = preferences.edit().putBoolean("floating", value).apply()

    /** 画面キーボードを US 配列にするか。オフなら JIS 配列。 */
    var usLayout: Boolean
        get() = preferences.getBoolean("us_layout", false)
        set(value) = preferences.edit().putBoolean("us_layout", value).apply()

    /** 固定した画面キーボードを、物理キーで打ち始めたら隠すか。 */
    var hideDockedOnTyping: Boolean
        get() = preferences.getBoolean("hide_docked_on_typing", true)
        set(value) = preferences.edit().putBoolean("hide_docked_on_typing", value).apply()

    /** 浮かせた画面キーボードを、物理キーで打ち始めたら隠すか。 */
    var hideFloatingOnTyping: Boolean
        get() = preferences.getBoolean("hide_floating_on_typing", false)
        set(value) = preferences.edit().putBoolean("hide_floating_on_typing", value).apply()

    /** 手書きの候補が出ているとき、次の字を書き始めたら確定するか。 */
    var commitOnNextStroke: Boolean
        get() = preferences.getBoolean("handwriting_commit_on_next_stroke", false)
        set(value) = preferences.edit().putBoolean("handwriting_commit_on_next_stroke", value).apply()

    /** 浮かせたときの位置と大きさ。まだ決めていなければ null。 */
    fun placement(landscape: Boolean): Placement? {
        val prefix = prefix(landscape)
        if (!preferences.contains(prefix + "x")) return null
        return Placement(
            preferences.getFloat(prefix + "x", 0f),
            preferences.getFloat(prefix + "y", 0f),
            preferences.getFloat(prefix + "width", 0f),
            preferences.getFloat(prefix + "height", 0f),
        )
    }

    fun setPlacement(landscape: Boolean, placement: Placement) {
        val prefix = prefix(landscape)
        preferences.edit()
            .putFloat(prefix + "x", placement.x)
            .putFloat(prefix + "y", placement.y)
            .putFloat(prefix + "width", placement.width)
            .putFloat(prefix + "height", placement.keysHeight)
            .apply()
    }

    private fun prefix(landscape: Boolean) = if (landscape) "landscape_" else "portrait_"
}
