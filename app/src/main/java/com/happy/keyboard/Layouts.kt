package com.happy.keyboard

enum class KeyType { CHAR, SHIFT, DELETE, NUM, SYM, ALPHA, LANG, SPACE, ENTER, SPACER }

enum class Mode { EN, KO, NUM, SYM }

class Key(val type: KeyType, val label: String = "", val weight: Float = 1f) {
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

    fun display(label: String, mode: Mode, shift: Boolean): String = when {
        mode == Mode.EN && shift -> label.uppercase()
        mode == Mode.KO && shift -> KO_SHIFT[label[0]]?.toString() ?: label
        else -> label
    }

    private fun chars(s: String, w: Float = 1f) = s.map { Key(KeyType.CHAR, it.toString(), w) }
    private fun spacer(w: Float) = Key(KeyType.SPACER, weight = w)
    private fun row3(left: Key, middle: List<Key>) =
        listOf(left, spacer(0.15f)) + middle + listOf(spacer(0.15f), Key(KeyType.DELETE, weight = 1.35f))

    fun build(mode: Mode, alpha: Mode, enterLabel: String): List<List<Key>> {
        val ko = alpha == Mode.KO
        val letters = mode == Mode.EN || mode == Mode.KO
        val bottom = listOf(
            if (letters) Key(KeyType.NUM, "123", 1.25f)
            else Key(KeyType.ALPHA, if (ko) "가나다" else "ABC", 1.25f),
            Key(KeyType.LANG, weight = 1.25f),
            Key(KeyType.SPACE, if (ko) "스페이스" else "space", 5f),
            Key(KeyType.ENTER, enterLabel, 2.5f)
        )
        return when (mode) {
            Mode.EN -> listOf(
                chars("qwertyuiop"),
                listOf(spacer(0.5f)) + chars("asdfghjkl") + spacer(0.5f),
                row3(Key(KeyType.SHIFT, weight = 1.35f), chars("zxcvbnm")),
                bottom
            )
            Mode.KO -> listOf(
                chars("ㅂㅈㄷㄱㅅㅛㅕㅑㅐㅔ"),
                listOf(spacer(0.5f)) + chars("ㅁㄴㅇㄹㅎㅗㅓㅏㅣ") + spacer(0.5f),
                row3(Key(KeyType.SHIFT, weight = 1.35f), chars("ㅋㅌㅊㅍㅠㅜㅡ")),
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
