package com.happy.keyboard

import android.annotation.SuppressLint
import android.content.Context
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.WindowInsets
import kotlin.math.abs
import kotlin.math.max

@SuppressLint("ViewConstructor")
class KeyboardView(context: Context, private val listener: Listener) : View(context) {

    interface Listener {
        fun onKey(key: Key)
        fun onCursorMove(steps: Int)
        fun onLangLongPress()
    }

    private class Palette(
        val bgTop: Int, val bgBottom: Int, val glowA: Int, val glowB: Int,
        val keyTop: Int, val keyBottom: Int, val fnTop: Int, val fnBottom: Int,
        val text: Int, val highlight: Int, val shadow: Int, val bubble: Int,
        val activeKey: Int, val activeText: Int
    )

    private val light = Palette(
        bgTop = 0xFFEDEFF4.toInt(), bgBottom = 0xFFD3D7DF.toInt(),
        glowA = 0x407AB8FF, glowB = 0x38C79BFF,
        keyTop = 0xF7FFFFFF.toInt(), keyBottom = 0xE0FFFFFF.toInt(),
        fnTop = 0x8CAEB4C0.toInt(), fnBottom = 0x80A0A7B4.toInt(),
        text = 0xFF0E0E10.toInt(), highlight = 0xE6FFFFFF.toInt(), shadow = 0x30000000,
        bubble = 0xFFFFFFFF.toInt(), activeKey = 0xFFFFFFFF.toInt(), activeText = 0xFF0E0E10.toInt()
    )

    private val dark = Palette(
        bgTop = 0xFF2C2D33.toInt(), bgBottom = 0xFF18181C.toInt(),
        glowA = 0x403A6FD8, glowB = 0x386A3FC0,
        keyTop = 0x66FFFFFF, keyBottom = 0x47FFFFFF,
        fnTop = 0x33FFFFFF, fnBottom = 0x24FFFFFF,
        text = 0xFFFFFFFF.toInt(), highlight = 0x80FFFFFF.toInt(), shadow = 0x66000000,
        bubble = 0xFF64646C.toInt(), activeKey = 0xFFF2F2F5.toInt(), activeText = 0xFF0E0E10.toInt()
    )

    private val pal: Palette =
        if ((resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES) dark else light

    private val dp = resources.displayMetrics.density
    private val rowH = 54 * dp
    private val topPad = 8 * dp
    private val bottomPad = 6 * dp
    private val sidePad = 3 * dp
    private val hGap = 6 * dp
    private val vGap = 11 * dp
    private val radius = 11 * dp
    private var navInset = 0

    var rows: List<List<Key>> = emptyList()
        set(value) {
            field = value
            active.clear(); consumed.clear()
            layoutKeys(); requestLayout(); invalidate()
        }
    var mode = Mode.EN
        set(value) { field = value; invalidate() }
    var shiftState = 0
        set(value) { field = value; invalidate() }
    var enterAccent = false
        set(value) { field = value; invalidate() }

    private val accent = 0xFF0A84FF.toInt()
    private val rect = RectF()
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 1f * dp }
    private val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val bgPaint = Paint()
    private val glowPaintA = Paint(Paint.ANTI_ALIAS_FLAG)
    private val glowPaintB = Paint(Paint.ANTI_ALIAS_FLAG)
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create("sans-serif", Typeface.NORMAL)
    }
    private val iconPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.7f * dp
        strokeJoin = Paint.Join.ROUND
        strokeCap = Paint.Cap.ROUND
    }
    private val path = Path()

    // ---------- 레이아웃 ----------

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        val h = topPad + max(rows.size, 4) * rowH + bottomPad + navInset
        setMeasuredDimension(w, h.toInt())
    }

    override fun onApplyWindowInsets(insets: WindowInsets): WindowInsets {
        val b = if (Build.VERSION.SDK_INT >= 30) {
            insets.getInsets(WindowInsets.Type.navigationBars()).bottom
        } else {
            @Suppress("DEPRECATION") insets.systemWindowInsetBottom
        }
        if (b != navInset) { navInset = b; requestLayout() }
        return insets
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        bgPaint.shader = LinearGradient(0f, 0f, 0f, h.toFloat(), pal.bgTop, pal.bgBottom, Shader.TileMode.CLAMP)
        glowPaintA.shader = RadialGradient(w * 0.15f, 0f, w * 0.6f, pal.glowA, 0, Shader.TileMode.CLAMP)
        glowPaintB.shader = RadialGradient(w * 0.9f, h.toFloat(), w * 0.65f, pal.glowB, 0, Shader.TileMode.CLAMP)
        layoutKeys()
    }

    private fun layoutKeys() {
        if (width == 0) return
        val avail = width - sidePad * 2
        val unit = avail / 10f
        rows.forEachIndexed { r, row ->
            val total = row.sumOf { it.weight.toDouble() }.toFloat()
            var x = sidePad + (avail - total * unit) / 2f
            val y = topPad + r * rowH
            for (k in row) {
                val w = k.weight * unit
                k.left = x + hGap / 2; k.right = x + w - hGap / 2
                k.top = y + vGap / 2; k.bottom = y + rowH - vGap / 2
                x += w
            }
        }
    }

    private fun hit(x: Float, y: Float): Key? {
        if (rows.isEmpty()) return null
        val r = ((y - topPad) / rowH).toInt().coerceIn(0, rows.size - 1)
        return rows[r].filter { it.type != KeyType.SPACER }.minByOrNull { k ->
            when {
                x < k.left -> k.left - x
                x > k.right -> x - k.right
                else -> 0f
            }
        }
    }

    // ---------- 그리기 ----------

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        canvas.drawRect(0f, 0f, w, h, bgPaint)
        canvas.drawRect(0f, 0f, w, h, glowPaintA)
        canvas.drawRect(0f, 0f, w, h, glowPaintB)
        // 상단 유리 하이라이트 라인
        fill.shader = null
        fill.color = pal.highlight
        canvas.drawRect(0f, 0f, w, 0.8f * dp, fill)

        val pressed = active.values.toSet()
        for (row in rows) for (k in row) {
            if (k.type == KeyType.SPACER) continue
            drawKey(canvas, k, k in pressed)
        }
        for (k in pressed) if (k.type == KeyType.CHAR && !spaceDragging) drawBubble(canvas, k)
    }

    private fun keyColors(k: Key, isPressed: Boolean): Pair<Int, Int> {
        val shiftOn = k.type == KeyType.SHIFT && shiftState > 0
        return when {
            k.type == KeyType.ENTER && enterAccent -> if (isPressed) Pair(pal.fnTop, pal.fnBottom) else Pair(accent, accent)
            shiftOn -> Pair(pal.activeKey, pal.activeKey)
            k.isFunction -> if (isPressed) Pair(pal.keyTop, pal.keyBottom) else Pair(pal.fnTop, pal.fnBottom)
            else -> if (isPressed) Pair(pal.fnTop, pal.fnBottom) else Pair(pal.keyTop, pal.keyBottom)
        }
    }

    private fun drawGlassRect(c: Canvas, l: Float, t: Float, r: Float, b: Float, top: Int, bottom: Int, rad: Float) {
        shadowPaint.color = pal.shadow
        c.drawRoundRect(l, t + 1.3f * dp, r, b + 1.3f * dp, rad, rad, shadowPaint)
        fill.shader = LinearGradient(0f, t, 0f, b, top, bottom, Shader.TileMode.CLAMP)
        c.drawRoundRect(l, t, r, b, rad, rad, fill)
        fill.shader = null
        // 유리 테두리: 위쪽은 밝게, 아래로 갈수록 투명
        stroke.shader = LinearGradient(0f, t, 0f, b, pal.highlight, 0x00FFFFFF, Shader.TileMode.CLAMP)
        val i = stroke.strokeWidth / 2
        c.drawRoundRect(l + i, t + i, r - i, b - i, rad - i, rad - i, stroke)
        stroke.shader = null
    }

    private fun drawKey(c: Canvas, k: Key, isPressed: Boolean) {
        val (top, bottom) = keyColors(k, isPressed)
        drawGlassRect(c, k.left, k.top, k.right, k.bottom, top, bottom, radius)
        if (spaceDragging) return

        val fg = when {
            k.type == KeyType.ENTER && enterAccent && !isPressed -> 0xFFFFFFFF.toInt()
            k.type == KeyType.SHIFT && shiftState > 0 -> pal.activeText
            else -> pal.text
        }
        val kh = k.bottom - k.top
        when (k.type) {
            KeyType.CHAR -> {
                val label = Layouts.display(k.label, mode, shiftState > 0)
                val big = mode == Mode.EN || mode == Mode.KO
                drawText(c, label, k.cx, k.cy, (if (big) 23f else 22f) * dp, fg, if (mode == Mode.EN) -1.5f * dp else 0f)
            }
            KeyType.SHIFT -> drawShift(c, k.cx, k.cy, kh * 0.44f, fg)
            KeyType.DELETE -> drawDelete(c, k.cx, k.cy, kh * 0.44f, fg)
            KeyType.LANG -> drawGlobe(c, k.cx, k.cy, kh * 0.44f, fg)
            KeyType.SPACE -> drawText(c, k.label, k.cx, k.cy, 16f * dp, fg, 0f)
            else -> drawText(c, k.label, k.cx, k.cy, 16f * dp, fg, 0f)
        }
    }

    private fun drawText(c: Canvas, s: String, cx: Float, cy: Float, size: Float, color: Int, dy: Float) {
        textPaint.textSize = size
        textPaint.color = color
        val base = cy - (textPaint.ascent() + textPaint.descent()) / 2 + dy
        c.drawText(s, cx, base, textPaint)
    }

    private fun drawBubble(c: Canvas, k: Key) {
        val kw = k.right - k.left
        val kh = k.bottom - k.top
        var l = k.left - kw * 0.28f
        var r = k.right + kw * 0.28f
        if (l < 2 * dp) { r += 2 * dp - l; l = 2 * dp }
        if (r > width - 2 * dp) { l -= r - (width - 2 * dp); r = width - 2 * dp }
        val t = max(0f, k.top - kh * 1.25f)
        val neck = k.top + kh * 0.25f
        shadowPaint.color = pal.shadow
        c.drawRoundRect(l, t + 2 * dp, r, neck + 2 * dp, radius * 1.2f, radius * 1.2f, shadowPaint)
        fill.shader = null
        fill.color = pal.bubble
        c.drawRoundRect(l, t, r, neck, radius * 1.2f, radius * 1.2f, fill)
        c.drawRoundRect(k.left, k.top, k.right, k.bottom, radius, radius, fill)
        c.drawRect(k.left, neck - radius, k.right, k.top + kh * 0.5f, fill)
        val label = Layouts.display(k.label, mode, shiftState > 0)
        drawText(c, label, (l + r) / 2, (t + neck) / 2, 34f * dp, pal.text, 0f)
    }

    private fun drawShift(c: Canvas, cx: Float, cy: Float, s: Float, color: Int) {
        val h = s / 2
        path.reset()
        path.moveTo(cx, cy - h)
        path.lineTo(cx + h, cy)
        path.lineTo(cx + h * 0.48f, cy)
        path.lineTo(cx + h * 0.48f, cy + h * 0.75f)
        path.lineTo(cx - h * 0.48f, cy + h * 0.75f)
        path.lineTo(cx - h * 0.48f, cy)
        path.lineTo(cx - h, cy)
        path.close()
        iconPaint.color = color
        iconPaint.style = if (shiftState > 0) Paint.Style.FILL_AND_STROKE else Paint.Style.STROKE
        c.drawPath(path, iconPaint)
        if (shiftState == 2) {
            iconPaint.style = Paint.Style.FILL_AND_STROKE
            c.drawRect(cx - h * 0.48f, cy + h * 0.98f, cx + h * 0.48f, cy + h * 1.12f, iconPaint)
        }
        iconPaint.style = Paint.Style.STROKE
    }

    private fun drawDelete(c: Canvas, cx: Float, cy: Float, s: Float, color: Int) {
        val w = s * 1.25f
        val h = s * 0.82f
        val l = cx - w / 2
        val r = cx + w / 2
        path.reset()
        path.moveTo(l, cy)
        path.lineTo(l + h / 2, cy - h / 2)
        path.lineTo(r, cy - h / 2)
        path.lineTo(r, cy + h / 2)
        path.lineTo(l + h / 2, cy + h / 2)
        path.close()
        iconPaint.color = color
        iconPaint.style = Paint.Style.STROKE
        c.drawPath(path, iconPaint)
        val xc = cx + h * 0.22f
        val xs = h * 0.2f
        c.drawLine(xc - xs, cy - xs, xc + xs, cy + xs, iconPaint)
        c.drawLine(xc - xs, cy + xs, xc + xs, cy - xs, iconPaint)
    }

    private fun drawGlobe(c: Canvas, cx: Float, cy: Float, s: Float, color: Int) {
        val r = s * 0.46f
        iconPaint.color = color
        iconPaint.style = Paint.Style.STROKE
        val sw = iconPaint.strokeWidth
        iconPaint.strokeWidth = 1.3f * dp
        c.drawCircle(cx, cy, r, iconPaint)
        rect.set(cx - r * 0.45f, cy - r, cx + r * 0.45f, cy + r)
        c.drawOval(rect, iconPaint)
        c.drawLine(cx, cy - r, cx, cy + r, iconPaint)
        c.drawLine(cx - r, cy, cx + r, cy, iconPaint)
        val o = r * 0.55f
        val half = r * 0.83f
        c.drawLine(cx - half, cy - o, cx + half, cy - o, iconPaint)
        c.drawLine(cx - half, cy + o, cx + half, cy + o, iconPaint)
        iconPaint.strokeWidth = sw
    }

    // ---------- 터치 ----------

    private val active = LinkedHashMap<Int, Key>()
    private val consumed = HashSet<Int>()
    private val timer = Handler(Looper.getMainLooper())
    private var longPress: Runnable? = null
    private var repeat: Runnable? = null
    private var spaceId = -1
    private var spaceDragging = false
    private var downX = 0f
    private var dragX = 0f

    private fun haptic() {
        performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
    }

    private fun cancelTimers() {
        longPress?.let { timer.removeCallbacks(it) }
        repeat?.let { timer.removeCallbacks(it) }
        longPress = null; repeat = null
    }

    private fun firesOnUp(k: Key) = k.type != KeyType.DELETE && k.type != KeyType.SHIFT

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                val i = e.actionIndex
                val id = e.getPointerId(i)
                val key = hit(e.getX(i), e.getY(i)) ?: return true
                // 빠른 연타: 이전에 누르고 있던 글자 키를 먼저 입력
                val it = active.entries.iterator()
                while (it.hasNext()) {
                    val entry = it.next()
                    if (entry.value.type == KeyType.CHAR && entry.key !in consumed) {
                        listener.onKey(entry.value)
                        it.remove()
                    }
                }
                active[id] = key
                onPress(id, key, e.getX(i))
                invalidate()
            }
            MotionEvent.ACTION_MOVE -> {
                for (i in 0 until e.pointerCount) {
                    val id = e.getPointerId(i)
                    val k = active[id] ?: continue
                    val x = e.getX(i)
                    if (k.type == KeyType.SPACE) {
                        onSpaceMove(id, x)
                    } else if (k.type == KeyType.CHAR) {
                        val nk = hit(x, e.getY(i))
                        if (nk != null && nk !== k && nk.type == KeyType.CHAR) {
                            active[id] = nk
                            invalidate()
                        }
                    }
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> {
                val id = e.getPointerId(e.actionIndex)
                val k = active.remove(id)
                if (k != null && (k.type == KeyType.DELETE || k.type == KeyType.SPACE || k.type == KeyType.LANG)) cancelTimers()
                if (k != null && id !in consumed && firesOnUp(k)) listener.onKey(k)
                consumed.remove(id)
                if (id == spaceId) { spaceId = -1; spaceDragging = false }
                invalidate()
            }
            MotionEvent.ACTION_CANCEL -> {
                active.clear(); consumed.clear(); cancelTimers()
                spaceId = -1; spaceDragging = false
                invalidate()
            }
        }
        return true
    }

    private fun onPress(id: Int, key: Key, x: Float) {
        haptic()
        when (key.type) {
            KeyType.DELETE -> {
                listener.onKey(key)
                cancelTimers()
                val r = object : Runnable {
                    override fun run() {
                        if (!active.containsKey(id)) return
                        listener.onKey(key)
                        haptic()
                        timer.postDelayed(this, 60)
                    }
                }
                repeat = r
                timer.postDelayed(r, 450)
            }
            KeyType.SHIFT -> listener.onKey(key)
            KeyType.SPACE -> {
                spaceId = id; downX = x; dragX = x; spaceDragging = false
                cancelTimers()
                val r = Runnable {
                    if (active[id]?.type == KeyType.SPACE) {
                        startSpaceDrag(id, dragX)
                    }
                }
                longPress = r
                timer.postDelayed(r, 350)
            }
            KeyType.LANG -> {
                cancelTimers()
                val r = Runnable {
                    if (active.containsKey(id)) {
                        consumed.add(id)
                        listener.onLangLongPress()
                    }
                }
                longPress = r
                timer.postDelayed(r, 500)
            }
            else -> {}
        }
    }

    private fun startSpaceDrag(id: Int, x: Float) {
        spaceDragging = true
        consumed.add(id)
        dragX = x
        haptic()
        invalidate()
    }

    private fun onSpaceMove(id: Int, x: Float) {
        if (id != spaceId) return
        if (!spaceDragging) {
            if (abs(x - downX) > 22 * dp) {
                longPress?.let { timer.removeCallbacks(it) }
                startSpaceDrag(id, x)
            } else {
                dragX = x
                return
            }
        }
        val step = 11 * dp
        val n = ((x - dragX) / step).toInt()
        if (n != 0) {
            listener.onCursorMove(n)
            dragX += n * step
        }
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        cancelTimers()
    }
}
