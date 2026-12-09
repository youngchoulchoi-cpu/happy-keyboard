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
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.inputmethod.InputMethodManager
import android.widget.CheckBox
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import kotlin.concurrent.thread
import kotlin.math.roundToInt

class MainActivity : Activity() {

    private lateinit var status: TextView
    private lateinit var previewBox: FrameLayout
    private lateinit var themeRow: LinearLayout
    private lateinit var toolbarEditor: LinearLayout
    private lateinit var clipCount: TextView
    private lateinit var apiCard: LinearLayout
    private val d by lazy { resources.displayMetrics.density }
    private val prefs by lazy { Prefs.of(this) }
    private val dark = 0xFF15151A.toInt()
    private val gray = 0xFF5B5F6B.toInt()

    companion object {
        private const val PICK_IMAGE = 42
    }

    private val noopListener = object : KeyboardView.Listener {
        override fun onKey(key: Key) {}
        override fun onKeyText(text: String) {}
        override fun onCursorMove(steps: Int) {}
        override fun onLangLongPress() {}
        override fun onOneHandFlip() {}
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val pad = (20 * d).toInt()
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad, pad, pad * 2)
        }

        root.addView(text("해피 키보드", 32f, true, dark))
        root.addView(text("iOS 스타일 글래스 키보드", 16f, false, gray).padBottom(16))

        // ── 시작하기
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
            minLines = 2
            gravity = Gravity.TOP
            setPadding(pad / 2, pad / 2, pad / 2, pad / 2)
            background = card()
        }, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))

        // ── 미리보기
        root.addView(section("미리보기"))
        previewBox = FrameLayout(this).apply {
            background = GradientDrawable().apply { cornerRadius = 18 * d; setColor(0xFF000000.toInt()) }
            clipToOutline = true
        }
        root.addView(previewBox, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))

        // ── 꾸미기
        root.addView(section("꾸미기"))
        val deco = cardLayout()
        deco.addView(text("테마", 15f, true, dark))
        themeRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        deco.addView(HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            addView(themeRow)
        }, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = (8 * d).toInt() })
        buildThemes()

        deco.addView(text("배경 사진 (흐린 유리 효과)", 15f, true, dark).padTop(14))
        val photoRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        photoRow.addView(smallButton("사진 선택") {
            startActivityForResult(
                Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("image/*"),
                PICK_IMAGE
            )
        }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply { rightMargin = (8 * d).toInt() })
        photoRow.addView(smallButton("사진 없애기") {
            Prefs.edit(this) { putBoolean(Prefs.BG_IMAGE, false) }
            refreshPreview()
        }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        deco.addView(photoRow, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = (8 * d).toInt() })
        deco.addView(seekRow("사진 위 흐림 막 진하기", Prefs.BG_DIM, 0.25f, 0f, 0.7f, 0.05f) { "${(it * 100).roundToInt()}%" })

        deco.addView(seekRow("키 불투명도", Prefs.KEY_ALPHA, 1f, 0.4f, 1.4f, 0.05f) { "${(it * 100).roundToInt()}%" })
        deco.addView(seekRow("키 모서리 둥글기", Prefs.KEY_RADIUS, 11f, 0f, 22f, 1f) { "${it.roundToInt()}" })
        deco.addView(seekRow("글자 크기", Prefs.FONT_SCALE, 1f, 0.8f, 1.3f, 0.05f) { "${(it * 100).roundToInt()}%" })
        deco.addView(switchRow("키 테두리 빛 반사", Prefs.KEY_BORDER, true))
        root.addView(deco)

        // ── 키보드
        root.addView(section("키보드"))
        val kb = cardLayout()
        kb.addView(seekRow("키보드 높이", Prefs.SCALE, 1f, Prefs.MIN_SCALE, Prefs.MAX_SCALE, 0.05f) { "${(it * 100).roundToInt()}%" })
        kb.addView(text("한손 모드", 15f, true, dark).padTop(10))
        val oneHand = RadioGroup(this).apply { orientation = RadioGroup.HORIZONTAL }
        listOf("off" to "끄기", "left" to "왼손", "right" to "오른손").forEachIndexed { i, (v, label) ->
            oneHand.addView(RadioButton(this).apply { text = label; id = 2000 + i; tag = v })
        }
        oneHand.check(2000 + listOf("off", "left", "right").indexOf(prefs.getString(Prefs.ONE_HAND, "off")).coerceAtLeast(0))
        oneHand.setOnCheckedChangeListener { g, id ->
            Prefs.edit(this) { putString(Prefs.ONE_HAND, g.findViewById<View>(id).tag as String) }
            refreshPreview()
        }
        kb.addView(oneHand)
        kb.addView(switchRow("숫자 줄 항상 표시", Prefs.NUMBER_ROW, false))
        kb.addView(switchRow("길게 눌러 숫자·기호 입력", Prefs.LONG_PRESS, true))
        kb.addView(switchRow("누른 키 크게 보기 (팝업)", Prefs.KEY_POPUP, true))
        kb.addView(switchRow("키 누를 때 소리", Prefs.SOUND, false))
        kb.addView(switchRow("키 누를 때 진동", Prefs.HAPTIC, true))
        kb.addView(switchRow("영어 문장 첫 글자 자동 대문자", Prefs.AUTO_CAP, true))
        kb.addView(switchRow("스페이스 두 번으로 마침표", Prefs.DOUBLE_SPACE, true))
        root.addView(kb)

        // ── 툴바 버튼
        root.addView(section("툴바 버튼 (추가·삭제·순서)"))
        val tbCard = cardLayout()
        tbCard.addView(text("체크하면 키보드 위 툴바에 나타납니다. ▲▼로 순서를 바꾸세요.", 13f, false, gray).padBottom(6))
        toolbarEditor = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        tbCard.addView(toolbarEditor)
        tbCard.addView(smallButton("기본값으로 되돌리기") {
            Prefs.setToolbar(this, Prefs.DEFAULT_TOOLBAR)
            buildToolbarEditor(); refreshPreview()
        }, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = (8 * d).toInt() })
        buildToolbarEditor()
        root.addView(tbCard)

        // ── AI
        root.addView(section("AI 맞춤법 · 다듬기 · 번역"))
        val ai = cardLayout()
        ai.addView(text("AI 방식", 15f, true, dark))
        val engine = RadioGroup(this).apply { orientation = RadioGroup.VERTICAL }
        engine.addView(RadioButton(this).apply { text = "Galaxy·기기 내 AI (무료 · 인터넷 없이 · 지원 기기만)"; id = 3001 })
        engine.addView(RadioButton(this).apply { text = "API 키 (Gemini / Claude · 모든 기기)"; id = 3002 })
        engine.check(if (prefs.getString(Prefs.AI_ENGINE, Prefs.ENGINE_DEVICE) == Prefs.ENGINE_API) 3002 else 3001)
        ai.addView(engine)
        ai.addView(text(
            "• 기기 내 AI: 갤럭시 S24·S25 등 Gemini Nano를 지원하는 폰에서 맞춤법·문장 바꾸기가 기기 안에서 처리됩니다. 번역은 오프라인 번역 모델을 씁니다.\n" +
                "• AI 화면의 'Galaxy AI' 버튼: 글을 선택해 삼성 글쓰기 도우미(One UI 7 이상)를 쓸 수 있게 해 줍니다.",
            13f, false, gray
        ).padTop(6).also { it.setLineSpacing(0f, 1.3f) })

        apiCard = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        apiCard.addView(text("API 회사", 15f, true, dark).padTop(12))
        val group = RadioGroup(this).apply { orientation = RadioGroup.HORIZONTAL }
        group.addView(RadioButton(this).apply { text = "Google Gemini"; id = 1001 })
        group.addView(RadioButton(this).apply { text = "Anthropic Claude"; id = 1002 })
        group.check(if (prefs.getString(Prefs.AI_PROVIDER, AiClient.GEMINI) == AiClient.CLAUDE) 1002 else 1001)
        apiCard.addView(group)
        apiCard.addView(text("API 키", 15f, true, dark).padTop(8))
        val keyInput = EditText(this).apply {
            hint = "API 키를 붙여넣으세요"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            setText(prefs.getString(Prefs.AI_KEY, ""))
            isSingleLine = true
        }
        apiCard.addView(keyInput, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        apiCard.addView(text("모델 (비워두면 기본값)", 15f, true, dark).padTop(8))
        val modelInput = EditText(this).apply {
            isSingleLine = true
            setText(prefs.getString(Prefs.AI_MODEL, ""))
        }
        fun updateHint() {
            modelInput.hint = if (group.checkedRadioButtonId == 1002) AiClient.DEFAULT_CLAUDE_MODEL else AiClient.DEFAULT_GEMINI_MODEL
        }
        updateHint()
        group.setOnCheckedChangeListener { _, _ -> updateHint() }
        apiCard.addView(modelInput, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        apiCard.addView(glassButton("API 설정 저장") {
            prefs.edit()
                .putString(Prefs.AI_PROVIDER, if (group.checkedRadioButtonId == 1002) AiClient.CLAUDE else AiClient.GEMINI)
                .putString(Prefs.AI_KEY, keyInput.text.toString().trim())
                .putString(Prefs.AI_MODEL, modelInput.text.toString().trim())
                .apply()
            Toast.makeText(this, "저장했습니다", Toast.LENGTH_SHORT).show()
        }.apply { (layoutParams as LinearLayout.LayoutParams).topMargin = (10 * d).toInt() })
        apiCard.addView(link("Gemini API 키 받기 →", "https://aistudio.google.com/apikey"))
        apiCard.addView(link("Claude API 키 받기 →", "https://console.anthropic.com/settings/keys"))
        apiCard.addView(text(
            "• ✨ AI 버튼을 누를 때만 입력칸의 글(또는 선택한 부분)이 선택한 AI 회사로 전송됩니다.\n" +
                "• API 사용 요금·무료 한도는 각 회사 정책을 따릅니다.",
            13f, false, gray
        ).padTop(8).also { it.setLineSpacing(0f, 1.3f) })
        ai.addView(apiCard)
        fun updateEngine() {
            apiCard.visibility = if (engine.checkedRadioButtonId == 3002) View.VISIBLE else View.GONE
        }
        updateEngine()
        engine.setOnCheckedChangeListener { _, id ->
            prefs.edit().putString(Prefs.AI_ENGINE, if (id == 3002) Prefs.ENGINE_API else Prefs.ENGINE_DEVICE).apply()
            updateEngine()
        }
        root.addView(ai)

        // ── 클립보드
        root.addView(section("클립보드"))
        val clip = cardLayout()
        clipCount = text("", 14f, false, dark)
        clip.addView(clipCount)
        clip.addView(text("복사한 글은 키보드의 📋 버튼에서 다시 볼 수 있습니다. 📌로 고정한 항목은 지워지지 않습니다. 비밀번호처럼 민감하다고 표시된 복사 내용은 저장하지 않습니다.", 13f, false, gray).padTop(6))
        clip.addView(smallButton("클립보드 기록 모두 삭제") {
            ClipboardStore(this).clearAll()
            updateClipCount()
        }, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = (10 * d).toInt() })
        root.addView(clip)

        // ── 사용법
        root.addView(section("사용법"))
        root.addView(text(
            "• 🌐 키: 한/영 전환 (길게 누르면 다른 키보드 선택)\n" +
                "• 글자 키 길게 누르기: 오른쪽 위 작은 숫자·기호 입력\n" +
                "• 스페이스 길게 누르고 좌우로 밀기: 커서 이동\n" +
                "• 스페이스 두 번: 마침표 · Shift 두 번: 대문자 고정\n" +
                "• 한손 모드에서 빈 쪽을 누르면 좌우가 바뀝니다",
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
        refreshPreview()
    }

    override fun onResume() {
        super.onResume()
        val imm = getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager
        val enabled = imm.enabledInputMethodList.any { it.packageName == packageName }
        status.text = if (enabled) "✅ 키보드가 활성화되어 있습니다" else "⚠️ 1번을 눌러 '해피 키보드'를 켜 주세요"
        updateClipCount()
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        val uri: Uri = data?.data ?: return
        if (requestCode != PICK_IMAGE || resultCode != RESULT_OK) return
        Toast.makeText(this, "사진을 적용하는 중…", Toast.LENGTH_SHORT).show()
        thread {
            val ok = Theme.saveBackground(this, uri)
            runOnUiThread {
                if (ok) {
                    Prefs.edit(this) { putBoolean(Prefs.BG_IMAGE, true) }
                    refreshPreview()
                } else {
                    Toast.makeText(this, "사진을 불러오지 못했습니다", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    private fun updateClipCount() {
        clipCount.text = "저장된 항목: ${ClipboardStore(this).count()}개"
    }

    // ---------- 미리보기 ----------

    private fun refreshPreview() {
        previewBox.removeAllViews()
        val pal = Theme.palette(this)
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = GlassBackground(pal, d, Theme.loadBackground(this@MainActivity), prefs.getFloat(Prefs.BG_DIM, 0.25f))
        }
        val tb = Toolbar(this, pal) {}
        tb.tools = Prefs.toolbar(prefs)
        box.addView(tb, LinearLayout.LayoutParams(MATCH_PARENT, tb.preferredHeight()))
        val kv = KeyboardView(this, noopListener, pal)
        kv.scale = prefs.getFloat(Prefs.SCALE, 1f)
        kv.oneHand = when (prefs.getString(Prefs.ONE_HAND, "off")) { "left" -> 1; "right" -> 2; else -> 0 }
        kv.popupEnabled = prefs.getBoolean(Prefs.KEY_POPUP, true)
        kv.hapticEnabled = false
        kv.mode = Mode.KO
        kv.rows = Layouts.build(
            Mode.KO, Mode.KO, "엔터",
            prefs.getBoolean(Prefs.NUMBER_ROW, false), prefs.getBoolean(Prefs.LONG_PRESS, true)
        )
        box.addView(kv, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        previewBox.addView(box, FrameLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
    }

    private fun buildThemes() {
        themeRow.removeAllViews()
        val current = prefs.getString(Prefs.THEME, "auto")
        for (t in Theme.THEMES) {
            val cell = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                setPadding((4 * d).toInt(), 0, (4 * d).toInt(), 0)
            }
            val colors = if (t.id == "auto") intArrayOf(0xFFF2F3F7.toInt(), 0xFF1C1C20.toInt()) else intArrayOf(t.bgTop, t.bgBottom)
            val swatch = TextView(this).apply {
                text = "가"
                textSize = 18f
                gravity = Gravity.CENTER
                setTextColor(if (t.id == "auto") 0xFF888888.toInt() else t.text)
                background = GradientDrawable(GradientDrawable.Orientation.TL_BR, colors).apply {
                    cornerRadius = 16 * d
                    setStroke((if (t.id == current) 3 * d else 1 * d).toInt(), if (t.id == current) Theme.ACCENT else 0x33000000)
                }
                setOnClickListener {
                    Prefs.edit(this@MainActivity) { putString(Prefs.THEME, t.id) }
                    buildThemes(); refreshPreview()
                }
            }
            cell.addView(swatch, LinearLayout.LayoutParams((58 * d).toInt(), (58 * d).toInt()))
            cell.addView(text(t.label, 12f, t.id == current, if (t.id == current) Theme.ACCENT else gray).apply { gravity = Gravity.CENTER })
            themeRow.addView(cell)
        }
    }

    private fun buildToolbarEditor() {
        toolbarEditor.removeAllViews()
        val enabled = Prefs.toolbar(prefs).toMutableList()
        val all = enabled + Tool.entries.filter { it.configurable && it !in enabled }
        for (t in all) {
            val on = t in enabled
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            row.addView(CheckBox(this).apply {
                text = "${t.icon}   ${t.title}"
                textSize = 15f
                setTextColor(dark)
                isChecked = on
                setOnCheckedChangeListener { _, checked ->
                    if (checked) enabled.add(t) else enabled.remove(t)
                    Prefs.setToolbar(this@MainActivity, enabled)
                    toolbarEditor.post { buildToolbarEditor(); refreshPreview() }
                }
            }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
            if (on) {
                val i = enabled.indexOf(t)
                row.addView(arrow("▲", i > 0) {
                    enabled.removeAt(i); enabled.add(i - 1, t)
                    Prefs.setToolbar(this, enabled); buildToolbarEditor(); refreshPreview()
                })
                row.addView(arrow("▼", i < enabled.size - 1) {
                    enabled.removeAt(i); enabled.add(i + 1, t)
                    Prefs.setToolbar(this, enabled); buildToolbarEditor(); refreshPreview()
                })
            }
            toolbarEditor.addView(row)
        }
    }

    private fun arrow(label: String, enabledArrow: Boolean, onClick: () -> Unit) = TextView(this).apply {
        text = label
        textSize = 16f
        gravity = Gravity.CENTER
        setTextColor(if (enabledArrow) Theme.ACCENT else 0x33000000)
        layoutParams = LinearLayout.LayoutParams((44 * d).toInt(), (40 * d).toInt())
        if (enabledArrow) setOnClickListener { onClick() }
    }

    // ---------- 공통 UI ----------

    private fun switchRow(label: String, key: String, default: Boolean) = Switch(this).apply {
        text = label
        textSize = 15f
        setTextColor(dark)
        isChecked = prefs.getBoolean(key, default)
        setPadding(0, (8 * d).toInt(), 0, (8 * d).toInt())
        setOnCheckedChangeListener { _, c ->
            Prefs.edit(this@MainActivity) { putBoolean(key, c) }
            refreshPreview()
        }
    }

    private fun seekRow(label: String, key: String, default: Float, min: Float, max: Float, step: Float, fmt: (Float) -> String): LinearLayout {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, (10 * d).toInt(), 0, 0)
        }
        val title = text("", 15f, false, dark)
        box.addView(title)
        val steps = ((max - min) / step).roundToInt()
        val seek = SeekBar(this).apply {
            this.max = steps
            progress = ((prefs.getFloat(key, default) - min) / step).roundToInt().coerceIn(0, steps)
        }
        fun value(p: Int) = min + p * step
        title.text = "$label: ${fmt(value(seek.progress))}"
        seek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(s: SeekBar?, p: Int, fromUser: Boolean) {
                title.text = "$label: ${fmt(value(p))}"
            }
            override fun onStartTrackingTouch(s: SeekBar?) {}
            override fun onStopTrackingTouch(s: SeekBar?) {
                Prefs.edit(this@MainActivity) { putFloat(key, value(seek.progress)) }
                refreshPreview()
            }
        })
        box.addView(seek, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        return box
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
        setPadding(0, (24 * d).toInt(), 0, (10 * d).toInt())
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

    private fun smallButton(label: String, onClick: () -> Unit) = TextView(this).apply {
        text = label
        textSize = 15f
        setTextColor(Theme.ACCENT)
        gravity = Gravity.CENTER
        val p = (11 * d).toInt()
        setPadding(p, p, p, p)
        background = GradientDrawable().apply {
            cornerRadius = 14 * d
            setColor(0x140A84FF)
        }
        setOnClickListener { onClick() }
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
