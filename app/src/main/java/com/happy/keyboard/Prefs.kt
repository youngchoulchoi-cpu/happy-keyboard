package com.happy.keyboard

import android.content.Context
import android.content.SharedPreferences

object Prefs {
    const val VERSION = "settings_version"

    // 꾸미기
    const val THEME = "theme"
    const val BG_IMAGE = "bg_image"
    const val BG_DIM = "bg_dim"
    const val KEY_ALPHA = "key_alpha"
    const val KEY_RADIUS = "key_radius"
    const val KEY_BORDER = "key_border"
    const val FONT_SCALE = "font_scale"

    // 키보드
    const val SCALE = "scale"
    const val ONE_HAND = "one_hand" // off / left / right
    const val NUMBER_ROW = "number_row"
    const val LONG_PRESS = "long_press_symbols"
    const val KEY_POPUP = "key_popup"
    const val SOUND = "sound"
    const val HAPTIC = "haptic"
    const val AUTO_CAP = "auto_cap"
    const val DOUBLE_SPACE = "double_space_period"
    const val TOOLBAR = "toolbar_items"

    // AI
    const val AI_ENGINE = "ai_engine" // device / api
    const val AI_PROVIDER = "ai_provider"
    const val AI_KEY = "ai_key"
    const val AI_MODEL = "ai_model"

    // 기타
    const val RECENT = "recent_emoji"
    const val ALPHA = "alpha"
    const val CLIPS = "clipboard_history"

    const val MIN_SCALE = 0.75f
    const val MAX_SCALE = 1.35f

    const val ENGINE_DEVICE = "device"
    const val ENGINE_API = "api"

    val DEFAULT_TOOLBAR = listOf(Tool.EMOJI, Tool.AI, Tool.CLIPBOARD, Tool.EDIT, Tool.RESIZE, Tool.SETTINGS)

    fun of(ctx: Context): SharedPreferences = ctx.getSharedPreferences("happy_keyboard", Context.MODE_PRIVATE)

    /** 설정 변경 + 키보드가 새로 그리도록 버전 증가 */
    fun edit(ctx: Context, block: SharedPreferences.Editor.() -> Unit) {
        val p = of(ctx)
        p.edit().apply(block).putInt(VERSION, p.getInt(VERSION, 0) + 1).apply()
    }

    fun model(p: SharedPreferences): String {
        val provider = p.getString(AI_PROVIDER, AiClient.GEMINI) ?: AiClient.GEMINI
        val m = p.getString(AI_MODEL, "")?.trim().orEmpty()
        return m.ifEmpty { if (provider == AiClient.GEMINI) AiClient.DEFAULT_GEMINI_MODEL else AiClient.DEFAULT_CLAUDE_MODEL }
    }

    fun toolbar(p: SharedPreferences): List<Tool> {
        val raw = p.getString(TOOLBAR, null) ?: return DEFAULT_TOOLBAR
        if (raw.isEmpty()) return emptyList()
        return raw.split(",").mapNotNull { name -> Tool.entries.firstOrNull { it.name == name && it.configurable } }
    }

    fun setToolbar(ctx: Context, tools: List<Tool>) = edit(ctx) { putString(TOOLBAR, tools.joinToString(",") { it.name }) }
}
