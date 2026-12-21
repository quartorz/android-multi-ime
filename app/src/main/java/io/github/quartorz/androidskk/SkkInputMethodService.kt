package io.github.quartorz.androidskk

import android.inputmethodservice.InputMethodService
import android.os.Build
import android.view.Gravity
import android.view.View
import android.view.WindowInsets
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView

/**
 * 動作確認用の最小限の IME。
 * SKK の変換エンジンはまだ入っていない。
 */
class SkkInputMethodService : InputMethodService() {

    override fun onCreateInputView(): View {
        val density = resources.displayMetrics.density
        val pad = (8 * density).toInt()

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad, pad, pad)
        }

        root.addView(TextView(this).apply {
            text = "android-skk 動作確認版 (v${packageVersionName()})"
            gravity = Gravity.CENTER
        })

        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        row.addView(button("テスト入力") {
            currentInputConnection?.commitText("SKKテスト", 1)
        })
        row.addView(button("⌫") {
            currentInputConnection?.deleteSurroundingText(1, 0)
        })
        row.addView(button("改行") {
            sendDefaultEditorAction(true)
        })
        row.addView(button("次のIME") {
            switchToNextInputMethod(false)
        })
        root.addView(row)

        // ナビゲーションバーにキーが隠れないよう下端に余白を取る
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            root.setOnApplyWindowInsetsListener { v, insets ->
                val bottom = insets.getInsets(WindowInsets.Type.navigationBars()).bottom
                v.setPadding(pad, pad, pad, pad + bottom)
                insets
            }
        }
        return root
    }

    private fun button(label: String, onClick: () -> Unit): Button =
        Button(this).apply {
            text = label
            isAllCaps = false
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            setOnClickListener { onClick() }
        }

    private fun packageVersionName(): String =
        packageManager.getPackageInfo(packageName, 0).versionName ?: "?"
}
