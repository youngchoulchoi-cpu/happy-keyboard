package com.happy.keyboard

import android.app.Activity
import android.content.Intent
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView

class MainActivity : Activity() {

    private lateinit var status: TextView
    private val d by lazy { resources.displayMetrics.density }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val pad = (24 * d).toInt()
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad, pad, pad)
            fitsSystemWindows = true
            background = GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                intArrayOf(0xFFE3EEFF.toInt(), 0xFFF3E9FF.toInt())
            )
        }

        root.addView(text("해피 키보드", 32f, true, 0xFF15151A.toInt()))
        root.addView(text("iOS 스타일 글래스 키보드", 16f, false, 0xFF5B5F6B.toInt()).also { it.setPadding(0, (4 * d).toInt(), 0, (28 * d).toInt()) })

        root.addView(glassButton("1. 키보드 사용 설정 열기") {
            startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS))
        })
        root.addView(glassButton("2. 해피 키보드로 전환") {
            (getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager).showInputMethodPicker()
        })

        status = text("", 14f, false, 0xFF3A3F4B.toInt()).also { it.setPadding(0, (12 * d).toInt(), 0, (20 * d).toInt()) }
        root.addView(status)

        root.addView(EditText(this).apply {
            hint = "여기를 눌러 키보드를 테스트하세요"
            minLines = 3
            gravity = Gravity.TOP
            setPadding(pad / 2, pad / 2, pad / 2, pad / 2)
            background = glassBackground()
        }, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))

        root.addView(text(
            "• 🌐 키: 한/영 전환 (길게 누르면 다른 키보드 선택)\n" +
                "• 스페이스 길게 누르고 좌우로 밀기: 커서 이동\n" +
                "• 스페이스 두 번: 마침표\n" +
                "• Shift 두 번: 대문자 고정",
            14f, false, 0xFF5B5F6B.toInt()
        ).also { it.setPadding(0, (20 * d).toInt(), 0, 0); it.setLineSpacing(0f, 1.4f) })

        setContentView(root)
    }

    override fun onResume() {
        super.onResume()
        val imm = getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager
        val enabled = imm.enabledInputMethodList.any { it.packageName == packageName }
        status.text = if (enabled) "✅ 키보드가 활성화되어 있습니다" else "⚠️ 1번을 눌러 '해피 키보드'를 켜 주세요"
    }

    private fun text(s: String, size: Float, bold: Boolean, color: Int) = TextView(this).apply {
        text = s
        textSize = size
        setTextColor(color)
        if (bold) typeface = Typeface.DEFAULT_BOLD
    }

    private fun glassBackground() = GradientDrawable().apply {
        cornerRadius = 18 * d
        setColor(0xB3FFFFFF.toInt())
        setStroke((1 * d).toInt().coerceAtLeast(1), 0xFFFFFFFF.toInt())
    }

    private fun glassButton(label: String, onClick: () -> Unit) = TextView(this).apply {
        text = label
        textSize = 17f
        setTextColor(0xFF0A84FF.toInt())
        typeface = Typeface.DEFAULT_BOLD
        gravity = Gravity.CENTER
        val p = (16 * d).toInt()
        setPadding(p, p, p, p)
        background = glassBackground()
        isClickable = true
        setOnClickListener { onClick() }
        layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { bottomMargin = (12 * d).toInt() }
    }
}
