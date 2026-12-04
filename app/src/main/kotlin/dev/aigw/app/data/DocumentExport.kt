package dev.aigw.app.data

import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import java.io.File

/**
 * 没有系统文件选择器时的导出路径。
 *
 * SAF 的 CREATE_DOCUMENT 依赖 DocumentsUI，部分精简固件（随身 WiFi、车机）不带它，
 * 调用时直接抛 ActivityNotFoundException。这里退回公共下载目录：Android 10 起用
 * MediaStore 写入不需要任何权限，更早的版本只能落在应用自己的外部目录。
 *
 * 返回给用户看的位置，失败返回 null。
 */
fun Context.saveToDownloads(fileName: String, mimeType: String, content: String): String? =
    runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, fileName)
                put(MediaStore.Downloads.MIME_TYPE, mimeType)
                put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
            }
            val uri = contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                ?: return@runCatching null
            contentResolver.openOutputStream(uri)?.use { it.write(content.toByteArray(Charsets.UTF_8)) }
                ?: return@runCatching null
            "Download/$fileName"
        } else {
            val dir = getExternalFilesDir(null) ?: filesDir
            val file = File(dir, fileName)
            file.writeText(content, Charsets.UTF_8)
            file.absolutePath
        }
    }.getOrNull()
