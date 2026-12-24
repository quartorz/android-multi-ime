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
        addView(Switch(context).apply {
            text = "画面キーボードを US 配列にする"
            isChecked = settings.usLayout
            setPadding(0, pad / 2, 0, pad / 2)
            setOnCheckedChangeListener { _, checked -> settings.usLayout = checked }
        })
    }
}
