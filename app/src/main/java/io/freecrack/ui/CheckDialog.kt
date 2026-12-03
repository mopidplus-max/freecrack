package io.freecrack.ui

import android.annotation.SuppressLint
import android.content.Context
import android.webkit.CookieManager
import android.webkit.WebSettings
import android.webkit.WebView
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import io.freecrack.core.Http
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.suspendCancellableCoroutine
import org.json.JSONTokener
import java.io.File
import kotlin.coroutines.resume

private enum class Gate { LOADING, WAIT, DENIED, OK }

/**
 * Проверка на входе в easyapk.org.
 *
 * Сайт закрыт «Антибот Клауд»: до контента не добраться, пока живой человек
 * не нажмёт на квадрат нужного цвета. Приложение принципиально не решает капчу
 * само — показывает настоящий WebView, человек проходит проверку, а куки
 * (они на 7 дней) уезжают в OkHttp, и дальше всё работает обычным HTTP.
 *
 * Заодно снимок страницы кладём в files/dump — по нему подгоняются селекторы,
 * когда шаблон сайта меняется.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun CheckDialog(
    url: String,
    onPassed: () -> Unit,
    onCancel: () -> Unit,
) {
    val ctx = LocalContext.current
    var gate by remember(url) { mutableStateOf(Gate.LOADING) }

    val view = remember(url) {
        val web = WebView(ctx)
        web.settings.javaScriptEnabled = true
        web.settings.domStorageEnabled = true
        web.settings.cacheMode = WebSettings.LOAD_DEFAULT
        web.settings.userAgentString = Http.UA // кука привязана к UA
        val cookies = CookieManager.getInstance()
        cookies.setAcceptCookie(true)
        cookies.setAcceptThirdPartyCookies(web, true)
        web
    }

    DisposableEffect(view) {
        view.loadUrl(url)
        onDispose {
            view.stopLoading()
            view.destroy()
        }
    }

    LaunchedEffect(url) {
        while (isActive) {
            delay(900)
            when (view.js(PROBE).verdict()) {
                "ok" -> {
                    gate = Gate.OK
                    Http.importCookies(view.url ?: url)
                    dump(ctx, view)
                    delay(700)
                    onPassed()
                    break
                }

                "denied" -> gate = Gate.DENIED
                "challenge" -> gate = Gate.WAIT
                else -> Unit
            }
        }
    }

    Dialog(
        onDismissRequest = onCancel,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            color = MaterialTheme.colorScheme.background,
            modifier = Modifier.fillMaxSize(),
        ) {
            Column(Modifier.fillMaxSize()) {
                Column(Modifier.padding(horizontal = 18.dp, vertical = 14.dp)) {
                    Text(
                        "Проверка easyapk",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        when (gate) {
                            Gate.LOADING -> "Открываю страницу…"
                            Gate.WAIT ->
                                "Сайт проверяет, что вы человек: нажмите на квадрат, похожий " +
                                    "по цвету на образец. Окно закроется само."
                            Gate.DENIED ->
                                "Сайт отклонил запрос с этого IP. Если включён VPN — " +
                                    "выключите его и нажмите «Обновить»."
                            Gate.OK -> "Готово. Доступ сохранён на неделю."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = when (gate) {
                            Gate.DENIED -> MaterialTheme.colorScheme.error
                            else -> MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    )
                }

                Box(
                    Modifier
                        .weight(1f)
                        .padding(horizontal = 12.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainer)
                ) {
                    AndroidView(
                        factory = { view },
                        modifier = Modifier.fillMaxSize(),
                    )
                }

                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.End,
                ) {
                    if (gate == Gate.DENIED) {
                        TextButton(onClick = {
                            gate = Gate.LOADING
                            view.reload()
                        }) { Text("Обновить") }
                    }
                    TextButton(onClick = onCancel) { Text("Закрыть") }
                    if (gate == Gate.OK) {
                        TextButton(onClick = onPassed) { Text("Продолжить") }
                    }
                }
            }
        }
    }
}

private suspend fun WebView.js(script: String): String =
    suspendCancellableCoroutine { cont ->
        evaluateJavascript(script) { raw -> cont.resume(raw.orEmpty()) }
    }

/** evaluateJavascript отдаёт JSON-строку: "ok" → ok. */
private fun String.verdict(): String = trim().trim('"')

/** Сохраняем разметку: без неё селекторы не подогнать, когда сайт сменит шаблон. */
private suspend fun dump(ctx: Context, view: WebView) {
    runCatching {
        val raw = view.js("document.documentElement.outerHTML")
        val html = JSONTokener(raw).nextValue() as? String ?: return@runCatching
        val dir = File(ctx.getExternalFilesDir(null), "dump").apply { mkdirs() }
        File(dir, "easyapk.html").writeText(html)
    }
}

private const val PROBE = """
    (function(){
      var t=(document.body&&document.body.innerText)||'';
      if(/denied|отклонен|отклонён/i.test(t)) return 'denied';
      if(t.indexOf('похожий цвет')>=0||t.indexOf('Идёт загрузка')>=0) return 'challenge';
      if(document.querySelector('h1')) return 'ok';
      if(document.querySelector('a[href*="/games/"],a[href*="/soft/"]')) return 'ok';
      if(t.length>800) return 'ok';
      return 'loading';
    })()
"""
