package red.quart.androidskk

import android.annotation.SuppressLint
import android.content.Context
import android.widget.LinearLayout
import android.widget.Switch
import android.widget.TextView

/** 画面キーボードの設定欄。 */
@SuppressLint("ViewConstructor")
class KeyboardSettingsView(context: Context) : LinearLayout(context) {
    init {
        orientation = VERTICAL
        val pad = (16 * resources.displayMetrics.density).toInt()
        val settings = KeyboardSettings(context)
        addView(TextView(context).apply {
            text = "画面キーボード"
            setPadding(0, pad, 0, pad / 2)
        })
        addSwitch("画面キーボードを US 配列にする", settings.usLayout) { settings.usLayout = it }
        addSwitch("物理キーで打ち始めたら隠す（画面の下に固定しているとき）", settings.hideDockedOnTyping) {
            settings.hideDockedOnTyping = it
        }
        addSwitch("物理キーで打ち始めたら隠す（浮かせているとき）", settings.hideFloatingOnTyping) {
            settings.hideFloatingOnTyping = it
        }
    }

    private fun addSwitch(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
        val pad = (8 * resources.displayMetrics.density).toInt()
        addView(Switch(context).apply {
            text = label
            isChecked = checked
            setPadding(0, pad, 0, pad)
            setOnCheckedChangeListener { _, value -> onChange(value) }
        })
    }
}
