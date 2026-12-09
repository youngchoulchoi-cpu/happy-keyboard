package com.happy.keyboard

import android.annotation.SuppressLint
import android.content.Context
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.View
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView

enum class Tool(val icon: String, val title: String, val configurable: Boolean = true) {
    EMOJI("😊", "이모지"),
    AI("✨", "AI 글쓰기"),
    CLIPBOARD("📋", "클립보드"),
    EDIT("✎", "텍스트 편집"),
    PASTE("📥", "바로 붙여넣기"),
    RESIZE("↕", "키보드 크기"),
    ONE_HAND("✋", "한손 모드"),
    THEME("🎨", "테마 바꾸기"),
    NUMBERS("123", "숫자 줄 켜기/끄기"),
    SETTINGS("⚙", "설정"),
    HIDE("⌄", "키보드 내리기", false),
    SIZE_DOWN("−", "", false),
    SIZE_UP("+", "", false),
    SIZE_RESET("초기화", "", false),
    SIZE_DONE("완료", "", false)
}

@SuppressLint("ViewConstructor")
class Toolbar(context: Context, private val pal: Palette, private val onTool: (Tool) -> Unit) : LinearLayout(context) {

    private val dp = resources.displayMetrics.density
    private var resizeMode = false
    private var activeTool: Tool? = null
    private var sizeLabel: TextView? = null
    var tools: List<Tool> = Prefs.DEFAULT_TOOLBAR
        set(value) { field = value; if (!resizeMode) build() }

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
        if (!resizeMode) return
        resizeMode = false
        build()
    }

    private fun build() {
        removeAllViews()
        sizeLabel = null
        if (resizeMode) {
            addView(item(Tool.SIZE_DOWN), lp(1f))
            val label = TextView(context).apply {
                textSize = 14f
                setTextColor(pal.text)
                gravity = Gravity.CENTER
            }
            sizeLabel = label
            addView(label, LayoutParams(0, LayoutParams.MATCH_PARENT, 2.4f))
            addView(item(Tool.SIZE_UP), lp(1f))
            addView(item(Tool.SIZE_RESET), lp(1.3f))
            addView(item(Tool.SIZE_DONE, accent = true), lp(1.3f))
            return
        }
        // 버튼이 많으면 가로로 스크롤
        val row = LinearLayout(context).apply { orientation = HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val w = (46 * dp).toInt()
        for (t in tools) row.addView(item(t), LayoutParams(w, (36 * dp).toInt()).apply { setMargins((2 * dp).toInt(), 0, (2 * dp).toInt(), 0) })
        val scroll = HorizontalScrollView(context).apply {
            isHorizontalScrollBarEnabled = false
            addView(row)
        }
        addView(scroll, LayoutParams(0, LayoutParams.MATCH_PARENT, 1f))
        addView(View(context).apply { setBackgroundColor(pal.subText); alpha = 0.3f }, LayoutParams((1 * dp).toInt().coerceAtLeast(1), (22 * dp).toInt()))
        addView(item(Tool.HIDE), LayoutParams(w, (36 * dp).toInt()).apply { setMargins((4 * dp).toInt(), 0, 0, 0) })
    }

    private fun lp(weight: Float) = LayoutParams(0, (36 * dp).toInt(), weight).apply {
        val m = (3 * dp).toInt()
        setMargins(m, 0, m, 0)
    }

    private fun item(tool: Tool, accent: Boolean = false): TextView {
        val active = tool == activeTool
        return TextView(context).apply {
            text = tool.icon
            textSize = if (tool.icon.length <= 2) 18f else 14f
            setTextColor(if (accent) 0xFFFFFFFF.toInt() else pal.text)
            gravity = Gravity.CENTER
            contentDescription = tool.title
            background = if (accent || active) Theme.pill(context, active = active, accent = accent, pal = pal) else null
            setOnClickListener {
                it.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                onTool(tool)
            }
        }
    }
}
