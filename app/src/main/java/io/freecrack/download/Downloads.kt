package io.freecrack.download

import android.content.Context
import io.freecrack.core.Net
import io.freecrack.core.Settings
import io.freecrack.core.Variant
import io.freecrack.net.NeedsWebView
import io.freecrack.net.Resolver
import io.freecrack.net.WebViewResolver
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.io.File
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

enum class TaskState { RESOLVING, RUNNING, PAUSED, DONE, FAILED }

data class DownloadTask(
    val id: String,
    val title: String,
    val siteId: String,
    val variant: Variant,
    val state: TaskState = TaskState.RESOLVING,
    val fileName: String = "",
    val downloaded: Long = 0,
    val total: Long = 0,
    val speed: Long = 0,
    val error: String? = null,
    val path: String? = null,
    /** Стоит в очереди, потому что включён режим «только по Wi-Fi». */
    val wifiWaiting: Boolean = false,
) {
    val progress: Float
        get() = if (total > 0) (downloaded.toFloat() / total).coerceIn(0f, 1f) else 0f
}

/**
 * Очередь загрузок. Живёт в синглтоне: сервис только держит процесс и рисует уведомление,
 * поэтому пересоздание сервиса ничего не ломает — состояние и корутины остаются здесь.
 */
object Downloads {

    private const val MAX_PARALLEL = 2

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val semaphore = Semaphore(MAX_PARALLEL)
    private val jobs = ConcurrentHashMap<String, Job>()

    private val _tasks = MutableStateFlow<List<DownloadTask>>(emptyList())
    val tasks: StateFlow<List<DownloadTask>> = _tasks.asStateFlow()

    private lateinit var app: Context

    fun init(context: Context) {
        app = context.applicationContext
    }

    fun enqueue(title: String, siteId: String, variant: Variant): String {
        val id = UUID.randomUUID().toString().take(8)
        _tasks.update {
            it + DownloadTask(
                id = id,
                title = title,
                siteId = variant.site?.id ?: siteId,
                variant = variant,
            )
        }
        launch(id, variant)
        return id
    }

    fun pause(id: String) {
        jobs[id]?.cancel(DownloadPaused())
    }

    fun resume(id: String) {
        val task = _tasks.value.firstOrNull { it.id == id } ?: return
        if (task.state == TaskState.RUNNING || task.state == TaskState.RESOLVING) return
        patch(id) { it.copy(state = TaskState.RESOLVING, error = null, wifiWaiting = false) }
        launch(id, task.variant)
    }

    fun cancel(id: String) {
        jobs.remove(id)?.cancel()
        val task = _tasks.value.firstOrNull { it.id == id }
        task?.path?.let { File(it).delete() }
        task?.fileName?.takeIf { it.isNotBlank() }?.let {
            File(Downloader(app).dir(), "$it.part").delete()
        }
        _tasks.update { list -> list.filterNot { it.id == id } }
    }

    fun clearFinished() {
        _tasks.update { list ->
            list.filter {
                it.state == TaskState.RUNNING || it.state == TaskState.RESOLVING || it.state == TaskState.PAUSED
            }
        }
    }

    /** Wi-Fi вернулся — будим тех, кто стоял из-за трафика. */
    fun resumeWifiWaiting() {
        _tasks.value.filter { it.wifiWaiting }.forEach { resume(it.id) }
    }

    fun fileOf(task: DownloadTask): File? = task.path?.let { File(it) }?.takeIf { it.exists() }

    // ------------------------------------------------------------ internals

    private fun launch(id: String, variant: Variant) {
        jobs[id]?.cancel()
        jobs[id] = scope.launch {
            try {
                semaphore.withPermit {
                    if (Settings.wifiOnly && !Net.isWifi(app)) {
                        patch(id) {
                            it.copy(
                                state = TaskState.PAUSED,
                                wifiWaiting = true,
                                speed = 0,
                                error = "Ждём Wi-Fi",
                            )
                        }
                        return@withPermit
                    }

                    patch(id) { it.copy(state = TaskState.RESOLVING, error = null) }

                    val target = try {
                        Resolver.resolve(variant)
                    } catch (hint: NeedsWebView) {
                        // cloudflare или кнопка, нарисованная скриптом — идём браузером
                        WebViewResolver(app).resolve(hint.url, variant.referer)
                    }
                    patch(id) {
                        it.copy(
                            state = TaskState.RUNNING,
                            fileName = target.fileName,
                            total = target.size ?: 0,
                        )
                    }

                    val file = Downloader(app).download(target) { p ->
                        patch(id) {
                            it.copy(
                                downloaded = p.downloaded,
                                total = maxOf(p.total, it.total),
                                speed = p.speed,
                            )
                        }
                    }

                    patch(id) {
                        it.copy(
                            state = TaskState.DONE,
                            downloaded = file.length(),
                            total = file.length(),
                            speed = 0,
                            path = file.absolutePath,
                        )
                    }
                    Notifier.completed(app, titleOf(id), file)
                }
            } catch (paused: DownloadPaused) {
                patch(id) { it.copy(state = TaskState.PAUSED, speed = 0) }
            } catch (cancel: CancellationException) {
                // отмена через cancel() — задачу уже убрали из списка
            } catch (t: Throwable) {
                patch(id) {
                    it.copy(
                        state = TaskState.FAILED,
                        speed = 0,
                        error = t.message ?: t.javaClass.simpleName,
                    )
                }
            } finally {
                jobs.remove(id)
            }
        }
    }

    private fun patch(id: String, block: (DownloadTask) -> DownloadTask) {
        _tasks.update { list -> list.map { if (it.id == id) block(it) else it } }
    }

    private fun titleOf(id: String): String =
        _tasks.value.firstOrNull { it.id == id }?.title.orEmpty()
}
