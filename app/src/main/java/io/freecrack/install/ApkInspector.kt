package io.freecrack.install

import android.content.Context
import android.content.pm.PackageManager
import java.io.File

/** Что внутри скачанного файла — до того, как отдавать его установщику. */
data class ApkInfo(
    val label: String?,
    val packageName: String,
    val versionName: String?,
    val versionCode: Long,
    val minSdk: Int,
    val size: Long,
    val split: Boolean,
)

object ApkInspector {

    fun inspect(ctx: Context, file: File): ApkInfo? = runCatching {
        val pm = ctx.packageManager

        @Suppress("DEPRECATION")
        val archive = pm.getPackageArchiveInfo(file.absolutePath, PackageManager.GET_META_DATA)
            ?: return null

        // без этого getApplicationLabel не найдёт ресурсы внутри архива
        archive.applicationInfo?.apply {
            sourceDir = file.absolutePath
            publicSourceDir = file.absolutePath
        }

        val ai = archive.applicationInfo
        val label = ai?.let { pm.getApplicationLabel(it).toString() }
        val verCode = if (android.os.Build.VERSION.SDK_INT >= 28) {
            archive.longVersionCode
        } else {
            @Suppress("DEPRECATION")
            archive.versionCode.toLong()
        }

        ApkInfo(
            label = label,
            packageName = archive.packageName,
            versionName = archive.versionName,
            versionCode = verCode,
            minSdk = ai?.minSdkVersion ?: 0,
            size = file.length(),
            split = file.extension.lowercase() in setOf("xapk", "apks", "apkm"),
        )
    }.getOrNull()
}
