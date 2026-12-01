package io.freecrack.ui

import android.Manifest
import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.viewmodel.compose.viewModel
import coil.compose.AsyncImage
import io.freecrack.core.AppCard
import io.freecrack.core.AppPage
import io.freecrack.core.Category
import io.freecrack.core.Site
import io.freecrack.core.Variant
import io.freecrack.download.DownloadTask
import io.freecrack.download.Downloads
import io.freecrack.download.TaskState
import io.freecrack.download.bytes
import io.freecrack.download.mb
import io.freecrack.install.ApkInfo
import io.freecrack.install.ApkInspector
import io.freecrack.install.ApkInstaller
import java.io.File

class MainActivity : ComponentActivity() {

    private val askNotifications = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            askNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
        }

        val deepLink: AppCard? = intent?.dataString?.let { url ->
            Site.byHost(runCatching { android.net.Uri.parse(url).host.orEmpty() }.getOrDefault(""))
                ?.let { AppCard(site = it, title = "", url = url) }
        }

        setContent {
            FreeCrackTheme { Root(openOnStart = deepLink) }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        recreate()
    }
}

// ---------------------------------------------------------------- корень

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Root(openOnStart: AppCard? = null) {
    val vm: MainViewModel = viewModel()
    val tasks by Downloads.tasks.collectAsState()
    var tab by remember { mutableIntStateOf(0) }
    var pendingInstall by remember { mutableStateOf<File?>(null) }
    val ctx = LocalContext.current

    if (openOnStart != null) {
        LaunchedEffect(openOnStart) { vm.open(openOnStart) }
    }

    BackHandler(enabled = vm.opened != null) { vm.close() }

    Box(Modifier.fillMaxSize()) {
        Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            topBar = {
                TopAppBar(
                    title = { Text("FreeCrack", fontWeight = FontWeight.SemiBold) },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.background,
                    )
                )
            },
            bottomBar = {
                NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
                    NavigationBarItem(
                        selected = tab == 0,
                        onClick = { tab = 0; vm.clearError() },
                        icon = { Icon(Icons.Default.Search, null) },
                        label = { Text("Поиск") },
                    )
                    NavigationBarItem(
                        selected = tab == 1,
                        onClick = { tab = 1; vm.clearError() },
                        icon = { Icon(Icons.Default.List, null) },
                        label = { Text("Каталог") },
                    )
                    NavigationBarItem(
                        selected = tab == 2,
                        onClick = { tab = 2 },
                        icon = { Icon(Icons.Default.KeyboardArrowDown, null) },
                        label = {
                            val active = tasks.count {
                                it.state == TaskState.RUNNING || it.state == TaskState.RESOLVING
                            }
                            Text(if (active > 0) "Загрузки $active" else "Загрузки")
                        },
                    )
                }
            },
        ) { pad ->
            AnimatedContent(
                targetState = tab,
                transitionSpec = {
                    val dir = if (targetState > initialState) 1 else -1
                    val spec = tween<IntOffset>(320, easing = FastOutSlowInEasing)
                    (slideInHorizontally(spec) { it / 6 * dir } + fadeIn(tween(220)))
                        .togetherWith(
                            slideOutHorizontally(spec) { -it / 6 * dir } + fadeOut(tween(150))
                        )
                },
                modifier = Modifier.padding(pad).fillMaxSize(),
                label = "tabs",
            ) { t ->
                when (t) {
                    0 -> SearchPane(vm)
                    1 -> CatalogPane(vm)
                    else -> DownloadsPane(tasks) { pendingInstall = it }
                }
            }
        }

        // страница приложения выезжает поверх вкладок
        AnimatedContent(
            targetState = vm.opened,
            transitionSpec = {
                if (targetState != null) {
                    (slideInVertically(tween(360, easing = FastOutSlowInEasing)) { it } + fadeIn(tween(200)))
                        .togetherWith(fadeOut(tween(140)))
                } else {
                    fadeIn(tween(140))
                        .togetherWith(
                            slideOutVertically(tween(320, easing = FastOutSlowInEasing)) { it } + fadeOut(tween(220))
                        )
                }
            },
            modifier = Modifier.fillMaxSize(),
            label = "page",
        ) { page ->
            if (page == null) {
                Box(Modifier.fillMaxSize())
            } else {
                AppScreen(
                    page = page,
                    tasks = tasks,
                    onClose = vm::close,
                    onDownload = vm::download,
                    onInstall = { pendingInstall = it },
                )
            }
        }

        // «открываю страницу» — мягкий затемняющий круг по центру
        AnimatedVisibility(
            visible = vm.opening,
            enter = fadeIn(tween(180)),
            exit = fadeOut(tween(180)),
        ) {
            Box(
                Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.45f)),
                contentAlignment = Alignment.Center,
            ) {
                CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
            }
        }
    }

    pendingInstall?.let { file ->
        InstallDialog(
            file = file,
            onDismiss = { pendingInstall = null },
            onConfirm = {
                ApkInstaller.install(ctx, file)
                pendingInstall = null
            },
        )
    }
}

// ---------------------------------------------------------------- поиск

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SearchPane(vm: MainViewModel) {
    val clipboard = LocalClipboardManager.current
    val visible = vm.visible

    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = vm.query,
                onValueChange = vm::onQuery,
                modifier = Modifier.weight(1f),
                placeholder = { Text("Название игры") },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { vm.search() }),
                trailingIcon = {
                    Text(
                        "вставить",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier
                            .clickable {
                                val text = clipboard.getText()?.text?.trim().orEmpty()
                                if (text.startsWith("http")) vm.openLink(text) else vm.search()
                            }
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                    )
                },
            )
            Spacer(Modifier.width(8.dp))
            Button(onClick = vm::search, shape = RoundedCornerShape(14.dp)) { Text("Найти") }
        }

        AnimatedVisibility(visible = vm.searching, enter = fadeIn(tween(150)), exit = fadeOut(tween(150))) {
            LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 12.dp))
        }

        // чипы: быстро отключить источник, если он тормозит или врёт
        AnimatedVisibility(
            visible = vm.results.isNotEmpty(),
            enter = fadeIn(tween(220)) + slideInVertically(tween(220)) { -it / 2 },
            exit = fadeOut(tween(150)),
        ) {
            LazyRow(
                Modifier.fillMaxWidth().padding(top = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(vm.availableSites) { site ->
                    FilterChip(
                        selected = site !in vm.muted,
                        onClick = { vm.toggleSite(site) },
                        label = { Text(site.title) },
                    )
                }
            }
        }

        AnimatedVisibility(visible = vm.error != null, enter = fadeIn(tween(200)), exit = fadeOut(tween(150))) {
            Text(
                vm.error.orEmpty(),
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(top = 12.dp),
            )
        }

        Crossfade(
            targetState = visible.isEmpty(),
            modifier = Modifier.fillMaxSize(),
            label = "search-empty",
        ) { empty ->
            if (empty) {
                EmptyState(
                    if (vm.searching) "Ищу…" else "Введи название или вставь ссылку",
                )
            } else {
                LazyColumn(Modifier.fillMaxSize().padding(top = 8.dp)) {
                    items(visible, key = { it.url }) { card ->
                        CardRow(card, Modifier.animateItem()) { vm.open(card) }
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------- каталог

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CatalogPane(vm: MainViewModel) {
    val listState = rememberLazyListState()
    val list = vm.catalogVisible

    LaunchedEffect(Unit) {
        if (vm.catalog.isEmpty()) vm.loadNextPage()
    }

    val nearEnd by remember {
        derivedStateOf {
            val info = listState.layoutInfo
            val last = info.visibleItemsInfo.lastOrNull()?.index ?: 0
            info.totalItemsCount > 0 && last >= info.totalItemsCount - 5
        }
    }
    LaunchedEffect(nearEnd, list.size) {
        if (nearEnd) vm.loadNextPage()
    }

    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(top = 4.dp),
        ) {
            FilterChip(
                selected = vm.category == Category.GAMES,
                onClick = { vm.selectCategory(Category.GAMES) },
                label = { Text("Игры") },
            )
            FilterChip(
                selected = vm.category == Category.APPS,
                onClick = { vm.selectCategory(Category.APPS) },
                label = { Text("Программы") },
            )
        }

        LazyRow(
            Modifier.fillMaxWidth().padding(top = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(vm.availableSites) { site ->
                FilterChip(
                    selected = site !in vm.muted,
                    onClick = { vm.toggleSite(site) },
                    label = { Text(site.title) },
                )
            }
        }

        Crossfade(
            targetState = list.isEmpty() && !vm.catalogLoading,
            modifier = Modifier.fillMaxSize(),
            label = "catalog-empty",
        ) { empty ->
            if (empty) {
                EmptyState(vm.error ?: "Здесь пока пусто")
            } else {
                LazyColumn(state = listState, modifier = Modifier.fillMaxSize().padding(top = 4.dp)) {
                    items(list, key = { it.url }) { card ->
                        CardRow(card, Modifier.animateItem()) { vm.open(card) }
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
                    }
                    if (vm.catalogLoading) {
                        item {
                            Box(
                                Modifier.fillMaxWidth().padding(24.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                CircularProgressIndicator(Modifier.size(28.dp), strokeWidth = 2.dp)
                            }
                        }
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------- карточка в списке

@Composable
private fun CardRow(card: AppCard, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Row(
        modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AsyncImage(
            model = card.icon,
            contentDescription = null,
            modifier = Modifier.size(52.dp).clip(RoundedCornerShape(13.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant),
        )
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                card.title,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                fontWeight = FontWeight.Medium,
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    card.site.title,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                )
                card.version?.let {
                    Text(
                        " · $it",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                card.size?.let {
                    Text(
                        " · $it",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (card.isMod) {
                    Text(
                        " · MOD",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
        }
    }
}

// ---------------------------------------------------------------- страница приложения

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AppScreen(
    page: AppPage,
    tasks: List<DownloadTask>,
    onClose: () -> Unit,
    onDownload: (AppPage, Variant) -> Unit,
    onInstall: (File) -> Unit,
) {
    val card = page.card
    var expanded by remember(card.url) { mutableStateOf(false) }
    var viewer by remember(card.url) { mutableStateOf<Int?>(null) }
    var appeared by remember(card.url) { mutableStateOf(false) }

    LaunchedEffect(card.url) { appeared = true }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = {},
                navigationIcon = {
                    IconButton(onClick = onClose) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, "Назад")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = Color.Transparent,
                ),
            )
        },
    ) { pad ->
        LazyColumn(
            Modifier.fillMaxSize().padding(pad),
            contentPadding = PaddingValues(bottom = 40.dp),
        ) {
            item {
                AppHeader(card, appeared)
            }

            item {
                Spacer(Modifier.height(18.dp))
                PrimaryAction(page, tasks, onDownload, onInstall)
            }

            if (page.screenshots.isNotEmpty()) {
                item {
                    Spacer(Modifier.height(24.dp))
                    ScreenshotStrip(page.screenshots) { viewer = it }
                }
            }

            if (page.modFeatures.isNotEmpty()) {
                item {
                    Spacer(Modifier.height(24.dp))
                    FeaturesBlock(page.modFeatures)
                }
            }

            if (page.description.isNotBlank()) {
                item {
                    Spacer(Modifier.height(24.dp))
                    DescriptionBlock(page.description, expanded) { expanded = !expanded }
                }
            }

            if (page.variants.isNotEmpty()) {
                item {
                    Spacer(Modifier.height(26.dp))
                    SectionTitle("Файлы")
                }
                items(page.variants, key = { it.url }) { v ->
                    val task = tasks.lastOrNull { it.variant.url == v.url }
                    VariantRow(
                        variant = v,
                        task = task,
                        onDownload = { onDownload(page, v) },
                        onInstall = { task?.let { t -> Downloads.fileOf(t)?.let(onInstall) } },
                        modifier = Modifier.animateItem(),
                    )
                }
            }

            item {
                Spacer(Modifier.height(24.dp))
                Text(
                    "Источник: ${card.site.host}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 20.dp),
                )
            }
        }
    }

    viewer?.let { start ->
        ScreenshotViewer(page.screenshots, start) { viewer = null }
    }
}

@Composable
private fun AppHeader(card: AppCard, appeared: Boolean) {
    val scale by animateFloatAsState(
        targetValue = if (appeared) 1f else 0.86f,
        animationSpec = spring(dampingRatio = 0.62f, stiffness = Spring.StiffnessLow),
        label = "icon-scale",
    )
    val fade by animateFloatAsState(
        targetValue = if (appeared) 1f else 0f,
        animationSpec = tween(320),
        label = "header-fade",
    )

    Column(
        Modifier
            .fillMaxWidth()
            .background(
                Brush.verticalGradient(
                    listOf(
                        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
                        MaterialTheme.colorScheme.background,
                    )
                )
            )
            .padding(horizontal = 20.dp)
            .padding(bottom = 4.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            AsyncImage(
                model = card.icon,
                contentDescription = null,
                modifier = Modifier
                    .size(88.dp)
                    .graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                        alpha = fade
                    }
                    .clip(RoundedCornerShape(22.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant),
            )
            Spacer(Modifier.width(16.dp))
            Column(
                Modifier.graphicsLayer { alpha = fade },
            ) {
                Text(
                    card.title,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(6.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        card.site.title,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    listOfNotNull(card.version, card.size).forEach {
                        Text(
                            " · $it",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                if (card.isMod) {
                    Spacer(Modifier.height(8.dp))
                    Surface(
                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                        shape = RoundedCornerShape(8.dp),
                    ) {
                        Text(
                            "MOD",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PrimaryAction(
    page: AppPage,
    tasks: List<DownloadTask>,
    onDownload: (AppPage, Variant) -> Unit,
    onInstall: (File) -> Unit,
) {
    val primary = page.variants.firstOrNull()
    val task = primary?.let { v -> tasks.lastOrNull { it.variant.url == v.url } }
    val state = task?.state
    val progress by animateFloatAsState(
        targetValue = task?.progress ?: 0f,
        animationSpec = tween(400),
        label = "progress",
    )

    val busy = state == TaskState.RUNNING || state == TaskState.RESOLVING

    val label = when (state) {
        TaskState.RESOLVING -> "Получаю ссылку…"
        TaskState.RUNNING -> "Качается ${(progress * 100).toInt()}%"
        TaskState.PAUSED -> "Продолжить"
        TaskState.FAILED -> "Повторить"
        TaskState.DONE -> "Установить"
        null -> if (primary == null) "Файлов нет" else "Скачать"
    }

    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).animateContentSize()) {
        Button(
            onClick = {
                when (state) {
                    TaskState.DONE -> task?.let { Downloads.fileOf(it)?.let(onInstall) }
                    TaskState.PAUSED, TaskState.FAILED -> task?.let { Downloads.resume(it.id) }
                    TaskState.RUNNING, TaskState.RESOLVING -> Unit
                    null -> primary?.let { onDownload(page, it) }
                }
            },
            enabled = primary != null && !busy,
            modifier = Modifier.fillMaxWidth().height(52.dp),
            shape = RoundedCornerShape(16.dp),
        ) {
            Icon(Icons.Default.KeyboardArrowDown, null, Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
            Text(label, fontWeight = FontWeight.SemiBold)
        }

        if (busy && task != null) {
            Spacer(Modifier.height(10.dp))
            LinearProgressIndicator(
                progress = { if (task.total > 0) progress else 0f },
                modifier = Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(3.dp)),
            )
        }
    }
}

@Composable
private fun ScreenshotStrip(shots: List<String>, onOpen: (Int) -> Unit) {
    val pager = rememberPagerState(pageCount = { shots.size })

    Column {
        HorizontalPager(
            state = pager,
            contentPadding = PaddingValues(horizontal = 20.dp),
            pageSpacing = 10.dp,
            modifier = Modifier.fillMaxWidth().height(190.dp),
        ) { i ->
            AsyncImage(
                model = shots[i],
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .clip(RoundedCornerShape(18.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .clickable { onOpen(i) },
            )
        }

        if (shots.size > 1) {
            Row(
                Modifier.fillMaxWidth().padding(top = 10.dp),
                horizontalArrangement = Arrangement.Center,
            ) {
                shots.indices.forEach { i ->
                    val on = i == pager.currentPage
                    val w by animateDpAsState(if (on) 18.dp else 6.dp, tween(220), label = "dot")
                    Box(
                        Modifier
                            .padding(horizontal = 3.dp)
                            .size(width = w, height = 6.dp)
                            .clip(RoundedCornerShape(3.dp))
                            .background(
                                if (on) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.outline
                            )
                    )
                }
            }
        }
    }
}

@Composable
private fun ScreenshotViewer(shots: List<String>, start: Int, onClose: () -> Unit) {
    Dialog(
        onDismissRequest = onClose,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        val pager = rememberPagerState(initialPage = start, pageCount = { shots.size })
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            HorizontalPager(state = pager, modifier = Modifier.fillMaxSize()) { i ->
                AsyncImage(
                    model = shots[i],
                    contentDescription = null,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize().padding(8.dp),
                )
            }
            IconButton(
                onClick = onClose,
                modifier = Modifier.align(Alignment.TopEnd).padding(12.dp),
            ) {
                Icon(Icons.Default.Close, "Закрыть", tint = Color.White)
            }
            Text(
                "${pager.currentPage + 1} / ${shots.size}",
                style = MaterialTheme.typography.labelMedium,
                color = Color.White.copy(alpha = 0.8f),
                modifier = Modifier.align(Alignment.BottomCenter).padding(20.dp),
            )
        }
    }
}

@Composable
private fun FeaturesBlock(features: List<String>) {
    Column(Modifier.padding(horizontal = 20.dp)) {
        SectionTitle("Особенности мода", inside = true)
        Spacer(Modifier.height(10.dp))
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            shape = RoundedCornerShape(18.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(Modifier.padding(vertical = 6.dp)) {
                features.forEachIndexed { i, f ->
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.Top,
                    ) {
                        Box(
                            Modifier
                                .padding(top = 7.dp)
                                .size(6.dp)
                                .clip(RoundedCornerShape(3.dp))
                                .background(MaterialTheme.colorScheme.primary)
                        )
                        Spacer(Modifier.width(12.dp))
                        Text(f, style = MaterialTheme.typography.bodyMedium)
                    }
                    if (i != features.lastIndex) {
                        HorizontalDivider(
                            color = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f),
                            modifier = Modifier.padding(start = 34.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DescriptionBlock(text: String, expanded: Boolean, onToggle: () -> Unit) {
    Column(Modifier.padding(horizontal = 20.dp)) {
        SectionTitle("Описание", inside = true)
        Spacer(Modifier.height(10.dp))
        Text(
            text,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = if (expanded) Int.MAX_VALUE else 6,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.animateContentSize(),
        )
        if (text.length > 220) {
            TextButton(onClick = onToggle, contentPadding = PaddingValues(0.dp)) {
                Text(if (expanded) "Свернуть" else "Показать полностью")
            }
        }
    }
}

@Composable
private fun VariantRow(
    variant: Variant,
    task: DownloadTask?,
    onDownload: () -> Unit,
    onInstall: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            Icons.Default.KeyboardArrowDown,
            null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(20.dp),
        )
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                variant.label.ifBlank { "Скачать" },
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.bodyMedium,
            )
            task?.let {
                Text(
                    when (it.state) {
                        TaskState.RESOLVING -> "ссылка…"
                        TaskState.RUNNING -> "${(it.progress * 100).toInt()}% · ${it.speed.mb()}/с"
                        TaskState.PAUSED -> "пауза"
                        TaskState.DONE -> "готово"
                        TaskState.FAILED -> "ошибка"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = if (it.state == TaskState.FAILED) MaterialTheme.colorScheme.error
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        TextButton(
            onClick = { if (task?.state == TaskState.DONE) onInstall() else onDownload() }
        ) {
            Text(
                when (task?.state) {
                    TaskState.DONE -> "Установить"
                    TaskState.RUNNING, TaskState.RESOLVING -> "…"
                    TaskState.PAUSED, TaskState.FAILED -> "Продолжить"
                    null -> "Скачать"
                }
            )
        }
    }
    HorizontalDivider(
        color = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f),
        modifier = Modifier.padding(horizontal = 20.dp),
    )
}

@Composable
private fun SectionTitle(text: String, inside: Boolean = false) {
    Text(
        text,
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.SemiBold,
        modifier = if (inside) Modifier else Modifier.padding(horizontal = 20.dp),
    )
}

// ---------------------------------------------------------------- загрузки

@Composable
private fun DownloadsPane(tasks: List<DownloadTask>, onInstall: (File) -> Unit) {
    Crossfade(targetState = tasks.isEmpty(), label = "downloads-empty") { empty ->
        if (empty) {
            EmptyState("Пока пусто")
        } else {
            LazyColumn(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
                items(tasks, key = { it.id }) { t ->
                    val progress by animateFloatAsState(
                        targetValue = t.progress,
                        animationSpec = tween(400),
                        label = "dl-progress",
                    )
                    Column(Modifier.fillMaxWidth().padding(vertical = 12.dp).animateItem()) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                t.title,
                                Modifier.weight(1f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                when (t.state) {
                                    TaskState.RESOLVING -> "ссылка…"
                                    TaskState.DONE -> "готово"
                                    TaskState.FAILED -> "ошибка"
                                    TaskState.PAUSED -> "пауза"
                                    TaskState.RUNNING -> "${(progress * 100).toInt()}%"
                                },
                                style = MaterialTheme.typography.labelMedium,
                                color = if (t.state == TaskState.FAILED) MaterialTheme.colorScheme.error
                                else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }

                        Spacer(Modifier.height(8.dp))
                        LinearProgressIndicator(
                            progress = { progress },
                            modifier = Modifier.fillMaxWidth().height(4.dp)
                                .clip(RoundedCornerShape(4.dp)),
                        )
                        Spacer(Modifier.height(6.dp))

                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                "${t.downloaded.bytes()} / ${t.total.bytes()}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Spacer(Modifier.weight(1f))

                            when (t.state) {
                                TaskState.RUNNING -> TextButton({ Downloads.pause(t.id) }) { Text("Пауза") }
                                TaskState.PAUSED -> TextButton({ Downloads.resume(t.id) }) { Text("Продолжить") }
                                TaskState.DONE -> TextButton({
                                    Downloads.fileOf(t)?.let(onInstall)
                                }) { Text("Установить") }
                                TaskState.FAILED -> TextButton({ Downloads.resume(t.id) }) { Text("Повторить") }
                                else -> Unit
                            }
                            TextButton({ Downloads.cancel(t.id) }) {
                                Text("Удалить", color = Color(0xFFFF5A5A))
                            }
                        }

                        t.error?.let {
                            Text(
                                it,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.error,
                            )
                        }
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
                }

                item {
                    TextButton(
                        onClick = { Downloads.clearFinished() },
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    ) { Text("Убрать завершённые") }
                    Spacer(Modifier.height(24.dp))
                }
            }
        }
    }
}

// ---------------------------------------------------------------- мелочи

@Composable
private fun EmptyState(text: String) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Text(
            text,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodyMedium,
        )
    }
}

@Composable
private fun InstallDialog(file: File, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    val ctx = LocalContext.current
    val info: ApkInfo? = remember(file) { ApkInspector.inspect(ctx, file) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        title = { Text(info?.label ?: file.name, maxLines = 2, overflow = TextOverflow.Ellipsis) },
        text = {
            Column {
                if (info == null) {
                    Text(
                        "Архив не читается — возможно, файл битый.",
                        color = MaterialTheme.colorScheme.error,
                    )
                } else {
                    InfoRow("Пакет", info.packageName)
                    InfoRow("Версия", "${info.versionName} (${info.versionCode})")
                    InfoRow("Минимальный Android", "API ${info.minSdk}")
                    InfoRow("Размер", info.size.bytes())
                    if (info.split) InfoRow("Формат", "split — ставится сессией")
                }
            }
        },
        confirmButton = { TextButton(onClick = onConfirm) { Text("Установить") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена") } },
    )
}

@Composable
private fun InfoRow(key: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
        Text(
            key,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(150.dp),
        )
        Text(
            value,
            style = MaterialTheme.typography.bodyMedium,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
