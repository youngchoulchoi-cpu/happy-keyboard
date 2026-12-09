package com.happy.keyboard

import android.inputmethodservice.InputMethodService
import android.os.SystemClock
import android.text.InputType
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager

class HappyKeyboardService : InputMethodService(), KeyboardView.Listener {

    private var view: KeyboardView? = null
    private val hangul = HangulComposer()
    private var mode = Mode.KO
    private var alphaMode = Mode.KO
    private var shift = 0 // 0: off, 1: 한 번, 2: 고정
    private var lastShiftTap = 0L
    private var lastSpaceTap = 0L

    private val prefs by lazy { getSharedPreferences("happy_keyboard", MODE_PRIVATE) }

    override fun onCreate() {
        super.onCreate()
        alphaMode = if (prefs.getString("alpha", "KO") == "EN") Mode.EN else Mode.KO
        mode = alphaMode
    }

    override fun onCreateInputView(): View {
        val v = KeyboardView(this, this)
        view = v
        refreshLayout()
        return v
    }

    override fun onEvaluateFullscreenMode(): Boolean = false

    override fun onStartInputView(info: EditorInfo, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        hangul.reset()
        val cls = info.inputType and InputType.TYPE_MASK_CLASS
        val variation = info.inputType and InputType.TYPE_MASK_VARIATION
        mode = when (cls) {
            InputType.TYPE_CLASS_NUMBER, InputType.TYPE_CLASS_PHONE, InputType.TYPE_CLASS_DATETIME -> Mode.NUM
            else -> {
                val englishOnly = cls == InputType.TYPE_CLASS_TEXT && variation in setOf(
                    InputType.TYPE_TEXT_VARIATION_PASSWORD,
                    InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD,
                    InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD,
                    InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS,
                    InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS,
                    InputType.TYPE_TEXT_VARIATION_URI
                )
                if (englishOnly) Mode.EN else alphaMode
            }
        }
        shift = 0
        refreshLayout()
        updateAutoShift()
    }

    override fun onFinishInputView(finishingInput: Boolean) {
        flush()
        super.onFinishInputView(finishingInput)
    }

    override fun onUpdateSelection(
        oldSelStart: Int, oldSelEnd: Int, newSelStart: Int, newSelEnd: Int,
        candidatesStart: Int, candidatesEnd: Int
    ) {
        super.onUpdateSelection(oldSelStart, oldSelEnd, newSelStart, newSelEnd, candidatesStart, candidatesEnd)
        // 사용자가 커서를 다른 곳으로 옮기면 조합 종료
        if (hangul.isComposing && (newSelStart != candidatesEnd || newSelEnd != candidatesEnd)) {
            hangul.reset()
            currentInputConnection?.finishComposingText()
        }
    }

    // ---------- 레이아웃 ----------

    private fun enterInfo(): Pair<String, Boolean> {
        val ko = alphaMode == Mode.KO
        val ei = currentInputEditorInfo ?: return Pair(if (ko) "엔터" else "return", false)
        if ((ei.imeOptions and EditorInfo.IME_FLAG_NO_ENTER_ACTION) != 0) return Pair(if (ko) "엔터" else "return", false)
        return when (ei.imeOptions and EditorInfo.IME_MASK_ACTION) {
            EditorInfo.IME_ACTION_GO -> Pair(if (ko) "이동" else "go", true)
            EditorInfo.IME_ACTION_SEARCH -> Pair(if (ko) "검색" else "search", true)
            EditorInfo.IME_ACTION_SEND -> Pair(if (ko) "보내기" else "send", true)
            EditorInfo.IME_ACTION_NEXT -> Pair(if (ko) "다음" else "next", false)
            EditorInfo.IME_ACTION_DONE -> Pair(if (ko) "완료" else "done", true)
            else -> Pair(if (ko) "엔터" else "return", false)
        }
    }

    private fun refreshLayout() {
        val v = view ?: return
        val (label, accent) = enterInfo()
        v.mode = mode
        v.enterAccent = accent
        v.shiftState = shift
        v.rows = Layouts.build(mode, alphaMode, label)
    }

    private fun setShift(s: Int) {
        shift = s
        view?.shiftState = s
    }

    private fun updateAutoShift() {
        if (mode != Mode.EN || shift == 2) return
        val ic = currentInputConnection ?: return
        val ei = currentInputEditorInfo ?: return
        val caps = ic.getCursorCapsMode(ei.inputType) != 0
        setShift(if (caps) 1 else 0)
    }

    // ---------- 입력 처리 ----------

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
                prefs.edit().putString("alpha", alphaMode.name).apply()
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
        // 스페이스 두 번 → 마침표 (iOS 방식)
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
        val ei = currentInputEditorInfo
        val action = (ei?.imeOptions ?: 0) and EditorInfo.IME_MASK_ACTION
        val noAction = ((ei?.imeOptions ?: 0) and EditorInfo.IME_FLAG_NO_ENTER_ACTION) != 0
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
        val imm = getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager
        imm.showInputMethodPicker()
    }
}
