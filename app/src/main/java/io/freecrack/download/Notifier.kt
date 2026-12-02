package io.freecrack.download

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import io.freecrack.R
import io.freecrack.ui.MainActivity
import java.io.File

/** Уведомление «готово» — отдельный канал, чтобы не смешивалось с прогрессом. */
object Notifier {

    private const val CHANNEL = "done"

    /** MainActivity по этому extra сразу открывает диалог установки. */
    const val EXTRA_INSTALL = "install_path"

    fun channel(ctx: Context) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        if (nm.getNotificationChannel(CHANNEL) != null) return
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL, "Скачано", NotificationManager.IMPORTANCE_DEFAULT)
        )
    }

    fun completed(ctx: Context, title: String, file: File) {
        channel(ctx)

        val open = PendingIntent.getActivity(
            ctx,
            file.absolutePath.hashCode(),
            Intent(ctx, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val install = PendingIntent.getActivity(
            ctx,
            file.absolutePath.hashCode() + 1,
            Intent(ctx, MainActivity::class.java)
                .putExtra(EXTRA_INSTALL, file.absolutePath)
                .addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_CLEAR_TOP or
                        Intent.FLAG_ACTIVITY_SINGLE_TOP
                ),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val n = NotificationCompat.Builder(ctx, CHANNEL)
            .setSmallIcon(R.drawable.ic_launcher_fc)
            .setContentTitle(title.ifBlank { file.name })
            .setContentText("Скачано · ${file.length().bytes()} · нажми, чтобы установить")
            .setContentIntent(install)
            .addAction(R.drawable.ic_launcher_fc, "Установить", install)
            .addAction(R.drawable.ic_launcher_fc, "Открыть", open)
            .setAutoCancel(true)
            .build()

        ctx.getSystemService(NotificationManager::class.java)
            .notify(file.absolutePath.hashCode(), n)
    }
}
