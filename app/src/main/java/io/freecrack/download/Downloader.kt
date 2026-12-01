package io.freecrack.download

import android.content.Context
import io.freecrack.core.FileTarget
import io.freecrack.core.Http
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import kotlin.coroutines.coroutineContext

/**
 * Загрузчик с докачкой.
 *
 * Пишем в getExternalFilesDir("downloads") — там не нужны разрешения,
 * файл можно открыть на запись и он остаётся после перезапуска приложения.
 * Установка идёт через FileProvider, копировать в Downloads не требуется.
 */
class Downloader(private val ctx: Context) {

    data class Progress(val downloaded: Long, val total: Long, val speed: Long)

    fun dir(): File = File(ctx.getExternalFilesDir(null) ?: ctx.filesDir, "downloads").apply { mkdirs() }

    suspend fun download(target: FileTarget, onProgress: (Progress) -> Unit): File =
        withContext(Dispatchers.IO) {
            val fileName = target.fileName.ifBlank { "download.apk" }
            val final = File(dir(), fileName)
            val part = File(dir(), "$fileName.part")

            var start = if (part.exists()) part.length() else 0L

            fun request(from: Long): okhttp3.Response {
                val b = Request.Builder()
                    .url(target.url)
                    .header("User-Agent", Http.UA)
                    .header("Accept", "*/*")
                    .header("Accept-Encoding", "identity")
                target.referer?.let { b.header("Referer", it) }
                if (from > 0) b.header("Range", "bytes=$from-")
                return Http.fileClient.newCall(b.build()).execute()
            }

            var response = request(start)
            var code = response.code

            // сервер не умеет Range — начинаем заново
            if (code == 200 && start > 0) {
                response.close()
                part.delete()
                start = 0
                response = request(0)
                code = response.code
            }

            if (code != 200 && code != 206) {
                val msg = "HTTP $code"
                response.close()
                error(msg)
            }

            val body = response.body ?: run { response.close(); error("пустой ответ") }
            val contentLength = body.contentLength()
            val total = if (code == 206) start + contentLength else contentLength

            var done = start
            var windowStart = System.currentTimeMillis()
            var windowBytes = 0L
            var speed = 0L
            var lastEmit = 0L

            body.byteStream().use { input ->
                FileOutputStream(part, start > 0).use { output ->
                    val buf = ByteArray(256 * 1024)
                    while (true) {
                        coroutineContext.ensureActive()
                        val read = input.read(buf)
                        if (read <= 0) break
                        output.write(buf, 0, read)
                        done += read
                        windowBytes += read

                        val now = System.currentTimeMillis()
                        if (now - windowStart >= 500) {
                            speed = windowBytes * 1000 / (now - windowStart).coerceAtLeast(1)
                            windowStart = now
                            windowBytes = 0
                        }
                        if (now - lastEmit >= 200 || done == total) {
                            lastEmit = now
                            onProgress(Progress(done, total, speed))
                        }
                    }
                }
            }
            response.close()

            // проверка целостности: размер должен сойтись, иначе файл битый
            if (total > 0 && part.length() != total) {
                error("недокачано: ${part.length()} из $total")
            }

            if (final.exists()) final.delete()
            if (!part.renameTo(final)) {
                part.copyTo(final, overwrite = true)
                part.delete()
            }
            final
        }

    /** Догадываемся о типе по расширению — для иконки в списке загрузок. */
    fun isApk(file: File): Boolean =
        file.extension.lowercase() in setOf("apk", "xapk", "apks", "apkm")
}

/** Прерывание по кнопке «пауза» не считается ошибкой. */
class DownloadPaused : CancellationException("paused")
