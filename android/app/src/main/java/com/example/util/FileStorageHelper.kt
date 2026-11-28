package com.example.util

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import androidx.core.content.FileProvider
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.util.Locale

data class SelectedFileInfo(
    val fileName: String,
    val fileSizeBytes: Long,
    val mimeType: String
)

data class SavedFileResult(
    val uri: Uri,
    val bytesWritten: Long
)

object FileStorageHelper {

    private const val WENDYDROP_SUBFOLDER = "WendyDrop"
    private const val BUFFER_SIZE = 64 * 1024

    fun sanitizeFileName(rawName: String): String {
        val base = rawName
            .substringAfterLast('/')
            .substringAfterLast('\\')
            .replace("\u0000", "")
            .replace(":", "_")
            .replace(Regex("[<>\"|?*]"), "_")
            .trim()
        return if (base.isBlank() || base == "." || base == "..") {
            "wendydrop_file_${System.currentTimeMillis()}"
        } else {
            base
        }
    }

    fun resolveConfinedFile(baseDir: File, fileName: String): File? {
        val safeName = sanitizeFileName(fileName)
        val candidate = File(baseDir, safeName)
        val canonicalBase = baseDir.canonicalPath.trimEnd(File.separatorChar) + File.separator
        val canonicalTarget = candidate.canonicalPath
        return if (canonicalTarget.startsWith(canonicalBase)) candidate else null
    }

    fun getFileInfo(context: Context, uri: Uri): SelectedFileInfo {
        var name = "file_${System.currentTimeMillis()}"
        var size = 0L

        context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                val sizeIndex = cursor.getColumnIndex(OpenableColumns.SIZE)
                if (nameIndex >= 0) {
                    cursor.getString(nameIndex)?.takeIf { it.isNotBlank() }?.let { name = it }
                }
                if (sizeIndex >= 0 && !cursor.isNull(sizeIndex)) {
                    size = cursor.getLong(sizeIndex)
                }
            }
        }

        if (size <= 0L) {
            try {
                context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { afd ->
                    if (afd.length > 0L) {
                        size = afd.length
                    }
                }
            } catch (_: Exception) {
            }
        }

        val mimeType = context.contentResolver.getType(uri) ?: inferMimeType(name)
        return SelectedFileInfo(
            fileName = sanitizeFileName(name),
            fileSizeBytes = size,
            mimeType = mimeType
        )
    }

    fun inferMimeType(fileName: String): String {
        val ext = fileName.substringAfterLast('.', "").lowercase(Locale.US)
        if (ext.isBlank()) return "application/octet-stream"
        if (ext == "apk") return "application/vnd.android.package-archive"
        return MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext)
            ?: "application/octet-stream"
    }

    fun isImageFile(fileName: String, mimeType: String): Boolean {
        if (mimeType.startsWith("image/", ignoreCase = true)) return true
        val ext = fileName.substringAfterLast('.', "").lowercase(Locale.US)
        return ext in setOf("jpg", "jpeg", "png", "webp", "gif", "bmp", "heic", "heif")
    }

    fun formatFileSize(bytes: Long): String {
        if (bytes <= 0L) return "0 Б"
        val kb = 1024.0
        val mb = kb * 1024.0
        val gb = mb * 1024.0
        return when {
            bytes >= gb -> String.format(Locale.US, "%.2f ГБ", bytes / gb)
            bytes >= mb -> String.format(Locale.US, "%.1f МБ", bytes / mb)
            bytes >= kb -> String.format(Locale.US, "%.0f КБ", bytes / kb)
            else -> "$bytes Б"
        }
    }

    fun saveStreamToDownloads(
        context: Context,
        source: InputStream,
        fileName: String,
        mimeType: String,
        onProgress: (Long) -> Unit = {}
    ): SavedFileResult? {
        val safeName = sanitizeFileName(fileName)
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            saveViaMediaStoreDownloads(context, source, safeName, mimeType, onProgress)
                ?: saveToAppDownloadsWithFileProvider(context, source, safeName, onProgress)
        } else {
            saveLegacyDownloadsWithFileProvider(context, source, safeName, onProgress)
        }
    }

    private fun copyStreamWithProgress(
        input: InputStream,
        output: OutputStream,
        onProgress: (Long) -> Unit
    ): Long {
        val buffer = ByteArray(BUFFER_SIZE)
        var totalCopied = 0L
        var lastReported = 0L
        while (true) {
            val read = input.read(buffer)
            if (read == -1) break
            output.write(buffer, 0, read)
            totalCopied += read
            if (totalCopied - lastReported >= 64 * 1024L) {
                lastReported = totalCopied
                onProgress(totalCopied)
            }
        }
        output.flush()
        onProgress(totalCopied)
        return totalCopied
    }

    private fun saveViaMediaStoreDownloads(
        context: Context,
        source: InputStream,
        safeName: String,
        mimeType: String,
        onProgress: (Long) -> Unit
    ): SavedFileResult? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return null
        return try {
            val resolver = context.contentResolver
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, safeName)
                put(MediaStore.Downloads.MIME_TYPE, mimeType)
                put(
                    MediaStore.Downloads.RELATIVE_PATH,
                    "${Environment.DIRECTORY_DOWNLOADS}/$WENDYDROP_SUBFOLDER"
                )
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
            val collection = MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            val itemUri = resolver.insert(collection, values) ?: return null

            val copied = resolver.openOutputStream(itemUri)?.use { output ->
                copyStreamWithProgress(source, output, onProgress)
            } ?: run {
                resolver.delete(itemUri, null, null)
                return null
            }

            val finishValues = ContentValues().apply {
                put(MediaStore.Downloads.IS_PENDING, 0)
            }
            resolver.update(itemUri, finishValues, null, null)
            SavedFileResult(uri = itemUri, bytesWritten = copied)
        } catch (_: Exception) {
            null
        }
    }

    @Suppress("DEPRECATION")
    private fun saveLegacyDownloadsWithFileProvider(
        context: Context,
        source: InputStream,
        safeName: String,
        onProgress: (Long) -> Unit
    ): SavedFileResult? {
        return try {
            val publicDownloads = Environment.getExternalStoragePublicDirectory(
                Environment.DIRECTORY_DOWNLOADS
            )
            val targetDir = File(publicDownloads, WENDYDROP_SUBFOLDER)
            if (!targetDir.exists()) {
                targetDir.mkdirs()
            }
            if (targetDir.exists() && targetDir.canWrite()) {
                val destFile = resolveUniqueFile(targetDir, safeName) ?: return null
                val copied = FileOutputStream(destFile).use { output ->
                    copyStreamWithProgress(source, output, onProgress)
                }
                val uri = FileProvider.getUriForFile(
                    context,
                    "${context.packageName}.fileprovider",
                    destFile
                )
                SavedFileResult(uri = uri, bytesWritten = copied)
            } else {
                saveToAppDownloadsWithFileProvider(context, source, safeName, onProgress)
            }
        } catch (_: Exception) {
            saveToAppDownloadsWithFileProvider(context, source, safeName, onProgress)
        }
    }

    private fun saveToAppDownloadsWithFileProvider(
        context: Context,
        source: InputStream,
        safeName: String,
        onProgress: (Long) -> Unit
    ): SavedFileResult? {
        return try {
            val baseDir = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)
                ?: context.filesDir
            val targetDir = File(baseDir, WENDYDROP_SUBFOLDER)
            if (!targetDir.exists()) {
                targetDir.mkdirs()
            }
            val destFile = resolveUniqueFile(targetDir, safeName) ?: return null
            val copied = FileOutputStream(destFile).use { output ->
                copyStreamWithProgress(source, output, onProgress)
            }
            val uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                destFile
            )
            SavedFileResult(uri = uri, bytesWritten = copied)
        } catch (_: Exception) {
            null
        }
    }

    private fun resolveUniqueFile(dir: File, fileName: String): File? {
        var candidate = resolveConfinedFile(dir, fileName) ?: return null
        if (!candidate.exists()) return candidate

        val dotIndex = fileName.lastIndexOf('.')
        val base = if (dotIndex > 0) fileName.substring(0, dotIndex) else fileName
        val ext = if (dotIndex > 0) fileName.substring(dotIndex) else ""

        var counter = 1
        while (candidate.exists()) {
            candidate = resolveConfinedFile(dir, "${base}_($counter)$ext") ?: return null
            counter++
        }
        return candidate
    }

    fun openFile(context: Context, uriString: String, mimeType: String): Boolean {
        return try {
            val parsedUri = Uri.parse(uriString)
            val safeUri = if (parsedUri.scheme == "file" && parsedUri.path != null) {
                FileProvider.getUriForFile(
                    context,
                    "${context.packageName}.fileprovider",
                    File(parsedUri.path!!)
                )
            } else {
                parsedUri
            }
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(safeUri, mimeType.ifBlank { "*/*" })
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            true
        } catch (_: Exception) {
            false
        }
    }
}
