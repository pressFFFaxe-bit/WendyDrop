package com.example.network

import android.content.Context
import android.net.Uri
import com.example.model.NearbyDevice
import com.example.model.PcDiscoveryTarget
import com.example.util.FileStorageHelper
import com.example.util.NetworkUtils
import com.example.util.SavedFileResult
import java.io.IOException
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.SocketTimeoutException
import java.net.URLEncoder
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okio.BufferedSink
import org.json.JSONObject

class FileStreamingClient(
    private val context: Context,
    val okHttpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.SECONDS)
        .writeTimeout(0, TimeUnit.SECONDS)
        .pingInterval(15, TimeUnit.SECONDS)
        .build()
) {

    suspend fun uploadFileStream(
        baseUrl: String,
        uri: Uri,
        fileName: String,
        fileSize: Long,
        mimeType: String,
        sender: String,
        messageId: String,
        onProgress: (Long) -> Unit
    ): Boolean = withContext(Dispatchers.IO) {
        try {
            val safeName = FileStorageHelper.sanitizeFileName(fileName)
            val streamingPartBody = StreamingUriRequestBody(
                context = context,
                uri = uri,
                contentType = mimeType.toMediaTypeOrNull(),
                contentLengthBytes = fileSize,
                onProgress = onProgress
            )

            val multipartBody = MultipartBody.Builder()
                .setType(MultipartBody.FORM)
                .addFormDataPart("id", messageId)
                .addFormDataPart("sender", sender)
                .addFormDataPart("filename", safeName)
                .addFormDataPart("file", safeName, streamingPartBody)
                .build()

            val encodedFilename = URLEncoder.encode(safeName, "UTF-8")
            val request = Request.Builder()
                .url("$baseUrl/upload")
                .header("X-Filename", encodedFilename)
                .header("X-Sender", URLEncoder.encode(sender, "UTF-8"))
                .header("X-Message-Id", messageId)
                .post(multipartBody)
                .build()

            okHttpClient.newCall(request).execute().use { response ->
                response.isSuccessful
            }
        } catch (_: Exception) {
            false
        }
    }

    suspend fun downloadFileStream(
        baseUrl: String,
        fileName: String,
        mimeType: String,
        onProgress: (Long) -> Unit
    ): SavedFileResult? = withContext(Dispatchers.IO) {
        try {
            val safeName = FileStorageHelper.sanitizeFileName(fileName)
            val encodedSegment = URLEncoder.encode(safeName, "UTF-8").replace("+", "%20")
            val request = Request.Builder()
                .url("$baseUrl/files/$encodedSegment")
                .get()
                .build()

            okHttpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@withContext null
                val body = response.body ?: return@withContext null
                val resolvedMime = body.contentType()?.toString()
                    ?.substringBefore(';')
                    ?.takeIf { it.isNotBlank() && it != "application/octet-stream" }
                    ?: mimeType
                body.byteStream().use { input ->
                    FileStorageHelper.saveStreamToDownloads(
                        context = context,
                        source = input,
                        fileName = safeName,
                        mimeType = resolvedMime,
                        onProgress = onProgress
                    )
                }
            }
        } catch (_: Exception) {
            null
        }
    }

    suspend fun discoverPcByPin(
        targetPin: String,
        udpPort: Int = UDP_DISCOVERY_PORT,
        timeoutMillis: Long = 3500L
    ): PcDiscoveryTarget? {
        val device = discoverNearbyDeviceByPin(
            targetPin = targetPin,
            onlyWindows = true,
            udpPort = udpPort,
            timeoutMillis = timeoutMillis
        ) ?: return null
        return PcDiscoveryTarget(
            ip = device.ip,
            port = device.port,
            pin = device.pin,
            name = device.deviceName
        )
    }

    suspend fun discoverNearbyDeviceByPin(
        targetPin: String,
        onlyWindows: Boolean = false,
        udpPort: Int = UDP_DISCOVERY_PORT,
        timeoutMillis: Long = 1800L
    ): NearbyDevice? = withContext(Dispatchers.IO) {
        var socket: DatagramSocket? = null
        try {
            socket = DatagramSocket().apply {
                broadcast = true
                soTimeout = 450
            }

            val probeBytes = DISCOVER_PAYLOAD.toByteArray(Charsets.UTF_8)
            val broadcastTargets = NetworkUtils.getBroadcastAddresses()
            val deadline = System.currentTimeMillis() + timeoutMillis
            var nextProbeAt = 0L
            val recvBuffer = ByteArray(4096)

            while (System.currentTimeMillis() < deadline) {
                val now = System.currentTimeMillis()
                if (now >= nextProbeAt) {
                    for (address in broadcastTargets) {
                        try {
                            val packet = DatagramPacket(probeBytes, probeBytes.size, address, udpPort)
                            socket.send(packet)
                        } catch (_: Exception) {
                        }
                    }
                    nextProbeAt = now + 900L
                }

                try {
                    val responsePacket = DatagramPacket(recvBuffer, recvBuffer.size)
                    socket.receive(responsePacket)
                    val payloadText = String(
                        responsePacket.data,
                        responsePacket.offset,
                        responsePacket.length,
                        Charsets.UTF_8
                    ).trim()
                    val device = parseNearbyDeviceJson(
                        jsonText = payloadText,
                        fallbackIp = responsePacket.address?.hostAddress
                    )
                    if (device != null && device.pin == targetPin && (!onlyWindows || device.deviceType == "windows")) {
                        return@withContext device
                    }
                } catch (_: SocketTimeoutException) {
                    // Continue listening until deadline
                }
            }
            null
        } catch (_: Exception) {
            null
        } finally {
            try {
                socket?.close()
            } catch (_: Exception) {
            }
        }
    }

    private fun parsePcDiscoveryJson(jsonText: String, fallbackIp: String?): PcDiscoveryTarget? {
        val device = parseNearbyDeviceJson(jsonText, fallbackIp) ?: return null
        if (device.deviceType != "windows") return null
        return PcDiscoveryTarget(
            ip = device.ip,
            port = device.port,
            pin = device.pin,
            name = device.deviceName
        )
    }

    fun parseNearbyDeviceJson(jsonText: String, fallbackIp: String?): NearbyDevice? {
        return try {
            val obj = JSONObject(jsonText)
            if (!obj.optString("app").equals("WendyDrop", ignoreCase = true)) return null
            val role = obj.optString("role").trim().lowercase()
            val rawType = obj.optString("deviceType").trim().lowercase()
            val deviceType = when {
                rawType == "android" || rawType == "windows" -> rawType
                role == "pc_client" -> "windows"
                else -> "android"
            }
            val pin = obj.optString("pin").trim()
            if (pin.length != 5 || !pin.all { it.isDigit() }) return null
            val rawIp = obj.optString("ip").trim().ifBlank { fallbackIp.orEmpty() }
            if (!NetworkUtils.isValidLanIpv4(rawIp)) return null
            val defaultPort = if (deviceType == "windows") DEFAULT_PC_PORT else 8080
            val port = obj.optInt("port", defaultPort)
            if (port !in 1..65535) return null
            val fallbackName = if (deviceType == "windows") "Windows PC" else "Android"
            val name = obj.optString("deviceName").trim()
                .ifBlank { obj.optString("name").trim() }
                .ifBlank { fallbackName }
            NearbyDevice(
                ip = rawIp,
                port = port,
                pin = pin,
                deviceName = name,
                deviceType = deviceType,
                lastSeenMs = System.currentTimeMillis()
            )
        } catch (_: Exception) {
            null
        }
    }

    private class StreamingUriRequestBody(
        private val context: Context,
        private val uri: Uri,
        private val contentType: MediaType?,
        private val contentLengthBytes: Long,
        private val onProgress: (Long) -> Unit
    ) : RequestBody() {
        override fun contentType(): MediaType? = contentType

        override fun contentLength(): Long = if (contentLengthBytes > 0L) contentLengthBytes else -1L

        override fun writeTo(sink: BufferedSink) {
            val input = context.contentResolver.openInputStream(uri)
                ?: throw IOException("Unable to open file stream for URI")
            input.use { stream ->
                val buffer = ByteArray(64 * 1024)
                var totalWritten = 0L
                var lastReported = 0L
                while (true) {
                    val read = stream.read(buffer)
                    if (read == -1) break
                    sink.write(buffer, 0, read)
                    totalWritten += read
                    if (totalWritten - lastReported >= 64 * 1024L) {
                        lastReported = totalWritten
                        onProgress(totalWritten)
                    }
                }
                sink.flush()
                onProgress(totalWritten)
            }
        }
    }

    companion object {
        const val UDP_DISCOVERY_PORT = 45678
        const val DEFAULT_PC_PORT = 8765
        const val DISCOVER_PAYLOAD = "WENDYDROP_DISCOVER"
    }
}
