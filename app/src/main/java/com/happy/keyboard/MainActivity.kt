package com.happy.keyboard

import android.app.Activity
import android.content.Intent
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.text.InputType
import android.view.Gravity
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import kotlin.math.roundToInt

class MainActivity : Activity() {

    private lateinit var status: TextView
    private val d by lazy { resources.displayMetrics.density }
    private val prefs by lazy { Prefs.of(this) }
    private val dark = 0xFF15151A.toInt()
    private val gray = 0xFF5B5F6B.toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val pad = (22 * d).toInt()
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad, pad, pad)
        }

        root.addView(text("해피 키보드", 32f, true, dark))
        root.addView(text("iOS 스타일 글래스 키보드", 16f, false, gray).padBottom(22))

        // 1. 시작하기
        root.addView(section("시작하기"))
        root.addView(glassButton("1. 키보드 사용 설정 열기") {
            startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS))
        })
        root.addView(glassButton("2. 해피 키보드로 전환") {
            (getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager).showInputMethodPicker()
        })
        status = text("", 14f, false, gray).padBottom(8)
        root.addView(status)
        root.addView(EditText(this).apply {
            hint = "여기를 눌러 키보드를 테스트하세요"
            minLines = 3
            gravity = Gravity.TOP
            setPadding(pad / 2, pad / 2, pad / 2, pad / 2)
            background = card()
        }, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))

        // 2. 키보드
        root.addView(section("키보드"))
        val card = cardLayout()
        val sizeLabel = text("", 15f, false, dark)
        card.addView(sizeLabel)
        val minP = (Prefs.MIN_SCALE * 100).roundToInt()
        val maxP = (Prefs.MAX_SCALE * 100).roundToInt()
        val seek = SeekBar(this).apply {
            max = (maxP - minP) / 5
            progress = ((prefs.getFloat(Prefs.SCALE, 1f) * 100).roundToInt() - minP) / 5
        }
        fun updateSize() { sizeLabel.text = "키보드 높이: ${minP + seek.progress * 5}%" }
        updateSize()
        seek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(s: SeekBar?, p: Int, fromUser: Boolean) {
                updateSize()
                prefs.edit().putFloat(Prefs.SCALE, (minP + p * 5) / 100f).apply()
            }
            override fun onStartTrackingTouch(s: SeekBar?) {}
            override fun onStopTrackingTouch(s: SeekBar?) {}
        })
        card.addView(seek, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = (6 * d).toInt() })
        card.addView(text("키보드 위 툴바의 ↕ 버튼으로도 바로 조절할 수 있어요.", 13f, false, gray).padBottom(10))
        @Suppress("DEPRECATION")
        card.addView(Switch(this).apply {
            text = "키 누를 때 진동"
            textSize = 15f
            setTextColor(dark)
            isChecked = prefs.getBoolean(Prefs.HAPTIC, true)
            setOnCheckedChangeListener { _, c -> prefs.edit().putBoolean(Prefs.HAPTIC, c).apply() }
        })
        root.addView(card)

        // 3. AI
        root.addView(section("AI 맞춤법 · 문장 다듬기 · 번역"))
        val ai = cardLayout()
        ai.addView(text("사용할 AI", 15f, true, dark))
        val group = RadioGroup(this).apply { orientation = RadioGroup.HORIZONTAL }
        val rbGemini = RadioButton(this).apply { text = "Google Gemini"; id = 1001 }
        val rbClaude = RadioButton(this).apply { text = "Anthropic Claude"; id = 1002 }
        group.addView(rbGemini); group.addView(rbClaude)
        val provider = prefs.getString(Prefs.AI_PROVIDER, AiClient.GEMINI)
        group.check(if (provider == AiClient.CLAUDE) 1002 else 1001)
        ai.addView(group)

        ai.addView(text("API 키", 15f, true, dark).padTop(10))
        val keyInput = EditText(this).apply {
            hint = "API 키를 붙여넣으세요"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            setText(prefs.getString(Prefs.AI_KEY, ""))
            isSingleLine = true
        }
        ai.addView(keyInput, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))

        ai.addView(text("모델 (비워두면 기본값)", 15f, true, dark).padTop(10))
        val modelInput = EditText(this).apply {
            isSingleLine = true
            setText(prefs.getString(Prefs.AI_MODEL, ""))
        }
        fun updateHint() {
            modelInput.hint = if (group.checkedRadioButtonId == 1002) AiClient.DEFAULT_CLAUDE_MODEL else AiClient.DEFAULT_GEMINI_MODEL
        }
        updateHint()
        group.setOnCheckedChangeListener { _, _ -> updateHint() }
        ai.addView(modelInput, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))

        ai.addView(glassButton("저장") {
            prefs.edit()
                .putString(Prefs.AI_PROVIDER, if (group.checkedRadioButtonId == 1002) AiClient.CLAUDE else AiClient.GEMINI)
                .putString(Prefs.AI_KEY, keyInput.text.toString().trim())
                .putString(Prefs.AI_MODEL, modelInput.text.toString().trim())
                .apply()
            Toast.makeText(this, "저장했습니다", Toast.LENGTH_SHORT).show()
        }.apply { (layoutParams as LinearLayout.LayoutParams).topMargin = (12 * d).toInt() })

        ai.addView(link("Gemini API 키 받기 →", "https://aistudio.google.com/apikey"))
        ai.addView(link("Claude API 키 받기 →", "https://console.anthropic.com/settings/keys"))
        ai.addView(text(
            "• 키보드 위 ✨ AI 버튼을 누를 때만, 입력칸의 글(또는 선택한 부분)이 선택한 AI 회사로 전송됩니다.\n" +
                "• 비밀번호 입력칸에서는 동작하지 않습니다.\n" +
                "• API 사용 요금·무료 한도는 각 회사 정책을 따릅니다.",
            13f, false, gray
        ).padTop(10).also { it.setLineSpacing(0f, 1.35f) })
        root.addView(ai)

        // 사용법
        root.addView(section("사용법"))
        root.addView(text(
            "• 😊 이모지 · ✨ AI 맞춤법 · 📋 붙여넣기 · ↕ 높이 조절 · ⌄ 키보드 내리기\n" +
                "• 🌐 키: 한/영 전환 (길게 누르면 다른 키보드 선택)\n" +
                "• 스페이스 길게 누르고 좌우로 밀기: 커서 이동\n" +
                "• 스페이스 두 번: 마침표 · Shift 두 번: 대문자 고정",
            14f, false, gray
        ).also { it.setLineSpacing(0f, 1.4f) })

        setContentView(ScrollView(this).apply {
            fitsSystemWindows = true
            background = GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                intArrayOf(0xFFE3EEFF.toInt(), 0xFFF3E9FF.toInt())
            )
            addView(root)
        })
    }

    override fun onResume() {
        super.onResume()
        val imm = getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager
        val enabled = imm.enabledInputMethodList.any { it.packageName == packageName }
        status.text = if (enabled) "✅ 키보드가 활성화되어 있습니다" else "⚠️ 1번을 눌러 '해피 키보드'를 켜 주세요"
    }

    private fun TextView.padTop(dpv: Int) = apply { setPadding(paddingLeft, (dpv * d).toInt(), paddingRight, paddingBottom) }
    private fun TextView.padBottom(dpv: Int) = apply { setPadding(paddingLeft, paddingTop, paddingRight, (dpv * d).toInt()) }

    private fun text(s: String, size: Float, bold: Boolean, color: Int) = TextView(this).apply {
        text = s
        textSize = size
        setTextColor(color)
        if (bold) typeface = Typeface.DEFAULT_BOLD
    }

    private fun section(title: String) = text(title, 18f, true, dark).apply {
        setPadding(0, (26 * d).toInt(), 0, (10 * d).toInt())
    }

    private fun card() = GradientDrawable().apply {
        cornerRadius = 18 * d
        setColor(0xB3FFFFFF.toInt())
        setStroke((1 * d).toInt().coerceAtLeast(1), 0xFFFFFFFF.toInt())
    }

    private fun cardLayout() = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        val p = (16 * d).toInt()
        setPadding(p, p, p, p)
        background = card()
    }

    private fun link(label: String, url: String) = text(label, 14f, true, Theme.ACCENT).apply {
        setPadding(0, (12 * d).toInt(), 0, 0)
        setOnClickListener { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
    }

    private fun glassButton(label: String, onClick: () -> Unit) = TextView(this).apply {
        text = label
        textSize = 17f
        setTextColor(Theme.ACCENT)
        typeface = Typeface.DEFAULT_BOLD
        gravity = Gravity.CENTER
        val p = (15 * d).toInt()
        setPadding(p, p, p, p)
        background = card()
        isClickable = true
        setOnClickListener { onClick() }
        layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { bottomMargin = (10 * d).toInt() }
    }
}
