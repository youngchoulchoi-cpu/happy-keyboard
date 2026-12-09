package com.happy.keyboard

/** 두벌식 한글 오토마타 */
class HangulComposer {

    companion object {
        private const val CHO = "ㄱㄲㄴㄷㄸㄹㅁㅂㅃㅅㅆㅇㅈㅉㅊㅋㅌㅍㅎ"
        private const val JUNG = "ㅏㅐㅑㅒㅓㅔㅕㅖㅗㅘㅙㅚㅛㅜㅝㅞㅟㅠㅡㅢㅣ"
        private const val JONG = " ㄱㄲㄳㄴㄵㄶㄷㄹㄺㄻㄼㄽㄾㄿㅀㅁㅂㅄㅅㅆㅇㅈㅊㅋㅌㅍㅎ"

        private val VOWEL_PAIR = mapOf(
            "ㅗㅏ" to 'ㅘ', "ㅗㅐ" to 'ㅙ', "ㅗㅣ" to 'ㅚ',
            "ㅜㅓ" to 'ㅝ', "ㅜㅔ" to 'ㅞ', "ㅜㅣ" to 'ㅟ', "ㅡㅣ" to 'ㅢ'
        )
        private val JONG_PAIR = mapOf(
            "ㄱㅅ" to 'ㄳ', "ㄴㅈ" to 'ㄵ', "ㄴㅎ" to 'ㄶ', "ㄹㄱ" to 'ㄺ', "ㄹㅁ" to 'ㄻ',
            "ㄹㅂ" to 'ㄼ', "ㄹㅅ" to 'ㄽ', "ㄹㅌ" to 'ㄾ', "ㄹㅍ" to 'ㄿ', "ㄹㅎ" to 'ㅀ', "ㅂㅅ" to 'ㅄ'
        )
        private val VOWEL_SPLIT = VOWEL_PAIR.entries.associate { it.value to it.key }
        private val JONG_SPLIT = JONG_PAIR.entries.associate { it.value to it.key }

        fun isConsonant(c: Char) = CHO.indexOf(c) >= 0
        fun isVowel(c: Char) = JUNG.indexOf(c) >= 0
        fun isJamo(c: Char) = isConsonant(c) || isVowel(c)
    }

    private var cho: Char? = null
    private var jung: Char? = null
    private var jong: Char? = null

    val isComposing: Boolean get() = cho != null || jung != null

    fun reset() {
        cho = null; jung = null; jong = null
    }

    fun composing(): String {
        val c = cho
        val v = jung
        return when {
            c != null && v != null -> {
                val jongIdx = jong?.let { JONG.indexOf(it) } ?: 0
                val code = 0xAC00 + (CHO.indexOf(c) * 21 + JUNG.indexOf(v)) * 28 + jongIdx
                code.toChar().toString()
            }
            c != null -> c.toString()
            v != null -> v.toString()
            else -> ""
        }
    }

    /** 자모 입력. 완성되어 확정할 글자를 반환 (조합 중인 글자는 composing()) */
    fun feed(ch: Char): String = if (isConsonant(ch)) feedConsonant(ch) else feedVowel(ch)

    private fun startNew(c: Char?, v: Char?): String {
        val done = composing()
        cho = c; jung = v; jong = null
        return done
    }

    private fun feedConsonant(c: Char): String {
        val curCho = cho
        val curJung = jung
        val curJong = jong
        if (curJung == null || curCho == null) return startNew(c, null)
        if (curJong == null) {
            return if (JONG.indexOf(c) > 0) { jong = c; "" } else startNew(c, null)
        }
        val pair = JONG_PAIR["$curJong$c"]
        return if (pair != null) { jong = pair; "" } else startNew(c, null)
    }

    private fun feedVowel(v: Char): String {
        val curCho = cho
        val curJung = jung
        val curJong = jong
        if (curJung == null) {
            return if (curCho != null) { jung = v; "" } else startNew(null, v)
        }
        if (curJong == null) {
            val pair = VOWEL_PAIR["$curJung$v"]
            return if (pair != null) { jung = pair; "" } else startNew(null, v)
        }
        // 받침을 다음 글자의 초성으로 이동 (예: 갑 + ㅏ → 가바, 값 + ㅏ → 갑사)
        val split = JONG_SPLIT[curJong]
        val moved: Char
        if (split != null) {
            jong = split[0]; moved = split[1]
        } else {
            jong = null; moved = curJong
        }
        return startNew(moved, v)
    }

    /** 조합 중이면 한 단계 지우고 true, 조합 중이 아니면 false */
    fun backspace(): Boolean {
        val curJong = jong
        val curJung = jung
        when {
            curJong != null -> jong = JONG_SPLIT[curJong]?.get(0)
            curJung != null -> jung = VOWEL_SPLIT[curJung]?.get(0)
            cho != null -> cho = null
            else -> return false
        }
        return true
    }
}
