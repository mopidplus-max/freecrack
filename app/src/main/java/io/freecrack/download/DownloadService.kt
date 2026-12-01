package io.freecrack.download

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import io.freecrack.R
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
 * Вся логика — в Downloads, тут только витрина.
 */
class DownloadService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var watch: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        createChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // с API 29 тип сервиса надо передавать явно, иначе на 34+ будет исключение
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIF_ID, build(null), ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            startForeground(NOTIF_ID, build(null))
        }

        if (watch == null) {
            watch = scope.launch {
                Downloads.tasks.collectLatest { tasks ->
                    val active = tasks.filter {
                        it.state == TaskState.RUNNING || it.state == TaskState.RESOLVING
                    }
                    if (active.isEmpty()) {
                        stopSelf()
                    } else {
                        getSystemService(NotificationManager::class.java).notify(NOTIF_ID, build(active))
                    }
                }
            }
        }
        return START_STICKY
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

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
                val label = when (t.state) {
                    TaskState.RESOLVING -> "Получаю ссылку…"
                    else -> if (t.total > 0) "${t.progress.percent()} · ${t.speed.mb()}/s" else "Качаю…"
                }
                builder.setContentTitle(t.title)
                    .setContentText(label)
                    .setProgress(100, (t.progress * 100).toInt(), t.total == 0L)
            }
            else -> {
                val done = active.sumOf { it.downloaded }
                val total = active.sumOf { it.total }
                builder.setContentTitle("Загрузки: ${active.size}")
                    .setContentText("${done.bytes()} из ${total.bytes()}")
                    .setProgress(100, if (total > 0) ((done * 100) / total).toInt() else 0, total == 0L)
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

// ---------------------------------------------------------------- форматирование

fun Float.percent(): String = "${(this * 100).toInt()}%"

fun Long.bytes(): String = when {
    this >= 1L shl 30 -> String.format("%.2f ГБ", this / (1L shl 30).toDouble())
    this >= 1L shl 20 -> String.format("%.1f МБ", this / (1L shl 20).toDouble())
    this >= 1L shl 10 -> String.format("%.0f КБ", this / 1024.0)
    else -> "$this Б"
}

fun Long.mb(): String = String.format("%.1f МБ", this / (1L shl 20).toDouble())
