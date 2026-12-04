package io.freecrack.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.freecrack.core.Settings
import io.freecrack.core.ThemeMode

@Composable
fun SettingsPane(onEasyApkCheck: () -> Unit) {
    val ctx = LocalContext.current

    val version = remember {
        runCatching {
            @Suppress("DEPRECATION")
            ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName
        }.getOrNull() ?: "0.8"
    }

    CenteredContent(maxWidth = 760.dp) {
        LazyColumn(
            Modifier.fillMaxSize().padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
        item { Spacer(Modifier.height(4.dp)) }

        item {
            Group("Внешний вид") {
                Text(
                    "Тема",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ThemeMode.entries.forEach { mode ->
                        FilterChip(
                            selected = Settings.theme == mode,
                            onClick = { Settings.applyTheme(mode) },
                            label = { Text(mode.title) },
                        )
                    }
                }
            }
        }

        item {
            Group("Загрузки") {
                ToggleRow(
                    title = "Только по Wi-Fi",
                    subtitle = "На мобильном трафике очередь встанет и дождётся сети",
                    checked = Settings.wifiOnly,
                    onChange = Settings::updateWifiOnly,
                )
                Spacer(Modifier.height(10.dp))
                ToggleRow(
                    title = "Прятать без файлов",
                    subtitle = "Убирать карточки, где на странице нет ни одного apk",
                    checked = Settings.hideEmpty,
                    onChange = Settings::updateHideEmpty,
                )
                if (Settings.hiddenCount > 0) {
                    Text(
                        "Спрятано страниц: ${Settings.hiddenCount}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
            }
        }

        item {
            Group("Источники") {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("easyapk.org", style = MaterialTheme.typography.bodyLarge)
                        Text(
                            "Закрыт капчей. Подтвердите один раз — доступ держится неделю, " +
                                "потом проверка понадобится снова.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    TextButton(onClick = onEasyApkCheck) { Text("Проверка") }
                }
            }
        }

        item {
            Group("История поиска") {
                Text(
                    if (Settings.history.isEmpty()) "Пока пусто"
                    else "Последние запросы: ${Settings.history.size}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row {
                    TextButton(
                        onClick = { Settings.clearHistory() },
                        enabled = Settings.history.isNotEmpty(),
                    ) { Text("Очистить историю") }

                    TextButton(onClick = { Settings.resetChecked() }) {
                        Text("Сбросить скрытые")
                    }
                }
            }
        }

        item {
            Group("О приложении") {
                InfoLine("Версия", version)
                InfoLine("Источники", "5play · androeed · pdalife · passgame · easyapk · trashbox")
                Spacer(Modifier.height(10.dp))
                Text(
                    "Все модификации берутся с открытых сайтов. Приложение ничего не ломает " +
                        "и не меняет файлы — только скачивает и отдаёт системному установщику.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(8.dp))
                TextButton(
                    onClick = {
                        runCatching {
                            ctx.startActivity(
                                Intent(
                                    Intent.ACTION_VIEW,
                                    Uri.parse("https://github.com/mopidplus-max/freecrack/releases")
                                ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            )
                        }
                    }
                ) { Text("Релизы на GitHub") }
            }
        }

        item { Spacer(Modifier.height(30.dp)) }
        }
    }
}

@Composable
private fun Group(title: String, content: @Composable () -> Unit) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        shape = RoundedCornerShape(20.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(16.dp)) {
            Text(
                title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.primary,
            )
            Spacer(Modifier.height(10.dp))
            content()
        }
    }
}

@Composable
private fun ToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().clickable { onChange(!checked) },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(
                subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.height(0.dp))
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
private fun InfoLine(key: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
        Text(
            key,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        Text(value, style = MaterialTheme.typography.bodySmall)
    }
}
