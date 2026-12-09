package com.happy.keyboard

import android.annotation.SuppressLint
import android.content.Context
import android.text.TextUtils
import android.text.format.DateUtils
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

@SuppressLint("ViewConstructor")
class ClipboardPanel(
    context: Context,
    private val pal: Palette,
    private val store: ClipboardStore,
    private val listener: Listener
) : LinearLayout(context) {

    interface Listener {
        fun onClipPaste(text: String)
        fun onClipClose()
    }

    private val dp = resources.displayMetrics.density
    private val list = LinearLayout(context).apply { orientation = VERTICAL }
    private val closeBtn: TextView

    init {
        orientation = VERTICAL
        val m = (4 * dp).toInt()

        val header = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(m * 3, m, m, 0)
        }
        header.addView(TextView(context).apply {
            text = "클립보드"
            textSize = 16f
            setTextColor(pal.text)
            typeface = android.graphics.Typeface.DEFAULT_BOLD
        }, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
        header.addView(pill("고정 외 모두 삭제") {
            store.clearUnpinned(); refresh()
        }, LayoutParams(LayoutParams.WRAP_CONTENT, (32 * dp).toInt()))
        addView(header, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))

        addView(ScrollView(context).apply {
            isVerticalScrollBarEnabled = false
            addView(list)
        }, LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f).apply { setMargins(m * 2, m, m * 2, 0) })

        closeBtn = pill("ABC") { listener.onClipClose() }
        addView(closeBtn, LayoutParams(LayoutParams.MATCH_PARENT, (40 * dp).toInt()).apply { setMargins(m * 2, m, m * 2, m) })
    }

    fun refresh(closeLabel: String? = null) {
        closeLabel?.let { closeBtn.text = "$it 키보드로" }
        list.removeAllViews()
        val clips = store.all()
        if (clips.isEmpty()) {
            list.addView(TextView(context).apply {
                text = "복사한 글이 여기에 저장됩니다.\n다른 앱에서 글을 복사해 보세요."
                textSize = 14f
                setTextColor(pal.subText)
                gravity = Gravity.CENTER
                setPadding(0, (40 * dp).toInt(), 0, 0)
            })
            return
        }
        val m = (3 * dp).toInt()
        for (c in clips) {
            val row = LinearLayout(context).apply {
                orientation = HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                background = Theme.pill(context, active = true, pal = pal)
                setPadding((12 * dp).toInt(), (8 * dp).toInt(), (4 * dp).toInt(), (8 * dp).toInt())
            }
            val body = LinearLayout(context).apply { orientation = VERTICAL }
            body.addView(TextView(context).apply {
                text = c.text
                textSize = 15f
                setTextColor(pal.text)
                maxLines = 2
                ellipsize = TextUtils.TruncateAt.END
            })
            body.addView(TextView(context).apply {
                text = (if (c.pinned) "📌 고정됨 · " else "") +
                    DateUtils.getRelativeTimeSpanString(c.time, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS)
                textSize = 11f
                setTextColor(pal.subText)
            })
            body.setOnClickListener {
                it.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                listener.onClipPaste(c.text)
            }
            row.addView(body, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
            row.addView(icon(if (c.pinned) "📍" else "📌") { store.togglePin(c.text); refresh() })
            row.addView(icon("✕") { store.delete(c.text); refresh() })
            list.addView(row, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply { setMargins(0, m, 0, m) })
        }
    }

    private fun icon(label: String, onClick: () -> Unit) = TextView(context).apply {
        text = label
        textSize = 16f
        setTextColor(pal.text)
        gravity = Gravity.CENTER
        layoutParams = LayoutParams((40 * dp).toInt(), (40 * dp).toInt())
        setOnClickListener {
            it.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
            onClick()
        }
    }

    private fun pill(label: String, onClick: () -> Unit) = TextView(context).apply {
        text = label
        textSize = 13f
        setTextColor(pal.text)
        gravity = Gravity.CENTER
        setPadding((12 * dp).toInt(), 0, (12 * dp).toInt(), 0)
        background = Theme.pill(context, pal = pal)
        setOnClickListener {
            it.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
            onClick()
        }
    }
}
