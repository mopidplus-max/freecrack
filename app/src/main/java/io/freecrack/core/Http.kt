package io.freecrack.core

import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * Единая точка выхода в сеть.
 *
 * Важно: у всех пяти сайтов стоит фильтр по TLS-фингерпринту. OkHttp представляется
 * нормальным браузером (UA + Accept-Language + сек-заголовки), иначе прилетает 403.
 * Cookies обязательны: часть хостингов отдаёт файл только в той же сессии.
 */
object Http {

    const val UA =
        "Mozilla/5.0 (Linux; Android 14; SM-S918B) AppleWebKit/537.36 " +
            "(KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"

    private const val ACCEPT_HTML =
        "text/html,application/xhtml+xml,application/xml;q=0.9,image/avif,image/webp,*/*;q=0.8"

    private class Jar : CookieJar {
        private val store = ConcurrentHashMap<String, MutableMap<String, Cookie>>()

        override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
            val bag = store.getOrPut(url.host) { ConcurrentHashMap() }
            cookies.forEach { bag[it.name] = it }
        }

        override fun loadForRequest(url: HttpUrl): List<Cookie> {
            val bag = store[url.host] ?: return emptyList()
            val now = System.currentTimeMillis()
            return bag.values.filter { it.expiresAt > now || it.expiresAt == Long.MAX_VALUE }
        }
    }

    /** Для страниц: короткие таймауты, никаких ретраев по кругу. */
    private val jar = Jar()

    val client: OkHttpClient = OkHttpClient.Builder()
        .cookieJar(jar)
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .callTimeout(45, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    /** Для файлов: без callTimeout, иначе большие apk обрывает на середине. */
    val fileClient: OkHttpClient = client.newBuilder()
        .callTimeout(0, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .build()

    private fun builder(url: String, referer: String?, ajax: Boolean = false) = Request.Builder()
        .url(url)
        .header("User-Agent", UA)
        .header("Accept-Language", "ru-RU,ru;q=0.9,en;q=0.8")
        .header("Accept", if (ajax) "application/json, text/javascript, */*; q=0.01" else ACCEPT_HTML)
        .header("Sec-Fetch-Mode", if (ajax) "cors" else "navigate")
        .header("Sec-Fetch-Site", if (referer != null) "same-origin" else "none")
        .apply {
            if (referer != null) {
                header("Referer", referer)
                header("Origin", referer.toOrigin() ?: referer)
            }
            if (ajax) header("X-Requested-With", "XMLHttpRequest")
        }

    fun get(url: String, referer: String? = null, ajax: Boolean = false): Response =
        client.newCall(builder(url, referer, ajax).get().build()).execute()

    fun getText(url: String, referer: String? = null, ajax: Boolean = false): String =
        get(url, referer, ajax).use { it.body?.string().orEmpty() }

    fun getJson(url: String, referer: String? = null): String =
        getText(url, referer, ajax = true)

    fun post(url: String, form: Map<String, String>, referer: String? = null): String =
        client.newCall(
            builder(url, referer)
                .post(form.encoded().toRequestBody("application/x-www-form-urlencoded".toMediaType()))
                .build()
        ).execute().use { it.body?.string().orEmpty() }

    fun doc(url: String, referer: String? = null): Document =
        Jsoup.parse(get(url, referer).use { it.body?.string().orEmpty() }, url)

    /**
     * Переносит cookies из WebView в OkHttp.
     * Без этого cf_clearance, полученный браузером, не подействует на загрузчик,
     * и файл за cloudflare-хостом отдаст 403.
     */
    fun importCookies(url: String) {
        runCatching {
            val u = url.toHttpUrlOrNull() ?: return
            val raw = android.webkit.CookieManager.getInstance()
                .getCookie("${u.scheme}://${u.host}/") ?: return
            val cookies = raw.split(';').mapNotNull { pair ->
                Cookie.parse(u, "${pair.trim()}; path=/")
            }
            if (cookies.isNotEmpty()) jar.saveFromResponse(u, cookies)
        }
    }

    fun docFrom(html: String, baseUrl: String): Document = Jsoup.parse(html, baseUrl)

    private fun Map<String, String>.encoded(): String =
        entries.joinToString("&") { (k, v) -> "${enc(k)}=${enc(v)}" }

    private fun enc(s: String): String =
        java.net.URLEncoder.encode(s, "UTF-8")

    private fun String.toOrigin(): String? = runCatching {
        val u = this.toHttpUrlOrNull() ?: return null
        "${u.scheme}://${u.host}"
    }.getOrNull()
}

/** Абсолютный url из относительной ссылки, плюс отсечение мусора. */
fun String.abs(base: String): String = runCatching {
    base.toHttpUrlOrNull()?.resolve(this)?.toString() ?: this
}.getOrDefault(this)
