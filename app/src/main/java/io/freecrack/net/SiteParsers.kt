package io.freecrack.net

import io.freecrack.core.AppCard
import io.freecrack.core.AppPage
import io.freecrack.core.Category
import io.freecrack.core.Comment
import io.freecrack.core.Http
import io.freecrack.core.Site
import io.freecrack.core.Variant
import io.freecrack.core.abs
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element
import org.json.JSONObject

/**
 * Один парсер на сайт. Всё, что зависит от разметки, живёт здесь,
 * поэтому падение одного сайта не тянет за собой остальные.
 */
interface SiteParser {

    val site: Site

    /** null — сайт эту категорию не держит или страницы кончились. */
    fun listUrl(category: Category, page: Int): String?

    fun parseList(doc: Document): List<AppCard>

    /** Страница приложения: описание + варианты загрузки. */
    fun parsePage(url: String): AppPage

    /** Есть ли на странице хоть один файл. Нужно, чтобы прятать пустышки. */
    fun hasFiles(url: String): Boolean = runCatching {
        val doc = Http.doc(url)
        doc.select("a[href]").any { a ->
            a.attr("href").matches(Regex(""".*\.(apk|xapk|apks|apkm)(\?.*)?$""", RegexOption.IGNORE_CASE))
        }
    }.getOrDefault(true)

    /** Поиск. По умолчанию — GET по searchUrl и общий разбор списка. */
    fun search(query: String): List<AppCard> {
        val url = searchUrl(query) ?: return emptyList()
        return runCatching { parseList(Http.doc(url)) }.getOrDefault(emptyList())
    }

    fun searchUrl(query: String): String?

    fun list(category: Category, page: Int): List<AppCard> {
        val url = listUrl(category, page) ?: return emptyList()
        return runCatching { parseList(Http.doc(url)) }.getOrDefault(emptyList())
    }
}

// ---------------------------------------------------------------- helpers

internal fun Element.txt(sel: String): String? =
    selectFirst(sel)?.text()?.trim()?.takeIf { it.isNotEmpty() }

internal fun Element.href(sel: String, base: String): String? =
    selectFirst(sel)?.attr("href")?.takeIf { it.isNotBlank() }?.abs(base)

internal fun Element.img(sel: String, base: String): String? =
    selectFirst(sel)?.let { im ->
        (im.attr("data-src").ifBlank { im.attr("src") })
            .takeIf { it.isNotBlank() && !it.contains("no_image") }
            ?.abs(base)
    }

/** Все картинки по селектору: ленивый data-src важнее src, повторы выкидываем. */
internal fun Element.imgs(sel: String, base: String): List<String> =
    select(sel).mapNotNull { im ->
        (im.attr("data-src").ifBlank { im.attr("src") })
            .takeIf { it.isNotBlank() && !it.startsWith("data:") && !it.contains("no_image") }
            ?.abs(base)
    }.distinct()

/**
 * Пункты списка, который идёт сразу после заголовка вида «Особенности мода».
 * Заголовок у сайтов то <b>, то <h2>, то внутри <p> — поэтому ищем текст, а не тег.
 */
internal fun Document.listAfterHeading(pattern: Regex): List<String> {
    val marker = select("b, strong, h1, h2, h3, h4")
        .firstOrNull { pattern.containsMatchIn(it.text()) } ?: return emptyList()

    var start: Element = marker
    repeat(2) { if (start.parent()?.tagName() == "p") start = start.parent() }

    val block = generateSequence(start.nextElementSibling()) { it.nextElementSibling() }
        .take(4)
        .firstOrNull { it.tagName() == "ul" || it.tagName() == "ol" || it.selectFirst("ul") != null }
        ?: return emptyList()

    val list = if (block.tagName() == "ul" || block.tagName() == "ol") block
    else block.selectFirst("ul") ?: return emptyList()

    return list.select("li").map { it.text().trim() }.filter { it.isNotBlank() }.take(14)
}

/** Плашки мода у androeed: «Много денег», «Без рекламы» и т.п. */
internal fun Document.modBadges(): List<String> =
    select("span.mod_label, span.mod_no_adv, span.mod_money, span[class^=mod_]")
        .map { it.text().trim() }
        .filter { it.isNotBlank() && it.length < 60 && !it.equals("mod", true) }
        .distinct()
        .take(10)

/**
 * Комментарии. Селекторы разные у всех, но структура одна: автор, текст, время.
 * DLE (easyapk) рисует комментарии прямо в html, остальные — через ajax.
 */
internal fun Document.comments(base: String, site: Site): List<Comment> {
    val items = select(
        "li.comment-item, li.comment, div.comment-item, div.comment, .wpd-comment, .div_comment"
    )
    if (items.isEmpty()) return emptyList()

    return items.mapNotNull { el ->
        val text = el.selectFirst(
            "p.comment__text, .comment__text, .comment-text, .comment-content, " +
                ".wpd-comment-text, .comment-body, .div_text[itemprop=text]"
        )?.text()?.trim()?.takeIf { it.length > 1 } ?: return@mapNotNull null

        val author = el.selectFirst(
            ".comment-author a, a.comment__user, .comment__user, .comment-author, " +
                ".wpd-comment-author, .author, .span_comment_author"
        )?.text()?.trim()?.takeIf { it.isNotBlank() } ?: "Гость"

        val time = el.selectFirst(
            "span.comment__time, time, .comment-date, .comment__date, .div_comment_date"
        )?.text()?.trim()?.takeIf { it.isNotBlank() }

        val avatar = el.selectFirst(
            "img.b-comments__img, .comment__avatar img, .comment-avatar img, img.avatar, " +
                "img.div_comment_avatar"
        )
            ?.let { it.attr("data-src").ifBlank { it.attr("src") } }
            ?.takeIf { it.isNotBlank() && !it.startsWith("data:") }
            ?.let { if (it.startsWith("//")) "https:$it" else it }
            ?.abs(base)

        Comment(author = author, text = text, time = time, avatar = avatar, site = site)
    }.distinctBy { it.author + it.text }.take(24)
}

internal fun String?.clean(): String? = this
    ?.replace('\u00A0', ' ')
    ?.replace(Regex("\\s+"), " ")
    ?.trim()
    ?.takeIf { it.isNotEmpty() }

/** pdalife ищет по адресу /search/название-через-дефисы/ */
internal fun slug(query: String): String = query.trim().lowercase()
    .replace(Regex("""[^\p{L}\p{N}\s-]+"""), "")
    .replace(Regex("""\s+"""), "-")
    .trim('-')

// ---------------------------------------------------------------- 5play

object FivePlay : SiteParser {
    override val site = Site.FIVEPLAY

    override fun listUrl(category: Category, page: Int): String {
        val path = if (category == Category.GAMES) "/games" else "/programms"
        return "${site.origin}$path" + if (page > 1) "?page$page" else ""
    }

    override fun searchUrl(query: String): String? = null // у них поиск только POST'ом

    override fun search(query: String): List<AppCard> = runCatching {
        val html = Http.post(
            "${site.origin}/load/",
            mapOf("query" to query, "do" to "search", "subaction" to "search", "a" to "2"),
            referer = site.origin
        )
        parseList(Http.docFrom(html, "${site.origin}/load/"))
    }.getOrDefault(emptyList())

    override fun hasFiles(url: String): Boolean = runCatching {
        Http.doc(url).select("a[href*='files.5play.info/download/']").isNotEmpty()
    }.getOrDefault(true)

    override fun parseList(doc: Document): List<AppCard> {
        val base = site.origin
        return doc.select("div.entry.entry-app div.item").mapNotNull { el ->
            val a = el.selectFirst("h2.title a.item-link") ?: return@mapNotNull null
            val url = a.attr("href").abs(base)
            if (!url.startsWith(site.origin)) return@mapNotNull null
            val info = el.select("ul.entry-app-info li span.truncate").map { it.text().trim() }
            AppCard(
                site = site,
                title = a.text().clean() ?: return@mapNotNull null,
                url = url,
                icon = el.img("figure.img img", base),
                version = info.lastOrNull(),
                genre = el.txt("span.genre"),
                isMod = el.selectFirst("span.post__modpaid") != null,
            )
        }.distinctBy { it.url }
    }

    override fun parsePage(url: String): AppPage {
        val doc = Http.doc(url)
        val base = site.origin
        val title = doc.txt("h1") ?: doc.title()
        val card = AppCard(
            site = site,
            title = title,
            url = url,
            icon = doc.img("div.app-icon img, figure.img img", base)
                ?: doc.selectFirst("meta[property='og:image']")?.attr("content")?.abs(base),
            version = doc.txt("div.app-info .version span") ?: doc.txt("span.app-version"),
            size = Regex("Скачать\\s*\\(([^)]+)\\)").find(doc.text())?.groupValues?.get(1),
            genre = doc.txt("span.genre"),
            isMod = doc.text().contains("MOD", ignoreCase = true),
        )

        // download-страница на files.5play.info, из неё резолвер достанет Яндекс.Диск
        val variants = doc.select("a[href*='files.5play.info/download/']").mapNotNull { a ->
            val href = a.attr("href").abs(base)
            Variant(
                label = a.text().clean() ?: "Скачать",
                url = href,
                kind = Variant.Kind.JSON_HREF,
                referer = url,
                site = site,
            )
        }.distinctBy { it.url }

        return AppPage(
            card = card,
            description = doc.txt("div.f5d-box") ?: doc.txt("div.tab-pane.text")
                ?: doc.txt("div.full-story") ?: "",
            variants = variants,
            modFeatures = doc.listAfterHeading(Regex("особенности мода", RegexOption.IGNORE_CASE)),
            comments = doc.comments(base, site),
            sources = listOf(site),
        )
    }
}

// ---------------------------------------------------------------- androeed

object Androeed : SiteParser {
    override val site = Site.ANDROEED

    override fun listUrl(category: Category, page: Int): String {
        val path = if (category == Category.GAMES) "/games" else "/apps"
        return "${site.origin}$path" + if (page > 1) "?page=$page" else ""
    }

    override fun searchUrl(query: String): String =
        "${site.origin}/search?q=" + java.net.URLEncoder.encode(query, "UTF-8")

    override fun hasFiles(url: String): Boolean = runCatching {
        val doc = Http.doc(url)
        doc.selectFirst("a.download_button, a[href*='/download?id=']") != null
    }.getOrDefault(true)

    override fun parseList(doc: Document): List<AppCard> {
        // 1) каталог отдаёт готовый JSON-LD со всеми полями — берём его
        val ld = doc.select("script")
            .map { it.data() }
            .firstOrNull { it.contains("\"ItemList\"") }

        if (ld != null) {
            runCatching {
                val items = org.json.JSONObject(ld).optJSONArray("itemListElement") ?: return@runCatching null
                (0 until items.length()).mapNotNull { i ->
                    val app = items.getJSONObject(i).optJSONObject("item") ?: return@mapNotNull null
                    AppCard(
                        site = site,
                        title = app.optString("name"),
                        url = app.optString("url"),
                        icon = app.optString("image").takeIf { it.isNotBlank() },
                        version = app.optString("softwareVersion").takeIf { it.isNotBlank() },
                        size = app.optString("fileSize").takeIf { it.isNotBlank() },
                        isMod = app.optString("name").contains("[MOD]"),
                    )
                }
            }.getOrNull()?.takeIf { it.isNotEmpty() }?.let { return it }
        }

        // 2) поиск и прочие страницы — обычный разбор ссылок
        val base = site.origin
        return doc.select("a[href^='/app/']").mapNotNull { a ->
            val href = a.attr("href").abs(base)
            val img = a.selectFirst("img")
            val name = img?.attr("alt")?.clean()
                ?: a.selectFirst("h1, h2, h3, .title, .name")?.text()?.clean()
                ?: return@mapNotNull null
            AppCard(
                site = site,
                title = name.replace(".apk", "").replace("[MOD]", "").trim(),
                url = href,
                icon = img?.attr("src")?.takeIf { it.isNotBlank() }?.abs(base),
                isMod = name.contains("[MOD]"),
            )
        }.distinctBy { it.url }.take(60)
    }

    override fun parsePage(url: String): AppPage {
        val doc = Http.doc(url)

        // кнопка ведёт на /download?id=XXXX, дальше /go?t=... и прямой файл
        val dl = doc.selectFirst("a.download_button.download_start[href*='/download']")
            ?: doc.selectFirst("a[href*='/download?id=']")

        val variants = if (dl != null) {
            listOf(
                Variant(
                    label = dl.text().clean() ?: "Скачать",
                    url = dl.attr("href").abs(site.origin),
                    kind = Variant.Kind.HTML_HOP,
                    referer = url,
                    site = site,
                )
            )
        } else emptyList()

        return AppPage(
            card = AppCard(
                site = site,
                title = doc.txt("h1") ?: doc.title(),
                url = url,
                icon = doc.selectFirst("meta[property='og:image']")?.attr("content"),
                size = Regex("\\(([\\d.,]+\\s*(?:MB|МБ|GB|ГБ))\\)")
                    .find(doc.text())?.groupValues?.get(1),
            ),
            description = doc.txt(".description, #description, .app_description") ?: "",
            variants = variants,
            screenshots = doc.imgs("div.images img", site.origin),
            modFeatures = doc.modBadges(),
            comments = doc.comments(site.origin, site),
            sources = listOf(site),
        )
    }
}

// ---------------------------------------------------------------- pdalife

object PdaLife : SiteParser {
    override val site = Site.PDALIFE

    /** Каталог отдаёт всё разом, без страниц: /android/igry/ ~ 270 карточек. */
    override fun listUrl(category: Category, page: Int): String? {
        if (page > 1) return null
        val path = if (category == Category.GAMES) "/android/igry/" else "/android/programmy/"
        return site.origin + path
    }

    override fun searchUrl(query: String): String? =
        "${site.origin}/search/${slug(query)}/".takeIf { slug(query).isNotBlank() }

    override fun hasFiles(url: String): Boolean = runCatching {
        Http.doc(url).select("a.game-versions__downloads-button[href^='/dwn/']").isNotEmpty()
    }.getOrDefault(true)

    override fun parseList(doc: Document): List<AppCard> {
        val base = site.origin

        // каталог: тонкие карточки-иконки
        val slim = doc.select("li.slim-app__item")
        if (slim.isNotEmpty()) {
            return slim.mapNotNull { el ->
                val a = el.selectFirst("a.slim-app__link[href]") ?: return@mapNotNull null
                AppCard(
                    site = site,
                    title = el.txt(".slim-app__title-inner") ?: a.attr("title").clean()
                    ?: return@mapNotNull null,
                    url = a.attr("href").abs(base),
                    icon = el.img("img.slim-app__picture", base),
                )
            }.distinctBy { it.url }
        }

        // поиск: строки с версией, рейтингом и плашкой мода
        return doc.select("li.category-app-row, div.category-app-row").mapNotNull { el ->
            val a = el.selectFirst("p.catalog-item__title a[href]")
                ?: el.selectFirst("a[href*='-android-a']")
                ?: return@mapNotNull null
            val mod = el.txt(".category-app-row__mod")
            AppCard(
                site = site,
                title = a.text().clean() ?: return@mapNotNull null,
                url = a.attr("href").abs(base),
                icon = el.img("img", base),
                version = el.txt(".category-app-row__version-text"),
                isMod = mod != null && mod.contains("мод", ignoreCase = true),
            )
        }.distinctBy { it.url }
    }

    override fun parsePage(url: String): AppPage {
        val doc = Http.doc(url)
        val base = site.origin

        // файлы: /dwn/<hash>.html → страница «Скачать [3.8 Gb]» → хостинг.
        // Кнопки BooVPN-рекламы отсекаем: они ведут на другой домен.
        val variants = doc.select("a.game-versions__downloads-button[href^='/dwn/']").mapNotNull { a ->
            val li = a.parent()
            val mod = li?.selectFirst(".game-versions__downloads-mod")?.text()?.trim()
            val size = li?.selectFirst(".game-versions__downloads-size")?.text()?.trim()
            val label = listOfNotNull(mod ?: "Оригинал", size).joinToString(" · ")
            Variant(
                label = label.ifBlank { "Скачать" },
                url = a.attr("href").abs(base),
                kind = Variant.Kind.HTML_HOP,
                referer = url,
                site = site,
            )
        }.distinctBy { it.url }.take(6)

        // «Мод : - Много денег на приватном сервере» из аккордеона с версией
        val accordion = doc.selectFirst("div.game-download-version")?.text().orEmpty()
        val modLine = accordion.substringAfter("Мод :", "")
            .substringBefore("Скачать")
            .trim().trim('-', '—', ' ')
            .takeIf { it.isNotBlank() && it.length < 140 }
        val modLabels = doc.select("p.game-versions__downloads-mod")
            .map { it.text().trim() }
            .filter { it.isNotBlank() }

        val size = doc.selectFirst("p.game-versions__downloads-size")?.text()?.trim()

        return AppPage(
            card = AppCard(
                site = site,
                title = doc.txt("h1") ?: doc.title(),
                url = url,
                icon = doc.selectFirst("meta[property='og:image']")?.attr("content")?.abs(base),
                version = doc.selectFirst(".game-hero-meta__version")?.text()?.clean()
                    ?: doc.txt(".game-short__item_type_version"),
                size = size,
                isMod = variants.any { it.label.contains("мод", ignoreCase = true) },
            ),
            description = doc.txt("div.game__description") ?: "",
            variants = variants,
            screenshots = doc.imgs("div.game-screenshots-rail img", base),
            modFeatures = (listOfNotNull(modLine) + modLabels).distinct().take(8),
            comments = doc.comments(base, site),
            sources = listOf(site),
        )
    }
}

// ---------------------------------------------------------------- passgame

object PassGame : SiteParser {
    override val site = Site.PASSGAME

    override fun listUrl(category: Category, page: Int): String? {
        if (category != Category.GAMES) return null
        return "${site.origin}/games/" + if (page > 1) "page/$page/" else ""
    }

    override fun searchUrl(query: String): String =
        "${site.origin}/?s=" + java.net.URLEncoder.encode(query, "UTF-8")

    override fun hasFiles(url: String): Boolean = runCatching {
        Http.doc(url).select("a[href]").any {
            it.attr("href").contains(".apk", ignoreCase = true)
        }
    }.getOrDefault(true)

    override fun parseList(doc: Document): List<AppCard> {
        val base = site.origin
        return doc.select("a.post-card[href]").mapNotNull { a ->
            val version = a.selectFirst(".game_version span:not(.game_info_item_title)")
                ?.text()?.clean()
            AppCard(
                site = site,
                title = a.txt(".post-card__title span[itemprop=headline]")
                    ?: a.txt(".post-card__title")
                    ?: return@mapNotNull null,
                url = a.attr("href").abs(base),
                icon = a.img(".post-card__thumbnail img, img", base),
                version = version,
                genre = a.txt(".post-card__category, .game_cat"),
            )
        }.distinctBy { it.url }
    }

    override fun parsePage(url: String): AppPage {
        val doc = Http.doc(url)
        val base = site.origin

        // у них на странице сразу лежат прямые .apk (обычно два-четыре варианта мода)
        val direct = doc.select("a[href]").mapNotNull { a ->
            val href = a.attr("href").let { if (it.startsWith("//")) "https:$it" else it }.abs(base)
            if (!href.matches(Regex(".*\\.(apk|xapk|apks)(\\?.*)?", RegexOption.IGNORE_CASE))) return@mapNotNull null
            val name = href.substringAfterLast('/').substringBefore('?')
            Variant(
                label = java.net.URLDecoder.decode(name, "UTF-8"),
                url = href,
                kind = Variant.Kind.DIRECT,
                referer = url,
                site = site,
            )
        }.distinctBy { it.url }

        return AppPage(
            card = AppCard(
                site = site,
                title = doc.txt("h1") ?: doc.title(),
                url = url,
                icon = doc.selectFirst("meta[property='og:image']")?.attr("content")?.abs(base),
                version = doc.txt(".game_version span:not(.game_info_item_title)"),
            ),
            description = doc.txt(".post-card__description, .entry-content") ?: "",
            variants = direct,
            screenshots = doc.imgs("div.entry-content img, div.block1_descritpion_img img", base),
            modFeatures = listOfNotNull(
                doc.txt("div.block1_descritpion")?.takeIf { it.length < 400 }
            ) + doc.listAfterHeading(Regex("особенности", RegexOption.IGNORE_CASE)),
            comments = doc.comments(base, site),
            sources = listOf(site),
        )
    }
}

// ---------------------------------------------------------------- easyapk

/**
 * easyapk.org на DataLife Engine, закрыт «Антибот Клауд».
 *
 * Поэтому парсеры не ходят в Http напрямую: каждый запрос идёт через [fetch],
 * который узнаёт капчу и бросает [NeedsHumanCheck]. Человек один раз проходит
 * проверку в WebView, кука живёт 7 дней — и дальше всё как у остальных сайтов.
 *
 * Разметка DLE-шаблона: карточки — ссылки /games/123-slug.html и /soft/123-slug.html,
 * файлы — /engine/go.php или прямой .apk. Селекторы нарочно широкие: шаблон
 * у них менялся, а карточку всегда видно по ссылке и <img alt>.
 */
object EasyApk : SiteParser {
    override val site = Site.EASYAPK

    private val CARD = Regex("""^https://easyapk\.org/(games|soft)/\d+-[^/?#]+\.html$""")

    private val APK = Regex(""".*\.(apk|xapk|apks|apkm)(\?.*)?$""", RegexOption.IGNORE_CASE)

    private val HOP = Regex("""/engine/go\.php|do=download|/download/|/getfile""", RegexOption.IGNORE_CASE)

    private val SIZE = Regex("""(\d+(?:[.,]\d+)?)\s*(mb|мб|gb|гб)""", RegexOption.IGNORE_CASE)

    private val VERSION = Regex("""\bv?\s*(\d+(?:\.\d+){1,3})\b""")

    /** Один запрос к сайту: либо документ, либо сигнал «нужен человек». */
    private fun fetch(url: String, referer: String = site.origin): Document {
        val html = Http.getText(url, referer)
        if (Antibot.isChallenge(html)) throw NeedsHumanCheck(url)
        return Http.docFrom(html, url)
    }

    override fun listUrl(category: Category, page: Int): String {
        val base = if (category == Category.GAMES) "/games/" else "/soft/"
        // DLE-пагинация: /games/page/2/
        return site.origin + base + if (page > 1) "page/$page/" else ""
    }

    override fun searchUrl(query: String): String? = null // поиск у DLE только POST'ом

    override fun search(query: String): List<AppCard> {
        val html = Http.post(
            "${site.origin}/index.php?do=search",
            mapOf(
                "do" to "search",
                "subaction" to "search",
                "story" to query,
                "search_start" to "0",
                "full_search" to "0",
                "result_from" to "1",
            ),
            referer = site.origin,
        )
        if (Antibot.isChallenge(html)) throw NeedsHumanCheck(site.origin)
        return parseList(Http.docFrom(html, "${site.origin}/"))
    }

    override fun list(category: Category, page: Int): List<AppCard> =
        parseList(fetch(listUrl(category, page)))

    override fun hasFiles(url: String): Boolean {
        val doc = fetch(url)
        return doc.select("a[href]").any { a ->
            val href = a.attr("href")
            APK.matches(href) || HOP.containsMatchIn(href)
        }
    }

    override fun parseList(doc: Document): List<AppCard> {
        val base = site.origin
        val out = LinkedHashMap<String, AppCard>()

        for (a in doc.select("a[href]")) {
            val url = a.attr("href").abs(base)
            if (!CARD.matches(url)) continue
            if (url in out) continue

            val block = a.parent()?.let { p ->
                if (p.tagName() in setOf("li", "article", "div", "figure")) p else null
            }

            val img = a.selectFirst("img") ?: block?.selectFirst("img")
            val head = block
                ?.selectFirst("h2, h3, h4, .title, .name, .story-title, .short-title")
                ?.text()?.clean()

            val title = head
                ?: img?.attr("alt")?.clean()
                ?: a.text().clean()
                ?: titleFromSlug(url)
            if (title.isBlank()) continue

            val meta = block?.text().orEmpty().take(160)
            val size = SIZE.find(meta)?.let { "${it.groupValues[1]} ${it.groupValues[2]}" }
            val version = VERSION.find(meta)?.groupValues?.get(1)

            out[url] = AppCard(
                site = site,
                title = title,
                url = url,
                icon = img?.let { im ->
                    im.attr("data-src").ifBlank { im.attr("src") }
                        .takeIf { it.isNotBlank() && !it.startsWith("data:") }
                        ?.abs(base)
                },
                version = version,
                size = size,
            )
        }
        return out.values.toList()
    }

    override fun parsePage(url: String): AppPage {
        val doc = fetch(url, referer = site.origin)
        val base = site.origin
        val text = doc.text()

        val variants = doc.select("a[href]").mapNotNull { a ->
            val href = a.attr("href").abs(base)
            val isFile = APK.matches(href)
            val isHop = !isFile && HOP.containsMatchIn(href)
            if (!isFile && !isHop) return@mapNotNull null

            val label = a.text().clean()
                ?.takeIf { it.length in 2..70 }
                ?: if (isFile) href.substringAfterLast('/').substringBefore('?') else "Скачать"

            Variant(
                label = label,
                url = href,
                kind = if (isFile) Variant.Kind.DIRECT else Variant.Kind.HTML_HOP,
                referer = url,
                site = site,
            )
        }.distinctBy { it.url }.take(8)

        val shots = doc.select("a[href], img[src]").mapNotNull { el ->
            val src = if (el.tagName() == "img") {
                el.attr("data-src").ifBlank { el.attr("src") }
            } else {
                el.attr("href").takeIf { h -> Regex("""\.(png|jpe?g|webp)$""", RegexOption.IGNORE_CASE).containsMatchIn(h) }
                    ?: return@mapNotNull null
            }
            if (src.isBlank() || src.startsWith("data:")) return@mapNotNull null
            if (Regex("""smile|emoji|logo|avatar|icon|sprite""", RegexOption.IGNORE_CASE).containsMatchIn(src)) {
                return@mapNotNull null
            }
            val abs = src.abs(base)
            if (abs.contains("/photo/") || abs.contains("/templates/")) return@mapNotNull null
            abs
        }.distinct().take(12)

        val title = doc.txt("h1") ?: doc.selectFirst("meta[property='og:title']")
            ?.attr("content")?.clean() ?: doc.title()

        // размер ищем сначала в блоке характеристик: в общем тексте первым
        // попадается «требуется 2 ГБ ОЗУ»
        val infoText = doc.selectFirst(
            ".story-info, .app-info, .short-info, .params, .characteristics"
        )?.text().orEmpty()
        val sizeMatch = SIZE.find(infoText) ?: SIZE.find(text)

        val icon = doc.selectFirst("meta[property='og:image']")?.attr("content")?.abs(base)
            ?: doc.selectFirst("div.app-icon img, .story-img img, article img")?.let { im ->
                im.attr("data-src").ifBlank { im.attr("src") }.abs(base)
            }

        return AppPage(
            card = AppCard(
                site = site,
                title = title,
                url = url,
                icon = icon,
                version = doc.txt(".version, .app-version, .story-version")
                    ?: VERSION.find(
                        doc.selectFirst(".story-info, .app-info, .short-info")?.text().orEmpty()
                    )?.groupValues?.get(1),
                size = sizeMatch?.let { "${it.groupValues[1]} ${it.groupValues[2]}" },
                genre = doc.txt(".genre, .category"),
                isMod = text.contains("мод", ignoreCase = true) || text.contains("MOD"),
            ),
            description = doc.txt("div.full-story, article .story, .story-text, .full-text")
                ?: doc.selectFirst("meta[name=description]")?.attr("content")?.clean()
                ?: "",
            variants = variants,
            screenshots = shots,
            modFeatures = doc.listAfterHeading(
                Regex("""что нового|особенности мода|возможности мода|мод\b""", RegexOption.IGNORE_CASE)
            ),
            comments = doc.comments(base, site),
            sources = listOf(site),
        )
    }

    /** /games/123-dead-cells.html → «Dead cells», если заголовок взять неоткуда. */
    private fun titleFromSlug(url: String): String = url.substringAfterLast('/')
        .removeSuffix(".html")
        .replace(Regex("""^\d+-"""), "")
        .replace('-', ' ')
        .replaceFirstChar { it.uppercase() }
}

// ---------------------------------------------------------------- trashbox

/**
 * trashbox.ru — старый каталог на собственном движке.
 *
 * Каталог отдаётся одним куском: /games/android/ и /apps/android/ содержат
 * сотни карточек, разбитых по жанрам, страниц нет. Карточка — ссылка
 * `/link/<slug>` или `/topics/<id>/<slug>`, иконка — apk_icons.
 *
 * Файлы лежат не в html: страница кладёт в `myfiles_json` JSON с file_id и key,
 * а прямая ссылка собирается как `/files20/<file_id>_<key>/<name>` и редиректит
 * на fs*.tbx.su. Поэтому parsePage читает html строкой, а не только DOM.
 *
 * Поиск на сайте работает через /ajax.php, который без браузерной сессии отдаёт
 * пусто, поэтому ищем по названиям уже полученного каталога.
 */
object Trashbox : SiteParser {
    override val site = Site.TRASHBOX

    private val TITLE_VERSION = Regex("""^(.*?)\s+v?(\d+(?:\.\d+){1,4})\s*$""")

    override fun listUrl(category: Category, page: Int): String? {
        if (page > 1) return null // каталог отдаётся одним куском
        val path = if (category == Category.GAMES) "/games/android/" else "/apps/android/"
        return site.origin + path
    }

    override fun searchUrl(query: String): String? = null

    /** /ajax.php без браузерной куки пуст, поэтому фильтруем каталог сами. */
    override fun search(query: String): List<AppCard> {
        val q = query.trim().lowercase()
        if (q.length < 2) return emptyList()
        return listOf(Category.GAMES, Category.APPS)
            .flatMap { cat -> runCatching { list(cat, 1) }.getOrDefault(emptyList()) }
            .filter { it.title.lowercase().contains(q) }
            .distinctBy { it.url }
            .take(30)
    }

    override fun parseList(doc: Document): List<AppCard> {
        val base = site.origin
        return doc.select("div.div_daily_software > a.div_topic_day[href]").mapNotNull { a ->
            val title = a.txt("span")?.clean() ?: a.attr("title").clean()
                ?: return@mapNotNull null
            AppCard(
                site = site,
                title = title,
                url = a.attr("href").abs(base),
                icon = a.img("img", base),
            )
        }.distinctBy { it.url }
    }

    override fun hasFiles(url: String): Boolean = runCatching {
        Http.getText(url).contains("myfiles_json")
    }.getOrDefault(true)

    override fun parsePage(url: String): AppPage {
        val html = Http.getText(url, referer = site.origin)
        val doc = Http.docFrom(html, url)
        val base = site.origin

        val rawTitle = doc.txt("h1.h_topic_caption") ?: doc.txt("h1") ?: doc.title()
        val title = TITLE_VERSION.find(rawTitle)?.groupValues?.get(1)?.trim()
            ?.takeIf { it.isNotBlank() } ?: rawTitle
        val version = TITLE_VERSION.find(rawTitle)?.groupValues?.get(2)

        val files = filesJson(html)
        val variants = files.mapNotNull { f ->
            val id = f.str("file_id")
            val key = f.str("key")
            val name = f.str("name")
            if (id.isBlank() || key.isBlank() || name.isBlank()) return@mapNotNull null

            val size = f.str("size").replace('\u00A0', ' ').clean()
            val label = listOfNotNull(f.str("title").clean() ?: name, size)
                .joinToString(" · ")

            Variant(
                label = label.ifBlank { "Скачать" },
                url = "$base/files20/${id}_${key}/$name",
                kind = Variant.Kind.DIRECT,
                referer = url,
                site = site,
            )
        }.distinctBy { it.url }.take(12)

        val tags = doc.select("div.div_topic_caption_tags a").map { it.text().trim() }
        val genre = tags.lastOrNull {
            it !in setOf("Игры", "Приложения", "Android", "Программы")
        } ?: tags.getOrNull(2)

        val text = doc.text()

        return AppPage(
            card = AppCard(
                site = site,
                title = title,
                url = url,
                icon = doc.selectFirst("img.div_topic_content_icon")?.let { im ->
                    im.attr("data-src").ifBlank { im.attr("src") }
                }?.takeIf { it.isNotBlank() }?.abs(base),
                version = version,
                size = files.firstOrNull()?.str("size")
                    ?.replace('\u00A0', ' ')?.clean(),
                genre = genre,
                isMod = text.contains("мод", ignoreCase = true) ||
                    tags.any { it.contains("мод", ignoreCase = true) },
            ),
            description = doc.txt("div.div_text_content") ?: "",
            variants = variants,
            screenshots = doc.imgs("div.div_full_screens img", base),
            modFeatures = doc.listAfterHeading(
                Regex("""особенности мода|что нового|возможности мода""", RegexOption.IGNORE_CASE)
            ),
            comments = doc.comments(base, site),
            sources = listOf(site),
        )
    }

    /** Вытащить myfiles_json из inline-скрипта: балансируем скобки, а не regex. */
    private fun filesJson(html: String): List<JSONObject> {
        // именно присваивание: `var myfiles_json;` в начале скрипта — пустая декларация
        val at = listOf("myfiles_json =", "myfiles_json=")
            .map { html.indexOf(it) }
            .firstOrNull { it >= 0 } ?: return emptyList()
        val start = html.indexOf('{', at)
        if (start < 0) return emptyList()

        var depth = 0
        var quoted = false
        var escaped = false
        var end = -1

        for (i in start until html.length) {
            val c = html[i]
            if (quoted) {
                when {
                    escaped -> escaped = false
                    c == '\\' -> escaped = true
                    c == '"' -> quoted = false
                }
            } else {
                when (c) {
                    '"' -> quoted = true
                    '{' -> depth++
                    '}' -> {
                        depth--
                        if (depth == 0) {
                            end = i
                            break
                        }
                    }
                }
            }
        }

        if (end < 0) return emptyList()
        val obj = runCatching { JSONObject(html.substring(start, end + 1)) }.getOrNull()
            ?: return emptyList()
        return obj.keys().asSequence().mapNotNull { obj.optJSONObject(it) }.toList()
    }

    private fun JSONObject.str(name: String): String =
        if (isNull(name)) "" else optString(name).trim()
}
