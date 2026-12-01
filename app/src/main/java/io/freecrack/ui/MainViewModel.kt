package io.freecrack.ui

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.freecrack.core.AppCard
import io.freecrack.core.AppPage
import io.freecrack.core.Category
import io.freecrack.core.Site
import io.freecrack.core.Variant
import io.freecrack.download.DownloadService
import io.freecrack.download.Downloads
import io.freecrack.net.Androeed
import io.freecrack.net.AppDa
import io.freecrack.net.FivePlay
import io.freecrack.net.PassGame
import io.freecrack.net.SiteParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

class MainViewModel(app: Application) : AndroidViewModel(app) {

    private val parsers: List<SiteParser> = listOf(FivePlay, Androeed, AppDa, PassGame)

    var query by mutableStateOf("")
        private set

    var results by mutableStateOf<List<AppCard>>(emptyList())
        private set

    var searching by mutableStateOf(false)
        private set

    var opened by mutableStateOf<AppPage?>(null)
        private set

    var opening by mutableStateOf(false)
        private set

    var error by mutableStateOf<String?>(null)
        private set

    /** Выключенные источники: чипы над результатами. */
    var muted by mutableStateOf<Set<Site>>(emptySet())
        private set

    // ------------------------------------------------------------ каталог

    var category by mutableStateOf(Category.GAMES)
        private set

    var catalog by mutableStateOf<List<AppCard>>(emptyList())
        private set

    var catalogLoading by mutableStateOf(false)
        private set

    private var catalogPage = 0

    /** Счётчик смены категории: ответ старой категории не должен попасть в новую. */
    private var catalogGen = 0

    fun selectCategory(next: Category) {
        if (next == category) return
        category = next
        catalog = emptyList()
        catalogPage = 0
        catalogLoading = false
        catalogGen++
        error = null
        loadNextPage()
    }

    /**
     * Одна страница каталога = по странице с каждого сайта, перемешанные вперемешку.
     * Иначе первые тридцать карточек — это один сайт, и выглядит как один сайт.
     */
    fun loadNextPage() {
        if (catalogLoading) return
        val next = catalogPage + 1
        val gen = catalogGen
        val cat = category
        catalogLoading = true

        viewModelScope.launch {
            val chunks = coroutineScope {
                parsers.map { parser ->
                    async(Dispatchers.IO) {
                        withTimeoutOrNull(20_000) {
                            runCatching { parser.list(cat, next) }.getOrDefault(emptyList())
                        } ?: emptyList()
                    }
                }.awaitAll()
            }

            if (gen != catalogGen) return@launch // категорию уже переключили

            val fresh = interleave(chunks).filter { c -> catalog.none { it.url == c.url } }
            catalog = catalog + fresh
            catalogPage = next
            catalogLoading = false
            error = if (catalog.isEmpty()) "Каталог не ответил" else null
        }
    }

    val catalogVisible: List<AppCard>
        get() = catalog.filter { it.site !in muted }

    private fun interleave(chunks: List<List<AppCard>>): List<AppCard> {
        val out = ArrayList<AppCard>()
        val longest = chunks.maxOfOrNull { it.size } ?: 0
        for (i in 0 until longest) chunks.forEach { c -> c.getOrNull(i)?.let(out::add) }
        return out
    }

    val visible: List<AppCard>
        get() = results.filter { it.site !in muted }

    val availableSites: List<Site>
        get() = parsers.map { it.site }

    fun onQuery(text: String) {
        query = text
    }

    fun toggleSite(site: Site) {
        muted = if (site in muted) muted - site else muted + site
    }

    /** Веером по всем сразу; кто не ответил за 15 секунд — просто выпадает. */
    fun search() {
        val q = query.trim()
        if (q.length < 2 || searching) return
        searching = true
        error = null
        viewModelScope.launch {
            val found = coroutineScope {
                parsers.map { parser ->
                    async(Dispatchers.IO) {
                        withTimeoutOrNull(15_000) {
                            runCatching { parser.search(q) }.getOrDefault(emptyList())
                        } ?: emptyList()
                    }
                }.awaitAll()
            }.flatten()

            results = found.distinctBy { it.url }
            searching = false
            if (results.isEmpty()) error = "Ничего не нашлось"
        }
    }

    fun open(card: AppCard) {
        if (opening) return
        opening = true
        error = null
        viewModelScope.launch {
            opened = withContext(Dispatchers.IO) {
                runCatching { parserFor(card.site).parsePage(card.url) }
                    .getOrElse {
                        error = it.message ?: "не открылось"
                        null
                    }
            }
            opening = false
        }
    }

    /** Ссылка из буфера обмена или из браузера — открываем сразу, без поиска. */
    fun openLink(url: String) {
        val clean = url.trim()
        if (!clean.startsWith("http")) {
            error = "Это не похоже на ссылку"
            return
        }
        val host = runCatching { android.net.Uri.parse(clean).host.orEmpty() }.getOrDefault("")
        val site = Site.byHost(host)
        if (site == null) {
            error = "Не знаю такой сайт: $host"
            return
        }
        open(AppCard(site = site, title = "", url = clean))
    }

    fun close() {
        opened = null
    }

    fun download(page: AppPage, variant: Variant) {
        Downloads.enqueue(page.card.title, page.card.site.id, variant)
        DownloadService.start(getApplication())
        opened = null
    }

    fun clearError() {
        error = null
    }

    private fun parserFor(site: Site): SiteParser = parsers.first { it.site == site }
}
