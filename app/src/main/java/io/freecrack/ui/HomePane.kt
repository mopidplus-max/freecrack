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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items as rowItems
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
    val gridState = rememberLazyGridState()
    val columns = catalogColumns()
    val grid = columns > 1

    val found = vm.visible
    val shown = vm.catalogShown

    LaunchedEffect(Unit) {
        if (vm.catalogGroups.isEmpty()) vm.loadNextPage()
    }

    val nearEnd by remember {
        derivedStateOf {
            val info = gridState.layoutInfo
            val last = info.visibleItemsInfo.lastOrNull()?.index ?: 0
            info.totalItemsCount > 0 && last >= info.totalItemsCount - 5
        }
    }
    LaunchedEffect(nearEnd, shown.size, found.size) {
        if (nearEnd && found.isEmpty()) vm.loadNextPage()
    }

    Column(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            OutlinedTextField(
                value = vm.query,
                onValueChange = vm::onQuery,
                modifier = Modifier
                    .widthIn(max = 760.dp)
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
        }

        Spacer(Modifier.height(8.dp))

        // источники: только иконки, названия уже не нужны
        LazyRow(
            Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            rowItems(vm.availableSites, key = { it.id }) { site ->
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
            LazyVerticalGrid(
                columns = GridCells.Fixed(columns),
                state = gridState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(top = 4.dp, bottom = 24.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Text(
                        "Найдено: ${found.size}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                    )
                }
                gridItems(found, key = { it.key }) { group ->
                    CatalogCell(
                        group = group,
                        grid = grid,
                        modifier = Modifier.animateItem(),
                        onClick = { onOpen(group) },
                    )
                }
            }
            return@Column
        }

        LazyVerticalGrid(
            columns = GridCells.Fixed(columns),
            state = gridState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 24.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (vm.query.isBlank() && vm.history.isNotEmpty()) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Spacer(Modifier.height(6.dp))
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        rowItems(vm.history) { q ->
                            SuggestionChip(
                                onClick = { vm.searchFor(q) },
                                label = { Text(q, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            )
                        }
                    }
                }
            }

            if (shown.isNotEmpty()) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Spacer(Modifier.height(10.dp))
                    SectionTitle("Популярное")
                    Spacer(Modifier.height(10.dp))
                    PopularRow(shown.take(10), onOpen)
                    Spacer(Modifier.height(18.dp))
                }
            }

            item(span = { GridItemSpan(maxLineSpan) }) { FiltersRow(vm) }

            item(span = { GridItemSpan(maxLineSpan) }) {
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

            gridItems(shown, key = { it.key }) { group ->
                CatalogCell(
                    group = group,
                    grid = grid,
                    modifier = Modifier.animateItem(),
                    onClick = { onOpen(group) },
                )
            }

            if (vm.catalogLoading) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Box(
                        Modifier.fillMaxWidth().padding(24.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        CircularProgressIndicator(Modifier.size(28.dp), strokeWidth = 2.dp)
                    }
                }
            }

            if (shown.isEmpty() && !vm.catalogLoading) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    EmptyBox("Здесь пока пусто", Modifier.height(220.dp))
                }
            }
        }
    }
}

/**
 * Одна карточка каталога. На телефоне — строка с разделителем, на планшете —
 * карточка в сетке: две-четыре колонки вместо одной растянутой строки.
 */
@Composable
private fun CatalogCell(
    group: AppGroup,
    grid: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    if (grid) {
        CardRow(
            group = group,
            modifier = modifier
                .padding(8.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(MaterialTheme.colorScheme.surfaceContainer),
            onClick = onClick,
        )
    } else {
        Column {
            CardRow(group, modifier, onClick = onClick)
            HorizontalDivider(
                color = MaterialTheme.colorScheme.outlineVariant,
                modifier = Modifier.padding(horizontal = 16.dp),
            )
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
                rowItems(vm.genres) { g ->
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
        rowItems(groups, key = { "pop-" + it.key }) { group ->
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
