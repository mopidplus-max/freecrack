package io.freecrack.ui

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PageSize
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import io.freecrack.core.AppPage
import io.freecrack.core.Comment
import io.freecrack.core.Variant
import io.freecrack.download.DownloadTask
import io.freecrack.download.Downloads
import io.freecrack.download.TaskState
import io.freecrack.download.bytes
import io.freecrack.download.mb
import java.io.File

/** Полноэкранная страница приложения: как в Google Play, только с источниками и модами. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppScreen(
    page: AppPage,
    tasks: List<DownloadTask>,
    onClose: () -> Unit,
    onDownload: (AppPage, Variant) -> Unit,
    onInstall: (File) -> Unit,
) {
    val card = page.card
    val wide = screenWidth() != ScreenWidth.COMPACT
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
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent),
            )
        },
    ) { pad ->
        CenteredContent(maxWidth = 980.dp) {
            LazyColumn(
                Modifier.fillMaxSize().padding(pad),
                contentPadding = PaddingValues(bottom = 40.dp),
            ) {
            item { AppHeader(page, appeared) }

            item {
                Spacer(Modifier.height(18.dp))
                PrimaryAction(page, tasks, onDownload, onInstall)
            }

            if (page.variants.isEmpty()) {
                item {
                    Spacer(Modifier.height(16.dp))
                    NoFilesCard()
                }
            }

            if (page.screenshots.isNotEmpty()) {
                item {
                    Spacer(Modifier.height(24.dp))
                    ScreenshotStrip(page.screenshots, wide) { viewer = it }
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
                    BlockTitle("Файлы")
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

            if (page.comments.isNotEmpty()) {
                item {
                    Spacer(Modifier.height(26.dp))
                    BlockTitle("Комментарии · ${page.comments.size}")
                    Spacer(Modifier.height(8.dp))
                }
                items(page.comments, key = { (it.author + it.text).hashCode() }) { c ->
                    CommentRow(c, Modifier.animateItem())
                }
            }

            item {
                Spacer(Modifier.height(26.dp))
                Row(
                    Modifier.padding(horizontal = 20.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        "Источники:",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    SiteBadges(page.sources.ifEmpty { listOf(card.site) }, 16.dp)
                }
            }
            }
        }
    }

    viewer?.let { start ->
        ScreenshotViewer(page.screenshots, start) { viewer = null }
    }
}

// ---------------------------------------------------------------- шапка

@Composable
private fun AppHeader(page: AppPage, appeared: Boolean) {
    val card = page.card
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
                        MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.9f),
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
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh),
            )
            Spacer(Modifier.width(16.dp))
            Column(Modifier.graphicsLayer { alpha = fade }) {
                Text(
                    card.title,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(8.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    SiteBadges(page.sources.ifEmpty { listOf(card.site) }, 16.dp)
                    val meta = listOfNotNull(card.version, card.size).joinToString(" · ")
                    if (meta.isNotBlank()) {
                        Text(
                            meta,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                if (card.isMod) {
                    Spacer(Modifier.height(8.dp))
                    ModPill()
                }
            }
        }
    }
}

// ---------------------------------------------------------------- кнопка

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

    Column(
        Modifier
            .widthIn(max = 560.dp)
            .fillMaxWidth()
            .padding(horizontal = 20.dp)
            .animateContentSize(),
    ) {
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
private fun NoFilesCard() {
    Card(
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.25f),
        ),
        shape = RoundedCornerShape(18.dp),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
    ) {
        Column(Modifier.padding(16.dp)) {
            Text(
                "На этом источнике файлов нет",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.error,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                "Скорее всего, страница устарела. Такие карточки мы стараемся больше не показывать.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

// ---------------------------------------------------------------- скриншоты

@Composable
private fun ScreenshotStrip(shots: List<String>, wide: Boolean, onOpen: (Int) -> Unit) {
    val pager = rememberPagerState(pageCount = { shots.size })

    Column {
        HorizontalPager(
            state = pager,
            pageSize = if (wide) PageSize.Fixed(460.dp) else PageSize.Fill,
            contentPadding = PaddingValues(horizontal = 20.dp),
            pageSpacing = 10.dp,
            modifier = Modifier.fillMaxWidth().height(if (wide) 300.dp else 190.dp),
        ) { i ->
            AsyncImage(
                model = shots[i],
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .clip(RoundedCornerShape(18.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh)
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

// ---------------------------------------------------------------- блоки

@Composable
private fun BlockTitle(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier.padding(horizontal = 20.dp),
    )
}

@Composable
private fun FeaturesBlock(features: List<String>) {
    Column(Modifier.padding(horizontal = 20.dp)) {
        Text(
            "Особенности мода",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
        )
        Spacer(Modifier.height(10.dp))
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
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
                            color = MaterialTheme.colorScheme.outlineVariant,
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
        Text(
            "Описание",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
        )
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
        if (variant.site != null) {
            SiteBadge(variant.site, 20.dp)
        } else {
            Icon(
                Icons.Default.KeyboardArrowDown,
                null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp),
            )
        }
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
                        TaskState.PAUSED -> if (it.wifiWaiting) "ждём Wi-Fi" else "пауза"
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
        color = MaterialTheme.colorScheme.outlineVariant,
        modifier = Modifier.padding(horizontal = 20.dp),
    )
}

@Composable
private fun CommentRow(comment: Comment, modifier: Modifier = Modifier) {
    Row(
        modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 10.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Box(
            Modifier
                .size(34.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceContainerHigh),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                comment.author.take(1).uppercase(),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
            )
            AsyncImage(
                model = comment.avatar,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize().clip(CircleShape),
            )
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    comment.author,
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                comment.time?.let {
                    Text(
                        " · $it",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.width(6.dp))
                comment.site?.let { SiteBadge(it, 12.dp) }
            }
            Spacer(Modifier.height(3.dp))
            Text(
                comment.text,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 8,
                overflow = TextOverflow.Ellipsis,
                fontSize = 13.sp,
            )
        }
    }
}
