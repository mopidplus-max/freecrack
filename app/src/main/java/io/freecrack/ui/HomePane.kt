package io.freecrack.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import io.freecrack.core.AppGroup
import io.freecrack.core.Category
import io.freecrack.core.Site

/**
 * «Главная»: поиск, популярное и весь каталог в одном экране.
 * Раньше это были две вкладки, но по факту человек всегда начинал с поиска.
 */
@Composable
fun HomePane(vm: MainViewModel, onOpen: (AppGroup) -> Unit) {
    val clipboard = LocalClipboardManager.current
    val listState = rememberLazyListState()

    val found = vm.visible
    val shown = vm.catalogShown

    LaunchedEffect(Unit) {
        if (vm.catalogGroups.isEmpty()) vm.loadNextPage()
    }

    val nearEnd by remember {
        derivedStateOf {
            val info = listState.layoutInfo
            val last = info.visibleItemsInfo.lastOrNull()?.index ?: 0
            info.totalItemsCount > 0 && last >= info.totalItemsCount - 5
        }
    }
    LaunchedEffect(nearEnd, shown.size, found.size) {
        if (nearEnd && found.isEmpty()) vm.loadNextPage()
    }

    Column(Modifier.fillMaxSize()) {
        OutlinedTextField(
            value = vm.query,
            onValueChange = vm::onQuery,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(top = 6.dp),
            placeholder = { Text("Название игры или программы") },
            singleLine = true,
            shape = RoundedCornerShape(18.dp),
            leadingIcon = { Icon(Icons.Default.Search, null) },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { vm.search() }),
            trailingIcon = {
                if (vm.query.isNotBlank() || vm.results.isNotEmpty()) {
                    IconButton(onClick = vm::clearSearch) {
                        Icon(Icons.Default.Close, "Очистить")
                    }
                } else {
                    Text(
                        "вставить",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier
                            .clickable {
                                val text = clipboard.getText()?.text?.trim().orEmpty()
                                if (text.startsWith("http")) vm.openLink(text) else vm.search()
                            }
                            .padding(horizontal = 10.dp, vertical = 4.dp),
                    )
                }
            },
        )

        Spacer(Modifier.height(8.dp))

        // источники: только иконки, названия уже не нужны
        LazyRow(
            Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(vm.availableSites, key = { it.id }) { site ->
                SiteFilter(site, site !in vm.muted) { vm.toggleSite(site) }
            }
        }

        AnimatedVisibility(
            visible = vm.searching,
            enter = fadeIn(tween(120)),
            exit = fadeOut(tween(120)),
        ) {
            LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 6.dp))
        }

        vm.error?.let {
            Text(
                it,
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
            )
        }

        if (found.isNotEmpty()) {
            // режим поиска: только результаты
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(top = 4.dp, bottom = 24.dp),
            ) {
                item {
                    Text(
                        "Найдено: ${found.size}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                    )
                }
                items(found, key = { it.key }) { group ->
                    CardRow(group, Modifier.animateItem(), onClick = { onOpen(group) })
                    HorizontalDivider(
                        color = MaterialTheme.colorScheme.outlineVariant,
                        modifier = Modifier.padding(horizontal = 16.dp),
                    )
                }
            }
            return@Column
        }

        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 24.dp),
        ) {
            if (vm.query.isBlank() && vm.history.isNotEmpty()) {
                item {
                    Spacer(Modifier.height(6.dp))
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        items(vm.history) { q ->
                            SuggestionChip(
                                onClick = { vm.searchFor(q) },
                                label = { Text(q, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            )
                        }
                    }
                }
            }

            if (shown.isNotEmpty()) {
                item {
                    Spacer(Modifier.height(10.dp))
                    SectionTitle("Популярное")
                    Spacer(Modifier.height(10.dp))
                    PopularRow(shown.take(10), onOpen)
                    Spacer(Modifier.height(18.dp))
                }
            }

            item { FiltersRow(vm) }

            item {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        "Все приложения",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f),
                    )
                    if (vm.catalogEnd) {
                        Text(
                            "всё",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            items(shown, key = { it.key }) { group ->
                CardRow(group, Modifier.animateItem(), onClick = { onOpen(group) })
                HorizontalDivider(
                    color = MaterialTheme.colorScheme.outlineVariant,
                    modifier = Modifier.padding(horizontal = 16.dp),
                )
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

            if (shown.isEmpty() && !vm.catalogLoading) {
                item { EmptyBox("Здесь пока пусто", Modifier.height(220.dp)) }
            }
        }
    }
}

// ---------------------------------------------------------------- части экрана

@Composable
private fun SiteFilter(site: Site, on: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .size(40.dp)
            .alpha(if (on) 1f else 0.35f)
            .clip(CircleShape)
            .background(if (on) site.tint.copy(alpha = 0.14f) else MaterialTheme.colorScheme.surfaceContainer)
            .border(
                1.5.dp,
                if (on) site.tint.copy(alpha = 0.7f) else MaterialTheme.colorScheme.outline,
                CircleShape,
            )
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        SiteBadge(site, 20.dp)
    }
}

@Composable
private fun FiltersRow(vm: MainViewModel) {
    Column {
        if (vm.genres.isNotEmpty()) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                item {
                    FilterChip(
                        selected = vm.genre == null,
                        onClick = { vm.chooseGenre(null) },
                        label = { Text("Все жанры") },
                    )
                }
                items(vm.genres) { g ->
                    FilterChip(
                        selected = vm.genre == g,
                        onClick = { vm.chooseGenre(g) },
                        label = { Text(g, maxLines = 1) },
                    )
                }
            }
        }

        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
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
            FilterChip(
                selected = vm.modOnly,
                onClick = { vm.toggleModOnly() },
                label = { Text("только MOD") },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.2f),
                ),
            )
        }
    }
}

@Composable
private fun PopularRow(groups: List<AppGroup>, onOpen: (AppGroup) -> Unit) {
    LazyRow(
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        items(groups, key = { "pop-" + it.key }) { group ->
            Column(
                Modifier
                    .width(84.dp)
                    .clickable { onOpen(group) },
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(
                    Modifier
                        .size(76.dp)
                        .clip(RoundedCornerShape(20.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                ) {
                    AsyncImage(
                        model = group.icon,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                    if (group.isMod) {
                        Box(Modifier.align(Alignment.BottomEnd).padding(4.dp)) {
                            ModPill("M")
                        }
                    }
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    group.title,
                    style = MaterialTheme.typography.labelSmall,
                    fontSize = 11.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
