package com.example.util

import android.app.DownloadManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import android.provider.Settings
import android.webkit.MimeTypeMap
import android.widget.Toast
import androidx.core.content.FileProvider
import java.io.File
import java.util.Locale

object FileActionsHelper {

    private const val APK_MIME_TYPE = "application/vnd.android.package-archive"
    private const val COPY_BUFFER_SIZE = 64 * 1024

    fun resolveContentUri(context: Context, uriString: String): Uri? {
        if (uriString.isBlank()) return null
        val parsed = Uri.parse(uriString)
        return when (parsed.scheme?.lowercase(Locale.US)) {
            "content" -> parsed
            "file" -> {
                val path = parsed.path ?: return null
                runCatching {
                    FileProvider.getUriForFile(
                        context,
                        "${context.packageName}.fileprovider",
                        File(path)
                    )
                }.getOrNull()
            }
            null -> {
                val file = File(uriString)
                if (!file.exists()) return null
                runCatching {
                    FileProvider.getUriForFile(
                        context,
                        "${context.packageName}.fileprovider",
                        file
                    )
                }.getOrNull()
            }
            else -> parsed
        }
    }

    fun resolveMimeType(
        context: Context,
        uri: Uri,
        fileName: String = "",
        fallbackMime: String = ""
    ): String {
        val effectiveName = fileName.ifBlank { queryDisplayName(context, uri) }
        val ext = effectiveName.substringAfterLast('.', "").lowercase(Locale.US)
        if (ext == "apk") {
            return APK_MIME_TYPE
        }
        if (ext.isNotBlank()) {
            MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext)?.let { return it }
        }
        val resolverMime = runCatching { context.contentResolver.getType(uri) }.getOrNull()
        if (!resolverMime.isNullOrBlank() && resolverMime != "application/octet-stream") {
            return resolverMime
        }
        return fallbackMime.ifBlank { "*/*" }
    }

    fun openOrInstallFile(
        context: Context,
        uriString: String,
        fileName: String = "",
        fallbackMime: String = ""
    ): Boolean {
        val contentUri = resolveContentUri(context, uriString)
        if (contentUri == null) {
            showToast(context, "Файл не найден на устройстве")
            return false
        }

        val mimeType = resolveMimeType(context, contentUri, fileName, fallbackMime)
        val isApk = mimeType == APK_MIME_TYPE || fileName.endsWith(".apk", ignoreCase = true)

        if (isApk && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            if (!context.packageManager.canRequestPackageInstalls()) {
                val settingsIntent = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES).apply {
                    data = Uri.parse("package:${context.packageName}")
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                return try {
                    showToast(context, "Разрешите установку приложений из WendyDrop")
                    context.startActivity(settingsIntent)
                    true
                } catch (_: Exception) {
                    showToast(context, "Не удалось открыть настройки установки приложений")
                    false
                }
            }
        }

        val viewIntent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(contentUri, mimeType)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return try {
            context.startActivity(viewIntent)
            true
        } catch (_: ActivityNotFoundException) {
            showToast(context, "На устройстве нет приложения для открытия этого типа файла")
            false
        } catch (_: Exception) {
            showToast(context, "Не удалось открыть файл")
            false
        }
    }

    fun shareFile(
        context: Context,
        uriString: String,
        fileName: String = "",
        fallbackMime: String = ""
    ): Boolean {
        val contentUri = resolveContentUri(context, uriString)
        if (contentUri == null) {
            showToast(context, "Файл не найден для отправки")
            return false
        }

        val mimeType = resolveMimeType(context, contentUri, fileName, fallbackMime)
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_STREAM, contentUri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = Intent.createChooser(sendIntent, fileName.ifBlank { "Поделиться файлом" }).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return try {
            context.startActivity(chooser)
            true
        } catch (_: ActivityNotFoundException) {
            showToast(context, "Нет подходящего приложения для отправки файла")
            false
        } catch (_: Exception) {
            showToast(context, "Не удалось поделиться файлом")
            false
        }
    }

    fun copyUriToDestination(
        context: Context,
        sourceUriString: String,
        destinationUri: Uri
    ): Boolean {
        val sourceUri = resolveContentUri(context, sourceUriString) ?: return false
        return try {
            val input = context.contentResolver.openInputStream(sourceUri) ?: return false
            val output = context.contentResolver.openOutputStream(destinationUri) ?: run {
                input.close()
                return false
            }
            input.use { src ->
                output.use { dst ->
                    val buffer = ByteArray(COPY_BUFFER_SIZE)
                    while (true) {
                        val read = src.read(buffer)
                        if (read == -1) break
                        dst.write(buffer, 0, read)
                    }
                    dst.flush()
                }
            }
            true
        } catch (_: Exception) {
            false
        }
    }

    fun openDownloadsFolder(context: Context): Boolean {
        val primaryIntent = Intent(DownloadManager.ACTION_VIEW_DOWNLOADS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        try {
            context.startActivity(primaryIntent)
            return true
        } catch (_: Exception) {
        }

        val fallbackIntent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(
                Uri.parse("content://com.android.externalstorage.documents/document/primary%3ADownload"),
                "vnd.android.document/directory"
            )
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return try {
            context.startActivity(fallbackIntent)
            true
        } catch (_: Exception) {
            showToast(context, "Не удалось открыть папку Загрузки")
            false
        }
    }

    private fun queryDisplayName(context: Context, uri: Uri): String {
        return try {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        if (idx >= 0) return cursor.getString(idx).orEmpty()
                    }
                }
            uri.lastPathSegment.orEmpty()
        } catch (_: Exception) {
            uri.lastPathSegment.orEmpty()
        }
    }

    private fun showToast(context: Context, message: String) {
        Toast.makeText(context.applicationContext, message, Toast.LENGTH_SHORT).show()
    }
}
