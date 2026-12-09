package com.happy.keyboard

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Typeface
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.widget.LinearLayout
import android.widget.TextView

/** 삼성 키보드의 '텍스트 편집' 패널 */
@SuppressLint("ViewConstructor")
class EditPanel(context: Context, private val pal: Palette, private val listener: Listener) : LinearLayout(context) {

    enum class Op { LEFT, RIGHT, UP, DOWN, HOME, END, SELECT, SELECT_ALL, COPY, CUT, PASTE, DELETE, CLOSE }

    interface Listener {
        fun onEdit(op: Op, selecting: Boolean)
    }

    private val dp = resources.displayMetrics.density
    private val handler = Handler(Looper.getMainLooper())
    private var selecting = false
    private lateinit var selectBtn: TextView

    init {
        orientation = HORIZONTAL
        val m = (4 * dp).toInt()
        setPadding(m, m, m, m)

        // 왼쪽: 방향키
        val pad = LinearLayout(context).apply { orientation = VERTICAL }
        pad.addView(row(listOf(blank(), btn("▲", Op.UP, repeat = true), blank())), weightLp())
        pad.addView(row(listOf(btn("◀", Op.LEFT, repeat = true), selectButton(), btn("▶", Op.RIGHT, repeat = true))), weightLp())
        pad.addView(row(listOf(btn("⇤ 처음", Op.HOME), btn("▼", Op.DOWN, repeat = true), btn("끝 ⇥", Op.END))), weightLp())
        addView(pad, LayoutParams(0, LayoutParams.MATCH_PARENT, 3f))

        // 오른쪽: 편집 기능
        val side = LinearLayout(context).apply { orientation = VERTICAL }
        side.addView(btn("전체 선택", Op.SELECT_ALL), weightLp())
        side.addView(btn("복사", Op.COPY), weightLp())
        side.addView(btn("잘라내기", Op.CUT), weightLp())
        side.addView(btn("붙여넣기", Op.PASTE), weightLp())
        side.addView(row(listOf(btn("⌫", Op.DELETE, repeat = true), btn("닫기", Op.CLOSE, accent = true))), weightLp())
        addView(side, LayoutParams(0, LayoutParams.MATCH_PARENT, 1.6f))
    }

    fun reset() {
        selecting = false
        updateSelect()
    }

    private fun weightLp() = LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f)

    private fun row(children: List<android.view.View>) = LinearLayout(context).apply {
        orientation = HORIZONTAL
        children.forEach { addView(it, LayoutParams(0, LayoutParams.MATCH_PARENT, 1f)) }
    }

    private fun blank() = android.view.View(context)

    private fun selectButton(): TextView {
        selectBtn = btn("선택", Op.SELECT)
        return selectBtn
    }

    private fun updateSelect() {
        selectBtn.background = inset(Theme.pill(context, accent = selecting, pal = pal))
        selectBtn.setTextColor(if (selecting) 0xFFFFFFFF.toInt() else pal.text)
    }

    private fun inset(d: android.graphics.drawable.Drawable) = android.graphics.drawable.InsetDrawable(d, (3 * dp).toInt())

    @SuppressLint("ClickableViewAccessibility")
    private fun btn(label: String, op: Op, repeat: Boolean = false, accent: Boolean = false): TextView = TextView(context).apply {
        text = label
        textSize = if (label.length <= 1) 20f else 14f
        setTextColor(if (accent) 0xFFFFFFFF.toInt() else pal.text)
        if (accent) typeface = Typeface.DEFAULT_BOLD
        gravity = Gravity.CENTER
        background = inset(Theme.pill(context, accent = accent, pal = pal))
        val fire = {
            if (op == Op.SELECT) {
                selecting = !selecting
                updateSelect()
            }
            listener.onEdit(op, selecting)
            if (op == Op.COPY || op == Op.CUT || op == Op.SELECT_ALL || op == Op.CLOSE) {
                if (op != Op.SELECT_ALL) { selecting = false; updateSelect() }
            }
        }
        if (repeat) {
            val r = object : Runnable {
                override fun run() {
                    listener.onEdit(op, selecting)
                    handler.postDelayed(this, 70)
                }
            }
            setOnTouchListener { v, e ->
                when (e.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                        v.isPressed = true
                        listener.onEdit(op, selecting)
                        handler.postDelayed(r, 400)
                    }
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                        v.isPressed = false
                        handler.removeCallbacks(r)
                    }
                }
                true
            }
        } else {
            setOnClickListener {
                it.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                fire()
            }
        }
    }
}
