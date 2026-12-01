package io.freecrack.net

import io.freecrack.core.AppCard
import io.freecrack.core.AppPage
import io.freecrack.core.Category
import io.freecrack.core.Http
import io.freecrack.core.Site
import io.freecrack.core.Variant
import io.freecrack.core.abs
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element

/**
 * Один парсер на сайт. Всё, что зависит от разметки, живёт здесь,
 * поэтому падение одного сайта не тянет за собой остальные.
 */
interface SiteParser {

    val site: Site

    /** null — сайт эту категорию не держит (у appda только игры). */
    fun listUrl(category: Category, page: Int): String?

    fun parseList(doc: Document): List<AppCard>

    /** Страница приложения: описание + варианты загрузки. */
    fun parsePage(url: String): AppPage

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

internal fun String?.clean(): String? = this
    ?.replace('\u00A0', ' ')
    ?.replace(Regex("\\s+"), " ")
    ?.trim()
    ?.takeIf { it.isNotEmpty() }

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
            Variant(label = a.text().clean() ?: "Скачать", url = href, kind = Variant.Kind.JSON_HREF, referer = url)
        }.distinctBy { it.url }

        return AppPage(
            card = card,
            description = doc.txt("div.f5d-box") ?: doc.txt("div.tab-pane.text")
                ?: doc.txt("div.full-story") ?: "",
            variants = variants,
            modFeatures = doc.listAfterHeading(Regex("особенности мода", RegexOption.IGNORE_CASE)),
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
        )
    }
}

// ---------------------------------------------------------------- appda

object AppDa : SiteParser {
    override val site = Site.APPDA

    override fun listUrl(category: Category, page: Int): String? {
        if (category != Category.GAMES) return null
        return "${site.origin}/games/vzlomannye-igry" + if (page > 1) "?page=$page" else ""
    }

    override fun searchUrl(query: String): String =
        "${site.origin}/index.php?do=search&subaction=search&story=" +
            java.net.URLEncoder.encode(query, "UTF-8")

    override fun parseList(doc: Document): List<AppCard> {
        val base = site.origin
        val items = doc.select("div.short-item")
        if (items.isNotEmpty()) {
            return items.mapNotNull { el ->
                val a = el.selectFirst("a[href]") ?: return@mapNotNull null
                AppCard(
                    site = site,
                    title = el.txt(".short-title") ?: a.attr("title").clean() ?: return@mapNotNull null,
                    url = a.attr("href").abs(base),
                    icon = el.img("img", base),
                    version = el.txt(".short-version"),
                    genre = el.txt(".short-cat"),
                    isMod = el.selectFirst(".short-mod") != null,
                )
            }.distinctBy { it.url }
        }
        // поиск отдаёт другую вёрстку — вытаскиваем по ссылкам на статьи
        val articleLink = Regex("""https://appda\.ru/\d+-""")
        return doc.select("a[href]").filter { articleLink.containsMatchIn(it.attr("href")) }.mapNotNull { a ->
            val img = a.selectFirst("img")
            val name = a.attr("title").clean() ?: img?.attr("alt")?.clean() ?: return@mapNotNull null
            AppCard(
                site = site,
                title = name,
                url = a.attr("href").abs(base),
                icon = img?.attr("data-src")?.ifBlank { img.attr("src") }?.abs(base),
            )
        }.distinctBy { it.url }
    }

    override fun parsePage(url: String): AppPage {
        val doc = Http.doc(url)
        val variant = doc.selectFirst("a[href*='/download/']")

        val shots = doc.select("div.screens-carousel a").mapNotNull { a ->
            a.attr("href").ifBlank { a.selectFirst("img")?.attr("data-src").orEmpty() }
                .takeIf { it.isNotBlank() && !it.startsWith("data:") }
                ?.abs(site.origin)
        }.ifEmpty { doc.imgs("div.screens-carousel img", site.origin) }.distinct()

        return AppPage(
            card = AppCard(
                site = site,
                title = doc.txt("h1") ?: doc.title(),
                url = url,
                icon = doc.selectFirst("meta[property='og:image']")?.attr("content")?.abs(site.origin),
                version = doc.txt(".full-version, .version"),
            ),
            description = doc.txt("div.full-text, div#dle-content") ?: "",
            variants = listOfNotNull(
                variant?.let {
                    Variant(
                        label = it.text().clean() ?: "Скачать",
                        url = it.attr("href").abs(site.origin),
                        kind = Variant.Kind.HTML_HOP,
                        referer = url,
                    )
                }
            ),
            screenshots = shots,
            modFeatures = listOfNotNull(doc.txt("div.full-mod-info")) +
                doc.listAfterHeading(Regex("особенности", RegexOption.IGNORE_CASE)),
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
        )
    }
}
