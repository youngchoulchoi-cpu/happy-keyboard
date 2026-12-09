package com.happy.keyboard

import android.content.Intent
import android.inputmethodservice.InputMethodService
import android.os.Build
import android.os.SystemClock
import android.text.InputType
import android.view.KeyEvent
import android.view.View
import android.view.WindowInsets
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.ExtractedTextRequest
import android.view.inputmethod.InputMethodManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import kotlin.math.roundToInt

class HappyKeyboardService : InputMethodService(),
    KeyboardView.Listener, EmojiPanel.Listener, AiPanel.Listener {

    private enum class Panel { KEYS, EMOJI, AI }

    private var keyboard: KeyboardView? = null
    private var toolbar: Toolbar? = null
    private var content: FrameLayout? = null
    private var emojiPanel: EmojiPanel? = null
    private var aiPanel: AiPanel? = null
    private var panel = Panel.KEYS

    private val hangul = HangulComposer()
    private var mode = Mode.KO
    private var alphaMode = Mode.KO
    private var shift = 0 // 0: off, 1: 한 번, 2: 고정
    private var lastShiftTap = 0L
    private var lastSpaceTap = 0L
    private var scale = 1f

    // AI 상태
    private enum class Target { RANGE, SELECTION, AROUND_CURSOR }
    private var aiRequest = 0
    private var aiResult: String? = null
    private var aiTarget = Target.RANGE
    private var aiStart = 0
    private var aiEnd = 0

    private val prefs by lazy { Prefs.of(this) }

    override fun onCreate() {
        super.onCreate()
        alphaMode = if (prefs.getString(Prefs.ALPHA, "KO") == "EN") Mode.EN else Mode.KO
        mode = alphaMode
    }

    override fun onCreateInputView(): View {
        val dp = resources.displayMetrics.density
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = GlassBackground(Theme.palette(this@HappyKeyboardService), dp)
        }
        val tb = Toolbar(this) { onTool(it) }
        root.addView(tb, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, tb.preferredHeight()))

        val kv = KeyboardView(this, this)
        val emoji = EmojiPanel(this, this).apply { visibility = View.GONE }
        val ai = AiPanel(this, this).apply { visibility = View.GONE }
        val frame = FrameLayout(this)
        val mp = FrameLayout.LayoutParams.MATCH_PARENT
        frame.addView(kv, FrameLayout.LayoutParams(mp, mp))
        frame.addView(emoji, FrameLayout.LayoutParams(mp, mp))
        frame.addView(ai, FrameLayout.LayoutParams(mp, mp))
        root.addView(frame, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, kv.preferredHeight()))

        // Android 15 이상에서 내비게이션 바와 겹치지 않도록
        root.setOnApplyWindowInsetsListener { v, insets ->
            val b = if (Build.VERSION.SDK_INT >= 30) {
                insets.getInsets(WindowInsets.Type.navigationBars()).bottom
            } else {
                @Suppress("DEPRECATION") insets.systemWindowInsetBottom
            }
            v.setPadding(0, 0, 0, b)
            insets
        }

        keyboard = kv; toolbar = tb; content = frame; emojiPanel = emoji; aiPanel = ai
        panel = Panel.KEYS
        loadSettings()
        refreshLayout()
        return root
    }

    override fun onEvaluateFullscreenMode(): Boolean = false

    override fun onStartInputView(info: EditorInfo, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        hangul.reset()
        val cls = info.inputType and InputType.TYPE_MASK_CLASS
        mode = when (cls) {
            InputType.TYPE_CLASS_NUMBER, InputType.TYPE_CLASS_PHONE, InputType.TYPE_CLASS_DATETIME -> Mode.NUM
            else -> if (isEnglishOnly(info)) Mode.EN else alphaMode
        }
        shift = 0
        loadSettings()
        toolbar?.hideResize()
        showPanel(Panel.KEYS)
        refreshLayout()
        updateAutoShift()
    }

    override fun onFinishInputView(finishingInput: Boolean) {
        flush()
        aiRequest++
        super.onFinishInputView(finishingInput)
    }

    override fun onUpdateSelection(
        oldSelStart: Int, oldSelEnd: Int, newSelStart: Int, newSelEnd: Int,
        candidatesStart: Int, candidatesEnd: Int
    ) {
        super.onUpdateSelection(oldSelStart, oldSelEnd, newSelStart, newSelEnd, candidatesStart, candidatesEnd)
        if (hangul.isComposing && (newSelStart != candidatesEnd || newSelEnd != candidatesEnd)) {
            hangul.reset()
            currentInputConnection?.finishComposingText()
        }
    }

    private fun variationOf(info: EditorInfo) = info.inputType and InputType.TYPE_MASK_VARIATION
    private fun classOf(info: EditorInfo) = info.inputType and InputType.TYPE_MASK_CLASS

    private fun isEnglishOnly(info: EditorInfo?): Boolean {
        info ?: return false
        return classOf(info) == InputType.TYPE_CLASS_TEXT && variationOf(info) in setOf(
            InputType.TYPE_TEXT_VARIATION_PASSWORD,
            InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD,
            InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD,
            InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS,
            InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS,
            InputType.TYPE_TEXT_VARIATION_URI
        )
    }

    private fun isPassword(info: EditorInfo?): Boolean {
        info ?: return false
        val cls = classOf(info)
        val variation = variationOf(info)
        return (cls == InputType.TYPE_CLASS_TEXT && variation in setOf(
            InputType.TYPE_TEXT_VARIATION_PASSWORD,
            InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD,
            InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD
        )) || (cls == InputType.TYPE_CLASS_NUMBER && variation == InputType.TYPE_NUMBER_VARIATION_PASSWORD)
    }

    // ---------- 설정 · 레이아웃 ----------

    private fun loadSettings() {
        scale = prefs.getFloat(Prefs.SCALE, 1f).coerceIn(Prefs.MIN_SCALE, Prefs.MAX_SCALE)
        keyboard?.hapticEnabled = prefs.getBoolean(Prefs.HAPTIC, true)
        applyScale(save = false)
    }

    private fun applyScale(save: Boolean) {
        val kv = keyboard ?: return
        kv.scale = scale
        content?.let {
            it.layoutParams = it.layoutParams.apply { height = kv.preferredHeight() }
            it.requestLayout()
        }
        if (save) prefs.edit().putFloat(Prefs.SCALE, scale).apply()
    }

    private fun enterInfo(): Pair<String, Boolean> {
        val ko = alphaMode == Mode.KO
        val plain = Pair(if (ko) "엔터" else "return", false)
        val ei = currentInputEditorInfo ?: return plain
        if ((ei.imeOptions and EditorInfo.IME_FLAG_NO_ENTER_ACTION) != 0) return plain
        return when (ei.imeOptions and EditorInfo.IME_MASK_ACTION) {
            EditorInfo.IME_ACTION_GO -> Pair(if (ko) "이동" else "go", true)
            EditorInfo.IME_ACTION_SEARCH -> Pair(if (ko) "검색" else "search", true)
            EditorInfo.IME_ACTION_SEND -> Pair(if (ko) "보내기" else "send", true)
            EditorInfo.IME_ACTION_NEXT -> Pair(if (ko) "다음" else "next", false)
            EditorInfo.IME_ACTION_DONE -> Pair(if (ko) "완료" else "done", true)
            else -> plain
        }
    }

    private fun refreshLayout() {
        val v = keyboard ?: return
        val (label, accent) = enterInfo()
        v.mode = mode
        v.enterAccent = accent
        v.shiftState = shift
        v.rows = Layouts.build(mode, alphaMode, label)
    }

    private fun showPanel(p: Panel) {
        panel = p
        keyboard?.visibility = if (p == Panel.KEYS) View.VISIBLE else View.INVISIBLE
        emojiPanel?.visibility = if (p == Panel.EMOJI) View.VISIBLE else View.GONE
        aiPanel?.visibility = if (p == Panel.AI) View.VISIBLE else View.GONE
        toolbar?.setActive(
            when (p) {
                Panel.EMOJI -> Tool.EMOJI
                Panel.AI -> Tool.AI
                Panel.KEYS -> null
            }
        )
        if (p == Panel.EMOJI) emojiPanel?.refresh(if (alphaMode == Mode.KO) "가나다" else "ABC")
        if (p != Panel.AI) aiRequest++
    }

    // ---------- 툴바 ----------

    private fun onTool(tool: Tool) {
        when (tool) {
            Tool.EMOJI -> showPanel(if (panel == Panel.EMOJI) Panel.KEYS else Panel.EMOJI)
            Tool.AI -> if (panel == Panel.AI) showPanel(Panel.KEYS) else {
                showPanel(Panel.AI)
                onAiRun(AiAction.SPELL)
            }
            Tool.PASTE -> {
                flush()
                currentInputConnection?.performContextMenuAction(android.R.id.paste)
            }
            Tool.RESIZE -> {
                showPanel(Panel.KEYS)
                toolbar?.showResize(percent())
            }
            Tool.SIZE_DOWN -> changeScale(scale - 0.05f)
            Tool.SIZE_UP -> changeScale(scale + 0.05f)
            Tool.SIZE_RESET -> changeScale(1f)
            Tool.SIZE_DONE -> toolbar?.hideResize()
            Tool.SETTINGS -> openSettings()
            Tool.HIDE -> {
                flush()
                requestHideSelf(0)
            }
        }
    }

    private fun percent() = (scale * 100).roundToInt()

    private fun changeScale(s: Float) {
        scale = ((s * 20).roundToInt() / 20f).coerceIn(Prefs.MIN_SCALE, Prefs.MAX_SCALE)
        applyScale(save = true)
        toolbar?.showResize(percent())
    }

    private fun openSettings() {
        flush()
        startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        requestHideSelf(0)
    }

    // ---------- 키 입력 ----------

    private fun setShift(s: Int) {
        shift = s
        keyboard?.shiftState = s
    }

    private fun updateAutoShift() {
        if (mode != Mode.EN || shift == 2) return
        val ic = currentInputConnection ?: return
        val ei = currentInputEditorInfo ?: return
        setShift(if (ic.getCursorCapsMode(ei.inputType) != 0) 1 else 0)
    }

    override fun onKey(key: Key) {
        when (key.type) {
            KeyType.CHAR -> handleChar(key.label)
            KeyType.SHIFT -> handleShift()
            KeyType.DELETE -> handleDelete()
            KeyType.SPACE -> handleSpace()
            KeyType.ENTER -> handleEnter()
            KeyType.NUM -> switchMode(Mode.NUM)
            KeyType.SYM -> switchMode(Mode.SYM)
            KeyType.ALPHA -> switchMode(alphaMode)
            KeyType.LANG -> {
                alphaMode = if (alphaMode == Mode.KO) Mode.EN else Mode.KO
                prefs.edit().putString(Prefs.ALPHA, alphaMode.name).apply()
                switchMode(alphaMode)
            }
            KeyType.SPACER -> {}
        }
    }

    private fun switchMode(m: Mode) {
        flush()
        mode = m
        shift = 0
        refreshLayout()
        updateAutoShift()
    }

    private fun handleShift() {
        val now = SystemClock.uptimeMillis()
        when {
            shift == 0 -> { setShift(1); lastShiftTap = now }
            shift == 1 && now - lastShiftTap < 350 -> setShift(2)
            else -> setShift(0)
        }
    }

    private fun handleChar(label: String) {
        val ic = currentInputConnection ?: return
        val text = Layouts.display(label, mode, shift > 0)
        val c = text[0]
        if (mode == Mode.KO && HangulComposer.isJamo(c)) {
            val commit = hangul.feed(c)
            val composing = hangul.composing()
            ic.beginBatchEdit()
            if (commit.isNotEmpty()) ic.commitText(commit, 1)
            if (composing.isNotEmpty()) ic.setComposingText(composing, 1)
            ic.endBatchEdit()
        } else {
            flush()
            ic.commitText(text, 1)
        }
        if (shift == 1) setShift(0)
        if (mode == Mode.NUM && label == "'") switchMode(alphaMode)
    }

    private fun handleDelete() {
        val ic = currentInputConnection ?: return
        if (hangul.isComposing) {
            hangul.backspace()
            val composing = hangul.composing()
            if (composing.isEmpty()) ic.commitText("", 1) else ic.setComposingText(composing, 1)
        } else {
            val selected = ic.getSelectedText(0)
            if (!selected.isNullOrEmpty()) ic.commitText("", 1)
            else sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL)
        }
        updateAutoShift()
    }

    private fun handleSpace() {
        val ic = currentInputConnection ?: return
        flush()
        val now = SystemClock.uptimeMillis()
        val before = ic.getTextBeforeCursor(2, 0)
        if (now - lastSpaceTap < 450 && before != null && before.length == 2 &&
            before[1] == ' ' && before[0].isLetterOrDigit()
        ) {
            ic.deleteSurroundingText(1, 0)
            ic.commitText(". ", 1)
            lastSpaceTap = 0
        } else {
            ic.commitText(" ", 1)
            lastSpaceTap = now
        }
        if (mode == Mode.NUM || mode == Mode.SYM) switchMode(alphaMode) else updateAutoShift()
    }

    private fun handleEnter() {
        val ic = currentInputConnection ?: return
        flush()
        val opts = currentInputEditorInfo?.imeOptions ?: 0
        val action = opts and EditorInfo.IME_MASK_ACTION
        val noAction = (opts and EditorInfo.IME_FLAG_NO_ENTER_ACTION) != 0
        if (!noAction && action != EditorInfo.IME_ACTION_NONE && action != EditorInfo.IME_ACTION_UNSPECIFIED) {
            ic.performEditorAction(action)
        } else {
            sendKeyChar('\n')
        }
        updateAutoShift()
    }

    private fun flush() {
        if (hangul.isComposing) {
            hangul.reset()
            currentInputConnection?.finishComposingText()
        }
    }

    override fun onCursorMove(steps: Int) {
        flush()
        val code = if (steps > 0) KeyEvent.KEYCODE_DPAD_RIGHT else KeyEvent.KEYCODE_DPAD_LEFT
        repeat(kotlin.math.abs(steps)) { sendDownUpKeyEvents(code) }
    }

    override fun onLangLongPress() {
        (getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager).showInputMethodPicker()
    }

    // ---------- 이모지 ----------

    override fun onEmoji(emoji: String) {
        flush()
        currentInputConnection?.commitText(emoji, 1)
        val list = (listOf(emoji) + recentEmojis().filter { it != emoji }).take(32)
        prefs.edit().putString(Prefs.RECENT, list.joinToString(" ")).apply()
    }

    override fun onEmojiDelete() = handleDelete()

    override fun onEmojiSpace() {
        flush()
        currentInputConnection?.commitText(" ", 1)
    }

    override fun onEmojiClose() = showPanel(Panel.KEYS)

    override fun recentEmojis(): List<String> =
        prefs.getString(Prefs.RECENT, "").orEmpty().split(" ").filter { it.isNotEmpty() }

    // ---------- AI ----------

    override fun onAiRun(action: AiAction) {
        val panelView = aiPanel ?: return
        val ic = currentInputConnection ?: return
        flush()
        aiResult = null
        if (isPassword(currentInputEditorInfo)) {
            panelView.showMessage("🔒 비밀번호 입력칸에서는 AI 기능을 쓸 수 없습니다.")
            return
        }
        val key = prefs.getString(Prefs.AI_KEY, "")?.trim().orEmpty()
        if (key.isEmpty()) {
            panelView.showMessage("AI 기능을 쓰려면 API 키가 필요합니다.\n아래 ⚙ 설정을 눌러 키를 입력해 주세요.")
            return
        }

        // 선택한 글이 있으면 그 부분만, 없으면 입력칸 전체
        val original: String
        val et = ic.getExtractedText(ExtractedTextRequest(), 0)
        if (et?.text != null) {
            val full = et.text.toString()
            val s = minOf(et.selectionStart, et.selectionEnd).coerceIn(0, full.length)
            val e = maxOf(et.selectionStart, et.selectionEnd).coerceIn(0, full.length)
            aiTarget = Target.RANGE
            if (e > s) {
                original = full.substring(s, e)
                aiStart = et.startOffset + s; aiEnd = et.startOffset + e
            } else {
                original = full
                aiStart = et.startOffset; aiEnd = et.startOffset + full.length
            }
        } else {
            val sel = ic.getSelectedText(0)?.toString().orEmpty()
            if (sel.isNotEmpty()) {
                original = sel
                aiTarget = Target.SELECTION
            } else {
                val before = ic.getTextBeforeCursor(4000, 0)?.toString().orEmpty()
                val after = ic.getTextAfterCursor(4000, 0)?.toString().orEmpty()
                original = before + after
                aiTarget = Target.AROUND_CURSOR
                aiStart = before.length; aiEnd = after.length
            }
        }
        if (original.isBlank()) {
            panelView.showMessage("고칠 글이 없습니다. 먼저 글을 입력하거나 선택해 주세요.")
            return
        }
        if (original.length > 4000) {
            panelView.showMessage("글이 너무 깁니다 (최대 4,000자). 고칠 부분만 선택한 뒤 다시 눌러 주세요.")
            return
        }

        val id = ++aiRequest
        panelView.showLoading(action)
        val provider = prefs.getString(Prefs.AI_PROVIDER, AiClient.GEMINI) ?: AiClient.GEMINI
        AiClient.run(provider, key, Prefs.model(prefs), action, original) { r ->
            if (id != aiRequest) return@run
            r.onSuccess {
                aiResult = it
                val compare = action != AiAction.TO_EN && action != AiAction.TO_KO
                panelView.showResult(original, it, compare)
            }.onFailure {
                panelView.showMessage(
                    "⚠️ 오류가 났습니다\n${it.message ?: it.javaClass.simpleName}\n\n인터넷 연결과 API 키·모델 이름을 확인해 주세요."
                )
            }
        }
    }

    override fun onAiApply() {
        val ic = currentInputConnection ?: return
        val r = aiResult ?: return
        ic.beginBatchEdit()
        ic.finishComposingText()
        when (aiTarget) {
            Target.RANGE -> {
                ic.setSelection(aiStart, aiEnd)
                ic.commitText(r, 1)
            }
            Target.SELECTION -> ic.commitText(r, 1)
            Target.AROUND_CURSOR -> {
                ic.deleteSurroundingText(aiStart, aiEnd)
                ic.commitText(r, 1)
            }
        }
        ic.endBatchEdit()
        aiResult = null
        showPanel(Panel.KEYS)
    }

    override fun onAiClose() = showPanel(Panel.KEYS)

    override fun onAiSettings() = openSettings()
}
