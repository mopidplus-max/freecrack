package io.freecrack.net

import io.freecrack.core.FileTarget
import io.freecrack.core.Http
import io.freecrack.core.Variant
import io.freecrack.core.abs
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Request
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import java.net.URLDecoder

/** Сайт защищён так, что без браузера не пройти. Значит — WebView. */
class NeedsWebView(val url: String, val reason: String) : Exception("нужен WebView: $reason")

/**
 * Разматывает цепочку «страница → хоп → хоп → файл».
 *
 * Работает по признакам, а не по знанию конкретного сайта, поэтому переживёт редизайн:
 * форма XFS, JSON с href, meta refresh, ссылка на .apk, кнопка `a.download`.
 */
object Resolver {

    private const val MAX_HOPS = 10

    private val APK = Regex(""".*\.(apk|xapk|apks|apkm)(\?.*)?$""", RegexOption.IGNORE_CASE)

    fun resolve(variant: Variant): FileTarget = resolve(variant.url, variant.referer)

    fun resolve(startUrl: String, startReferer: String?): FileTarget {
        var url = startUrl
        var referer: String? = startReferer
        val seen = HashSet<String>()

        repeat(MAX_HOPS) {
            if (!seen.add(url)) error("цикл редиректов на $url")

            val p = probe(url, referer)

            if (p.cloudflare) throw NeedsWebView(p.url, "cloudflare")
            if (p.code >= 400) error("HTTP ${p.code} на ${p.url}")

            if (!p.isTextual) return p.toTarget()

            // 5play: внутри страницы JS-переменная с адресом резолвера
            Regex("""RESOLVE_URL\s*=\s*["']([^"']+)["']""").find(p.body)?.groupValues?.get(1)
                ?.let { url = it.abs(p.url); referer = p.url; return@repeat }

            // JSON-ответ {"ok":true,"href":"..."}
            Regex(""""href"\s*:\s*"([^"]+)"""").find(p.body)?.groupValues?.get(1)
                ?.let { url = it.replace("\\/", "/"); referer = p.url; return@repeat }

            val doc = Jsoup.parse(p.body, p.url)

            // XFS-хостинг (apkadmin и родня): форма, которая отдаёт файл
            val form = doc.selectFirst("form:has(input[name=op])")
            if (form != null) {
                val fields = form.select("input[name]").associate { it.attr("name") to it.attr("value") }
                if (fields["op"].orEmpty().startsWith("download")) {
                    val action = form.attr("action").abs(p.url)
                    val html = Http.post(action, fields, referer = p.url)
                    val direct = findDirectLink(Jsoup.parse(html, action)) ?: findDirectLink(doc)
                    if (direct != null) {
                        url = direct.abs(p.url)
                        referer = p.url
                        return@repeat
                    }
                }
            }

            // meta refresh
            doc.selectFirst("meta[http-equiv=refresh]")?.attr("content")
                ?.substringAfter("url=", "")
                ?.takeIf { it.isNotBlank() }
                ?.let { url = it.abs(p.url); referer = p.url; return@repeat }

            val direct = findDirectLink(doc)
                ?: throw NeedsWebView(p.url, "в html нет ссылки на файл")

            url = direct.abs(p.url)
            referer = p.url
        }
        error("слишком длинная цепочка")
    }

    // ------------------------------------------------------------ internals

    private data class Probe(
        val url: String,
        val code: Int,
        val type: String,
        val length: Long?,
        val disposition: String?,
        val body: String,
    ) {
        val isTextual: Boolean
            get() = type.contains("html", true) || type.contains("json", true) || type.isBlank()

        val cloudflare: Boolean
            get() = body.contains("Just a moment") ||
                body.contains("cf_chl") ||
                body.contains("Enable JavaScript and cookies")
    }

    private fun Probe.toTarget(): FileTarget = FileTarget(
        url = url,
        fileName = fileNameOf(disposition, url),
        size = length,
        mime = type.ifBlank { null },
    )

    /**
     * Обычный GET без Range: часть сайтов отвечает 206 на html и текст режется до байта.
     * Если тип текстовый — читаем тело, иначе сразу закрываем: нам нужны только заголовки.
     */
    private fun probe(url: String, referer: String?, allowRetry: Boolean = true): Probe {
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", Http.UA)
            .header("Accept-Language", "ru-RU,ru;q=0.9,en;q=0.8")
            .header("Accept", "*/*")
            .apply { referer?.let { header("Referer", it) } }
            .build()

        Http.client.newCall(req).execute().use { r ->
            val type = r.header("Content-Type").orEmpty()
            val textual = type.contains("html", true) || type.contains("json", true) || type.isBlank()
            val body = if (textual) r.body?.string().orEmpty() else ""

            val size = r.header("Content-Length")?.toLongOrNull()
                ?: r.header("Content-Range")?.substringAfterLast('/')?.toLongOrNull()

            val p = Probe(
                url = r.request.url.toString(),
                code = r.code,
                type = type,
                length = size,
                disposition = r.header("Content-Disposition"),
                body = body,
            )

            // CDN вроде Яндекс.Диска отбивают запросы с чужим Referer
            if (p.code == 403 && referer != null && allowRetry) return probe(url, null, allowRetry = false)
            return p
        }
    }

    private fun findDirectLink(doc: Document): String? {
        // кнопка «скачать», которую сайт показывает после таймера
        doc.selectFirst("a.download[href]")?.attr("href")?.takeIf { it.startsWith("http") }
            ?.let { return it }

        // pdalife: на странице /dwn/<hash>.html кнопка — это "#/download/имя.apk".
        // Собираем из неё обычный адрес https://pdalife.to/download/имя.apk.
        // Только для самого pdalife: у хостинга такая же разметка, но ведёт в никуда.
        val host = runCatching { doc.location().toHttpUrlOrNull()?.host }.getOrNull().orEmpty()
        if (host.endsWith("pdalife.to")) {
            doc.selectFirst("a[href^='#/download/']")?.attr("href")
                ?.removePrefix("#")
                ?.takeIf { it.isNotBlank() }
                ?.let { return it }
        }

        val ranked = doc.select("a[href]").mapNotNull { a ->
            val href = a.attr("href")
            if (href.startsWith("#")) return@mapNotNull null // якорь, а не файл
            when {
                APK.matches(href) -> 0 to href
                href.contains("dl.cgi") -> 1 to href
                href.contains("modsfire") -> 1 to href
                href.contains("/go?t=") -> 2 to href
                href.contains("/download/") -> 3 to href
                else -> null
            }
        }.sortedBy { it.first }

        return ranked.firstOrNull()?.second
    }

    private fun fileNameOf(disposition: String?, url: String): String {
        disposition?.let { d ->
            Regex("""filename\*\s*=\s*UTF-8''([^;]+)""", RegexOption.IGNORE_CASE).find(d)
                ?.groupValues?.get(1)
                ?.let { return safe(URLDecoder.decode(it, "UTF-8")) }

            Regex("""filename\s*=\s*"([^"]+)"""", RegexOption.IGNORE_CASE).find(d)
                ?.groupValues?.get(1)
                ?.let { return safe(it) }
        }

        val parsed = url.toHttpUrlOrNull()
        parsed?.queryParameter("filename")?.takeIf { it.isNotBlank() }?.let { return safe(it) }

        val last = parsed?.pathSegments?.lastOrNull()?.takeIf { it.isNotBlank() } ?: "download.apk"
        return safe(URLDecoder.decode(last, "UTF-8"))
    }

    fun safe(name: String): String = name
        .replace(Regex("""[\\/:*?"<>|]"""), "_")
        .take(120)
        .ifBlank { "download.apk" }
}
