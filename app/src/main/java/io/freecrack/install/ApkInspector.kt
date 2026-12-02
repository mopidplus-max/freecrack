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
    /** Разрешения из манифеста: для модов это важнее версии. */
    val permissions: List<String> = emptyList(),
    /** Из них те, что реально страшные. */
    val dangerous: List<String> = emptyList(),
)

object ApkInspector {

    /**
     * Разрешения, которые мод просит чаще всего и которые действительно опасны.
     * Не претендуем на полноту — цель подсветить «зачем игре SMS».
     */
    private val DANGEROUS = setOf(
        "android.permission.SEND_SMS",
        "android.permission.READ_SMS",
        "android.permission.RECEIVE_SMS",
        "android.permission.READ_CONTACTS",
        "android.permission.WRITE_CONTACTS",
        "android.permission.READ_CALL_LOG",
        "android.permission.WRITE_CALL_LOG",
        "android.permission.CALL_PHONE",
        "android.permission.PROCESS_OUTGOING_CALLS",
        "android.permission.READ_PHONE_STATE",
        "android.permission.READ_PHONE_NUMBERS",
        "android.permission.ACCESS_FINE_LOCATION",
        "android.permission.ACCESS_COARSE_LOCATION",
        "android.permission.ACCESS_BACKGROUND_LOCATION",
        "android.permission.RECORD_AUDIO",
        "android.permission.CAMERA",
        "android.permission.READ_EXTERNAL_STORAGE",
        "android.permission.WRITE_EXTERNAL_STORAGE",
        "android.permission.MANAGE_EXTERNAL_STORAGE",
        "android.permission.SYSTEM_ALERT_WINDOW",
        "android.permission.REQUEST_INSTALL_PACKAGES",
        "android.permission.QUERY_ALL_PACKAGES",
        "android.permission.READ_MEDIA_IMAGES",
        "android.permission.READ_MEDIA_VIDEO",
        "android.permission.BIND_ACCESSIBILITY_SERVICE",
        "android.permission.BIND_DEVICE_ADMIN",
        "android.permission.PACKAGE_USAGE_STATS",
    )

    fun inspect(ctx: Context, file: File): ApkInfo? = runCatching {
        val pm = ctx.packageManager

        @Suppress("DEPRECATION")
        val archive = pm.getPackageArchiveInfo(
            file.absolutePath,
            PackageManager.GET_META_DATA or PackageManager.GET_PERMISSIONS,
        ) ?: return null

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

        @Suppress("DEPRECATION")
        val all = archive.requestedPermissions?.toList().orEmpty()
            .map { it.removePrefix("android.permission.") }
            .distinct()

        ApkInfo(
            label = label,
            packageName = archive.packageName,
            versionName = archive.versionName,
            versionCode = verCode,
            minSdk = ai?.minSdkVersion ?: 0,
            size = file.length(),
            split = file.extension.lowercase() in setOf("xapk", "apks", "apkm"),
            permissions = all,
            dangerous = all.filter { "android.permission.$it" in DANGEROUS },
        )
    }.getOrNull()
}
