package io.freecrack.net

/**
 * Сайт требует, чтобы живой человек один раз подтвердил, что он не робот.
 *
 * Это не ошибка сети и не «сайт упал»: страницу отдают, но вместо контента
 * в ней капча. Значит, парсер не может идти дальше — приложение показывает
 * человеку WebView, он проходит проверку, куки остаются в CookieManager
 * на 7 дней, и дальше обычный HTTP работает.
 */
class NeedsHumanCheck(val url: String) : Exception("нужна проверка в браузере")

/**
 * Признаки антибот-заглушки.
 *
 * easyapk.org закрыт «Антибот Клауд»: JS-капча «нажмите на похожий цвет».
 * Если с IP что-то не так (VPN, датацентр), вместо капчи приходит
 * «Sorry, your request has been denied» — тогда и WebView не поможет.
 */
object Antibot {

    private val CHALLENGE = listOf(
        "Антибот Клауд",      // подпись внизу страницы
        "похожий цвет",       // текст капчи
        "/a2s0d5hg/",         // путь скриптов конкретно easyapk
    )

    private val DENIED = listOf(
        "request has been denied",
        "запрос отклонён",
    )

    fun isChallenge(html: String): Boolean = CHALLENGE.any { html.contains(it) }

    fun isDenied(html: String): Boolean = DENIED.any { html.contains(it, ignoreCase = true) }
}
