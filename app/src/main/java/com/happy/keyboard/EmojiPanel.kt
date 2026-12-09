package com.happy.keyboard

import android.annotation.SuppressLint
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.GridView
import android.widget.LinearLayout
import android.widget.TextView

@SuppressLint("ViewConstructor")
class EmojiPanel(context: Context, private val pal: Palette, private val listener: Listener) : LinearLayout(context) {

    interface Listener {
        fun onEmoji(emoji: String)
        fun onEmojiDelete()
        fun onEmojiSpace()
        fun onEmojiClose()
        fun recentEmojis(): List<String>
    }

    private val dp = resources.displayMetrics.density
    private val tabs = LinearLayout(context)
    private val grid = GridView(context)
    private var current: List<String> = emptyList()
    private var selected = 1
    private val repeatHandler = Handler(Looper.getMainLooper())

    private val adapter = object : BaseAdapter() {
        override fun getCount() = current.size
        override fun getItem(position: Int) = current[position]
        override fun getItemId(position: Int) = position.toLong()
        override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
            val tv = (convertView as? TextView) ?: TextView(context).apply {
                gravity = Gravity.CENTER
                textSize = 26f
                layoutParams = android.widget.AbsListView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, (44 * dp).toInt())
            }
            tv.text = current[position]
            return tv
        }
    }

    init {
        orientation = VERTICAL

        tabs.orientation = HORIZONTAL
        val tabH = (38 * dp).toInt()
        EmojiData.categories.forEachIndexed { i, (icon, _) ->
            tabs.addView(TextView(context).apply {
                text = icon
                textSize = 18f
                gravity = Gravity.CENTER
                setOnClickListener { select(i) }
            }, LayoutParams(0, tabH, 1f).apply { setMargins((2 * dp).toInt(), (4 * dp).toInt(), (2 * dp).toInt(), (2 * dp).toInt()) })
        }
        addView(tabs, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))

        grid.numColumns = 8
        grid.stretchMode = GridView.STRETCH_COLUMN_WIDTH
        grid.adapter = adapter
        grid.isVerticalScrollBarEnabled = false
        grid.selector = android.graphics.drawable.ColorDrawable(0)
        grid.setOnItemClickListener { _, view, pos, _ ->
            view.performHapticFeedback(android.view.HapticFeedbackConstants.KEYBOARD_TAP)
            listener.onEmoji(current[pos])
        }
        addView(grid, LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f))

        val bottom = LinearLayout(context).apply { orientation = HORIZONTAL }
        val bh = (42 * dp).toInt()
        val m = (3 * dp).toInt()
        bottom.addView(button("ABC") { listener.onEmojiClose() }, LayoutParams(0, bh, 1.4f).apply { setMargins(m, m, m, m) })
        bottom.addView(button("스페이스") { listener.onEmojiSpace() }, LayoutParams(0, bh, 5f).apply { setMargins(m, m, m, m) })
        bottom.addView(deleteButton(), LayoutParams(0, bh, 1.4f).apply { setMargins(m, m, m, m) })
        addView(bottom, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply { bottomMargin = (4 * dp).toInt() })

        select(1)
    }

    fun refresh(closeLabel: String) {
        (getChildAt(2) as LinearLayout).let { (it.getChildAt(0) as TextView).text = closeLabel }
        val recents = listener.recentEmojis()
        select(if (selected == 0 && recents.isEmpty()) 1 else selected)
    }

    private fun select(i: Int) {
        selected = i
        current = if (i == 0) listener.recentEmojis() else EmojiData.categories[i].second
        for (t in 0 until tabs.childCount) {
            tabs.getChildAt(t).background = if (t == i) Theme.pill(context, active = true, pal = pal) else null
        }
        adapter.notifyDataSetChanged()
        grid.setSelection(0)
    }

    private fun button(label: String, onClick: () -> Unit) = TextView(context).apply {
        text = label
        textSize = 15f
        setTextColor(pal.text)
        gravity = Gravity.CENTER
        background = Theme.pill(context, pal = pal)
        setOnClickListener {
            performHapticFeedback(android.view.HapticFeedbackConstants.KEYBOARD_TAP)
            onClick()
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun deleteButton() = TextView(context).apply {
        text = "⌫"
        textSize = 20f
        setTextColor(pal.text)
        gravity = Gravity.CENTER
        background = Theme.pill(context, pal = pal)
        val repeat = object : Runnable {
            override fun run() {
                listener.onEmojiDelete()
                repeatHandler.postDelayed(this, 70)
            }
        }
        setOnTouchListener { v, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    v.performHapticFeedback(android.view.HapticFeedbackConstants.KEYBOARD_TAP)
                    listener.onEmojiDelete()
                    repeatHandler.postDelayed(repeat, 450)
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> repeatHandler.removeCallbacks(repeat)
            }
            true
        }
    }
}
