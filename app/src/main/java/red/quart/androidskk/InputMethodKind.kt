package red.quart.androidskk

/** 切り替えられる入力方式。並び順がキーで切り替える順番になる。 */
enum class InputMethodKind(private val language: String) {
    SKK("ja"),
    CANGJIE("zh"),
    ARABIC("ar");

    fun next(): InputMethodKind = entries[(ordinal + 1) % entries.size]

    companion object {
        fun fromLanguageTag(tag: String): InputMethodKind? =
            entries.firstOrNull { it.language == tag.substringBefore('-') }
    }
}
