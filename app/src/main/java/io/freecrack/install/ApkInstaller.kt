package io.freecrack.install

import android.app.Activity
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.widget.Toast
import androidx.core.content.FileProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.io.File

/**
 * Установка apk.
 *
 * Обычный apk отдаём системному установщику через FileProvider: он сам показывает
 * подтверждение и не зависит от фонового запуска activity. Раньше здесь была только
 * сессия PackageInstaller — её колбэк пытался открыть экран подтверждения из
 * BroadcastReceiver, а на Android 10+ такой запуск блокируется: установка «висела».
 *
 * Сессия осталась для split-архивов (xapk/apks), где системному установщику нужен
 * не один файл, а набор. Копирование в сессию идёт в IO-потоке, чтобы не морозить UI.
 */
object ApkInstaller {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    fun install(ctx: Context, file: File) {
        val app = ctx.applicationContext

        if (!file.exists() || file.length() == 0L) {
            toast(ctx, "Файл не найден — скачайте заново")
            return
        }

        if (!app.packageManager.canRequestPackageInstalls()) {
            toast(ctx, "Разреши установку неизвестных приложений")
            runCatching {
                ctx.startActivity(
                    Intent(
                        Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                        Uri.parse("package:${app.packageName}"),
                    ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            }
            return
        }

        val split = file.extension.lowercase() in setOf("xapk", "apks", "apkm")
        if (split) {
            scope.launch { sessionInstall(app, file) }
            return
        }

        runCatching { openSystemInstaller(ctx, app, file) }
            .onFailure { toast(ctx, "Не удалось открыть установщик: ${it.message}") }
    }

    private fun openSystemInstaller(ctx: Context, app: Context, file: File) {
        val uri = FileProvider.getUriForFile(app, "${app.packageName}.files", file)
        val intent = Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        if (ctx !is Activity) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        ctx.startActivity(intent)
    }

    private fun sessionInstall(ctx: Context, file: File) {
        runCatching {
            val installer = ctx.packageManager.packageInstaller
            val params = PackageInstaller.SessionParams(
                PackageInstaller.SessionParams.MODE_FULL_INSTALL
            ).apply {
                setSize(file.length())
            }

            val sessionId = installer.createSession(params)
            installer.openSession(sessionId).use { session ->
                session.openWrite("base.apk", 0, file.length()).use { out ->
                    file.inputStream().use { it.copyTo(out, 256 * 1024) }
                    session.fsync(out) // без этого система иногда видит обрезанный apk
                }
                session.commit(pendingIntent(ctx, sessionId).intentSender)
            }
        }.onFailure {
            toast(ctx, "Не удалось открыть сессию: ${it.message}")
        }
    }

    private fun pendingIntent(ctx: Context, sessionId: Int): PendingIntent {
        val intent = Intent(ctx, InstallReceiver::class.java).putExtra(EXTRA_SESSION, sessionId)
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0
        return PendingIntent.getBroadcast(ctx, sessionId, intent, flags)
    }

    private fun toast(ctx: Context, text: String) {
        val app = ctx.applicationContext
        Handler(Looper.getMainLooper()).post {
            Toast.makeText(app, text, Toast.LENGTH_LONG).show()
        }
    }

    const val EXTRA_SESSION = "session"
}

class InstallReceiver : BroadcastReceiver() {

    override fun onReceive(ctx: Context, intent: Intent) {
        when (intent.getIntExtra(PackageInstaller.EXTRA_STATUS, -1)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                @Suppress("DEPRECATION")
                val confirm = intent.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)
                confirm?.let {
                    it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    runCatching { ctx.startActivity(it) }
                        .onFailure {
                            Toast.makeText(
                                ctx,
                                "Открой установщик вручную: подтверждение не запустилось",
                                Toast.LENGTH_LONG,
                            ).show()
                        }
                }
            }
            PackageInstaller.STATUS_SUCCESS ->
                Toast.makeText(ctx, "Установлено", Toast.LENGTH_SHORT).show()
            else -> {
                val msg = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)
                Toast.makeText(ctx, "Установка не прошла: $msg", Toast.LENGTH_LONG).show()
            }
        }
    }
}
