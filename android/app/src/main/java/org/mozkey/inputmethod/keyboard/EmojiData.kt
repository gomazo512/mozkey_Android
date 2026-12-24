package org.mozkey.inputmethod.keyboard

/**
 * The emoji picker's bundled data: no download, no dependency, no network.
 * The glyphs themselves come from the device's emoji font, so they look
 * like Gboard's. GIFs, stickers, emoji mixes, search and skin-tone
 * variants are deliberately not here (they need a server or a name index).
 */
object EmojiData {

    /** One tab of the picker. [items] are committed as-is when tapped. */
    class Category(val id: String, val label: String, val items: List<String>)

    /** The recent tab's id; its items come from the settings, not from here. */
    const val RECENT_ID = "recent"

    /** The kaomoji tab's id: text faces, drawn smaller and in fewer columns. */
    const val KAOMOJI_ID = "kaomoji"

    private fun emojis(text: String): List<String> = text.trim().split(' ')

    val categories: List<Category> = listOf(
        Category(
            "faces", "顔",
            emojis(
                "😀 😃 😄 😁 😆 😅 🤣 😂 🙂 🙃 🫠 😉 😊 😇 🥰 😍 🤩 😘 😗 ☺️ 😚 😙 " +
                    "🥲 😋 😛 😜 🤪 😝 🤑 🤗 🤭 🫢 🫣 🤫 🤔 🫡 🤐 🤨 😐 😑 😶 🫥 😏 " +
                    "😒 🙄 😬 🤥 🫨 😌 😔 😪 🤤 😴 😷 🤒 🤕 🤢 🤮 🤧 🥵 🥶 🥴 😵 🤯 " +
                    "🤠 🥳 🥸 😎 🤓 🧐 😕 🫤 😟 🙁 ☹️ 😮 😯 😲 😳 🥺 🥹 😦 😧 😨 😰 " +
                    "😥 😢 😭 😱 😖 😣 😞 😓 😩 😫 🥱 😤 😡 😠 🤬 😈 👿 💀 ☠️ 💩 🤡 " +
                    "👹 👺 👻 👽 👾 🤖 😺 😸 😹 😻 😼 😽 🙀 😿 😾 " +
                    "❤️ 🧡 💛 💚 💙 💜 🖤 🤍 🤎 💔 ❣️ 💕 💞 💓 💗 💖 💘 💝 💟"
            ),
        ),
        Category(
            "people", "人",
            emojis(
                "👋 🤚 🖐️ ✋ 🖖 🫱 🫲 🫳 🫴 👌 🤌 🤏 ✌️ 🤞 🫰 🤟 🤘 🤙 👈 👉 👆 " +
                    "🖕 👇 ☝️ 🫵 👍 👎 ✊ 👊 🤛 🤜 👏 🙌 🫶 👐 🤲 🤝 🙏 ✍️ 💅 🤳 💪 " +
                    "🦾 🦿 🦵 🦶 👂 🦻 👃 🧠 🫀 🫁 🦷 🦴 👀 👁️ 👅 👄 🫦 👶 🧒 👦 " +
                    "👧 🧑 👱 👨 🧔 👩 🧓 👴 👵 🙍 🙎 🙅 🙆 💁 🙋 🧏 🙇 🤦 🤷 👮 " +
                    "🕵️ 💂 🥷 👷 🫅 🤴 👸 👳 👲 🧕 🤵 👰 🤰 🫄 🤱 👼 🎅 🤶 🦸 🦹 " +
                    "🧙 🧚 🧛 🧜 🧝 🧞 🧟 🧌 💆 💇 🚶 🧍 🧎 🏃 💃 🕺 🕴️ 👯 🧖 " +
                    "🧗 🤺 🏇 ⛷️ 🏂 🏌️ 🏄 🚣 🏊 ⛹️ 🏋️ 🚴 🚵 🤸 🤼 🤽 🤾 🤹 🧘 " +
                    "🛀 🛌 👭 👫 👬 💏 💑 👪 🗣️ 👤 👥 🫂 👣"
            ),
        ),
        Category(
            "nature", "動物",
            emojis(
                "🐶 🐱 🐭 🐹 🐰 🦊 🐻 🐼 🐨 🐯 🦁 🐮 🐷 🐽 🐸 🐵 🙈 🙉 🙊 🐒 " +
                    "🐔 🐧 🐦 🐤 🐣 🐥 🦆 🦅 🦉 🦇 🐺 🐗 🐴 🦄 🐝 🪱 🐛 🦋 🐌 " +
                    "🐞 🐜 🪰 🪲 🪳 🦟 🦗 🕷️ 🕸️ 🦂 🐢 🐍 🦎 🦖 🦕 🐙 🦑 🦐 🦞 " +
                    "🦀 🪸 🐡 🐠 🐟 🐬 🐳 🐋 🦈 🦭 🐊 🐅 🐆 🦓 🦍 🦧 🦣 🐘 🦛 " +
                    "🦏 🐪 🐫 🦒 🦘 🦬 🐃 🐂 🐄 🐎 🐖 🐏 🐑 🦙 🐐 🦌 🐕 🐩 🦮 " +
                    "🐈 🪶 🐓 🦃 🦤 🦚 🦜 🦢 🦩 🕊️ 🐇 🦝 🦨 🦡 🦫 🦦 🦥 🐁 🐀 " +
                    "🐿️ 🦔 🌵 🎄 🌲 🌳 🌴 🪵 🌱 🌿 ☘️ 🍀 🎍 🪴 🎋 🍃 🍂 🍁 🍄 " +
                    "🐚 🪨 🌾 💐 🌷 🌹 🥀 🌺 🌸 🌼 🌻 🌞 🌝 🌛 🌜 🌚 🌕 🌖 🌗 🌘 " +
                    "🌑 🌒 🌓 🌔 🌙 🌎 🌍 🌏 🪐 💫 ⭐ 🌟 ✨ ⚡ ☄️ 💥 🔥 🌪️ 🌈 ☀️ " +
                    "🌤️ ⛅ 🌥️ ☁️ 🌦️ 🌧️ ⛈️ 🌩️ 🌨️ ❄️ ☃️ ⛄ 🌬️ 💨 💧 💦 ☔ ☂️ 🌊 🌫️"
            ),
        ),
        Category(
            "food", "食べ物",
            emojis(
                "🍏 🍎 🍐 🍊 🍋 🍌 🍉 🍇 🍓 🫐 🍈 🍒 🍑 🥭 🍍 🥥 🥝 🍅 🍆 " +
                    "🥑 🥦 🥬 🥒 🌶️ 🫑 🌽 🥕 🫒 🧄 🧅 🥔 🍠 🫘 🥐 🥯 🍞 🥖 🥨 " +
                    "🧀 🥚 🍳 🧈 🥞 🧇 🥓 🥩 🍗 🍖 🌭 🍔 🍟 🍕 🫓 🥪 🥙 🧆 " +
                    "🌮 🌯 🫔 🥗 🥘 🫕 🥫 🍝 🍜 🍲 🍛 🍣 🍱 🥟 🦪 🍤 🍙 🍚 🍘 " +
                    "🍥 🥠 🥮 🍢 🍡 🍧 🍨 🍦 🥧 🧁 🍰 🎂 🍮 🍭 🍬 🍫 🍿 🍩 🍪 " +
                    "🌰 🥜 🍯 🥛 🍼 🫖 ☕ 🍵 🧃 🥤 🧋 🍶 🍺 🍻 🥂 🍷 🥃 🍸 🍹 " +
                    "🧉 🍾 🧊 🥄 🍴 🍽️ 🥣 🥡 🥢 🧂"
            ),
        ),
        Category(
            "travel", "旅行",
            emojis(
                "🚗 🚕 🚙 🚌 🚎 🏎️ 🚓 🚑 🚒 🚐 🛻 🚚 🚛 🚜 🦽 🦼 🛴 🚲 🛵 🏍️ " +
                    "🛺 🚨 🚔 🚍 🚘 🚖 🚡 🚠 🚟 🚃 🚋 🚞 🚝 🚄 🚅 🚈 🚂 🚆 🚇 🚊 " +
                    "🚉 ✈️ 🛫 🛬 🛩️ 💺 🛰️ 🚀 🛸 🚁 🛶 ⛵ 🚤 🛥️ 🛳️ ⛴️ 🚢 ⚓ 🪝 " +
                    "⛽ 🚧 🚦 🚥 🗺️ 🗿 🗽 🗼 🏰 🏯 🏟️ 🎡 🎢 🎠 ⛲ ⛱️ 🏖️ 🏝️ 🏜️ " +
                    "🌋 ⛰️ 🏔️ 🗻 🏕️ ⛺ 🏠 🏡 🏘️ 🏚️ 🏗️ 🏭 🏢 🏬 🏣 🏤 🏥 🏦 " +
                    "🏨 🏪 🏫 🏩 💒 🏛️ ⛪ 🕌 🕍 🛕 🕋 ⛩️ 🛤️ 🛣️ 🗾 🎑 🏞️ 🌅 🌄 " +
                    "🌠 🎇 🎆 🌇 🌆 🏙️ 🌃 🌌 🌉 🌁"
            ),
        ),
        Category(
            "objects", "物",
            emojis(
                "⌚ 📱 📲 💻 ⌨️ 🖥️ 🖨️ 🖱️ 🖲️ 🕹️ 🗜️ 💽 💾 💿 📀 📼 📷 📸 📹 " +
                    "🎥 📽️ 🎞️ 📞 ☎️ 📟 📠 📺 📻 🎙️ 🎚️ 🎛️ 🧭 ⏱️ ⏲️ ⏰ 🕰️ ⌛ ⏳ " +
                    "📡 🔋 🪫 🔌 💡 🔦 🕯️ 🪔 🧯 🛢️ 💸 💵 💴 💶 💷 🪙 💰 💳 💎 " +
                    "⚖️ 🪜 🧰 🔧 🔨 ⚒️ 🛠️ ⛏️ 🪚 🔩 ⚙️ 🪤 🧱 ⛓️ 🧲 🔫 💣 🧨 " +
                    "🪓 🔪 🗡️ ⚔️ 🛡️ 🚬 ⚰️ 🪦 ⚱️ 🏺 🔮 📿 🧿 💈 ⚗️ 🔭 🔬 🕳️ " +
                    "🩹 🩺 💊 💉 🩸 🧬 🦠 🧫 🧪 🌡️ 🧹 🪠 🧺 🧻 🚽 🚰 🚿 🛁 🧼 " +
                    "🪥 🪒 🧽 🪣 🧴 🛎️ 🔑 🗝️ 🚪 🪑 🛏️ 🛋️ 🧸 🪆 🖼️ 🪞 🪟 🛍️ " +
                    "🛒 🎁 🎈 🎏 🎀 🪄 🪅 🎊 🎉 🎎 🏮 🎐 🧧 ✉️ 📩 📨 📧 💌 📥 📤 " +
                    "📦 🏷️ 📪 📫 📬 📭 📮 📯 📜 📃 📄 📑 🧾 📊 📈 📉 🗒️ 🗓️ 📆 📅 " +
                    "🗑️ 📇 🗃️ 🗳️ 🗄️ 📋 📁 📂 🗂️ 🗞️ 📰 📓 📔 📒 📕 📗 📘 📙 📚 " +
                    "📖 🔖 🧷 🔗 📎 🖇️ 📐 📏 🧮 📌 📍 ✂️ 🖊️ 🖋️ ✒️ 🖌️ 🖍️ 📝 " +
                    "✏️ 🔍 🔎 🔏 🔐 🔒 🔓 👓 🕶️ 🥽 🥼 🦺 👔 👕 👖 🧣 🧤 🧥 🧦 " +
                    "👗 👘 🥻 🩱 🩲 🩳 👙 👚 👛 👜 👝 🎒 👞 👟 🥾 🥿 👠 👡 🩰 👢 " +
                    "👑 👒 🎩 🎓 🧢 🪖 ⛑️ 💄 💍 💼 ⚽ 🏀 🏈 ⚾ 🥎 🎾 🏐 🏉 🥏 " +
                    "🎱 🪀 🏓 🏸 🏒 🏑 🥍 🏏 🪃 🥅 ⛳ 🪁 🏹 🎣 🤿 🥊 🥋 🎽 🛹 " +
                    "🛼 🛷 ⛸️ 🥌 🎿 🎯 🎲 ♟️ 🎭 🎨 🧵 🪡 🧶 🎼 🎵 🎶 🎤 🎧 🎷 " +
                    "🪗 🎸 🎹 🎺 🎻 🪕 🥁 🪘 🎬"
            ),
        ),
        Category(
            "symbols", "記号",
            emojis(
                "💯 💢 💬 🗨️ 🗯️ 💭 💤 ♨️ ♻️ ⚜️ 🔱 📛 🔰 ⭕ ✅ ☑️ ✔️ ❌ ❎ " +
                    "➕ ➖ ➗ ✖️ ♾️ 💲 💱 ™️ ©️ ®️ 〰️ ➰ ➿ 🔚 🔙 🔛 🔜 🔝 🛐 ⚛️ " +
                    "🕉️ ✡️ ☸️ ☯️ ✝️ ☪️ ☮️ 🕎 🔯 🪯 ♈ ♉ ♊ ♋ ♌ ♍ ♎ ♏ ♐ ♑ " +
                    "♒ ♓ ⛎ 🔀 🔁 🔂 ▶️ ⏩ ⏭️ ⏯️ ◀️ ⏪ ⏮️ 🔼 ⏫ 🔽 ⏬ ⏸️ ⏹️ ⏺️ " +
                    "⏏️ 🎦 🔅 🔆 📶 📳 📴 ♀️ ♂️ ⚧️ 🔟 🔢 #️⃣ *️⃣ 0️⃣ 1️⃣ 2️⃣ 3️⃣ " +
                    "4️⃣ 5️⃣ 6️⃣ 7️⃣ 8️⃣ 9️⃣ 🔠 🔡 🔤 🔣 〽️ ✳️ ✴️ ❇️ 🔴 🟠 🟡 " +
                    "🟢 🔵 🟣 ⚫ ⚪ 🟤 🔺 🔻 🔸 🔹 🔶 🔷 🔳 🔲 ▪️ ▫️ ◾ ◽ ◼️ " +
                    "◻️ 🟥 🟧 🟨 🟩 🟦 🟪 ⬛ ⬜ 🟫 🔈 🔇 🔉 🔊 🔔 🔕 📣 📢 " +
                    "♠️ ♥️ ♦️ ♣️ 🃏 🀄 🕐 🕑 🕒 🕓 🕔 🕕 🕖 🕗 🕘 🕙 🕚 🕛 " +
                    "🕜 🕝 🕞 🕟 🕠 🕡 🕢 🕣 🕤 🕥 🕦 🕧"
            ),
        ),
        Category(
            KAOMOJI_ID, "顔文字",
            listOf(
                "(^_^)", "(^o^)", "(^^)", "(^_^;)", "(>_<)", "(T_T)", "(;_;)", "(ToT)",
                "m(_ _)m", "(_ _)", "(^_^)v", "＼(^o^)／", "(ﾟ∀ﾟ)", "(・∀・)",
                "(´∀｀)", "( ´ ▽ ` )ﾉ", "(*^_^*)", "(#^.^#)", "(^_-)-☆", "☆彡",
                "( ˘ω˘ )", "(-_-)zzz", "(=_=)", "(¬_¬)", "(・_・;)", "(；´Д｀)",
                "orz", "OTL", "(´・ω・｀)", "(´；ω；｀)", "(>ω<)", "(≧▽≦)",
                "ヽ(´▽｀)/", "٩( 'ω' )و", "(ง •̀_•́)ง", "ᕦ(ò_óˇ)ᕤ", "(๑•̀ㅂ•́)و✧",
                "( •̀ ω •́ )✧", "φ(．．)", "(-.-)y-~", "(￣▽￣)", "(￣ー￣)",
                "(￣^￣)ゞ", "(｀・ω・´)", "(｀_´)ゞ", "m(._.)m", "（人´∀`*）",
                "(*´∀｀*)", "(´ε｀ )", "(｡･ω･｡)", "(｡•̀ᴗ-)✧", "(•̀ᴗ•́)و",
                "(╯°□°）╯︵ ┻━┻", "┬─┬ ノ( ゜-゜ノ)", "¯\\_(ツ)_/¯", "( ͡° ͜ʖ ͡°)",
                "ʕ•ᴥ•ʔ", "(=^・^=)", "(=^･ｪ･^=)", "ฅ^•ﻌ•^ฅ", "ᐠ( ᐛ )ᐟ",
                "( ˶ˆ꒳ˆ˵ )", "(˶ᵔᵕᵔ˶)", "( ˶°ㅁ°) !!", "Σ(ﾟДﾟ)", "Σ(・ω・ノ)ノ",
                "w(°ｏ°)w", "(⊙_⊙)", "(°_°)", "(・o・)", "(ﾟoﾟ)", "ヽ(ﾟДﾟ)ﾉ",
                "( ﾟдﾟ)", "( ﾟдﾟ)ﾊｯ!", "Σ(ﾟдﾟlll)", "(；ﾟДﾟ)", "(((ﾟДﾟ)))",
                "(´д｀)", "(;´д｀)", "(´Д｀)ﾊｧ…", "ε-(´∀｀; )", "(´▽｀) ホッ",
            ),
        ),
    )
}

/**
 * Recently used emoji, newest first. Stored as one string joined by the
 * unit separator (U+001F), which no emoji or kaomoji contains, so ZWJ
 * sequences and kaomoji with spaces survive the round trip intact.
 */
object RecentEmojis {

    const val MAX = 30

    private const val SEPARATOR = "\u001F"

    fun parse(stored: String?): List<String> =
        stored?.split(SEPARATOR)?.filter { it.isNotEmpty() }?.distinct()?.take(MAX) ?: emptyList()

    fun serialize(items: List<String>): String = items.take(MAX).joinToString(SEPARATOR)

    /** [item] moved to the front, duplicates dropped, capped at [MAX]. */
    fun updated(items: List<String>, item: String): List<String> =
        (listOf(item) + items.filter { it != item }).take(MAX)
}
