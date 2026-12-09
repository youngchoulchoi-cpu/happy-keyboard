package com.happy.keyboard

import android.content.ClipDescription
import android.content.ClipboardManager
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
    KeyboardView.Listener, EmojiPanel.Listener, AiPanel.Listener,
    ClipboardPanel.Listener, EditPanel.Listener {

    private enum class Panel { KEYS, EMOJI, AI, CLIP, EDIT }

    private var keyboard: KeyboardView? = null
    private var toolbar: Toolbar? = null
    private var content: FrameLayout? = null
    private var emojiPanel: EmojiPanel? = null
    private var aiPanel: AiPanel? = null
    private var clipPanel: ClipboardPanel? = null
    private var editPanel: EditPanel? = null
    private var panel = Panel.KEYS
    private var builtVersion = -1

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
    private var aiOriginal = ""
    private var aiAction = AiAction.SPELL
    private var aiPackage: String? = null
    private var aiExternal = false // 투명 화면에서 기기 내 AI 실행 중
    private var aiMessage: String? = null

    private val prefs by lazy { Prefs.of(this) }
    private val clips by lazy { ClipboardStore(this) }
    private val onDevice by lazy { OnDeviceAi(this) }
    private val clipboard by lazy { getSystemService(CLIPBOARD_SERVICE) as ClipboardManager }

    private val clipListener = ClipboardManager.OnPrimaryClipChangedListener { captureClipboard() }

    override fun onCreate() {
        super.onCreate()
        alphaMode = if (prefs.getString(Prefs.ALPHA, "KO") == "EN") Mode.EN else Mode.KO
        mode = alphaMode
        runCatching { clipboard.addPrimaryClipChangedListener(clipListener) }
    }

    override fun onDestroy() {
        runCatching { clipboard.removePrimaryClipChangedListener(clipListener) }
        super.onDestroy()
    }

    private fun captureClipboard() {
        runCatching {
            val clip = clipboard.primaryClip ?: return
            if (Build.VERSION.SDK_INT >= 33 &&
                clip.description.extras?.getBoolean(ClipDescription.EXTRA_IS_SENSITIVE) == true
            ) return
            if (clip.itemCount == 0) return
            val text = clip.getItemAt(0).coerceToText(this)?.toString() ?: return
            clips.add(text)
            if (panel == Panel.CLIP) clipPanel?.refresh()
        }
    }

    // ---------- 화면 만들기 ----------

    override fun onCreateInputView(): View {
        val dp = resources.displayMetrics.density
        val pal = Theme.palette(this)
        builtVersion = prefs.getInt(Prefs.VERSION, 0)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = GlassBackground(pal, dp, Theme.loadBackground(this@HappyKeyboardService), prefs.getFloat(Prefs.BG_DIM, 0.25f))
        }
        val tb = Toolbar(this, pal) { onTool(it) }
        tb.tools = Prefs.toolbar(prefs)
        root.addView(tb, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, tb.preferredHeight()))

        val kv = KeyboardView(this, this, pal)
        val emoji = EmojiPanel(this, pal, this)
        val ai = AiPanel(this, pal, this)
        val clip = ClipboardPanel(this, pal, clips, this)
        val edit = EditPanel(this, pal, this)
        val frame = FrameLayout(this)
        val mp = FrameLayout.LayoutParams.MATCH_PARENT
        for (v in listOf(kv, emoji, ai, clip, edit)) frame.addView(v, FrameLayout.LayoutParams(mp, mp))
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

        keyboard = kv; toolbar = tb; content = frame
        emojiPanel = emoji; aiPanel = ai; clipPanel = clip; editPanel = edit
        loadSettings()
        showPanel(Panel.KEYS, reset = false)
        refreshLayout()
        return root
    }

    private fun rebuild() {
        setInputView(onCreateInputView())
    }

    override fun onEvaluateFullscreenMode(): Boolean = false

    override fun onStartInputView(info: EditorInfo, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        if (prefs.getInt(Prefs.VERSION, 0) != builtVersion) rebuild()
        hangul.reset()
        val cls = info.inputType and InputType.TYPE_MASK_CLASS
        mode = when (cls) {
            InputType.TYPE_CLASS_NUMBER, InputType.TYPE_CLASS_PHONE, InputType.TYPE_CLASS_DATETIME -> Mode.NUM
            else -> if (isEnglishOnly(info)) Mode.EN else alphaMode
        }
        shift = 0
        loadSettings()
        toolbar?.hideResize()
        refreshLayout()
        updateAutoShift()
        captureClipboard()
        // 기기 내 AI 실행 때문에 키보드가 잠깐 닫혔다 다시 열린 경우 AI 화면을 이어서 보여줌
        if ((aiExternal || aiResult != null || aiMessage != null) && info.packageName == aiPackage) {
            showPanel(Panel.AI)
            val r = aiResult
            val m = aiMessage
            when {
                r != null -> aiPanel?.showResult(aiOriginal, r, aiAction != AiAction.TO_EN && aiAction != AiAction.TO_KO)
                m != null -> aiPanel?.showMessage(m)
                else -> aiPanel?.showLoading(aiAction)
            }
        } else {
            showPanel(Panel.KEYS)
        }
    }

    override fun onFinishInputView(finishingInput: Boolean) {
        flush()
        if (!aiExternal) aiRequest++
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
        val kv = keyboard ?: return
        scale = prefs.getFloat(Prefs.SCALE, 1f).coerceIn(Prefs.MIN_SCALE, Prefs.MAX_SCALE)
        kv.hapticEnabled = prefs.getBoolean(Prefs.HAPTIC, true)
        kv.soundEnabled = prefs.getBoolean(Prefs.SOUND, false)
        kv.popupEnabled = prefs.getBoolean(Prefs.KEY_POPUP, true)
        kv.oneHand = when (prefs.getString(Prefs.ONE_HAND, "off")) { "left" -> 1; "right" -> 2; else -> 0 }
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
        v.rows = Layouts.build(
            mode, alphaMode, label,
            numberRow = prefs.getBoolean(Prefs.NUMBER_ROW, false),
            longPress = prefs.getBoolean(Prefs.LONG_PRESS, true)
        )
        applyScale(save = false)
    }

    private fun alphaLabel() = if (alphaMode == Mode.KO) "가나다" else "ABC"

    private fun showPanel(p: Panel, reset: Boolean = true) {
        panel = p
        keyboard?.visibility = if (p == Panel.KEYS) View.VISIBLE else View.INVISIBLE
        emojiPanel?.visibility = if (p == Panel.EMOJI) View.VISIBLE else View.GONE
        aiPanel?.visibility = if (p == Panel.AI) View.VISIBLE else View.GONE
        clipPanel?.visibility = if (p == Panel.CLIP) View.VISIBLE else View.GONE
        editPanel?.visibility = if (p == Panel.EDIT) View.VISIBLE else View.GONE
        toolbar?.setActive(
            when (p) {
                Panel.EMOJI -> Tool.EMOJI
                Panel.AI -> Tool.AI
                Panel.CLIP -> Tool.CLIPBOARD
                Panel.EDIT -> Tool.EDIT
                Panel.KEYS -> null
            }
        )
        when (p) {
            Panel.EMOJI -> emojiPanel?.refresh(alphaLabel())
            Panel.CLIP -> clipPanel?.refresh(alphaLabel())
            Panel.EDIT -> editPanel?.reset()
            else -> {}
        }
        if (p != Panel.AI && reset) { aiRequest++; aiExternal = false; aiResult = null; aiMessage = null }
    }

    private fun toggle(p: Panel) = showPanel(if (panel == p) Panel.KEYS else p)

    // ---------- 툴바 ----------

    private fun onTool(tool: Tool) {
        when (tool) {
            Tool.EMOJI -> toggle(Panel.EMOJI)
            Tool.CLIPBOARD -> toggle(Panel.CLIP)
            Tool.EDIT -> toggle(Panel.EDIT)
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
            Tool.ONE_HAND -> {
                val kv = keyboard ?: return
                val next = (kv.oneHand + 1) % 3
                prefs.edit().putString(Prefs.ONE_HAND, listOf("off", "left", "right")[next]).apply()
                kv.oneHand = next
                showPanel(Panel.KEYS)
            }
            Tool.THEME -> {
                val ids = Theme.THEMES.map { it.id }.filter { it != "auto" }
                val cur = prefs.getString(Prefs.THEME, "auto")
                val next = ids[(ids.indexOf(cur) + 1).mod(ids.size)]
                Prefs.edit(this) { putString(Prefs.THEME, next) }
                rebuild()
                refreshLayout()
                updateAutoShift()
            }
            Tool.NUMBERS -> {
                prefs.edit().putBoolean(Prefs.NUMBER_ROW, !prefs.getBoolean(Prefs.NUMBER_ROW, false)).apply()
                showPanel(Panel.KEYS)
                refreshLayout()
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
        if (!prefs.getBoolean(Prefs.AUTO_CAP, true)) return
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

    override fun onKeyText(text: String) {
        flush()
        currentInputConnection?.commitText(text, 1)
        if (shift == 1) setShift(0)
    }

    override fun onOneHandFlip() {
        val kv = keyboard ?: return
        val next = if (kv.oneHand == 1) 2 else 1
        prefs.edit().putString(Prefs.ONE_HAND, if (next == 1) "left" else "right").apply()
        kv.oneHand = next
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
        if (prefs.getBoolean(Prefs.DOUBLE_SPACE, true) && now - lastSpaceTap < 450 &&
            before != null && before.length == 2 && before[1] == ' ' && before[0].isLetterOrDigit()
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

    // ---------- 클립보드 ----------

    override fun onClipPaste(text: String) {
        flush()
        currentInputConnection?.commitText(text, 1)
    }

    override fun onClipClose() = showPanel(Panel.KEYS)

    // ---------- 텍스트 편집 ----------

    private fun sendKey(code: Int, meta: Int) {
        val ic = currentInputConnection ?: return
        val t = SystemClock.uptimeMillis()
        ic.sendKeyEvent(KeyEvent(t, t, KeyEvent.ACTION_DOWN, code, 0, meta))
        ic.sendKeyEvent(KeyEvent(t, t, KeyEvent.ACTION_UP, code, 0, meta))
    }

    override fun onEdit(op: EditPanel.Op, selecting: Boolean) {
        val ic = currentInputConnection ?: return
        flush()
        val shiftMeta = if (selecting) KeyEvent.META_SHIFT_ON or KeyEvent.META_SHIFT_LEFT_ON else 0
        val ctrl = KeyEvent.META_CTRL_ON or KeyEvent.META_CTRL_LEFT_ON
        when (op) {
            EditPanel.Op.LEFT -> sendKey(KeyEvent.KEYCODE_DPAD_LEFT, shiftMeta)
            EditPanel.Op.RIGHT -> sendKey(KeyEvent.KEYCODE_DPAD_RIGHT, shiftMeta)
            EditPanel.Op.UP -> sendKey(KeyEvent.KEYCODE_DPAD_UP, shiftMeta)
            EditPanel.Op.DOWN -> sendKey(KeyEvent.KEYCODE_DPAD_DOWN, shiftMeta)
            EditPanel.Op.HOME -> sendKey(KeyEvent.KEYCODE_MOVE_HOME, shiftMeta or ctrl)
            EditPanel.Op.END -> sendKey(KeyEvent.KEYCODE_MOVE_END, shiftMeta or ctrl)
            EditPanel.Op.SELECT -> {}
            EditPanel.Op.SELECT_ALL -> ic.performContextMenuAction(android.R.id.selectAll)
            EditPanel.Op.COPY -> ic.performContextMenuAction(android.R.id.copy)
            EditPanel.Op.CUT -> ic.performContextMenuAction(android.R.id.cut)
            EditPanel.Op.PASTE -> ic.performContextMenuAction(android.R.id.paste)
            EditPanel.Op.DELETE -> handleDelete()
            EditPanel.Op.CLOSE -> showPanel(Panel.KEYS)
        }
    }

    // ---------- AI ----------

    private fun useDeviceAi() = prefs.getString(Prefs.AI_ENGINE, Prefs.ENGINE_DEVICE) == Prefs.ENGINE_DEVICE

    override fun onAiRun(action: AiAction) {
        val panelView = aiPanel ?: return
        val ic = currentInputConnection ?: return
        flush()
        aiResult = null
        val device = useDeviceAi()
        panelView.setEngine(
            if (device) "기기 내 AI (Gemini Nano · 무료 · 오프라인)"
            else "API: " + (if (prefs.getString(Prefs.AI_PROVIDER, AiClient.GEMINI) == AiClient.CLAUDE) "Claude" else "Gemini") +
                " · " + Prefs.model(prefs)
        )
        if (isPassword(currentInputEditorInfo)) {
            panelView.showMessage("🔒 비밀번호 입력칸에서는 AI 기능을 쓸 수 없습니다.")
            return
        }
        val key = prefs.getString(Prefs.AI_KEY, "")?.trim().orEmpty()
        if (!device && key.isEmpty()) {
            panelView.showMessage("API 키 방식이 선택되어 있지만 키가 없습니다.\n⚙ 설정에서 키를 입력하거나 'Galaxy·기기 내 AI'로 바꿔 주세요.")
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
        val limit = if (device && action != AiAction.TO_EN && action != AiAction.TO_KO) 250 else 4000
        if (original.length > limit) {
            panelView.showMessage("글이 너무 깁니다 (이 방식은 최대 ${limit}자). 고칠 부분만 선택한 뒤 다시 눌러 주세요.")
            return
        }

        val id = ++aiRequest
        aiMessage = null
        aiOriginal = original
        aiAction = action
        aiPackage = currentInputEditorInfo?.packageName
        panelView.showLoading(action)
        val done: (Result<String>) -> Unit = { r ->
            aiExternal = false
            if (id == aiRequest) {
                r.onSuccess {
                    aiResult = it
                    val compare = action != AiAction.TO_EN && action != AiAction.TO_KO
                    aiPanel?.showResult(original, it, compare)
                }.onFailure {
                    val text = it.message.orEmpty()
                    val msg = if (it is OnDeviceAi.Unsupported) text
                    else if (text.contains("error code 30") || text.contains("BACKGROUND")) "⚠️ 기기 AI가 키보드에서의 요청을 거부했습니다 (화면 앞 앱 제한).\n다시 한 번 눌러 보시고, 계속 안 되면 설정에서 'API 키' 방식으로 바꿔 주세요."
                    else if (text.contains("BUSY") || text.contains("error code 9")) "⚠️ 기기 AI 사용 한도에 잠시 걸렸습니다. 1분 뒤 다시 시도해 주세요."
                    else "⚠️ 오류가 났습니다\n${it.message ?: it.javaClass.simpleName}\n\n" +
                        (if (device) "기기 내 AI가 아직 준비되지 않았을 수 있습니다. 잠시 후 다시 시도하거나 설정에서 'API 키' 방식으로 바꿔 보세요."
                        else "인터넷 연결과 API 키·모델 이름을 확인해 주세요.")
                    aiMessage = msg
                    aiPanel?.showMessage(msg)
                }
            }
        }
        val progress: (String) -> Unit = { msg -> if (id == aiRequest) aiPanel?.showMessage(msg) }
        if (device && (action == AiAction.TO_EN || action == AiAction.TO_KO)) {
            // 번역 모델은 AICore를 쓰지 않아 키보드에서 바로 실행 가능
            onDevice.run(action, original, progress, done)
        } else if (device) {
            // AICore는 맨 앞 앱에서만 동작 → 투명 화면을 잠깐 띄워 실행
            aiExternal = true
            AiRunnerActivity.action = action
            AiRunnerActivity.text = original
            AiRunnerActivity.progress = progress
            AiRunnerActivity.callback = done
            startActivity(
                Intent(this, AiRunnerActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION)
            )
        } else {
            val provider = prefs.getString(Prefs.AI_PROVIDER, AiClient.GEMINI) ?: AiClient.GEMINI
            AiClient.run(provider, key, Prefs.model(prefs), action, original, done)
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

    /** 삼성 글쓰기 도우미(Galaxy AI)는 다른 앱이 직접 부를 수 없어, 글을 선택해 선택 메뉴에서 쓰도록 안내 */
    override fun onAiGalaxy() {
        val ic = currentInputConnection ?: return
        flush()
        aiRequest++
        ic.performContextMenuAction(android.R.id.selectAll)
        aiPanel?.showMessage(
            "글 전체를 선택했습니다.\n\n" +
                "입력칸 위에 뜬 메뉴에서 ✨ Galaxy AI(글쓰기 도우미)를 누르세요.\n" +
                "메뉴가 안 보이면 선택된 글을 한 번 길게 눌러 주세요.\n\n" +
                "※ One UI 7 이상, Galaxy AI를 지원하는 갤럭시 기기에서만 됩니다."
        )
    }

    override fun onAiClose() = showPanel(Panel.KEYS)

    override fun onAiSettings() = openSettings()
}
