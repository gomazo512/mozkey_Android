package org.mozkey.inputmethod.keyboard

/**
 * The symbol picker's bundled data (the !?# key of the left-number split
 * layout, like Gboard's symbol selection): no download, no dependency,
 * no network. Categories follow Gboard's grouping; every symbol appears
 * in exactly one category.
 */
object SymbolData {

    /** One category of the picker. [items] are committed as-is when tapped. */
    class Category(val id: String, val label: String, val items: List<String>)

    /** The recent category's id; its items come from the settings. */
    const val RECENT_ID = "recent"

    private fun symbols(text: String): List<String> = text.trim().split(' ')

    val categories: List<Category> = listOf(
        Category(
            "general", "一般",
            symbols(
                "! ? # @ % & * + = < > / \\ | ^ ~ ` $ _ " +
                    "。 、 ・ ： ； ？ ！ … ‥ 〜 ー ／ ＼ ｜ ＠ ＃ ＄ ％ ＆ ＊ ＋ ＝ ＜ ＞ " +
                    "¥ € £ ¢ ₩ © ® ™ § ¶ † ‡ ※ ′ ″"
            ),
        ),
        Category(
            "brackets", "括弧",
            symbols(
                "( ) [ ] { } 「 」 『 』 【 】 〔 〕 〈 〉 《 》 « » ‹ › " +
                    "（ ） ［ ］ ｛ ｝ ｟ ｠ 〖 〗"
            ),
        ),
        Category(
            "arrows", "矢印",
            symbols(
                "← ↑ → ↓ ↔ ↕ ↖ ↗ ↘ ↙ ⇐ ⇒ ⇑ ⇓ ⇔ ⇕ ➔ ➜ ➤ ⬅ ⬆ ⬇ ↩ ↪ ⤴ ⤵ ⟵ ⟶ ⟷"
            ),
        ),
        Category(
            "math", "数学",
            symbols(
                "± × ÷ ≠ ≒ ≦ ≧ √ ∛ π ∞ ∑ ∏ ∫ ∂ ∇ ∆ ∈ ∉ ⊂ ⊃ ⊆ ⊇ ∪ ∩ ∅ " +
                    "∀ ∃ ∴ ∵ ∝ ∠ ⊥ ∥ ° ½ ¼ ¾ ⅓ ⅔ ¹ ² ³ ⁿ"
            ),
        ),
        Category(
            "numbers", "数字",
            symbols(
                "① ② ③ ④ ⑤ ⑥ ⑦ ⑧ ⑨ ⑩ ⑪ ⑫ ⑬ ⑭ ⑮ ⑯ ⑰ ⑱ ⑲ ⑳ ⓪ " +
                    "０ １ ２ ３ ４ ５ ６ ７ ８ ９ Ⅰ Ⅱ Ⅲ Ⅳ Ⅴ Ⅵ Ⅶ Ⅷ Ⅸ Ⅹ ⅰ ⅱ ⅲ ⅳ ⅴ"
            ),
        ),
        Category(
            "shapes", "図形",
            symbols(
                "○ ● ◎ ◉ ◐ ◑ ◒ ◓ □ ■ ▢ ▣ △ ▲ ▽ ▼ ◁ ◀ ▷ ▶ ◇ ◆ ◈ " +
                    "☆ ★ ✩ ✪ ✫ ✬ ✭ ✮ ✯ ♠ ♣ ♥ ♦ ♤ ♧ ♡ ♢ ♪ ♫ ♬ ♩ ✓ ✔ ✗ ✘ ✕ ✖"
            ),
        ),
    )
}
