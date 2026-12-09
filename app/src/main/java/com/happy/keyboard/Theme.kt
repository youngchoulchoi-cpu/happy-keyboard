package com.happy.keyboard

import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.BitmapFactory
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
import android.net.Uri
import java.io.File
import java.io.FileOutputStream

class Palette(
    val bgTop: Int, val bgBottom: Int, val glowA: Int, val glowB: Int,
    val keyTop: Int, val keyBottom: Int, val fnTop: Int, val fnBottom: Int,
    val text: Int, val subText: Int, val highlight: Int, val shadow: Int, val bubble: Int,
    val activeKey: Int, val activeText: Int, val accent: Int,
    val radiusDp: Float, val border: Boolean, val fontScale: Float, val dark: Boolean
)

class ThemeSpec(
    val id: String, val label: String,
    val bgTop: Int, val bgBottom: Int, val glowA: Int, val glowB: Int,
    val key: Int, val fn: Int, val text: Int, val accent: Int, val dark: Boolean,
    val keyAlpha: Float, val fnAlpha: Float
)

object Theme {
    const val ACCENT = 0xFF0A84FF.toInt()

    private fun c(v: Long) = v.toInt()

    val THEMES = listOf(
        ThemeSpec("auto", "자동", 0, 0, 0, 0, 0, 0, 0, ACCENT, false, 0f, 0f),
        ThemeSpec("light", "글래스 라이트", c(0xFFEDEFF4), c(0xFFD3D7DF), 0x407AB8FF, 0x38C79BFF,
            c(0xFFFFFFFF), c(0xFFA0A7B4), c(0xFF0E0E10), ACCENT, false, 0.97f, 0.55f),
        ThemeSpec("dark", "글래스 다크", c(0xFF2C2D33), c(0xFF18181C), 0x403A6FD8, 0x386A3FC0,
            c(0xFFFFFFFF), c(0xFFFFFFFF), c(0xFFFFFFFF), ACCENT, true, 0.38f, 0.18f),
        ThemeSpec("ocean", "오션", c(0xFF1E3C72), c(0xFF2A5298), 0x5540C4FF, 0x4000E5D0,
            c(0xFFFFFFFF), c(0xFFFFFFFF), c(0xFFFFFFFF), c(0xFF4FC3F7), true, 0.30f, 0.16f),
        ThemeSpec("sunset", "선셋", c(0xFFFFB199), c(0xFFFF7E9D), 0x66FFE29F, 0x55B06AE2,
            c(0xFFFFFFFF), c(0xFFFFFFFF), c(0xFF3A1C24), c(0xFFFF4F7B), false, 0.62f, 0.32f),
        ThemeSpec("sakura", "벚꽃", c(0xFFFFEAF1), c(0xFFFFC9DB), 0x55FFFFFF, 0x40FF8FB8,
            c(0xFFFFFFFF), c(0xFFF7A8C4), c(0xFF4A2433), c(0xFFFF5C8A), false, 0.9f, 0.55f),
        ThemeSpec("mint", "민트", c(0xFFE3F8F1), c(0xFFB5EADB), 0x5566E8C8, 0x40A0E8FF,
            c(0xFFFFFFFF), c(0xFF8FD3C1), c(0xFF123B33), c(0xFF12B886), false, 0.9f, 0.55f),
        ThemeSpec("lavender", "라벤더", c(0xFFEFE9FF), c(0xFFD3C6FF), 0x55B9A6FF, 0x40FFB0E0,
            c(0xFFFFFFFF), c(0xFFB4A3F0), c(0xFF2A2150), c(0xFF7C5CFF), false, 0.9f, 0.55f),
        ThemeSpec("forest", "포레스트", c(0xFF1F3B2C), c(0xFF0F2018), 0x4054D18C, 0x30C2E86A,
            c(0xFFFFFFFF), c(0xFFFFFFFF), c(0xFFFFFFFF), c(0xFF4ADE80), true, 0.26f, 0.14f),
        ThemeSpec("black", "블랙", c(0xFF000000), c(0xFF000000), 0, 0,
            c(0xFFFFFFFF), c(0xFFFFFFFF), c(0xFFFFFFFF), ACCENT, true, 0.2f, 0.11f)
    )

    fun isSystemDark(ctx: Context) =
        (ctx.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES

    fun spec(ctx: Context, id: String? = null): ThemeSpec {
        val p = Prefs.of(ctx)
        val want = id ?: p.getString(Prefs.THEME, "auto") ?: "auto"
        val s = THEMES.firstOrNull { it.id == want } ?: THEMES[0]
        if (s.id != "auto") return s
        return if (isSystemDark(ctx)) THEMES[2] else THEMES[1]
    }

    private fun withAlpha(color: Int, a: Float): Int {
        val alpha = (a.coerceIn(0f, 1f) * 255).toInt()
        return (alpha shl 24) or (color and 0x00FFFFFF)
    }

    fun palette(ctx: Context, themeId: String? = null): Palette {
        val p = Prefs.of(ctx)
        val s = spec(ctx, themeId)
        val userAlpha = p.getFloat(Prefs.KEY_ALPHA, 1f)
        val ka = s.keyAlpha * userAlpha
        val fa = s.fnAlpha * userAlpha
        return Palette(
            bgTop = s.bgTop, bgBottom = s.bgBottom, glowA = s.glowA, glowB = s.glowB,
            keyTop = withAlpha(s.key, ka), keyBottom = withAlpha(s.key, ka * 0.88f),
            fnTop = withAlpha(s.fn, fa), fnBottom = withAlpha(s.fn, fa * 0.88f),
            text = s.text,
            subText = withAlpha(s.text, 0.62f),
            highlight = if (s.dark) 0x80FFFFFF.toInt() else 0xE6FFFFFF.toInt(),
            shadow = if (s.dark) 0x66000000 else 0x30000000,
            bubble = if (s.dark) c(0xFF64646C) else c(0xFFFFFFFF),
            activeKey = c(0xFFF7F7FA), activeText = c(0xFF0E0E10), accent = s.accent,
            radiusDp = p.getFloat(Prefs.KEY_RADIUS, 11f),
            border = p.getBoolean(Prefs.KEY_BORDER, true),
            fontScale = p.getFloat(Prefs.FONT_SCALE, 1f),
            dark = s.dark
        )
    }

    /** 툴바·패널 버튼용 유리 알약 배경 */
    fun pill(ctx: Context, active: Boolean = false, accent: Boolean = false, pal: Palette = palette(ctx)): GradientDrawable {
        val d = ctx.resources.displayMetrics.density
        return GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            when {
                accent -> intArrayOf(pal.accent, pal.accent)
                active -> intArrayOf(pal.keyTop, pal.keyBottom)
                else -> intArrayOf(pal.fnTop, pal.fnBottom)
            }
        ).apply {
            cornerRadius = minOf(pal.radiusDp + 3, 22f) * d
            if (pal.border) setStroke(maxOf(1, d.toInt()), pal.highlight)
        }
    }

    // ---------- 배경 사진 ----------

    fun bgFile(ctx: Context) = File(ctx.filesDir, "keyboard_bg.jpg")

    /** 사진을 작게 줄였다가 키워서 유리처럼 흐리게 만든 뒤 저장 */
    fun saveBackground(ctx: Context, uri: Uri): Boolean = runCatching {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        var sample = 1
        while (bounds.outWidth / sample > 1400) sample *= 2
        val src = ctx.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
        } ?: return false
        val w = 1080
        val h = (w * 0.75f).toInt()
        // 가운데 잘라내기
        val scale = maxOf(w / src.width.toFloat(), h / src.height.toFloat())
        val sw = (w / scale).toInt().coerceAtMost(src.width)
        val sh = (h / scale).toInt().coerceAtMost(src.height)
        val cropped = Bitmap.createBitmap(src, (src.width - sw) / 2, (src.height - sh) / 2, sw, sh)
        val tiny = Bitmap.createScaledBitmap(cropped, w / 18, h / 18, true)
        val blurred = Bitmap.createScaledBitmap(Bitmap.createScaledBitmap(tiny, w / 6, h / 6, true), w, h, true)
        FileOutputStream(bgFile(ctx)).use { blurred.compress(Bitmap.CompressFormat.JPEG, 88, it) }
        true
    }.getOrDefault(false)

    fun loadBackground(ctx: Context): Bitmap? {
        if (!Prefs.of(ctx).getBoolean(Prefs.BG_IMAGE, false)) return null
        val f = bgFile(ctx)
        return if (f.exists()) BitmapFactory.decodeFile(f.absolutePath) else null
    }
}

/** 키보드 전체 배경: 그라데이션(또는 흐린 사진) + 은은한 색 번짐 + 상단 하이라이트 */
class GlassBackground(private val pal: Palette, private val dp: Float, private val image: Bitmap? = null, dim: Float = 0.25f) : Drawable() {
    private val bg = Paint()
    private val glowA = Paint(Paint.ANTI_ALIAS_FLAG)
    private val glowB = Paint(Paint.ANTI_ALIAS_FLAG)
    private val line = Paint().apply { color = pal.highlight }
    private val imgPaint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val dimPaint = Paint().apply {
        val a = (dim.coerceIn(0f, 0.8f) * 255).toInt()
        color = (a shl 24) or (if (pal.dark) 0x000000 else 0xFFFFFF)
    }
    private val src = Rect()

    override fun onBoundsChange(b: Rect) {
        val w = b.width().toFloat().coerceAtLeast(1f)
        val h = b.height().toFloat().coerceAtLeast(1f)
        bg.shader = LinearGradient(0f, 0f, 0f, h, pal.bgTop, pal.bgBottom, Shader.TileMode.CLAMP)
        if (pal.glowA != 0) glowA.shader = RadialGradient(w * 0.15f, 0f, w * 0.6f, pal.glowA, 0, Shader.TileMode.CLAMP)
        if (pal.glowB != 0) glowB.shader = RadialGradient(w * 0.9f, h, w * 0.65f, pal.glowB, 0, Shader.TileMode.CLAMP)
        image?.let { img ->
            // 가운데 기준으로 영역 비율에 맞게 자르기
            val ratio = w / h
            var sw = img.width
            var sh = (img.width / ratio).toInt()
            if (sh > img.height) { sh = img.height; sw = (img.height * ratio).toInt() }
            val l = (img.width - sw) / 2
            val t = (img.height - sh) / 2
            src.set(l, t, l + sw, t + sh)
        }
    }

    override fun draw(canvas: Canvas) {
        val b = bounds
        if (image != null) {
            canvas.drawBitmap(image, src, b, imgPaint)
            canvas.drawRect(b, dimPaint)
        } else {
            canvas.drawRect(b, bg)
            if (pal.glowA != 0) canvas.drawRect(b, glowA)
            if (pal.glowB != 0) canvas.drawRect(b, glowB)
        }
        canvas.drawRect(b.left.toFloat(), b.top.toFloat(), b.right.toFloat(), b.top + 0.8f * dp, line)
    }

    override fun setAlpha(alpha: Int) {}
    override fun setColorFilter(colorFilter: ColorFilter?) {}
    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.OPAQUE
}
