package com.happy.keyboard

import android.annotation.SuppressLint
import android.content.Context
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView

enum class Tool { EMOJI, AI, PASTE, RESIZE, SETTINGS, HIDE, SIZE_DOWN, SIZE_UP, SIZE_RESET, SIZE_DONE }

@SuppressLint("ViewConstructor")
class Toolbar(context: Context, private val onTool: (Tool) -> Unit) : LinearLayout(context) {

    private val dp = resources.displayMetrics.density
    private val pal = Theme.palette(context)
    private var resizeMode = false
    private var activeTool: Tool? = null
    private var sizeLabel: TextView? = null

    init {
        orientation = HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        val p = (4 * dp).toInt()
        setPadding(p, p, p, 0)
        build()
    }

    fun preferredHeight() = (44 * dp).toInt()

    fun setActive(tool: Tool?) {
        activeTool = tool
        if (!resizeMode) build()
    }

    fun showResize(percent: Int) {
        if (!resizeMode) { resizeMode = true; build() }
        sizeLabel?.text = "키보드 높이 $percent%"
    }

    fun hideResize() {
        resizeMode = false
        build()
    }

    private fun build() {
        removeAllViews()
        sizeLabel = null
        if (resizeMode) {
            add("−", Tool.SIZE_DOWN, 1f)
            sizeLabel = TextView(context).apply {
                textSize = 14f
                setTextColor(pal.text)
                gravity = Gravity.CENTER
            }
            addView(sizeLabel, LayoutParams(0, LayoutParams.MATCH_PARENT, 2.4f))
            add("+", Tool.SIZE_UP, 1f)
            add("초기화", Tool.SIZE_RESET, 1.3f)
            add("완료", Tool.SIZE_DONE, 1.3f, accent = true)
        } else {
            add("😊", Tool.EMOJI, 1f)
            add("✨ AI", Tool.AI, 1.5f)
            add("📋", Tool.PASTE, 1f)
            add("↕", Tool.RESIZE, 1f)
            add("⚙", Tool.SETTINGS, 1f)
            addView(View(context), LayoutParams(0, 1, 0.6f))
            add("⌄", Tool.HIDE, 1f)
        }
    }

    private fun add(label: String, tool: Tool, weight: Float, accent: Boolean = false) {
        val active = tool == activeTool
        val tv = TextView(context).apply {
            text = label
            textSize = if (label.length <= 2) 18f else 14f
            setTextColor(if (accent) 0xFFFFFFFF.toInt() else pal.text)
            gravity = Gravity.CENTER
            background = if (accent || active) Theme.pill(context, active = active, accent = accent) else null
            setOnClickListener {
                it.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                onTool(tool)
            }
        }
        val m = (3 * dp).toInt()
        addView(tv, LayoutParams(0, (36 * dp).toInt(), weight).apply { setMargins(m, 0, m, 0) })
    }
}
