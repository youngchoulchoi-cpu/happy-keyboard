package com.happy.keyboard

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Typeface
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.BackgroundColorSpan
import android.text.style.ForegroundColorSpan
import android.text.style.StyleSpan
import android.view.Gravity
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

@SuppressLint("ViewConstructor")
class AiPanel(context: Context, private val pal: Palette, private val listener: Listener) : LinearLayout(context) {

    interface Listener {
        fun onAiRun(action: AiAction)
        fun onAiApply()
        fun onAiClose()
        fun onAiSettings()
        fun onAiGalaxy()
    }

    private val dp = resources.displayMetrics.density
    private val engineLabel = TextView(context)
    private val chips = LinearLayout(context)
    private val result = TextView(context)
    private val applyBtn: TextView
    private var selected = AiAction.SPELL

    init {
        orientation = VERTICAL
        val m = (4 * dp).toInt()

        chips.orientation = HORIZONTAL
        AiAction.entries.forEach { a ->
            chips.addView(TextView(context).apply {
                text = a.label
                textSize = 14f
                setTextColor(pal.text)
                gravity = Gravity.CENTER
                setPadding((14 * dp).toInt(), 0, (14 * dp).toInt(), 0)
                setOnClickListener { listener.onAiRun(a) }
            }, LayoutParams(LayoutParams.WRAP_CONTENT, (34 * dp).toInt()).apply { setMargins(m, m, m, m) })
        }
        addView(HorizontalScrollView(context).apply {
            isHorizontalScrollBarEnabled = false
            addView(chips)
        }, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))

        engineLabel.textSize = 11f
        engineLabel.setTextColor(pal.subText)
        engineLabel.setPadding(m * 3, 0, m * 3, 0)
        addView(engineLabel, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))

        result.textSize = 16f
        result.setTextColor(pal.text)
        result.setLineSpacing(0f, 1.25f)
        val pad = (12 * dp).toInt()
        result.setPadding(pad, pad, pad, pad)
        addView(ScrollView(context).apply {
            background = Theme.pill(context, active = true, pal = pal)
            addView(result)
        }, LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f).apply { setMargins(m * 2, m, m * 2, m) })

        val bottom = LinearLayout(context).apply { orientation = HORIZONTAL }
        val bh = (42 * dp).toInt()
        bottom.addView(button("닫기", false) { listener.onAiClose() }, LayoutParams(0, bh, 1f).apply { setMargins(m, m, m, m) })
        bottom.addView(button("Galaxy AI", false) { listener.onAiGalaxy() }, LayoutParams(0, bh, 1.2f).apply { setMargins(m, m, m, m) })
        bottom.addView(button("⚙", false) { listener.onAiSettings() }, LayoutParams(0, bh, 0.6f).apply { setMargins(m, m, m, m) })
        applyBtn = button("적용", true) { listener.onAiApply() }
        bottom.addView(applyBtn, LayoutParams(0, bh, 1.6f).apply { setMargins(m, m, m, m) })
        addView(bottom, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply { bottomMargin = m })

        markSelected()
    }

    private fun button(label: String, accent: Boolean, onClick: () -> Unit) = TextView(context).apply {
        text = label
        textSize = 15f
        typeface = if (accent) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
        setTextColor(if (accent) 0xFFFFFFFF.toInt() else pal.text)
        gravity = Gravity.CENTER
        background = Theme.pill(context, accent = accent, pal = pal)
        setOnClickListener { onClick() }
    }

    private fun markSelected() {
        AiAction.entries.forEachIndexed { i, a ->
            val v = chips.getChildAt(i) as TextView
            v.background = Theme.pill(context, accent = a == selected, pal = pal)
            v.setTextColor(if (a == selected) 0xFFFFFFFF.toInt() else pal.text)
        }
    }

    fun setEngine(label: String) {
        engineLabel.text = label
    }

    fun showLoading(action: AiAction) {
        selected = action
        markSelected()
        result.setTextColor(pal.subText)
        result.text = "✨ ${action.label} 처리 중…"
        setApplyEnabled(false)
    }

    fun showMessage(msg: String) {
        result.setTextColor(pal.subText)
        result.text = msg
        setApplyEnabled(false)
    }

    fun showResult(original: String, fixed: String, highlightChanges: Boolean) {
        result.setTextColor(pal.text)
        result.text = if (highlightChanges) diff(original, fixed) else fixed
        if (highlightChanges && original == fixed) {
            result.text = SpannableStringBuilder("✅ 고칠 부분이 없습니다\n\n").append(fixed)
        }
        setApplyEnabled(original != fixed)
    }

    private fun setApplyEnabled(enabled: Boolean) {
        applyBtn.isEnabled = enabled
        applyBtn.alpha = if (enabled) 1f else 0.4f
    }

    /** 바뀐 단어를 파란색 굵은 글씨로 표시 */
    private fun diff(a: String, b: String): CharSequence {
        val tok = Regex("\\s+|[^\\s]+")
        val x = tok.findAll(a).map { it.value }.toList()
        val y = tok.findAll(b).map { it.value }.toList()
        if (x.size.toLong() * y.size > 400_000L) return b
        val n = x.size
        val m = y.size
        val lcs = Array(n + 1) { IntArray(m + 1) }
        for (i in n - 1 downTo 0) for (j in m - 1 downTo 0) {
            lcs[i][j] = if (x[i] == y[j]) lcs[i + 1][j + 1] + 1 else maxOf(lcs[i + 1][j], lcs[i][j + 1])
        }
        val out = SpannableStringBuilder()
        var i = 0
        var j = 0
        while (j < m) {
            if (i < n && x[i] == y[j]) {
                out.append(y[j]); i++; j++
            } else if (i < n && lcs[i + 1][j] >= lcs[i][j + 1]) {
                i++
            } else {
                val s = out.length
                out.append(y[j])
                if (y[j].isNotBlank()) {
                    out.setSpan(ForegroundColorSpan(pal.accent), s, out.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    out.setSpan(StyleSpan(Typeface.BOLD), s, out.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    out.setSpan(BackgroundColorSpan(0x220A84FF), s, out.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                }
                j++
            }
        }
        return out
    }
}
