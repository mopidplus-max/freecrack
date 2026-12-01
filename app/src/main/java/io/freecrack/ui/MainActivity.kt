package io.freecrack.ui

import android.Manifest
import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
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
                        val active = tasks.count { it.state == TaskState.RUNNING || it.state == TaskState.RESOLVING }
                        Text(if (active > 0) "Загрузки $active" else "Загрузки")
                    },
                )
            }
        },
    ) { pad ->
        Box(Modifier.padding(pad).fillMaxSize()) {
            when (tab) {
                0 -> SearchPane(
                    vm = vm,
                )
                1 -> CatalogPane(vm = vm)
                else -> DownloadsPane(
                    tasks = tasks,
                    onInstall = { pendingInstall = it },
                )
            }
        }
    }

    vm.opened?.let { page ->
        PageSheet(page, onDismiss = vm::close, onDownload = vm::download)
    }

    if (vm.opening) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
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

        if (vm.searching) {
            LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 12.dp))
        }

        // чипы: быстро отключить источник, если он тормозит или врёт
        if (vm.results.isNotEmpty()) {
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

        vm.error?.let {
            Text(
                it,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(top = 12.dp),
            )
        }

        LazyColumn(Modifier.fillMaxSize().padding(top = 8.dp)) {
            items(visible, key = { it.url }) { card ->
                CardRow(card) { vm.open(card) }
                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
            }
        }
    }
}

@Composable
private fun CardRow(card: AppCard, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 10.dp),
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
            Text(card.title, maxLines = 2, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Medium)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    card.site.title,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                )
                card.version?.let {
                    Text(" · $it", style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                card.size?.let {
                    Text(" · $it", style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (card.isMod) {
                    Text(" · MOD", style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary)
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PageSheet(
    page: AppPage,
    onDismiss: () -> Unit,
    onDownload: (AppPage, Variant) -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(
            Modifier
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp)
                .verticalScroll(rememberScrollState())
        ) {
            Text(page.card.title, style = MaterialTheme.typography.titleLarge)
            Spacer(Modifier.height(6.dp))
            Text(
                listOfNotNull(page.card.site.title, page.card.version, page.card.size)
                    .joinToString(" · "),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            if (page.description.isNotBlank()) {
                Spacer(Modifier.height(12.dp))
                Text(
                    page.description.take(700),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            Spacer(Modifier.height(16.dp))

            if (page.variants.isEmpty()) {
                Text("Файлы не найдены на странице", color = MaterialTheme.colorScheme.error)
            }

            page.variants.forEach { v ->
                Row(
                    Modifier.fillMaxWidth()
                        .clickable { onDownload(page, v) }
                        .padding(vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Default.KeyboardArrowDown, null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(12.dp))
                    Text(
                        v.label.ifBlank { "Скачать" },
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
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

        LazyColumn(state = listState, modifier = Modifier.fillMaxSize().padding(top = 4.dp)) {
            if (list.isEmpty() && !vm.catalogLoading) {
                item {
                    Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                        Text(
                            vm.error ?: "Здесь пока пусто",
                            color = if (vm.error != null) MaterialTheme.colorScheme.error
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            items(list, key = { it.url }) { card ->
                CardRow(card) { vm.open(card) }
                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
            }
            if (vm.catalogLoading) {
                item {
                    Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(Modifier.size(28.dp), strokeWidth = 2.dp)
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------- загрузки

@Composable
private fun DownloadsPane(tasks: List<DownloadTask>, onInstall: (File) -> Unit) {
    if (tasks.isEmpty()) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("Пока пусто", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        return
    }

    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        items(tasks, key = { it.id }) { t ->
            Column(Modifier.fillMaxWidth().padding(vertical = 12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(t.title, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        when (t.state) {
                            TaskState.RESOLVING -> "ссылка…"
                            TaskState.DONE -> "готово"
                            TaskState.FAILED -> "ошибка"
                            TaskState.PAUSED -> "пауза"
                            TaskState.RUNNING -> "${(t.progress * 100).toInt()}%"
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = if (t.state == TaskState.FAILED) MaterialTheme.colorScheme.error
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                Spacer(Modifier.height(8.dp))
                LinearProgressIndicator(
                    progress = { t.progress },
                    modifier = Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(4.dp)),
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
                    TextButton({ Downloads.cancel(t.id) }) { Text("Удалить", color = Color(0xFFFF5A5A)) }
                }

                t.error?.let {
                    Text(it, style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.error)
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

// ---------------------------------------------------------------- установка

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
                    Text("Архив не читается — возможно, файл битый.", color = MaterialTheme.colorScheme.error)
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
        Text(value, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}
