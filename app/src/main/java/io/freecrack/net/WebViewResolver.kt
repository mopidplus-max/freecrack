package io.freecrack.net

import android.annotation.SuppressLint
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.webkit.CookieManager
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import io.freecrack.core.FileTarget
import io.freecrack.core.Http
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Последний рубеж: молчаливый WebView.
 *
 * Нужен там, где curl бессилен — cloudflare-челлендж и хосты, которые рисуют кнопку
 * «скачать» скриптом. Ссылку ловим тремя способами:
 *   1) shouldInterceptRequest / setDownloadListener — браузер сам пошёл за файлом;
 *   2) JS-скан ссылок после загрузки страницы;
 *   3) JS-клик по кнопке, если ссылок так и не появилось.
 */
class WebViewResolver(private val ctx: Context) {

    private val apk = Regex(""".*\.(apk|xapk|apks|apkm)(\?.*)?$""", RegexOption.IGNORE_CASE)

    @SuppressLint("SetJavaScriptEnabled")
    suspend fun resolve(
        url: String,
        referer: String? = null,
        budgetMs: Long = 35_000,
    ): FileTarget = withContext(Dispatchers.Main) {

        val result = CompletableDeferred<FileTarget>()
        var destroyed = false
        val view = WebView(ctx).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.userAgentString = Http.UA // важно: cf_clearance привязан к UA
            settings.cacheMode = WebSettings.LOAD_DEFAULT
        }

        fun offer(candidate: String?) {
            if (candidate.isNullOrBlank()) return
            if (!candidate.startsWith("http")) return
            if (!apk.matches(candidate)) return
            if (result.isCompleted) return
            Http.importCookies(candidate)
            result.complete(
                FileTarget(
                    url = candidate,
                    fileName = Resolver.safe(candidate.substringAfterLast('/').substringBefore('?')),
                )
            )
        }

        fun scan(view: WebView, deep: Boolean) {
            if (destroyed || result.isCompleted) return
            view.evaluateJavascript(SCAN_JS) { raw ->
                collectUrls(raw).forEach(::offer)
                if (!result.isCompleted && deep) {
                    view.evaluateJavascript(CLICK_JS) { /* дальше ловит downloadListener */ }
                }
            }
        }

        view.webViewClient = object : WebViewClient() {
            override fun shouldInterceptRequest(
                view: WebView,
                request: WebResourceRequest,
            ): WebResourceResponse? {
                offer(request.url.toString())
                return null
            }

            override fun shouldOverrideUrlLoading(
                view: WebView,
                request: WebResourceRequest,
            ): Boolean {
                val u = request.url.toString()
                if (apk.matches(u)) {
                    offer(u)
                    return true
                }
                return false
            }

            override fun onPageFinished(view: WebView, loadedUrl: String) {
                Http.importCookies(loadedUrl)
                // таймеры у этих сайтов от 5 до 15 секунд, поэтому несколько заходов
                listOf(600L, 2_500L, 5_000L, 8_000L, 12_000L, 17_000L, 23_000L).forEach { delay ->
                    Handler(Looper.getMainLooper()).postDelayed(
                        { scan(view, deep = delay >= 5_000L) }, delay
                    )
                }
            }
        }

        view.setDownloadListener { link, _, _, _, _ -> offer(link) }

        CookieManager.getInstance().setAcceptCookie(true)

        if (referer != null) {
            view.loadUrl(url, mapOf("Referer" to referer))
        } else {
            view.loadUrl(url)
        }

        try {
            withTimeoutOrNull(budgetMs) { result.await() }
                ?: error("WebView не нашёл файл за ${budgetMs / 1000} с")
        } finally {
            destroyed = true
            view.stopLoading()
            view.destroy()
        }
    }

    private fun collectUrls(raw: String?): List<String> {
        if (raw.isNullOrBlank() || raw == "null") return emptyList()
        return Regex(""""(https?://[^"]+)"""").findAll(raw).map { it.groupValues[1] }.toList()
    }

    private companion object {
        const val SCAN_JS = """
            (function(){
              var out=[];
              document.querySelectorAll('a[href]').forEach(function(a){
                var h=a.href||'';
                if(/\.(apk|xapk|apks|apkm)(\?|${'$'})/i.test(h)||/\/go\?t=|dl\.cgi/i.test(h)) out.push(h);
              });
              return JSON.stringify(out.slice(0,10));
            })()
        """

        const val CLICK_JS = """
            (function(){
              // pdalife/mobdisc: кнопка сначала неактивна, после Turnstile получает ссылку
              var b=document.querySelector('.js-dwn-btn');
              if(b){
                var h=b.getAttribute('href')||'';
                var inactive=(b.className||'').indexOf('state_inactive')>=0;
                if(h && h.charAt(0)!=='#' && !inactive){ b.click(); return 'click'; }
              }
              var sel=['a.download[href]','.download-button','button.download','#downloadbtn',
                       '.mf-dl a','a[href*="/download/"]','a[href*="/go?t="]'];
              for(var i=0;i<sel.length;i++){
                var e=document.querySelector(sel[i]);
                if(e){ e.click(); return 'ok'; }
              }
              return 'wait';
            })()
        """
    }
}
