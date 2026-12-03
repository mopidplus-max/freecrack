package io.freecrack.ui

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.freecrack.core.AppCard
import io.freecrack.core.AppGroup
import io.freecrack.core.AppPage
import io.freecrack.core.Category
import io.freecrack.core.Settings
import io.freecrack.core.Site
import io.freecrack.core.Variant
import io.freecrack.core.groupCards
import io.freecrack.download.DownloadService
import io.freecrack.download.Downloads
import io.freecrack.net.Androeed
import io.freecrack.net.EasyApk
import io.freecrack.net.FivePlay
import io.freecrack.net.NeedsHumanCheck
import io.freecrack.net.PassGame
import io.freecrack.net.PdaLife
import io.freecrack.net.SiteParser
import io.freecrack.net.Trashbox
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

class MainViewModel(app: Application) : AndroidViewModel(app) {

    private val parsers: List<SiteParser> =
        listOf(FivePlay, Androeed, PdaLife, PassGame, EasyApk, Trashbox)

    // ------------------------------------------------------------ поиск

    var query by mutableStateOf("")
        private set

    private var searchCards by mutableStateOf<List<AppCard>>(emptyList())

    /** Результаты поиска, склеенные по названию. */
    var results by mutableStateOf<List<AppGroup>>(emptyList())
        private set

    var searching by mutableStateOf(false)
        private set

    // ------------------------------------------------------------ страница

    var opened by mutableStateOf<AppPage?>(null)
        private set

    /** Какая группа открыта: из неё берём иконки источников. */
    var openedGroup by mutableStateOf<AppGroup?>(null)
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

    private var catalog by mutableStateOf<List<AppCard>>(emptyList())

    var catalogGroups by mutableStateOf<List<AppGroup>>(emptyList())
        private set

    var catalogLoading by mutableStateOf(false)
        private set

    var catalogEnd by mutableStateOf(false)
        private set

    /** Фильтр по жанру; null — все. */
    var genre by mutableStateOf<String?>(null)
        private set

    /** Только моды. */
    var modOnly by mutableStateOf(false)
        private set

    private var catalogPage = 0

    /** Счётчик смены категории: ответ старой категории не должен попасть в новую. */
    private var catalogGen = 0

    /** url'ы, которые прямо сейчас проверяем на «есть ли файлы». */
    private val validating = HashSet<String>()

    // ------------------------------------------------------------ проверка easyapk

    /** Что показать человеку: страницу, которая просит подтвердить, что он не робот. */
    data class CheckRequest(val url: String, val retry: () -> Unit)

    var check by mutableStateOf<CheckRequest?>(null)
        private set

    /** Проверка не пройдена: не дёргаем easyapk, пока человек сам не нажмёт. */
    var easyApkBlocked by mutableStateOf(false)
        private set

    /** Первый URL, который упёрся в капчу за текущую операцию. */
    private var challengeUrl: String? = null

    /** Сколько раз за сессию показывали проверку: две неудачи — источник отключаем. */
    private var checkAttempts = 0

    // ------------------------------------------------------------ производные списки

    val visible: List<AppGroup>
        get() = results.filter { it.sites.any { s -> s !in muted } }

    val catalogShown: List<AppGroup>
        get() = catalogGroups.filter { g ->
            g.sites.any { it !in muted } &&
                (genre == null || g.cards.any { it.genre == genre }) &&
                (!modOnly || g.isMod)
        }

    /** Жанры из уже загруженного каталога — чипы под поиском. */
    val genres: List<String>
        get() = catalog.mapNotNull { c ->
            c.genre?.trim()?.takeIf { it.length in 2..26 }
        }.distinct().take(12)

    val availableSites: List<Site>
        get() = parsers.map { it.site }

    val history: List<String>
        get() = Settings.history

    // ------------------------------------------------------------ действия

    fun onQuery(text: String) {
        query = text
    }

    fun toggleSite(site: Site) {
        // easyapk не отвечает, пока не пройдена проверка: тап по чипу её и запускает
        if (site == Site.EASYAPK && easyApkBlocked) {
            requestEasyApkCheck()
            return
        }
        muted = if (site in muted) muted - site else muted + site
    }

    fun chooseGenre(next: String?) {
        genre = if (genre == next) null else next
    }

    fun toggleModOnly() {
        modOnly = !modOnly
    }

    /** Веером по всем сразу; кто не ответил за 15 секунд — просто выпадает. */
    fun search() {
        val q = query.trim()
        if (q.length < 2 || searching) return
        Settings.addHistory(q)
        searching = true
        error = null
        viewModelScope.launch {
            val found = coroutineScope {
                activeParsers().map { parser ->
                    async(Dispatchers.IO) { cardsOf(parser, 15_000) { search(q) } }
                }.awaitAll()
            }.flatten()

            searchCards = found.distinctBy { it.url }
            rebuildSearch()
            searching = false
            if (searchCards.isEmpty()) error = "Ничего не нашлось"

            if (challengeUrl != null) {
                askCheck { search() }
            } else {
                validate(searchCards)
            }
        }
    }

    /** Поиск из истории или из подсказки. */
    fun searchFor(text: String) {
        query = text
        search()
    }

    fun clearSearch() {
        query = ""
        searchCards = emptyList()
        results = emptyList()
        error = null
    }

    fun selectCategory(next: Category) {
        if (next == category) return
        category = next
        catalog = emptyList()
        catalogGroups = emptyList()
        catalogPage = 0
        catalogLoading = false
        catalogEnd = false
        catalogGen++
        genre = null
        error = null
        loadNextPage()
    }

    /**
     * Одна страница каталога = по странице с каждого сайта, перемешанные вперемешку.
     * Иначе первые тридцать карточек — это один сайт, и выглядит как один сайт.
     */
    fun loadNextPage() {
        if (catalogLoading || catalogEnd) return
        val next = catalogPage + 1
        val gen = catalogGen
        val cat = category
        catalogLoading = true

        viewModelScope.launch {
            val chunks = coroutineScope {
                activeParsers().map { parser ->
                    async(Dispatchers.IO) { cardsOf(parser, 20_000) { list(cat, next) } }
                }.awaitAll()
            }

            if (gen != catalogGen) return@launch // категорию уже переключили

            val fresh = interleave(chunks).filter { c -> catalog.none { it.url == c.url } }
            catalog = catalog + fresh
            // упёрлись в капчу — страницу не сдвигаем, после проверки перечитаем её же
            catalogPage = if (challengeUrl != null) next - 1 else next
            catalogLoading = false
            catalogEnd = next > 1 && chunks.all { it.isEmpty() }
            rebuildCatalog()
            error = if (catalog.isEmpty()) "Каталог не ответил" else null

            if (challengeUrl != null) {
                askCheck { loadNextPage() }
            } else {
                validate(fresh)
            }
        }
    }

    fun open(group: AppGroup) {
        if (opening) return
        opening = true
        error = null
        openedGroup = group

        viewModelScope.launch {
            val pages = coroutineScope {
                group.cards.map { card ->
                    async(Dispatchers.IO) { pageOf(card.site, card.url) }
                }.awaitAll()
            }.filterNotNull()

            if (pages.isEmpty()) {
                opening = false
                if (challengeUrl != null) {
                    askCheck { open(group) }
                } else {
                    error = "Страница не открылась"
                }
                return@launch
            }

            val merged = merge(group, pages)
            opened = merged
            opening = false

            // ни одного файла — прячем, чтобы больше не попадалось в списках
            if (merged.variants.isEmpty() && Settings.hideEmpty) {
                pages.forEach { Settings.markChecked(it.card.url, false) }
                rebuildCatalog()
                rebuildSearch()
            }
        }
    }

    fun open(card: AppCard) = open(
        AppGroup(key = card.key.ifBlank { card.url }, title = card.title, cards = listOf(card))
    )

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
        openedGroup = null
    }

    fun download(page: AppPage, variant: Variant) {
        Downloads.enqueue(page.card.title, page.card.site.id, variant)
        DownloadService.start(getApplication())
        opened = null
        openedGroup = null
    }

    fun clearError() {
        error = null
    }

    // ------------------------------------------------------------ проверка easyapk

    /** Человек прошёл проверку: куки уже в Http, повторяем то, что не получилось. */
    fun onCheckPassed() {
        val retry = check?.retry
        check = null
        challengeUrl = null
        easyApkBlocked = false
        retry?.invoke()
    }

    /** Проверку не прошли — не пристаём с ней на каждой странице каталога. */
    fun onCheckCancelled() {
        check = null
        challengeUrl = null
        easyApkBlocked = true
    }

    /** «Пройти проверку» из настроек или по тапу на чип easyapk. */
    fun requestEasyApkCheck() {
        checkAttempts = 0
        easyApkBlocked = false
        check = CheckRequest("${Site.EASYAPK.origin}/games/") {
            if (query.isNotBlank()) search() else reloadCatalog()
        }
    }

    /** Перечитать каталог с первой страницы. */
    fun reloadCatalog() {
        catalog = emptyList()
        catalogGroups = emptyList()
        catalogPage = 0
        catalogLoading = false
        catalogEnd = false
        catalogGen++
        loadNextPage()
    }

    // ------------------------------------------------------------ внутреннее

    private fun activeParsers(): List<SiteParser> =
        parsers.filterNot { it.site == Site.EASYAPK && easyApkBlocked }

    private fun noteChallenge(url: String) {
        if (challengeUrl == null) challengeUrl = url
    }

    private fun askCheck(retry: () -> Unit) {
        val url = challengeUrl ?: return
        challengeUrl = null
        easyApkBlocked = true
        muted = muted - Site.EASYAPK

        // Проверку уже показывали, а сайт всё равно не пускает: дело не в куке
        if (checkAttempts >= 2) {
            error = "easyapk не пускает даже после проверки — источник выключен"
            return
        }
        checkAttempts++
        check = CheckRequest(url, retry)
    }

    /** Список/поиск одного сайта: капча не роняет веер, а запоминается. */
    private suspend fun cardsOf(
        parser: SiteParser,
        budgetMs: Long,
        block: suspend SiteParser.() -> List<AppCard>,
    ): List<AppCard> = try {
        withTimeoutOrNull(budgetMs) { parser.block() } ?: emptyList()
    } catch (c: NeedsHumanCheck) {
        noteChallenge(c.url)
        emptyList()
    } catch (t: Throwable) {
        emptyList()
    }

    private suspend fun pageOf(site: Site, url: String): AppPage? = try {
        withTimeoutOrNull(25_000) { parserFor(site).parsePage(url) }
    } catch (c: NeedsHumanCheck) {
        noteChallenge(c.url)
        null
    } catch (t: Throwable) {
        null
    }

    private fun rebuildCatalog() {
        catalogGroups = groupCards(catalog.filterNot { Settings.isHidden(it.url) })
    }

    private fun rebuildSearch() {
        results = groupCards(searchCards.filterNot { Settings.isHidden(it.url) })
    }

    /**
     * Проверяем, есть ли на странице файлы. Порциями по 8 и только то, что ещё не смотрели:
     * так список постепенно очищается от пустышек, но приложение не висит на старте.
     */
    private fun validate(cards: List<AppCard>) {
        if (!Settings.hideEmpty) return
        val todo = cards.filter {
            !(it.site == Site.EASYAPK && easyApkBlocked) &&
                !Settings.isChecked(it.url) && validating.add(it.url)
        }.take(8)
        if (todo.isEmpty()) return

        viewModelScope.launch {
            val verdicts = coroutineScope {
                todo.map { card ->
                    async(Dispatchers.IO) {
                        val ok = try {
                            parserFor(card.site).hasFiles(card.url)
                        } catch (c: NeedsHumanCheck) {
                            true // не прячем: причину не знаем, а капчу в фоне не показываем
                        } catch (t: Throwable) {
                            true
                        }
                        card.url to ok
                    }
                }.awaitAll()
            }

            verdicts.forEach { (url, ok) ->
                Settings.markChecked(url, ok)
                validating.remove(url)
            }

            if (verdicts.any { !it.second }) {
                rebuildCatalog()
                rebuildSearch()
            }
        }
    }

    private fun merge(group: AppGroup, pages: List<AppPage>): AppPage {
        val primary = group.cards.firstOrNull { it.icon != null } ?: group.primary

        val variants = pages.flatMap { it.variants }.distinctBy { it.url }
        val shots = pages.flatMap { it.screenshots }.distinct().take(14)
        val features = pages.flatMap { it.modFeatures }.distinct().take(16)
        val comments = pages.flatMap { it.comments }.take(24)
        val description = pages.maxByOrNull { it.description.length }?.description.orEmpty()

        val card = primary.copy(
            title = group.title,
            version = group.version ?: pages.firstNotNullOfOrNull { it.card.version },
            size = pages.firstNotNullOfOrNull { it.card.size } ?: group.size,
            genre = group.genre,
            isMod = group.isMod || variants.any { v -> v.label.contains("мод", ignoreCase = true) },
        )

        return AppPage(
            card = card,
            description = description,
            variants = variants,
            screenshots = shots,
            modFeatures = features,
            comments = comments,
            sources = group.sites,
        )
    }

    private fun interleave(chunks: List<List<AppCard>>): List<AppCard> {
        val out = ArrayList<AppCard>()
        val longest = chunks.maxOfOrNull { it.size } ?: 0
        for (i in 0 until longest) chunks.forEach { c -> c.getOrNull(i)?.let(out::add) }
        return out
    }

    private fun parserFor(site: Site): SiteParser = parsers.first { it.site == site }
}
