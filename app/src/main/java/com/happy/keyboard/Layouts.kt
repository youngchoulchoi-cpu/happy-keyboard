package com.happy.keyboard

enum class KeyType { CHAR, SHIFT, DELETE, NUM, SYM, ALPHA, LANG, SPACE, ENTER, SPACER }

enum class Mode { EN, KO, NUM, SYM }

class Key(val type: KeyType, val label: String = "", val weight: Float = 1f, val alt: String? = null) {
    var left = 0f
    var top = 0f
    var right = 0f
    var bottom = 0f
    val cx get() = (left + right) / 2f
    val cy get() = (top + bottom) / 2f
    val isFunction get() = type != KeyType.CHAR && type != KeyType.SPACE && type != KeyType.SPACER
}

object Layouts {
    private val KO_SHIFT = mapOf(
        'ㅂ' to 'ㅃ', 'ㅈ' to 'ㅉ', 'ㄷ' to 'ㄸ', 'ㄱ' to 'ㄲ', 'ㅅ' to 'ㅆ', 'ㅐ' to 'ㅒ', 'ㅔ' to 'ㅖ'
    )

    // 길게 누르면 입력되는 기호 (삼성 키보드처럼 줄 위치 기준)
    private const val ALT1 = "1234567890"
    private const val ALT2 = "@#$%^&*()"
    private const val ALT3 = "-_\"':;!"

    fun display(label: String, mode: Mode, shift: Boolean): String = when {
        mode == Mode.EN && shift -> label.uppercase()
        mode == Mode.KO && shift -> KO_SHIFT[label[0]]?.toString() ?: label
        else -> label
    }

    private fun chars(s: String, w: Float = 1f, alts: String? = null) =
        s.mapIndexed { i, ch -> Key(KeyType.CHAR, ch.toString(), w, alts?.getOrNull(i)?.toString()) }

    private fun spacer(w: Float) = Key(KeyType.SPACER, weight = w)
    private fun row3(left: Key, middle: List<Key>) =
        listOf(left, spacer(0.15f)) + middle + listOf(spacer(0.15f), Key(KeyType.DELETE, weight = 1.35f))

    fun build(mode: Mode, alpha: Mode, enterLabel: String, numberRow: Boolean, longPress: Boolean): List<List<Key>> {
        val ko = alpha == Mode.KO
        val letters = mode == Mode.EN || mode == Mode.KO
        val bottom = listOf(
            if (letters) Key(KeyType.NUM, "!#1", 1.25f)
            else Key(KeyType.ALPHA, if (ko) "가나다" else "ABC", 1.25f),
            Key(KeyType.LANG, weight = 1.25f),
            Key(KeyType.SPACE, if (ko) "스페이스" else "space", 5f),
            Key(KeyType.ENTER, enterLabel, 2.5f)
        )
        // 숫자 줄이 있으면 윗줄의 길게 누르기는 기호로
        val a1 = if (!longPress) null else if (numberRow) "~`|•√π÷×¶∆" else ALT1
        val a2 = if (longPress) ALT2 else null
        val a3 = if (longPress) ALT3 else null
        val numRow = if (numberRow && letters) listOf(chars("1234567890", alts = if (longPress) "!@#$%^&*()" else null)) else emptyList()
        return numRow + when (mode) {
            Mode.EN -> listOf(
                chars("qwertyuiop", alts = a1),
                listOf(spacer(0.5f)) + chars("asdfghjkl", alts = a2) + spacer(0.5f),
                row3(Key(KeyType.SHIFT, weight = 1.35f), chars("zxcvbnm", alts = a3)),
                bottom
            )
            Mode.KO -> listOf(
                chars("ㅂㅈㄷㄱㅅㅛㅕㅑㅐㅔ", alts = a1),
                listOf(spacer(0.5f)) + chars("ㅁㄴㅇㄹㅎㅗㅓㅏㅣ", alts = a2) + spacer(0.5f),
                row3(Key(KeyType.SHIFT, weight = 1.35f), chars("ㅋㅌㅊㅍㅠㅜㅡ", alts = a3)),
                bottom
            )
            Mode.NUM -> listOf(
                chars("1234567890"),
                chars("-/:;()" + (if (ko) "₩" else "$") + "&@\""),
                row3(Key(KeyType.SYM, "#+=", 1.35f), chars(".,?!'", 1.4f)),
                bottom
            )
            Mode.SYM -> listOf(
                chars("[]{}#%^*+="),
                chars("_\\|~<>" + (if (ko) "$" else "₩") + "€£·"),
                row3(Key(KeyType.NUM, "123", 1.35f), chars(".,?!'", 1.4f)),
                bottom
            )
        }
    }
}
