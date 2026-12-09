package com.happy.keyboard

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

class Clip(val text: String, var pinned: Boolean, val time: Long)

/** 클립보드 기록 (고정 항목 + 최근 항목 최대 50개) */
class ClipboardStore(private val ctx: Context) {
    private val prefs = Prefs.of(ctx)

    fun all(): MutableList<Clip> {
        val raw = prefs.getString(Prefs.CLIPS, "[]") ?: "[]"
        val arr = runCatching { JSONArray(raw) }.getOrDefault(JSONArray())
        val out = ArrayList<Clip>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            out.add(Clip(o.optString("t"), o.optBoolean("p"), o.optLong("time")))
        }
        // 고정 항목 먼저, 그다음 최신순
        return out.sortedWith(compareByDescending<Clip> { it.pinned }.thenByDescending { it.time }).toMutableList()
    }

    private fun save(list: List<Clip>) {
        val arr = JSONArray()
        list.forEach { arr.put(JSONObject().put("t", it.text).put("p", it.pinned).put("time", it.time)) }
        prefs.edit().putString(Prefs.CLIPS, arr.toString()).apply()
    }

    fun add(text: String) {
        if (text.isBlank()) return
        val t = if (text.length > 5000) text.take(5000) else text
        val list = all()
        val existing = list.firstOrNull { it.text == t }
        if (existing != null) list.remove(existing)
        list.add(0, Clip(t, existing?.pinned ?: false, System.currentTimeMillis()))
        val pinned = list.filter { it.pinned }
        val normal = list.filter { !it.pinned }.take(50)
        save(pinned + normal)
    }

    fun togglePin(text: String) {
        val list = all()
        list.firstOrNull { it.text == text }?.let { it.pinned = !it.pinned }
        save(list)
    }

    fun delete(text: String) = save(all().filter { it.text != text })

    /** 고정하지 않은 항목만 삭제 */
    fun clearUnpinned() = save(all().filter { it.pinned })

    fun clearAll() = save(emptyList())

    fun count() = all().size
}
