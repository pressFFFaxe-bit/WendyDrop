package com.example.model

enum class RoomMode {
    Home,
    Hub,
    Client
}

enum class TransferStatus {
    InProgress,
    Completed,
    Failed
}

enum class QrScanMode {
    Hub,
    Pc
}

data class ChatMessage(
    val id: String,
    val sender: String,
    val type: String, // "text" | "file"
    val text: String = "",
    val filename: String = "",
    val fileSize: Long = 0L,
    val localUri: String? = null,
    val timestamp: Long = System.currentTimeMillis(),
    val isMine: Boolean = false,
    val mimeType: String = "application/octet-stream",
    val bytesTransferred: Long = 0L,
    val status: TransferStatus = TransferStatus.Completed,
    val isImage: Boolean = false
) {
    val progressPercent: Int
        get() = when {
            status == TransferStatus.Completed -> 100
            fileSize <= 0L -> 0
            else -> ((bytesTransferred * 100L) / fileSize).toInt().coerceIn(0, 100)
        }

    companion object {
        const val TYPE_TEXT = "text"
        const val TYPE_FILE = "file"
    }
}

data class HubTarget(
    val ip: String,
    val port: Int = 8080
)

data class PcDiscoveryTarget(
    val ip: String,
    val port: Int = 8765,
    val pin: String,
    val name: String = "Windows PC"
)

data class ConnectedPcInfo(
    val key: String,
    val name: String,
    val ip: String,
    val port: Int
)
