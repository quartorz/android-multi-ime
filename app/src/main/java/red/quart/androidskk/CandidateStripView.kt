package red.quart.androidskk

import android.content.Context
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Typeface
import android.util.TypedValue
import android.view.Gravity
import android.os.Build
import android.view.View
import android.view.WindowInsets
import android.view.WindowManager
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView
import red.quart.androidskk.core.StripState

/** 入力モードと変換候補を表示する細い帯。 */
class CandidateStripView(
    context: Context,
    private val onCandidateSelected: (Int) -> Unit,
) : LinearLayout(context) {

    private val density = resources.displayMetrics.density
    private val dark = (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
        Configuration.UI_MODE_NIGHT_YES
    private val textColorPrimary = if (dark) Color.rgb(0xEE, 0xEE, 0xEE) else Color.rgb(0x22, 0x22, 0x22)
    private val textColorSecondary = if (dark) Color.rgb(0x99, 0x99, 0x99) else Color.rgb(0x77, 0x77, 0x77)
    private val selectedBackground = if (dark) Color.rgb(0x44, 0x55, 0x77) else Color.rgb(0xCC, 0xDD, 0xFF)

    private val modeLabel = TextView(context).apply {
        gravity = Gravity.CENTER
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
        setTextColor(textColorPrimary)
        typeface = Typeface.DEFAULT_BOLD
        minWidth = dp(56)
        setPadding(dp(8), 0, dp(8), 0)
        setBackgroundColor(if (dark) Color.rgb(0x33, 0x33, 0x33) else Color.rgb(0xDD, 0xDD, 0xDD))
    }
    private val items = LinearLayout(context).apply {
        orientation = HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
    }
    private val scroll = HorizontalScrollView(context).apply {
        isHorizontalScrollBarEnabled = false
        addView(items, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.MATCH_PARENT))
    }

    /** 帯が画面の一番下にあるとき true。ナビゲーションバーの分だけ下に余白を取る。 */
    var padForNavigationBar = true
        set(value) {
            if (field == value) return
            field = value
            applyBottomPadding()
        }

    private var navigationBarHeight = 0

    init {
        setOnApplyWindowInsetsListener { _, insets ->
            navigationBarHeight = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                insets.getInsets(WindowInsets.Type.navigationBars()).bottom
            } else {
                @Suppress("DEPRECATION")
                insets.systemWindowInsetBottom
            }
            applyBottomPadding()
            insets
        }
        orientation = HORIZONTAL
        setBackgroundColor(if (dark) Color.rgb(0x22, 0x22, 0x22) else Color.rgb(0xF4, 0xF4, 0xF4))
        addView(modeLabel, LayoutParams(LayoutParams.WRAP_CONTENT, dp(40)))
        addView(scroll, LayoutParams(0, dp(40), 1f))
    }

    fun update(state: StripState) {
        applyBottomPadding()
        modeLabel.text = state.modeLabel
        items.removeAllViews()
        var selectedView: View? = null
        state.candidates.forEachIndexed { i, candidate ->
            val label = state.labels[i]
            val view = TextView(context).apply {
                text = if (label != null) "$label:${candidate.word}" else candidate.word
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
                setTextColor(textColorPrimary)
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(10), 0, dp(10), 0)
                if (i == state.selectedIndex) setBackgroundColor(selectedBackground)
                setOnClickListener { onCandidateSelected(i) }
            }
            items.addView(view, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.MATCH_PARENT))
            if (i == state.selectedIndex) selectedView = view
        }
        val annotation = state.candidates.getOrNull(state.selectedIndex)?.annotation
        val note = listOfNotNull(annotation, state.message).joinToString("  ")
        if (note.isNotEmpty()) {
            items.addView(
                TextView(context).apply {
                    text = note
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
                    setTextColor(textColorSecondary)
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(dp(10), 0, dp(10), 0)
                },
                LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.MATCH_PARENT),
            )
        }
        val target = selectedView
        scroll.post {
            if (target != null) {
                scroll.smoothScrollTo(maxOf(0, target.left - dp(40)), 0)
            } else {
                scroll.scrollTo(0, 0)
            }
        }
    }

    private fun applyBottomPadding() {
        val bottom = if (padForNavigationBar) maxOf(navigationBarHeight, systemNavigationBarHeight()) else 0
        if (paddingBottom != bottom) setPadding(0, 0, 0, bottom)
    }

    /**
     * 画面全体から見たナビゲーションバー（タブレットではタスクバーを含む）の高さ。
     * IME のビューには画面端の情報が届かない場合があるので、こちらも使う。
     */
    private fun systemNavigationBarHeight(): Int {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return 0
        val windowManager = context.getSystemService(WindowManager::class.java) ?: return 0
        return windowManager.currentWindowMetrics.windowInsets
            .getInsets(WindowInsets.Type.navigationBars() or WindowInsets.Type.tappableElement())
            .bottom
    }

    private fun dp(v: Int) = (v * density).toInt()
}
