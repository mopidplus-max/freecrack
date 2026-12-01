package io.freecrack.core

/** Четыре источника. Порядок = порядок выдачи в поиске. */
enum class Site(val id: String, val title: String, val host: String, val origin: String) {
    FIVEPLAY("5play", "5Play", "5play.info", "https://5play.info"),
    ANDROEED("androeed", "Androeed", "androeed.io", "https://androeed.io"),
    APPDA("appda", "AppDA", "appda.ru", "https://appda.ru"),
    PASSGAME("passgame", "PassGame", "passgame.ru", "https://passgame.ru");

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
)

/**
 * Один вариант загрузки на странице приложения.
 * url — это НЕ всегда файл: у 5play/androeed/appda сначала идёт страница-прослойка,
 * которую разматывает Resolver. Поле resolve подсказывает, как именно.
 */
data class Variant(
    val label: String,
    val url: String,
    val kind: Kind,
    val referer: String,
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
)

/** Результат резолва: то, что можно скармливать загрузчику. */
data class FileTarget(
    val url: String,
    val fileName: String,
    val size: Long? = null,
    val referer: String? = null,
    val mime: String? = null,
)
