package com.happy.keyboard

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import kotlin.math.abs
import kotlin.math.max

@SuppressLint("ViewConstructor")
class KeyboardView(context: Context, private val listener: Listener, private val pal: Palette) : View(context) {

    interface Listener {
        fun onKey(key: Key)
        fun onKeyText(text: String)
        fun onCursorMove(steps: Int)
        fun onLangLongPress()
        fun onOneHandFlip()
    }

    private val dp = resources.displayMetrics.density
    private val rowH get() = 54 * dp * scale
    private val topPad = 6 * dp
    private val bottomPad = 6 * dp
    private val sidePad = 3 * dp
    private val hGap = 6 * dp
    private val vGap get() = 10 * dp * scale.coerceAtMost(1.1f)
    private val radius = pal.radiusDp * dp
    private val font = pal.fontScale

    var scale = 1f
        set(value) { field = value; layoutKeys(); requestLayout(); invalidate() }
    var hapticEnabled = true
    var soundEnabled = false
    var popupEnabled = true
    /** 0: 끔, 1: 왼손, 2: 오른손 */
    var oneHand = 0
        set(value) { field = value; layoutKeys(); invalidate() }

    fun preferredHeight(): Int = (topPad + max(rows.size, 4) * rowH + bottomPad).toInt()

    var rows: List<List<Key>> = emptyList()
        set(value) {
            field = value
            active.clear(); consumed.clear(); altShown.clear()
            layoutKeys(); requestLayout(); invalidate()
        }
    var mode = Mode.EN
        set(value) { field = value; invalidate() }
    var shiftState = 0
        set(value) { field = value; invalidate() }
    var enterAccent = false
        set(value) { field = value; invalidate() }

    private val audio = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val rect = RectF()
    private val flipRect = RectF()
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 1f * dp }
    private val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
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
        setMeasuredDimension(MeasureSpec.getSize(widthMeasureSpec), preferredHeight())
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        layoutKeys()
    }

    private fun areaLeft(): Float = if (oneHand == 2) width * 0.18f else 0f
    private fun areaRight(): Float = if (oneHand == 1) width * 0.82f else width.toFloat()

    private fun layoutKeys() {
        if (width == 0) return
        val l = areaLeft()
        val r = areaRight()
        val avail = r - l - sidePad * 2
        val unit = avail / 10f
        rows.forEachIndexed { ri, row ->
            val total = row.sumOf { it.weight.toDouble() }.toFloat()
            var x = l + sidePad + (avail - total * unit) / 2f
            val y = topPad + ri * rowH
            for (k in row) {
                val w = k.weight * unit
                k.left = x + hGap / 2; k.right = x + w - hGap / 2
                k.top = y + vGap / 2; k.bottom = y + rowH - vGap / 2
                x += w
            }
        }
        when (oneHand) {
            1 -> flipRect.set(r + 4 * dp, topPad + vGap / 2, width - 4 * dp, topPad + rows.size * rowH - vGap / 2)
            2 -> flipRect.set(4 * dp, topPad + vGap / 2, l - 4 * dp, topPad + rows.size * rowH - vGap / 2)
            else -> flipRect.setEmpty()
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
        val pressed = active.values.toSet()
        for (row in rows) for (k in row) {
            if (k.type == KeyType.SPACER) continue
            drawKey(canvas, k, k in pressed)
        }
        if (!flipRect.isEmpty) drawFlip(canvas)
        if (popupEnabled && !spaceDragging) {
            for ((id, k) in active) if (k.type == KeyType.CHAR) drawBubble(canvas, k, altShown.contains(id))
        }
    }

    private fun drawFlip(c: Canvas) {
        drawGlassRect(c, flipRect.left, flipRect.top, flipRect.right, flipRect.bottom, pal.fnTop, pal.fnBottom, radius)
        val cx = flipRect.centerX()
        val cy = flipRect.centerY()
        drawText(c, if (oneHand == 1) "▶" else "◀", cx, cy - 12 * dp, 18f * dp, pal.text, 0f)
        drawText(c, "⤢", cx, cy + 16 * dp, 18f * dp, pal.subText, 0f)
    }

    private fun keyColors(k: Key, isPressed: Boolean): Pair<Int, Int> {
        val shiftOn = k.type == KeyType.SHIFT && shiftState > 0
        return when {
            k.type == KeyType.ENTER && enterAccent -> if (isPressed) Pair(pal.fnTop, pal.fnBottom) else Pair(pal.accent, pal.accent)
            shiftOn -> Pair(pal.activeKey, pal.activeKey)
            k.isFunction -> if (isPressed) Pair(pal.keyTop, pal.keyBottom) else Pair(pal.fnTop, pal.fnBottom)
            else -> if (isPressed) Pair(pal.fnTop, pal.fnBottom) else Pair(pal.keyTop, pal.keyBottom)
        }
    }

    private fun drawGlassRect(c: Canvas, l: Float, t: Float, r: Float, b: Float, topColor: Int, bottomColor: Int, rad: Float) {
        shadowPaint.color = pal.shadow
        c.drawRoundRect(l, t + 1.3f * dp, r, b + 1.3f * dp, rad, rad, shadowPaint)
        fill.shader = LinearGradient(0f, t, 0f, b, topColor, bottomColor, Shader.TileMode.CLAMP)
        c.drawRoundRect(l, t, r, b, rad, rad, fill)
        fill.shader = null
        if (pal.border) {
            stroke.shader = LinearGradient(0f, t, 0f, b, pal.highlight, 0x00FFFFFF, Shader.TileMode.CLAMP)
            val i = stroke.strokeWidth / 2
            c.drawRoundRect(l + i, t + i, r - i, b - i, max(0f, rad - i), max(0f, rad - i), stroke)
            stroke.shader = null
        }
    }

    private fun drawKey(c: Canvas, k: Key, isPressed: Boolean) {
        val (topColor, bottomColor) = keyColors(k, isPressed)
        drawGlassRect(c, k.left, k.top, k.right, k.bottom, topColor, bottomColor, radius)
        if (spaceDragging) return

        val fg = when {
            k.type == KeyType.ENTER && enterAccent && !isPressed -> 0xFFFFFFFF.toInt()
            k.type == KeyType.SHIFT && shiftState > 0 -> pal.activeText
            else -> pal.text
        }
        val kh = k.bottom - k.top
        val ks = (kh / (43 * dp)).coerceIn(0.75f, 1.25f) * font
        when (k.type) {
            KeyType.CHAR -> {
                val label = Layouts.display(k.label, mode, shiftState > 0)
                drawText(c, label, k.cx, k.cy, 22f * dp * ks, fg, if (mode == Mode.EN) -1.5f * dp else 0f)
                k.alt?.let { drawText(c, it, k.right - 7 * dp, k.top + 9 * dp, 10f * dp * font, pal.subText, 0f) }
            }
            KeyType.SHIFT -> drawShift(c, k.cx, k.cy, kh * 0.44f, fg)
            KeyType.DELETE -> drawDelete(c, k.cx, k.cy, kh * 0.44f, fg)
            KeyType.LANG -> drawGlobe(c, k.cx, k.cy, kh * 0.44f, fg)
            else -> drawText(c, k.label, k.cx, k.cy, 15.5f * dp * ks, fg, 0f)
        }
    }

    private fun drawText(c: Canvas, s: String, cx: Float, cy: Float, size: Float, color: Int, dy: Float) {
        textPaint.textSize = size
        textPaint.color = color
        val base = cy - (textPaint.ascent() + textPaint.descent()) / 2 + dy
        c.drawText(s, cx, base, textPaint)
    }

    private fun drawBubble(c: Canvas, k: Key, showAlt: Boolean) {
        val kw = k.right - k.left
        val kh = k.bottom - k.top
        var l = k.left - kw * 0.28f
        var r = k.right + kw * 0.28f
        if (l < 2 * dp) { r += 2 * dp - l; l = 2 * dp }
        if (r > width - 2 * dp) { l -= r - (width - 2 * dp); r = width - 2 * dp }
        val t = max(0f, k.top - kh * 1.25f)
        val neck = k.top + kh * 0.25f
        val br = radius * 1.2f + 2 * dp
        shadowPaint.color = pal.shadow
        c.drawRoundRect(l, t + 2 * dp, r, neck + 2 * dp, br, br, shadowPaint)
        fill.shader = null
        fill.color = if (showAlt) pal.accent else pal.bubble
        c.drawRoundRect(l, t, r, neck, br, br, fill)
        fill.color = pal.bubble
        c.drawRoundRect(k.left, k.top, k.right, k.bottom, radius, radius, fill)
        c.drawRect(k.left, neck - radius, k.right, k.top + kh * 0.5f, fill)
        if (showAlt) {
            fill.color = pal.accent
            c.drawRect(l + br, neck - br, r - br, neck, fill)
        }
        val label = if (showAlt) k.alt.orEmpty() else Layouts.display(k.label, mode, shiftState > 0)
        drawText(c, label, (l + r) / 2, (t + neck) / 2, 32f * dp * font, if (showAlt) 0xFFFFFFFF.toInt() else (if (pal.dark) 0xFFFFFFFF.toInt() else pal.text), 0f)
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
    private val altShown = HashSet<Int>()
    private val timer = Handler(Looper.getMainLooper())
    private var longPress: Runnable? = null
    private var repeat: Runnable? = null
    private var spaceId = -1
    private var spaceDragging = false
    private var downX = 0f
    private var dragX = 0f

    private fun feedback(k: Key) {
        if (hapticEnabled) performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
        if (soundEnabled) {
            val fx = when (k.type) {
                KeyType.DELETE -> AudioManager.FX_KEYPRESS_DELETE
                KeyType.SPACE -> AudioManager.FX_KEYPRESS_SPACEBAR
                KeyType.ENTER -> AudioManager.FX_KEYPRESS_RETURN
                else -> AudioManager.FX_KEYPRESS_STANDARD
            }
            audio.playSoundEffect(fx, -1f)
        }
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
                val x = e.getX(i)
                val y = e.getY(i)
                if (!flipRect.isEmpty && flipRect.contains(x, y)) {
                    if (hapticEnabled) performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                    listener.onOneHandFlip()
                    return true
                }
                val key = hit(x, y) ?: return true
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
                onPress(id, key, x)
                invalidate()
            }
            MotionEvent.ACTION_MOVE -> {
                for (i in 0 until e.pointerCount) {
                    val id = e.getPointerId(i)
                    val k = active[id] ?: continue
                    val x = e.getX(i)
                    if (k.type == KeyType.SPACE) {
                        onSpaceMove(id, x)
                    } else if (k.type == KeyType.CHAR && id !in consumed) {
                        val nk = hit(x, e.getY(i))
                        if (nk != null && nk !== k && nk.type == KeyType.CHAR) {
                            active[id] = nk
                            scheduleAlt(id, nk)
                            invalidate()
                        }
                    }
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> {
                val id = e.getPointerId(e.actionIndex)
                val k = active.remove(id)
                if (k != null) cancelTimers()
                if (k != null && id !in consumed && firesOnUp(k)) listener.onKey(k)
                consumed.remove(id)
                altShown.remove(id)
                if (id == spaceId) { spaceId = -1; spaceDragging = false }
                invalidate()
            }
            MotionEvent.ACTION_CANCEL -> {
                active.clear(); consumed.clear(); altShown.clear(); cancelTimers()
                spaceId = -1; spaceDragging = false
                invalidate()
            }
        }
        return true
    }

    private fun scheduleAlt(id: Int, key: Key) {
        longPress?.let { timer.removeCallbacks(it) }
        val alt = key.alt ?: return
        val r = Runnable {
            if (active[id] === key && id !in consumed) {
                consumed.add(id)
                altShown.add(id)
                if (hapticEnabled) performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                listener.onKeyText(alt)
                invalidate()
            }
        }
        longPress = r
        timer.postDelayed(r, 380)
    }

    private fun onPress(id: Int, key: Key, x: Float) {
        feedback(key)
        when (key.type) {
            KeyType.CHAR -> scheduleAlt(id, key)
            KeyType.DELETE -> {
                listener.onKey(key)
                cancelTimers()
                val r = object : Runnable {
                    override fun run() {
                        if (!active.containsKey(id)) return
                        listener.onKey(key)
                        if (hapticEnabled) performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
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
                val r = Runnable { if (active[id]?.type == KeyType.SPACE) startSpaceDrag(id, dragX) }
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
        if (hapticEnabled) performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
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
