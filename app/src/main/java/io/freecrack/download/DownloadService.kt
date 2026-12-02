package io.freecrack.download

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.ConnectivityManager
import android.net.Network
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import io.freecrack.R
import io.freecrack.core.Net
import io.freecrack.ui.MainActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/**
 * Держит процесс живым, пока качается, и показывает прогресс в шторке.
 * Вся логика — в Downloads, тут только витрина и кнопки.
 */
class DownloadService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var watch: Job? = null
    private var netCallback: ConnectivityManager.NetworkCallback? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        createChannel()
        watchWifi()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // с API 29 тип сервиса надо передавать явно, иначе на 34+ будет исключение
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIF_ID, build(null), ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            startForeground(NOTIF_ID, build(null))
        }

        handle(intent)

        if (watch == null) {
            watch = scope.launch {
                Downloads.tasks.collectLatest { tasks ->
                    val live = tasks.filter { it.state.live }
                    if (live.isEmpty()) {
                        stopSelf()
                    } else {
                        getSystemService(NotificationManager::class.java).notify(NOTIF_ID, build(live))
                    }
                }
            }
        }
        return START_STICKY
    }

    override fun onDestroy() {
        netCallback?.let { cb ->
            runCatching {
                getSystemService(ConnectivityManager::class.java)?.unregisterNetworkCallback(cb)
            }
        }
        netCallback = null
        scope.cancel()
        super.onDestroy()
    }

    // ------------------------------------------------------------ кнопки в шторке

    private fun handle(intent: Intent?) {
        val id = intent?.getStringExtra(EXTRA_ID)
        when (intent?.action) {
            ACTION_PAUSE -> id?.let(Downloads::pause)
            ACTION_RESUME -> id?.let(Downloads::resume)
            ACTION_CANCEL -> id?.let(Downloads::cancel)
            ACTION_CANCEL_ALL -> Downloads.tasks.value.forEach { Downloads.cancel(it.id) }
        }
    }

    private fun action(op: String, id: String, label: String, icon: Int = R.drawable.ic_launcher_fc): NotificationCompat.Action {
        val intent = Intent(this, DownloadService::class.java)
            .setAction(op)
            .putExtra(EXTRA_ID, id)
        val pi = PendingIntent.getService(
            this,
            (op + id).hashCode(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        return NotificationCompat.Action.Builder(icon, label, pi).build()
    }

    /** Wi-Fi вернулся — сами будим очередь, если включён режим «только по Wi-Fi». */
    private fun watchWifi() {
        if (netCallback != null) return
        val cm = getSystemService(ConnectivityManager::class.java) ?: return
        val cb = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                if (Net.isWifi(this@DownloadService)) Downloads.resumeWifiWaiting()
            }
        }
        netCallback = cb
        runCatching { cm.registerDefaultNetworkCallback(cb) }
    }

    // ------------------------------------------------------------ уведомление

    private fun build(active: List<DownloadTask>?): Notification {
        val open = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val builder = NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_launcher_fc)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(open)
            .setPriority(NotificationCompat.PRIORITY_LOW)

        when {
            active == null -> {
                builder.setContentTitle("FreeCrack").setContentText("Подготовка…")
            }

            active.size == 1 -> {
                val t = active.first()
                val label = when {
                    t.state == TaskState.RESOLVING -> "Получаю ссылку…"
                    t.state == TaskState.PAUSED && t.wifiWaiting -> "Ждём Wi-Fi · ${t.progress.percent()}"
                    t.state == TaskState.PAUSED -> "На паузе · ${t.progress.percent()}"
                    t.total > 0 -> "${t.progress.percent()} · ${t.speed.mb()}/с"
                    else -> "Качаю…"
                }
                builder.setContentTitle(t.title)
                    .setContentText(label)
                    .setProgress(100, (t.progress * 100).toInt(), t.total == 0L)

                if (t.state == TaskState.RUNNING || t.state == TaskState.RESOLVING) {
                    builder.addAction(action(ACTION_PAUSE, t.id, "Пауза"))
                } else {
                    builder.addAction(action(ACTION_RESUME, t.id, "Продолжить"))
                }
                builder.addAction(action(ACTION_CANCEL, t.id, "Отмена"))
            }

            else -> {
                val done = active.sumOf { it.downloaded }
                val total = active.sumOf { it.total }
                val paused = active.count { it.state == TaskState.PAUSED }
                builder.setContentTitle("Загрузки: ${active.size}")
                    .setContentText(
                        buildString {
                            append("${done.bytes()} из ${total.bytes()}")
                            if (paused > 0) append(" · на паузе $paused")
                        }
                    )
                    .setProgress(100, if (total > 0) ((done * 100) / total).toInt() else 0, total == 0L)

                if (paused > 0) {
                    active.filter { it.state == TaskState.PAUSED }.take(1).forEach {
                        builder.addAction(action(ACTION_RESUME, it.id, "Продолжить"))
                    }
                } else {
                    active.firstOrNull()?.let {
                        builder.addAction(action(ACTION_PAUSE, it.id, "Пауза"))
                    }
                }
                builder.addAction(action(ACTION_CANCEL_ALL, "", "Отменить всё"))
            }
        }
        return builder.build()
    }

    private fun createChannel() {
        val ch = NotificationChannel(CHANNEL, "Загрузки", NotificationManager.IMPORTANCE_LOW).apply {
            setShowBadge(false)
        }
        getSystemService(NotificationManager::class.java).createNotificationChannel(ch)
    }

    companion object {
        private const val CHANNEL = "downloads"
        private const val NOTIF_ID = 0xFC01

        private const val EXTRA_ID = "task_id"
        private const val ACTION_PAUSE = "io.freecrack.PAUSE"
        private const val ACTION_RESUME = "io.freecrack.RESUME"
        private const val ACTION_CANCEL = "io.freecrack.CANCEL"
        private const val ACTION_CANCEL_ALL = "io.freecrack.CANCEL_ALL"

        fun start(ctx: Context) {
            val intent = Intent(ctx, DownloadService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                ctx.startForegroundService(intent)
            } else {
                ctx.startService(intent)
            }
        }
    }
}

private val TaskState.live: Boolean
    get() = this == TaskState.RUNNING || this == TaskState.RESOLVING || this == TaskState.PAUSED

// ---------------------------------------------------------------- форматирование

fun Float.percent(): String = "${(this * 100).toInt()}%"

fun Long.bytes(): String = when {
    this >= 1L shl 30 -> String.format("%.2f ГБ", this / (1L shl 30).toDouble())
    this >= 1L shl 20 -> String.format("%.1f МБ", this / (1L shl 20).toDouble())
    this >= 1L shl 10 -> String.format("%.0f КБ", this / 1024.0)
    else -> "$this Б"
}

fun Long.mb(): String = String.format("%.1f МБ", this / (1L shl 20).toDouble())
