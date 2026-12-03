package io.freecrack.download

import android.content.Context
import android.content.SharedPreferences
import io.freecrack.core.Net
import io.freecrack.core.Settings
import io.freecrack.core.Site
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
import org.json.JSONArray
import org.json.JSONObject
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
 *
 * Список сохраняется в SharedPreferences: после перезапуска приложения готовые файлы
 * остаются в «Загрузках», а недокачанные встают на паузу (файл .part никуда не делся).
 */
object Downloads {

    private const val MAX_PARALLEL = 2

    private const val STORE = "downloads"
    private const val KEY_TASKS = "tasks"
    private const val APK_EXT = "apk"

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val semaphore = Semaphore(MAX_PARALLEL)
    private val jobs = ConcurrentHashMap<String, Job>()

    private val _tasks = MutableStateFlow<List<DownloadTask>>(emptyList())
    val tasks: StateFlow<List<DownloadTask>> = _tasks.asStateFlow()

    private lateinit var app: Context
    private var prefs: SharedPreferences? = null
    private var lastSave = 0L

    fun init(context: Context) {
        if (::app.isInitialized) return
        app = context.applicationContext
        prefs = app.getSharedPreferences(STORE, Context.MODE_PRIVATE)
        _tasks.value = restore()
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
        persist(force = true)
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
        persist(force = true)
    }

    fun clearFinished() {
        _tasks.update { list ->
            list.filter {
                it.state == TaskState.RUNNING || it.state == TaskState.RESOLVING || it.state == TaskState.PAUSED
            }
        }
        persist(force = true)
    }

    /** Wi-Fi вернулся — будим тех, кто стоял из-за трафика. */
    fun resumeWifiWaiting() {
        _tasks.value.filter { it.wifiWaiting }.forEach { resume(it.id) }
    }

    fun fileOf(task: DownloadTask): File? = task.path?.let { File(it) }?.takeIf { it.exists() }

    // ------------------------------------------------------------ сохранение

    private fun persist(force: Boolean = false) {
        val p = prefs ?: return
        val now = System.currentTimeMillis()
        if (!force && now - lastSave < 1000) return
        lastSave = now

        val arr = JSONArray()
        _tasks.value.forEach { arr.put(it.toJson()) }
        p.edit().putString(KEY_TASKS, arr.toString()).apply()
    }

    private fun restore(): List<DownloadTask> {
        val raw = prefs?.getString(KEY_TASKS, null)

        // первый запуск после обновления: список ещё не сохранялся,
        // но apk в папке загрузок уже лежат — показываем их
        if (raw == null) return importFiles()

        val saved = runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { i -> arr.optJSONObject(i)?.toTask() }
        }.getOrDefault(emptyList())

        return saved.map(::normalize)
    }

    private fun normalize(t: DownloadTask): DownloadTask {
        val file = t.path?.let(::File)?.takeIf { it.isFile && it.length() > 0 }
            ?: t.fileName.takeIf { it.isNotBlank() }
                ?.let { File(Downloader(app).dir(), it) }
                ?.takeIf { it.isFile && it.length() > 0 }

        return when (t.state) {
            TaskState.DONE -> if (file != null) {
                t.copy(
                    path = file.absolutePath,
                    downloaded = file.length(),
                    total = file.length(),
                    speed = 0,
                )
            } else {
                t.copy(
                    state = TaskState.FAILED,
                    path = null,
                    downloaded = 0,
                    total = 0,
                    speed = 0,
                    error = "файл пропал — скачайте заново",
                )
            }

            TaskState.RUNNING, TaskState.RESOLVING -> {
                val part = t.fileName.takeIf { it.isNotBlank() }
                    ?.let { File(Downloader(app).dir(), "$it.part") }
                t.copy(
                    state = TaskState.PAUSED,
                    downloaded = part?.takeIf { it.isFile }?.length() ?: t.downloaded,
                    speed = 0,
                    error = null,
                    wifiWaiting = false,
                )
            }

            else -> t.copy(speed = 0)
        }
    }

    private fun importFiles(): List<DownloadTask> =
        Downloader(app).dir().listFiles().orEmpty()
            .filter { it.isFile && it.extension.lowercase() == APK_EXT }
            .sortedByDescending { it.lastModified() }
            .map { f ->
                DownloadTask(
                    id = "file-${f.name.hashCode().toUInt().toString(16)}",
                    title = f.nameWithoutExtension,
                    siteId = "",
                    variant = Variant(
                        label = "",
                        url = "",
                        kind = Variant.Kind.DIRECT,
                        referer = "",
                    ),
                    state = TaskState.DONE,
                    fileName = f.name,
                    downloaded = f.length(),
                    total = f.length(),
                    path = f.absolutePath,
                )
            }

    private fun DownloadTask.toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("title", title)
        put("siteId", siteId)
        put("state", state.name)
        put("fileName", fileName)
        put("downloaded", downloaded)
        put("total", total)
        put("path", path)
        put("error", error)
        put("wifiWaiting", wifiWaiting)
        put(
            "variant",
            JSONObject().apply {
                put("label", variant.label)
                put("url", variant.url)
                put("kind", variant.kind.name)
                put("referer", variant.referer)
                put("site", variant.site?.id)
            },
        )
    }

    private fun JSONObject.toTask(): DownloadTask? = runCatching {
        val v = getJSONObject("variant")
        val siteId = optString("siteId")
        DownloadTask(
            id = getString("id"),
            title = optString("title"),
            siteId = siteId,
            variant = Variant(
                label = v.optString("label"),
                url = v.optString("url"),
                kind = Variant.Kind.valueOf(v.getString("kind")),
                referer = v.optString("referer"),
                site = Site.entries.firstOrNull { it.id == v.optString("site") }
                    ?: Site.entries.firstOrNull { it.id == siteId },
            ),
            state = TaskState.valueOf(optString("state")),
            fileName = optString("fileName"),
            downloaded = optLong("downloaded"),
            total = optLong("total"),
            path = if (isNull("path")) null else optString("path").takeIf { it.isNotBlank() },
            error = if (isNull("error")) null else optString("error").takeIf { it.isNotBlank() },
            wifiWaiting = optBoolean("wifiWaiting"),
        )
    }.getOrNull()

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
        var stateChanged = false
        _tasks.update { list ->
            list.map {
                if (it.id != id) {
                    it
                } else {
                    val next = block(it)
                    if (next.state != it.state) stateChanged = true
                    next
                }
            }
        }
        persist(force = stateChanged)
    }

    private fun titleOf(id: String): String =
        _tasks.value.firstOrNull { it.id == id }?.title.orEmpty()
}
