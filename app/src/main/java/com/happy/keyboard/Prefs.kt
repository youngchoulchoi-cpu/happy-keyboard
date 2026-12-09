package com.happy.keyboard

import android.content.Context
import android.content.SharedPreferences

object Prefs {
    const val SCALE = "scale"
    const val HAPTIC = "haptic"
    const val AI_PROVIDER = "ai_provider"
    const val AI_KEY = "ai_key"
    const val AI_MODEL = "ai_model"
    const val RECENT = "recent_emoji"
    const val ALPHA = "alpha"

    const val MIN_SCALE = 0.75f
    const val MAX_SCALE = 1.35f

    fun of(ctx: Context): SharedPreferences = ctx.getSharedPreferences("happy_keyboard", Context.MODE_PRIVATE)

    fun model(p: SharedPreferences): String {
        val provider = p.getString(AI_PROVIDER, AiClient.GEMINI) ?: AiClient.GEMINI
        val m = p.getString(AI_MODEL, "")?.trim().orEmpty()
        return m.ifEmpty { if (provider == AiClient.GEMINI) AiClient.DEFAULT_GEMINI_MODEL else AiClient.DEFAULT_CLAUDE_MODEL }
    }
}
