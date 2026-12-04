package io.freecrack.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.freecrack.download.DownloadTask
import io.freecrack.download.Downloads
import io.freecrack.download.TaskState
import io.freecrack.download.bytes
import io.freecrack.download.mb
import io.freecrack.download.percent
import java.io.File

@Composable
fun DownloadsPane(tasks: List<DownloadTask>, onInstall: (File) -> Unit) {
    val ctx = LocalContext.current

    Crossfade(targetState = tasks.isEmpty(), label = "downloads-empty") { empty ->
        CenteredContent(maxWidth = 820.dp) {
            if (empty) {
                EmptyBox("Пока ничего не качается")
                return@CenteredContent
            }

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
                            style = MaterialTheme.typography.bodyLarge,
                        )
                        Text(
                            when (t.state) {
                                TaskState.RESOLVING -> "ссылка…"
                                TaskState.DONE -> "готово"
                                TaskState.FAILED -> "ошибка"
                                TaskState.PAUSED -> if (t.wifiWaiting) "ждём Wi-Fi" else "пауза"
                                TaskState.RUNNING -> "${progress.percent()}"
                            },
                            style = MaterialTheme.typography.labelMedium,
                            color = if (t.state == TaskState.FAILED) MaterialTheme.colorScheme.error
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }

                    Spacer(Modifier.height(8.dp))
                    LinearProgressIndicator(
                        progress = { progress },
                        modifier = Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(4.dp)),
                    )
                    Spacer(Modifier.height(6.dp))

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            if (t.total > 0) "${t.downloaded.bytes()} / ${t.total.bytes()}"
                            else t.downloaded.bytes(),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (t.state == TaskState.RUNNING) {
                            Text(
                                " · ${t.speed.mb()}/с",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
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
                            Text("Удалить", color = MaterialTheme.colorScheme.error)
                        }
                    }

                    if (t.state == TaskState.FAILED) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            t.error?.let {
                                Text(
                                    it,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.error,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                            TextButton({
                                val url = t.variant.referer.ifBlank { t.variant.url }
                                runCatching {
                                    ctx.startActivity(
                                        Intent(Intent.ACTION_VIEW, Uri.parse(url))
                                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                    )
                                }
                            }) { Text("В браузере") }
                        }
                    }

                    if (t.wifiWaiting) {
                        Text(
                            "Загрузка начнётся сама, когда появится Wi-Fi",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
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
