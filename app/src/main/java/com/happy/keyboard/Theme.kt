package com.happy.keyboard

import android.content.Context
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.Shader
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable

class Palette(
    val bgTop: Int, val bgBottom: Int, val glowA: Int, val glowB: Int,
    val keyTop: Int, val keyBottom: Int, val fnTop: Int, val fnBottom: Int,
    val text: Int, val subText: Int, val highlight: Int, val shadow: Int, val bubble: Int,
    val activeKey: Int, val activeText: Int
)

object Theme {
    const val ACCENT = 0xFF0A84FF.toInt()

    private val LIGHT = Palette(
        bgTop = 0xFFEDEFF4.toInt(), bgBottom = 0xFFD3D7DF.toInt(),
        glowA = 0x407AB8FF, glowB = 0x38C79BFF,
        keyTop = 0xF7FFFFFF.toInt(), keyBottom = 0xE0FFFFFF.toInt(),
        fnTop = 0x8CAEB4C0.toInt(), fnBottom = 0x80A0A7B4.toInt(),
        text = 0xFF0E0E10.toInt(), subText = 0xFF6B6F7A.toInt(),
        highlight = 0xE6FFFFFF.toInt(), shadow = 0x30000000,
        bubble = 0xFFFFFFFF.toInt(), activeKey = 0xFFFFFFFF.toInt(), activeText = 0xFF0E0E10.toInt()
    )

    private val DARK = Palette(
        bgTop = 0xFF2C2D33.toInt(), bgBottom = 0xFF18181C.toInt(),
        glowA = 0x403A6FD8, glowB = 0x386A3FC0,
        keyTop = 0x66FFFFFF, keyBottom = 0x47FFFFFF,
        fnTop = 0x33FFFFFF, fnBottom = 0x24FFFFFF,
        text = 0xFFFFFFFF.toInt(), subText = 0xFFA5A8B2.toInt(),
        highlight = 0x80FFFFFF.toInt(), shadow = 0x66000000,
        bubble = 0xFF64646C.toInt(), activeKey = 0xFFF2F2F5.toInt(), activeText = 0xFF0E0E10.toInt()
    )

    fun isDark(ctx: Context) =
        (ctx.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES

    fun palette(ctx: Context) = if (isDark(ctx)) DARK else LIGHT

    /** 툴바·패널 버튼용 유리 알약 배경 */
    fun pill(ctx: Context, active: Boolean = false, accent: Boolean = false): GradientDrawable {
        val p = palette(ctx)
        val d = ctx.resources.displayMetrics.density
        return GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            when {
                accent -> intArrayOf(ACCENT, ACCENT)
                active -> intArrayOf(p.keyTop, p.keyBottom)
                else -> intArrayOf(p.fnTop, p.fnBottom)
            }
        ).apply {
            cornerRadius = 14 * d
            setStroke(maxOf(1, d.toInt()), p.highlight)
        }
    }
}

/** 키보드 전체 배경: 그라데이션 + 은은한 색 번짐 + 상단 하이라이트 */
class GlassBackground(private val pal: Palette, private val dp: Float) : Drawable() {
    private val bg = Paint()
    private val glowA = Paint(Paint.ANTI_ALIAS_FLAG)
    private val glowB = Paint(Paint.ANTI_ALIAS_FLAG)
    private val line = Paint().apply { color = pal.highlight }

    override fun onBoundsChange(b: Rect) {
        val w = b.width().toFloat().coerceAtLeast(1f)
        val h = b.height().toFloat().coerceAtLeast(1f)
        bg.shader = LinearGradient(0f, 0f, 0f, h, pal.bgTop, pal.bgBottom, Shader.TileMode.CLAMP)
        glowA.shader = RadialGradient(w * 0.15f, 0f, w * 0.6f, pal.glowA, 0, Shader.TileMode.CLAMP)
        glowB.shader = RadialGradient(w * 0.9f, h, w * 0.65f, pal.glowB, 0, Shader.TileMode.CLAMP)
    }

    override fun draw(canvas: Canvas) {
        val b = bounds
        val l = b.left.toFloat(); val t = b.top.toFloat(); val r = b.right.toFloat(); val btm = b.bottom.toFloat()
        canvas.drawRect(l, t, r, btm, bg)
        canvas.drawRect(l, t, r, btm, glowA)
        canvas.drawRect(l, t, r, btm, glowB)
        canvas.drawRect(l, t, r, t + 0.8f * dp, line)
    }

    override fun setAlpha(alpha: Int) {}
    override fun setColorFilter(colorFilter: ColorFilter?) {}
    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.OPAQUE
}
