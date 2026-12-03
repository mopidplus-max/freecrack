package io.freecrack.core

/** Шесть источников. Порядок = порядок выдачи в поиске. */
enum class Site(
    val id: String,
    val title: String,
    val host: String,
    val origin: String,
    /** Иконка сайта: у pdalife нет favicon.ico, зато есть apple-touch-icon. */
    val iconUrl: String,
) {
    FIVEPLAY("5play", "5Play", "5play.info", "https://5play.info", "https://5play.info/favicon.ico"),
    ANDROEED("androeed", "Androeed", "androeed.io", "https://androeed.io", "https://androeed.io/favicon.ico"),
    PDALIFE("pdalife", "PdaLife", "pdalife.to", "https://pdalife.to", "https://pdalife.to/apple-touch-icon.png"),
    PASSGAME("passgame", "PassGame", "passgame.ru", "https://passgame.ru", "https://passgame.ru/favicon.ico"),
    EASYAPK("easyapk", "EasyApk", "easyapk.org", "https://easyapk.org", "https://easyapk.org/favicon.ico"),
    TRASHBOX("trashbox", "Trashbox", "trashbox.ru", "https://trashbox.ru", "https://trashbox.ru/favicon.ico");

    companion object {
        fun byHost(host: String): Site? = entries.firstOrNull {
            host == it.host || host.endsWith(".${it.host}")
        }
    }
}

enum class Category { GAMES, APPS }

/** Карточка в списке. Всё, что можно показать без открытия страницы. */
data class AppCard(
    val site: Site,
    val title: String,
    val url: String,
    val icon: String? = null,
    val version: String? = null,
    val size: String? = null,
    val genre: String? = null,
    val isMod: Boolean = false,
) {
    /** Ключ склейки: одна игра с разных сайтов даёт одинаковый ключ. */
    val key: String by lazy { normalizeKey(title) }
}

/**
 * Один вариант загрузки на странице приложения.
 * url — это НЕ всегда файл: у большинства сайтов сначала идёт страница-прослойка,
 * которую разматывает Resolver. Поле kind подсказывает, как именно.
 */
data class Variant(
    val label: String,
    val url: String,
    val kind: Kind,
    val referer: String,
    /** С какого сайта вариант: после склейки страниц их несколько. */
    val site: Site? = null,
) {
    enum class Kind {
        /** уже прямой файл, качать сразу */
        DIRECT,

        /** JSON-эндпоинт, отдающий {"href": "..."} */
        JSON_HREF,

        /** страница-хоп: внутри ссылка на файл или вторая форма */
        HTML_HOP,

        /** XFS-хостинг: POST op=download2 */
        XFS,
    }
}

/** Комментарий со страницы приложения. Есть далеко не везде. */
data class Comment(
    val author: String,
    val text: String,
    val time: String? = null,
    val avatar: String? = null,
    val site: Site? = null,
)

/** Разобранная страница приложения. */
data class AppPage(
    val card: AppCard,
    val description: String = "",
    val changelog: String = "",
    val variants: List<Variant> = emptyList(),
    /** скриншоты в полном размере, по порядку */
    val screenshots: List<String> = emptyList(),
    /** «особенности мода» — пункты списка со страницы */
    val modFeatures: List<String> = emptyList(),
    /** комментарии, если сайт их отдаёт в html */
    val comments: List<Comment> = emptyList(),
    /** сайты, у которых нашлась эта же игра */
    val sources: List<Site> = emptyList(),
)

/** Одна игра, собранная со всех сайтов, где она есть. */
data class AppGroup(
    val key: String,
    val title: String,
    val cards: List<AppCard>,
) {
    val primary: AppCard get() = cards.first()
    val sites: List<Site> get() = cards.map { it.site }.distinct()
    val icon: String? get() = cards.firstNotNullOfOrNull { it.icon }
    val version: String? get() = cards.firstNotNullOfOrNull { it.version }
    val size: String? get() = cards.firstNotNullOfOrNull { it.size }
    val genre: String? get() = cards.firstNotNullOfOrNull { it.genre }
    val isMod: Boolean get() = cards.any { it.isMod }
}

/**
 * Нормализация названия для склейки.
 *
 * «Clash of Clans (Клэш оф Кланс) MOD v18.400.7» и «Clash of Clans» должны стать одним:
 * выкидываем скобки, версии, слова «мод», «взлом», «скачать» и всю пунктуацию.
 */
fun normalizeKey(raw: String): String = raw.lowercase()
    .replace(Regex("""\([^)]*\)"""), " ")
    .replace(Regex("""\[[^]]*]"""), " ")
    .replace(Regex("""\b(v|ver|версия|version)\s*\d+(?:[._]\d+)*"""), " ")
    .replace(Regex("""\d+(?:[._]\d+)+"""), " ")
    .replace(
        Regex(
            """\b(mod|mods|modded|мод|моды|модом|взлом|взломанная|взломанный|""" +
                """premium|премиум|pro|full|apk|apks|xapk|скачать|обновление|новая)\b"""
        ),
        " "
    )
    .replace(Regex("""[^\p{L}\p{N}]+"""), " ")
    .replace(Regex("""\s+"""), " ")
    .trim()

/** Собирает карточки в группы по нормализованному названию, сохраняя порядок. */
fun groupCards(cards: List<AppCard>): List<AppGroup> {
    val byKey = LinkedHashMap<String, MutableList<AppCard>>()
    for (card in cards) {
        val key = card.key.ifBlank { card.url }
        byKey.getOrPut(key) { ArrayList(1) }.add(card)
    }
    return byKey.map { (key, list) ->
        // название берём самое длинное: «Clash of Clans (Клэш оф Кланс)» информативнее
        val title = list.maxByOrNull { it.title.length }?.title ?: key
        AppGroup(key = key, title = title, cards = list)
    }
}

/** Результат резолва: то, что можно скармливать загрузчику. */
data class FileTarget(
    val url: String,
    val fileName: String,
    val size: Long? = null,
    val referer: String? = null,
    val mime: String? = null,
)
