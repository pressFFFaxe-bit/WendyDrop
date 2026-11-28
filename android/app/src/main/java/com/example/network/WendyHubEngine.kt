package com.example.network

import android.content.Context
import android.net.Uri
import android.os.Build
import com.example.data.ChatRepository
import com.example.model.ChatMessage
import com.example.model.ConnectedPcInfo
import com.example.model.HubTarget
import com.example.model.PcDiscoveryTarget
import com.example.model.RoomMode
import com.example.model.TransferStatus
import com.example.util.FileStorageHelper
import com.example.util.NetworkUtils
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.PartData
import io.ktor.http.content.forEachPart
import io.ktor.http.content.streamProvider
import io.ktor.server.application.call
import io.ktor.server.application.install
import io.ktor.server.cio.CIO
import io.ktor.server.cio.CIOApplicationEngine
import io.ktor.server.engine.embeddedServer
import io.ktor.server.request.contentType
import io.ktor.server.request.receiveChannel
import io.ktor.server.request.receiveMultipart
import io.ktor.server.response.header
import io.ktor.server.response.respond
import io.ktor.server.response.respondOutputStream
import io.ktor.server.response.respondText
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.routing
import io.ktor.server.websocket.DefaultWebSocketServerSession
import io.ktor.server.websocket.WebSockets
import io.ktor.server.websocket.webSocket
import io.ktor.utils.io.jvm.javaio.toInputStream
import io.ktor.websocket.Frame
import io.ktor.websocket.readText
import io.ktor.websocket.send
import java.net.URLDecoder
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONObject

class WendyHubEngine(
    context: Context,
    private val chatRepository: ChatRepository
) {
    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val streamingClient = FileStreamingClient(appContext)

    private var ktorServer: CIOApplicationEngine? = null
    private val hubPhoneClients = ConcurrentHashMap<String, DefaultWebSocketServerSession>()
    private val connectedPcSockets = ConcurrentHashMap<String, PcSession>()
    private val servedFilesByName = ConcurrentHashMap<String, Uri>()

    private var clientModeWebSocket: WebSocket? = null
    private var activeHubTarget: HubTarget? = null

    private val _roomMode = MutableStateFlow(RoomMode.Home)
    val roomMode: StateFlow<RoomMode> = _roomMode.asStateFlow()

    private val _localHubIp = MutableStateFlow<String?>(NetworkUtils.getLocalWifiOrHotspotIp())
    val localHubIp: StateFlow<String?> = _localHubIp.asStateFlow()

    private val _onlineCount = MutableStateFlow(1)
    val onlineCount: StateFlow<Int> = _onlineCount.asStateFlow()

    private val _connectedPcs = MutableStateFlow<List<ConnectedPcInfo>>(emptyList())
    val connectedPcs: StateFlow<List<ConnectedPcInfo>> = _connectedPcs.asStateFlow()

    private val _isConnectingClient = MutableStateFlow(false)
    val isConnectingClient: StateFlow<Boolean> = _isConnectingClient.asStateFlow()

    private val _isSearchingPc = MutableStateFlow(false)
    val isSearchingPc: StateFlow<Boolean> = _isSearchingPc.asStateFlow()

    private val _connectedHubLabel = MutableStateFlow<String?>(null)
    val connectedHubLabel: StateFlow<String?> = _connectedHubLabel.asStateFlow()

    private val _events = MutableSharedFlow<String>(extraBufferCapacity = 32)
    val events: SharedFlow<String> = _events.asSharedFlow()

    val localDeviceName: String
        get() {
            val model = Build.MODEL?.trim().orEmpty()
            return if (model.isNotBlank()) model else "Android"
        }

    init {
        restoreServedFilesFromHistory()
    }

    fun refreshLocalIp(): String? {
        val ip = NetworkUtils.getLocalWifiOrHotspotIp()
        _localHubIp.value = ip
        return ip
    }

    fun startHubServer() {
        if (_roomMode.value == RoomMode.Hub && ktorServer != null) {
            refreshLocalIp()
            return
        }
        stopAllConnections()
        refreshLocalIp()
        _roomMode.value = RoomMode.Hub
        updateHubOnlineCount()

        scope.launch {
            try {
                val server = embeddedServer(CIO, port = HUB_PORT, host = "0.0.0.0") {
                    install(WebSockets) {
                        pingPeriodMillis = 15_000L
                        timeoutMillis = 30_000L
                        maxFrameSize = Long.MAX_VALUE
                        masking = false
                    }
                    routing {
                        webSocket("/ws") {
                            val sessionId = UUID.randomUUID().toString()
                            hubPhoneClients[sessionId] = this
                            updateHubOnlineCount()
                            try {
                                send(Frame.Text(chatRepository.buildHistorySyncJson()))
                                send(Frame.Text(buildOnlineCountJson(_onlineCount.value)))
                                for (frame in incoming) {
                                    if (frame is Frame.Text) {
                                        handleIncomingHubWsMessage(sessionId, frame.readText())
                                    }
                                }
                            } catch (_: Exception) {
                            } finally {
                                hubPhoneClients.remove(sessionId)
                                updateHubOnlineCount()
                            }
                        }

                        get("/files/{filename}") {
                            val rawParam = call.parameters["filename"]
                            if (rawParam.isNullOrBlank()) {
                                call.respond(HttpStatusCode.BadRequest)
                                return@get
                            }
                            val decoded = try {
                                URLDecoder.decode(rawParam, "UTF-8")
                            } catch (_: Exception) {
                                rawParam
                            }
                            val safeName = FileStorageHelper.sanitizeFileName(decoded)
                            val uri = servedFilesByName[safeName]
                                ?: chatRepository.findLocalUriForFilename(safeName)?.let { Uri.parse(it) }
                            if (uri == null) {
                                call.respond(HttpStatusCode.NotFound, "File not found")
                                return@get
                            }

                            val mime = FileStorageHelper.inferMimeType(safeName)
                            val contentType = try {
                                ContentType.parse(mime)
                            } catch (_: Exception) {
                                ContentType.Application.OctetStream
                            }
                            call.response.header(
                                HttpHeaders.ContentDisposition,
                                "attachment; filename=\"$safeName\""
                            )

                            val openedStream = openSafeInputStream(uri)
                            if (openedStream == null) {
                                call.respond(HttpStatusCode.NotFound, "File unreadable")
                                return@get
                            }

                            call.respondOutputStream(contentType = contentType) {
                                openedStream.use { input ->
                                    val buffer = ByteArray(64 * 1024)
                                    while (true) {
                                        val read = input.read(buffer)
                                        if (read == -1) break
                                        write(buffer, 0, read)
                                    }
                                    flush()
                                }
                            }
                        }

                        post("/upload") {
                            var sender = call.request.headers["X-Sender"]
                                ?.let { decodeHeader(it) }
                                ?.ifBlank { null } ?: "Устройство"
                            var messageId = call.request.headers["X-Message-Id"]
                                ?.ifBlank { null } ?: UUID.randomUUID().toString()
                            var fileName = call.request.headers["X-Filename"]
                                ?.let { decodeHeader(it) }
                                ?.ifBlank { null }
                                ?: call.request.queryParameters["filename"]
                                ?: "upload_${System.currentTimeMillis()}"

                            var savedResult: com.example.util.SavedFileResult? = null
                            var resolvedSafeName = FileStorageHelper.sanitizeFileName(fileName)

                            val reqContentType = call.request.contentType()
                            if (reqContentType.match(ContentType.MultiPart.FormData)) {
                                val multipart = call.receiveMultipart()
                                multipart.forEachPart { part ->
                                    when (part) {
                                        is PartData.FormItem -> {
                                            when (part.name) {
                                                "sender" -> if (part.value.isNotBlank()) sender = part.value
                                                "id" -> if (part.value.isNotBlank()) messageId = part.value
                                                "filename" -> if (part.value.isNotBlank()) {
                                                    resolvedSafeName = FileStorageHelper.sanitizeFileName(part.value)
                                                }
                                            }
                                        }
                                        is PartData.FileItem -> {
                                            val partFileName = part.originalFileName?.takeIf { it.isNotBlank() }
                                                ?: resolvedSafeName
                                            resolvedSafeName = FileStorageHelper.sanitizeFileName(partFileName)
                                            val mime = FileStorageHelper.inferMimeType(resolvedSafeName)
                                            registerIncomingFilePlaceholder(
                                                id = messageId,
                                                sender = sender,
                                                fileName = resolvedSafeName,
                                                fileSize = 0L,
                                                mimeType = mime
                                            )
                                            savedResult = part.streamProvider().use { stream ->
                                                FileStorageHelper.saveStreamToDownloads(
                                                    context = appContext,
                                                    source = stream,
                                                    fileName = resolvedSafeName,
                                                    mimeType = mime,
                                                    onProgress = { bytes ->
                                                        chatRepository.updateTransferProgress(messageId, bytes, bytes)
                                                    }
                                                )
                                            }
                                        }
                                        else -> Unit
                                    }
                                    part.dispose()
                                }
                            } else {
                                val mime = FileStorageHelper.inferMimeType(resolvedSafeName)
                                registerIncomingFilePlaceholder(
                                    id = messageId,
                                    sender = sender,
                                    fileName = resolvedSafeName,
                                    fileSize = 0L,
                                    mimeType = mime
                                )
                                savedResult = call.receiveChannel().toInputStream().use { stream ->
                                    FileStorageHelper.saveStreamToDownloads(
                                        context = appContext,
                                        source = stream,
                                        fileName = resolvedSafeName,
                                        mimeType = mime,
                                        onProgress = { bytes ->
                                            chatRepository.updateTransferProgress(messageId, bytes, bytes)
                                        }
                                    )
                                }
                            }

                            val finalSaved = savedResult
                            if (finalSaved == null) {
                                chatRepository.markTransferFailed(messageId)
                                call.respond(HttpStatusCode.InternalServerError, "Failed to save file")
                                return@post
                            }

                            servedFilesByName[resolvedSafeName] = finalSaved.uri
                            chatRepository.markTransferCompleted(
                                messageId = messageId,
                                localUri = finalSaved.uri.toString(),
                                finalSize = finalSaved.bytesWritten
                            )

                            val fileMsg = ChatMessage(
                                id = messageId,
                                sender = sender,
                                type = ChatMessage.TYPE_FILE,
                                filename = resolvedSafeName,
                                fileSize = finalSaved.bytesWritten,
                                localUri = finalSaved.uri.toString(),
                                timestamp = System.currentTimeMillis(),
                                isMine = false,
                                mimeType = FileStorageHelper.inferMimeType(resolvedSafeName),
                                bytesTransferred = finalSaved.bytesWritten,
                                status = TransferStatus.Completed,
                                isImage = FileStorageHelper.isImageFile(
                                    resolvedSafeName,
                                    FileStorageHelper.inferMimeType(resolvedSafeName)
                                )
                            )
                            chatRepository.addOrUpdateMessage(fileMsg)
                            broadcastToHubPhoneClients(chatRepository.messageToWireJson(fileMsg).toString())

                            // Forward uploaded file to any connected PC clients via streaming POST /upload
                            forwardFileToAllPcs(
                                uri = finalSaved.uri,
                                fileName = resolvedSafeName,
                                fileSize = finalSaved.bytesWritten,
                                mimeType = fileMsg.mimeType,
                                sender = sender,
                                messageId = messageId
                            )

                            val respJson = JSONObject().apply {
                                put("status", "ok")
                                put("id", messageId)
                                put("filename", resolvedSafeName)
                                put("fileSize", finalSaved.bytesWritten)
                            }.toString()
                            call.respondText(respJson, ContentType.Application.Json, HttpStatusCode.OK)
                        }
                    }
                }
                ktorServer = server
                server.start(wait = false)
            } catch (e: Exception) {
                emitEvent("Ошибка запуска локального хаба: ${e.localizedMessage ?: "порт 8080 занят"}")
            }
        }
    }

    fun connectPcByPin(pin: String) {
        val cleanPin = pin.filter { it.isDigit() }.take(5)
        if (cleanPin.length != 5) {
            emitEvent("Введите 5-значный PIN-код с экрана ПК")
            return
        }
        if (_isSearchingPc.value) return
        _isSearchingPc.value = true

        scope.launch {
            try {
                val discovered = streamingClient.discoverPcByPin(cleanPin)
                if (discovered != null) {
                    connectToPc(discovered)
                } else {
                    emitEvent("ПК с PIN $cleanPin не найден в локальной сети")
                }
            } finally {
                _isSearchingPc.value = false
            }
        }
    }

    fun connectToPc(target: PcDiscoveryTarget) {
        if (!NetworkUtils.isValidLanIpv4(target.ip)) {
            emitEvent("Некорректный IP-адрес ПК")
            return
        }
        val key = "${target.ip}:${target.port}"
        connectedPcSockets[key]?.webSocket?.close(1000, "Reconnect")

        val wsUrl = "ws://${target.ip}:${target.port}/ws?pin=${target.pin}"
        val request = Request.Builder().url(wsUrl).build()
        emitEvent("Подключение к ПК ${target.ip}…")

        streamingClient.okHttpClient.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                val session = PcSession(
                    info = ConnectedPcInfo(
                        key = key,
                        name = target.name,
                        ip = target.ip,
                        port = target.port
                    ),
                    webSocket = webSocket
                )
                connectedPcSockets[key] = session
                refreshConnectedPcsState()
                updateHubOnlineCount()

                // Immediately sync full persistent chat history to PC
                webSocket.send(chatRepository.buildHistorySyncJson())
                emitEvent("ПК ${target.name} (${target.ip}) подключён")
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                scope.launch {
                    handleIncomingPcWsMessage(target, text)
                }
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                val removed = connectedPcSockets.remove(key)
                refreshConnectedPcsState()
                updateHubOnlineCount()
                if (removed != null) {
                    emitEvent("Соединение с ПК ${target.name} потеряно")
                } else {
                    emitEvent("Не удалось подключиться к ПК (${target.ip}:${target.port})")
                }
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                connectedPcSockets.remove(key)
                refreshConnectedPcsState()
                updateHubOnlineCount()
            }
        })
    }

    fun connectAsClientToHub(target: HubTarget) {
        if (!NetworkUtils.isValidLanIpv4(target.ip)) {
            emitEvent("Введите корректный IPv4-адрес главного телефона")
            return
        }
        stopAllConnections()
        activeHubTarget = target
        _isConnectingClient.value = true

        val wsUrl = "ws://${target.ip}:${target.port}/ws"
        val request = Request.Builder().url(wsUrl).build()

        clientModeWebSocket = streamingClient.okHttpClient.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                _isConnectingClient.value = false
                _connectedHubLabel.value = "${target.ip}:${target.port}"
                _roomMode.value = RoomMode.Client
                _onlineCount.value = 2
                emitEvent("Подключено к комнате ${target.ip}")
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                scope.launch {
                    handleIncomingClientWsMessage(target, text)
                }
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                val wasConnected = _roomMode.value == RoomMode.Client
                _isConnectingClient.value = false
                clientModeWebSocket = null
                if (wasConnected) {
                    _roomMode.value = RoomMode.Home
                    _connectedHubLabel.value = null
                    emitEvent("Отключено от главного телефона")
                } else {
                    emitEvent("Не удалось подключиться к ${target.ip}:${target.port}")
                }
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                _isConnectingClient.value = false
                clientModeWebSocket = null
                if (_roomMode.value == RoomMode.Client) {
                    _roomMode.value = RoomMode.Home
                    _connectedHubLabel.value = null
                    emitEvent("Комната закрыта главным телефоном")
                }
            }
        })
    }

    fun cancelClientConnecting() {
        _isConnectingClient.value = false
        clientModeWebSocket?.cancel()
        clientModeWebSocket = null
        activeHubTarget = null
    }

    fun sendTextMessage(text: String) {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return

        val message = ChatMessage(
            id = UUID.randomUUID().toString(),
            sender = localDeviceName,
            type = ChatMessage.TYPE_TEXT,
            text = trimmed,
            timestamp = System.currentTimeMillis(),
            isMine = true,
            mimeType = "text/plain",
            status = TransferStatus.Completed
        )
        chatRepository.addOrUpdateMessage(message)
        val wireText = chatRepository.messageToWireJson(message).toString()

        when (_roomMode.value) {
            RoomMode.Hub -> {
                scope.launch {
                    broadcastToHubPhoneClients(wireText)
                    broadcastToConnectedPcs(wireText)
                }
            }
            RoomMode.Client -> {
                val sent = clientModeWebSocket?.send(wireText) == true
                if (!sent) {
                    emitEvent("Нет подключения к главному телефону")
                }
            }
            RoomMode.Home -> Unit
        }
    }

    fun sendFile(uri: Uri) {
        scope.launch {
            val info = FileStorageHelper.getFileInfo(appContext, uri)
            val messageId = UUID.randomUUID().toString()
            val isImage = FileStorageHelper.isImageFile(info.fileName, info.mimeType)

            val outgoingMessage = ChatMessage(
                id = messageId,
                sender = localDeviceName,
                type = ChatMessage.TYPE_FILE,
                filename = info.fileName,
                fileSize = info.fileSizeBytes,
                localUri = uri.toString(),
                timestamp = System.currentTimeMillis(),
                isMine = true,
                mimeType = info.mimeType,
                bytesTransferred = 0L,
                status = TransferStatus.InProgress,
                isImage = isImage
            )
            chatRepository.addOrUpdateMessage(outgoingMessage)

            when (_roomMode.value) {
                RoomMode.Hub -> {
                    servedFilesByName[info.fileName] = uri
                    val wireJson = chatRepository.messageToWireJson(outgoingMessage).toString()
                    broadcastToHubPhoneClients(wireJson)

                    val pcs = connectedPcSockets.values.toList()
                    if (pcs.isEmpty()) {
                        chatRepository.markTransferCompleted(messageId, uri.toString(), info.fileSizeBytes)
                    } else {
                        var allSucceeded = true
                        for (pc in pcs) {
                            val pcBaseUrl = "http://${pc.info.ip}:${pc.info.port}"
                            val ok = streamingClient.uploadFileStream(
                                baseUrl = pcBaseUrl,
                                uri = uri,
                                fileName = info.fileName,
                                fileSize = info.fileSizeBytes,
                                mimeType = info.mimeType,
                                sender = localDeviceName,
                                messageId = messageId,
                                onProgress = { bytes ->
                                    chatRepository.updateTransferProgress(messageId, bytes, info.fileSizeBytes)
                                }
                            )
                            if (!ok) {
                                allSucceeded = false
                                emitEvent("Не удалось отправить файл на ${pc.info.name}")
                            }
                        }
                        if (allSucceeded) {
                            chatRepository.markTransferCompleted(messageId, uri.toString(), info.fileSizeBytes)
                        } else {
                            chatRepository.markTransferFailed(messageId)
                        }
                    }
                }
                RoomMode.Client -> {
                    val hub = activeHubTarget
                    if (hub == null) {
                        chatRepository.markTransferFailed(messageId)
                        emitEvent("Нет соединения с главным телефоном")
                        return@launch
                    }
                    val hubBaseUrl = "http://${hub.ip}:${hub.port}"
                    val ok = streamingClient.uploadFileStream(
                        baseUrl = hubBaseUrl,
                        uri = uri,
                        fileName = info.fileName,
                        fileSize = info.fileSizeBytes,
                        mimeType = info.mimeType,
                        sender = localDeviceName,
                        messageId = messageId,
                        onProgress = { bytes ->
                            chatRepository.updateTransferProgress(messageId, bytes, info.fileSizeBytes)
                        }
                    )
                    if (ok) {
                        chatRepository.markTransferCompleted(messageId, uri.toString(), info.fileSizeBytes)
                    } else {
                        chatRepository.markTransferFailed(messageId)
                        emitEvent("Ошибка отправки файла ${info.fileName}")
                    }
                }
                RoomMode.Home -> Unit
            }
        }
    }

    fun leaveRoom() {
        stopAllConnections()
        _roomMode.value = RoomMode.Home
        _connectedHubLabel.value = null
        _onlineCount.value = 1
    }

    fun release() {
        stopAllConnections()
        scope.cancel()
    }

    private fun stopAllConnections() {
        _isConnectingClient.value = false
        _isSearchingPc.value = false

        clientModeWebSocket?.close(1000, "Leaving room")
        clientModeWebSocket = null
        activeHubTarget = null

        connectedPcSockets.values.forEach { pc ->
            try {
                pc.webSocket.close(1000, "Hub stopped")
            } catch (_: Exception) {
            }
        }
        connectedPcSockets.clear()
        refreshConnectedPcsState()

        hubPhoneClients.clear()

        val serverToStop = ktorServer
        ktorServer = null
        if (serverToStop != null) {
            scope.launch {
                try {
                    serverToStop.stop(250, 750)
                } catch (_: Exception) {
                }
            }
        }
    }

    private suspend fun handleIncomingHubWsMessage(senderSessionId: String, rawText: String) {
        val obj = try {
            JSONObject(rawText)
        } catch (_: Exception) {
            return
        }
        when (obj.optString("type")) {
            ChatMessage.TYPE_TEXT, "message", "chat_message" -> {
                val parsed = chatRepository.parseWireMessage(obj, localDeviceName)?.copy(isMine = false)
                    ?: return
                chatRepository.addOrUpdateMessage(parsed)
                val wire = chatRepository.messageToWireJson(parsed).toString()
                broadcastToHubPhoneClients(wire, excludeSessionId = senderSessionId)
                broadcastToConnectedPcs(wire)
            }
            ChatMessage.TYPE_FILE -> {
                val parsed = chatRepository.parseWireMessage(obj, localDeviceName)?.copy(isMine = false)
                    ?: return
                chatRepository.addOrUpdateMessage(parsed)
                val wire = chatRepository.messageToWireJson(parsed).toString()
                broadcastToHubPhoneClients(wire, excludeSessionId = senderSessionId)
                broadcastToConnectedPcs(wire)
            }
            "history_sync" -> {
                val arr = obj.optJSONArray("messages") ?: return
                chatRepository.mergeHistorySync(arr, localDeviceName)
            }
        }
    }

    private suspend fun handleIncomingPcWsMessage(pcTarget: PcDiscoveryTarget, rawText: String) {
        val obj = try {
            JSONObject(rawText)
        } catch (_: Exception) {
            return
        }
        when (obj.optString("type")) {
            ChatMessage.TYPE_TEXT, "message", "chat_message" -> {
                val parsed = chatRepository.parseWireMessage(obj, localDeviceName)?.copy(isMine = false)
                    ?: return
                chatRepository.addOrUpdateMessage(parsed)
                val wire = chatRepository.messageToWireJson(parsed).toString()
                broadcastToHubPhoneClients(wire)
                broadcastToConnectedPcs(wire, excludePcKey = "${pcTarget.ip}:${pcTarget.port}")
            }
            ChatMessage.TYPE_FILE -> {
                val parsed = chatRepository.parseWireMessage(obj, localDeviceName)?.copy(
                    isMine = false,
                    bytesTransferred = 0L,
                    status = TransferStatus.InProgress
                ) ?: return

                chatRepository.addOrUpdateMessage(parsed)
                val pcBaseUrl = "http://${pcTarget.ip}:${pcTarget.port}"
                val saved = streamingClient.downloadFileStream(
                    baseUrl = pcBaseUrl,
                    fileName = parsed.filename,
                    mimeType = parsed.mimeType,
                    onProgress = { bytes ->
                        chatRepository.updateTransferProgress(parsed.id, bytes, parsed.fileSize)
                    }
                )
                if (saved != null) {
                    servedFilesByName[parsed.filename] = saved.uri
                    chatRepository.markTransferCompleted(
                        messageId = parsed.id,
                        localUri = saved.uri.toString(),
                        finalSize = saved.bytesWritten
                    )
                    val completedMsg = parsed.copy(
                        fileSize = saved.bytesWritten.takeIf { it > 0L } ?: parsed.fileSize,
                        bytesTransferred = saved.bytesWritten,
                        localUri = saved.uri.toString(),
                        status = TransferStatus.Completed
                    )
                    broadcastToHubPhoneClients(chatRepository.messageToWireJson(completedMsg).toString())
                } else {
                    chatRepository.markTransferFailed(parsed.id)
                    emitEvent("Не удалось скачать ${parsed.filename} с ПК")
                }
            }
            "history_sync" -> {
                val arr = obj.optJSONArray("messages") ?: return
                chatRepository.mergeHistorySync(arr, localDeviceName)
            }
        }
    }

    private suspend fun handleIncomingClientWsMessage(hubTarget: HubTarget, rawText: String) {
        val obj = try {
            JSONObject(rawText)
        } catch (_: Exception) {
            return
        }
        when (obj.optString("type")) {
            "online_count" -> {
                val count = obj.optInt("count", 1).coerceAtLeast(1)
                _onlineCount.value = count
            }
            "history_sync" -> {
                val arr = obj.optJSONArray("messages") ?: return
                val missingFiles = chatRepository.mergeHistorySync(arr, localDeviceName)
                val hubBaseUrl = "http://${hubTarget.ip}:${hubTarget.port}"
                for (fileMsg in missingFiles) {
                    downloadHubFileForClient(hubBaseUrl, fileMsg)
                }
            }
            ChatMessage.TYPE_TEXT, "message", "chat_message" -> {
                val parsed = chatRepository.parseWireMessage(obj, localDeviceName) ?: return
                if (!parsed.isMine) {
                    chatRepository.addOrUpdateMessage(parsed)
                }
            }
            ChatMessage.TYPE_FILE -> {
                val parsed = chatRepository.parseWireMessage(obj, localDeviceName) ?: return
                if (parsed.isMine) return
                val inProgressMsg = parsed.copy(
                    bytesTransferred = 0L,
                    status = TransferStatus.InProgress
                )
                chatRepository.addOrUpdateMessage(inProgressMsg)
                val hubBaseUrl = "http://${hubTarget.ip}:${hubTarget.port}"
                downloadHubFileForClient(hubBaseUrl, inProgressMsg)
            }
        }
    }

    private suspend fun downloadHubFileForClient(hubBaseUrl: String, fileMsg: ChatMessage) {
        val saved = streamingClient.downloadFileStream(
            baseUrl = hubBaseUrl,
            fileName = fileMsg.filename,
            mimeType = fileMsg.mimeType,
            onProgress = { bytes ->
                chatRepository.updateTransferProgress(fileMsg.id, bytes, fileMsg.fileSize)
            }
        )
        if (saved != null) {
            chatRepository.markTransferCompleted(
                messageId = fileMsg.id,
                localUri = saved.uri.toString(),
                finalSize = saved.bytesWritten
            )
        } else {
            chatRepository.markTransferFailed(fileMsg.id)
        }
    }

    private fun forwardFileToAllPcs(
        uri: Uri,
        fileName: String,
        fileSize: Long,
        mimeType: String,
        sender: String,
        messageId: String
    ) {
        val pcs = connectedPcSockets.values.toList()
        if (pcs.isEmpty()) return
        scope.launch {
            for (pc in pcs) {
                val pcBaseUrl = "http://${pc.info.ip}:${pc.info.port}"
                streamingClient.uploadFileStream(
                    baseUrl = pcBaseUrl,
                    uri = uri,
                    fileName = fileName,
                    fileSize = fileSize,
                    mimeType = mimeType,
                    sender = sender,
                    messageId = messageId,
                    onProgress = {}
                )
            }
        }
    }

    private suspend fun broadcastToHubPhoneClients(
        jsonPayload: String,
        excludeSessionId: String? = null
    ) {
        val deadSessions = mutableListOf<String>()
        for ((id, session) in hubPhoneClients) {
            if (id == excludeSessionId) continue
            try {
                session.send(Frame.Text(jsonPayload))
            } catch (_: Exception) {
                deadSessions.add(id)
            }
        }
        if (deadSessions.isNotEmpty()) {
            deadSessions.forEach { hubPhoneClients.remove(it) }
            updateHubOnlineCount()
        }
    }

    private fun broadcastToConnectedPcs(jsonPayload: String, excludePcKey: String? = null) {
        for ((key, pcSession) in connectedPcSockets) {
            if (key == excludePcKey) continue
            pcSession.webSocket.send(jsonPayload)
        }
    }

    private fun updateHubOnlineCount() {
        val count = 1 + hubPhoneClients.size + connectedPcSockets.size
        _onlineCount.value = count
        if (_roomMode.value == RoomMode.Hub) {
            scope.launch {
                broadcastToHubPhoneClients(buildOnlineCountJson(count))
            }
        }
    }

    private fun refreshConnectedPcsState() {
        _connectedPcs.value = connectedPcSockets.values.map { it.info }
    }

    private fun buildOnlineCountJson(count: Int): String {
        return JSONObject().apply {
            put("type", "online_count")
            put("count", count)
        }.toString()
    }

    private fun registerIncomingFilePlaceholder(
        id: String,
        sender: String,
        fileName: String,
        fileSize: Long,
        mimeType: String
    ) {
        chatRepository.addOrUpdateMessage(
            ChatMessage(
                id = id,
                sender = sender,
                type = ChatMessage.TYPE_FILE,
                filename = fileName,
                fileSize = fileSize,
                localUri = null,
                timestamp = System.currentTimeMillis(),
                isMine = false,
                mimeType = mimeType,
                bytesTransferred = 0L,
                status = TransferStatus.InProgress,
                isImage = FileStorageHelper.isImageFile(fileName, mimeType)
            )
        )
    }

    private fun restoreServedFilesFromHistory() {
        chatRepository.getCurrentMessages().forEach { msg ->
            if (msg.type == ChatMessage.TYPE_FILE && !msg.localUri.isNullOrBlank()) {
                servedFilesByName[msg.filename] = Uri.parse(msg.localUri)
            }
        }
    }

    private fun openSafeInputStream(uri: Uri) = try {
        if (uri.scheme == "content") {
            appContext.contentResolver.openInputStream(uri)
        } else {
            null
        }
    } catch (_: Exception) {
        null
    }

    private fun decodeHeader(value: String): String {
        return try {
            URLDecoder.decode(value, "UTF-8")
        } catch (_: Exception) {
            value
        }
    }

    private fun emitEvent(message: String) {
        _events.tryEmit(message)
    }

    private data class PcSession(
        val info: ConnectedPcInfo,
        val webSocket: WebSocket
    )

    companion object {
        const val HUB_PORT = 8080
    }
}
