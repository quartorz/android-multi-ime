package red.quart.androidskk

import android.content.Context
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.Gravity
import android.os.Build
import android.view.View
import android.view.WindowInsets
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView
import red.quart.androidskk.core.Shortcut
import red.quart.androidskk.core.StripState

/** 入力モードと変換候補を表示する細い帯。 */
class CandidateStripView(
    context: Context,
    private val onModeLabelClick: () -> Unit,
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
        setOnClickListener { onModeLabelClick() }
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

    fun update(state: StripState, privateMode: Boolean) {
        modeLabel.text = if (privateMode) "🔒${state.modeLabel}" else state.modeLabel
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
        state.shortcuts.forEach(::addShortcut)
        val target = selectedView
        scroll.post {
            if (target != null) {
                scroll.smoothScrollTo(maxOf(0, target.left - dp(40)), 0)
            } else {
                scroll.scrollTo(0, 0)
            }
        }
    }

    /** キーを枠で囲み、その右に動作を書く。 */
    private fun addShortcut(shortcut: Shortcut) {
        for (key in shortcut.keys) {
            val cap = TextView(context).apply {
                text = key
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
                setTextColor(textColorPrimary)
                gravity = Gravity.CENTER
                minWidth = dp(26)
                setPadding(dp(6), 0, dp(6), 0)
                background = GradientDrawable().apply {
                    cornerRadius = 5 * density
                    setColor(if (dark) Color.rgb(0x3A, 0x3A, 0x3A) else Color.WHITE)
                    setStroke(maxOf(1, dp(1)), textColorSecondary)
                }
            }
            items.addView(cap, LayoutParams(LayoutParams.WRAP_CONTENT, dp(26)).apply { marginStart = dp(4) })
        }
        val action = TextView(context).apply {
            text = shortcut.action
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            setTextColor(textColorPrimary)
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(6), 0, dp(14), 0)
        }
        items.addView(action, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.MATCH_PARENT))
    }

    private fun applyBottomPadding() {
        val bottom = if (padForNavigationBar) navigationBarHeight else 0
        if (paddingBottom != bottom) setPadding(0, 0, 0, bottom)
    }

    private fun dp(v: Int) = (v * density).toInt()
}
