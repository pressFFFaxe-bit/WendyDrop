package com.example.data

import android.content.Context
import com.example.model.ChatMessage
import com.example.model.TransferStatus
import com.example.util.FileStorageHelper
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray
import org.json.JSONObject

class ChatRepository(context: Context) {

    private val appContext = context.applicationContext
    private val historyFile = File(appContext.filesDir, HISTORY_FILE_NAME)
    private val writeMutex = Mutex()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _messages = MutableStateFlow<List<ChatMessage>>(emptyList())
    val messages: StateFlow<List<ChatMessage>> = _messages.asStateFlow()

    init {
        _messages.value = loadHistoryFromDisk()
    }

    fun getCurrentMessages(): List<ChatMessage> = _messages.value

    fun addOrUpdateMessage(message: ChatMessage) {
        val updated = _messages.value.toMutableList()
        val index = updated.indexOfFirst { it.id == message.id }
        if (index >= 0) {
            val existing = updated[index]
            updated[index] = existing.copy(
                text = message.text.ifEmpty { existing.text },
                filename = message.filename.ifEmpty { existing.filename },
                fileSize = if (message.fileSize > 0L) message.fileSize else existing.fileSize,
                localUri = message.localUri ?: existing.localUri,
                mimeType = if (message.mimeType != "application/octet-stream") message.mimeType else existing.mimeType,
                bytesTransferred = maxOf(existing.bytesTransferred, message.bytesTransferred),
                status = message.status,
                isImage = message.isImage || existing.isImage
            )
        } else {
            updated.add(message)
            updated.sortBy { it.timestamp }
        }
        _messages.value = updated
        persistAsync(updated)
    }

    fun updateTransferProgress(messageId: String, bytesTransferred: Long, totalBytes: Long) {
        val current = _messages.value
        var changed = false
        val updated = current.map { msg ->
            if (msg.id == messageId) {
                changed = true
                msg.copy(
                    bytesTransferred = bytesTransferred,
                    fileSize = if (totalBytes > 0L) totalBytes else msg.fileSize
                )
            } else {
                msg
            }
        }
        if (changed) {
            _messages.value = updated
        }
    }

    fun markTransferCompleted(messageId: String, localUri: String?, finalSize: Long) {
        val current = _messages.value
        var changed = false
        val updated = current.map { msg ->
            if (msg.id == messageId) {
                changed = true
                val resolvedSize = if (finalSize > 0L) finalSize else msg.fileSize
                msg.copy(
                    localUri = localUri ?: msg.localUri,
                    fileSize = resolvedSize,
                    bytesTransferred = resolvedSize,
                    status = TransferStatus.Completed
                )
            } else {
                msg
            }
        }
        if (changed) {
            _messages.value = updated
            persistAsync(updated)
        }
    }

    fun markTransferFailed(messageId: String) {
        val current = _messages.value
        var changed = false
        val updated = current.map { msg ->
            if (msg.id == messageId) {
                changed = true
                msg.copy(status = TransferStatus.Failed)
            } else {
                msg
            }
        }
        if (changed) {
            _messages.value = updated
            persistAsync(updated)
        }
    }

    fun findLocalUriForFilename(safeFileName: String): String? {
        return _messages.value
            .asReversed()
            .firstOrNull {
                it.type == ChatMessage.TYPE_FILE &&
                    it.filename == safeFileName &&
                    !it.localUri.isNullOrBlank()
            }?.localUri
    }

    fun clearHistory() {
        _messages.value = emptyList()
        persistAsync(emptyList())
    }

    fun deleteMessage(messageId: String) {
        val current = _messages.value
        val updated = current.filterNot { it.id == messageId }
        if (updated.size != current.size) {
            _messages.value = updated
            persistAsync(updated)
        }
    }

    fun buildHistorySyncJson(): String {
        val array = JSONArray()
        _messages.value.forEach { msg ->
            array.put(messageToWireJson(msg))
        }
        return JSONObject().apply {
            put("type", "history_sync")
            put("messages", array)
        }.toString()
    }

    fun mergeHistorySync(messagesArray: JSONArray, localSenderName: String): List<ChatMessage> {
        val existingById = _messages.value.associateBy { it.id }.toMutableMap()
        val newlyAddedFiles = mutableListOf<ChatMessage>()

        for (i in 0 until messagesArray.length()) {
            val obj = messagesArray.optJSONObject(i) ?: continue
            val parsed = parseWireMessage(obj, localSenderName) ?: continue
            val existing = existingById[parsed.id]
            if (existing == null) {
                existingById[parsed.id] = parsed
                if (parsed.type == ChatMessage.TYPE_FILE && parsed.localUri == null) {
                    newlyAddedFiles.add(parsed)
                }
            }
        }

        val merged = existingById.values.sortedBy { it.timestamp }
        _messages.value = merged
        persistAsync(merged)
        return newlyAddedFiles
    }

    fun messageToWireJson(msg: ChatMessage): JSONObject {
        return JSONObject().apply {
            put("id", msg.id)
            put("sender", msg.sender)
            put("type", msg.type)
            put("text", msg.text)
            put("filename", msg.filename)
            put("fileSize", msg.fileSize)
            put("timestamp", msg.timestamp)
        }
    }

    fun parseWireMessage(obj: JSONObject, localSenderName: String): ChatMessage? {
        val id = obj.optString("id").ifBlank { return null }
        val sender = obj.optString("sender", "Устройство").ifBlank { "Устройство" }
        val rawType = obj.optString("type", ChatMessage.TYPE_TEXT)
        val type = if (rawType == ChatMessage.TYPE_FILE) ChatMessage.TYPE_FILE else ChatMessage.TYPE_TEXT
        val text = obj.optString("text", "")
        val filename = if (type == ChatMessage.TYPE_FILE) {
            FileStorageHelper.sanitizeFileName(obj.optString("filename", "file"))
        } else {
            ""
        }
        val fileSize = obj.optLong("fileSize", 0L).coerceAtLeast(0L)
        val timestamp = obj.optLong("timestamp", System.currentTimeMillis())
        val mimeType = if (type == ChatMessage.TYPE_FILE) {
            FileStorageHelper.inferMimeType(filename)
        } else {
            "text/plain"
        }
        val isMine = sender == localSenderName

        return ChatMessage(
            id = id,
            sender = sender,
            type = type,
            text = text,
            filename = filename,
            fileSize = fileSize,
            localUri = null,
            timestamp = timestamp,
            isMine = isMine,
            mimeType = mimeType,
            bytesTransferred = if (type == ChatMessage.TYPE_TEXT) 0L else fileSize,
            status = TransferStatus.Completed,
            isImage = type == ChatMessage.TYPE_FILE && FileStorageHelper.isImageFile(filename, mimeType)
        )
    }

    private fun persistAsync(messagesSnapshot: List<ChatMessage>) {
        scope.launch {
            writeMutex.withLock {
                try {
                    val array = JSONArray()
                    messagesSnapshot.forEach { msg ->
                        array.put(
                            JSONObject().apply {
                                put("id", msg.id)
                                put("sender", msg.sender)
                                put("type", msg.type)
                                put("text", msg.text)
                                put("filename", msg.filename)
                                put("fileSize", msg.fileSize)
                                put("localUri", msg.localUri ?: JSONObject.NULL)
                                put("timestamp", msg.timestamp)
                                put("isMine", msg.isMine)
                                put("mimeType", msg.mimeType)
                            }
                        )
                    }
                    val tempFile = File(appContext.filesDir, "$HISTORY_FILE_NAME.tmp")
                    tempFile.writeText(array.toString(), Charsets.UTF_8)
                    if (!tempFile.renameTo(historyFile)) {
                        historyFile.writeText(array.toString(), Charsets.UTF_8)
                        tempFile.delete()
                    }
                } catch (_: Exception) {
                }
            }
        }
    }

    private fun loadHistoryFromDisk(): List<ChatMessage> {
        if (!historyFile.exists()) return emptyList()
        return try {
            val raw = historyFile.readText(Charsets.UTF_8)
            if (raw.isBlank()) return emptyList()
            val array = JSONArray(raw)
            val result = ArrayList<ChatMessage>(array.length())
            for (i in 0 until array.length()) {
                val obj = array.optJSONObject(i) ?: continue
                val id = obj.optString("id").ifBlank { continue }
                val sender = obj.optString("sender", "Устройство")
                val type = obj.optString("type", ChatMessage.TYPE_TEXT)
                val text = obj.optString("text", "")
                val filename = obj.optString("filename", "")
                val fileSize = obj.optLong("fileSize", 0L).coerceAtLeast(0L)
                val localUri = if (obj.isNull("localUri")) null else obj.optString("localUri").ifBlank { null }
                val timestamp = obj.optLong("timestamp", System.currentTimeMillis())
                val isMine = obj.optBoolean("isMine", false)
                val mimeType = obj.optString("mimeType").ifBlank {
                    if (type == ChatMessage.TYPE_FILE) FileStorageHelper.inferMimeType(filename) else "text/plain"
                }
                result.add(
                    ChatMessage(
                        id = id,
                        sender = sender,
                        type = type,
                        text = text,
                        filename = filename,
                        fileSize = fileSize,
                        localUri = localUri,
                        timestamp = timestamp,
                        isMine = isMine,
                        mimeType = mimeType,
                        bytesTransferred = fileSize,
                        status = TransferStatus.Completed,
                        isImage = type == ChatMessage.TYPE_FILE && FileStorageHelper.isImageFile(filename, mimeType)
                    )
                )
            }
            result.sortedBy { it.timestamp }
        } catch (_: Exception) {
            emptyList()
        }
    }

    companion object {
        private const val HISTORY_FILE_NAME = "chat_history.json"
    }
}
