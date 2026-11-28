package com.example.viewmodel

import android.app.Application
import android.graphics.Bitmap
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.ChatRepository
import com.example.model.ChatMessage
import com.example.model.ConnectedPcInfo
import com.example.model.HubTarget
import com.example.model.NearbyDevice
import com.example.model.PcDiscoveryTarget
import com.example.model.QrScanMode
import com.example.model.RoomMode
import com.example.network.WendyHubEngine
import com.example.ui.theme.ThemeConfig
import com.example.ui.theme.ThemePreferences
import com.example.util.NetworkUtils
import com.example.util.QrCodeUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class WendyDropUiState(
    val roomMode: RoomMode = RoomMode.Home,
    val localHubIp: String? = null,
    val sessionPin: String = "",
    val hubQrBitmap: Bitmap? = null,
    val onlineCount: Int = 1,
    val connectedPcs: List<ConnectedPcInfo> = emptyList(),
    val connectedHubLabel: String? = null,
    val nearbyDevices: List<NearbyDevice> = emptyList(),
    val messages: List<ChatMessage> = emptyList(),
    val manualHubIpInput: String = "",
    val joinPinInput: String = "",
    val joinError: String? = null,
    val pcPinInput: String = "",
    val isConnectingClient: Boolean = false,
    val isSearchingPc: Boolean = false,
    val activeQrScanMode: QrScanMode? = null,
    val isConnectSheetVisible: Boolean = false,
    val connectSheetTabIndex: Int = 0,
    val pendingSharedCount: Int = 0
)

class WendyDropViewModel(application: Application) : AndroidViewModel(application) {

    private val chatRepository = ChatRepository(application)
    private val hubEngine = WendyHubEngine(application, chatRepository)
    private val themePreferences = ThemePreferences(application)

    val themeConfig: StateFlow<ThemeConfig> = themePreferences.config

    private val _sessionPin = MutableStateFlow(generateRandomPin())
    private val _hubQrBitmap = MutableStateFlow<Bitmap?>(null)
    private val _manualHubIpInput = MutableStateFlow("")
    private val _joinPinInput = MutableStateFlow("")
    private val _joinError = MutableStateFlow<String?>(null)
    private val _pcPinInput = MutableStateFlow("")
    private val _activeQrScanMode = MutableStateFlow<QrScanMode?>(null)
    private val _isConnectSheetVisible = MutableStateFlow(false)
    private val _connectSheetTabIndex = MutableStateFlow(0)
    private val _pendingSharedFiles = MutableStateFlow<List<Uri>>(emptyList())

    private val engineFlow = combine(
        hubEngine.roomMode,
        hubEngine.localHubIp,
        hubEngine.onlineCount,
        hubEngine.connectedPcs,
        hubEngine.connectedHubLabel,
        hubEngine.isConnectingClient,
        hubEngine.isSearchingPc,
        hubEngine.nearbyDevices
    ) { values ->
        @Suppress("UNCHECKED_CAST")
        EngineSnapshot(
            roomMode = values[0] as RoomMode,
            localHubIp = values[1] as String?,
            onlineCount = values[2] as Int,
            connectedPcs = values[3] as List<ConnectedPcInfo>,
            connectedHubLabel = values[4] as String?,
            isConnectingClient = values[5] as Boolean,
            isSearchingPc = values[6] as Boolean,
            nearbyDevices = values[7] as List<NearbyDevice>
        )
    }

    private val joinControlsFlow = combine(
        _manualHubIpInput,
        _joinPinInput,
        _joinError,
        _pendingSharedFiles
    ) { ip, joinPin, joinErr, pending ->
        JoinControlsSnapshot(
            manualHubIpInput = ip,
            joinPinInput = joinPin,
            joinError = joinErr,
            pendingSharedCount = pending.size
        )
    }

    private val uiControlsFlow = combine(
        _sessionPin,
        _hubQrBitmap,
        _pcPinInput,
        _activeQrScanMode,
        _isConnectSheetVisible,
        _connectSheetTabIndex,
        joinControlsFlow
    ) { values ->
        UiControlsSnapshot(
            sessionPin = values[0] as String,
            hubQrBitmap = values[1] as Bitmap?,
            pcPinInput = values[2] as String,
            activeQrScanMode = values[3] as QrScanMode?,
            isConnectSheetVisible = values[4] as Boolean,
            connectSheetTabIndex = values[5] as Int,
            join = values[6] as JoinControlsSnapshot
        )
    }

    val uiState: StateFlow<WendyDropUiState> = combine(
        engineFlow,
        chatRepository.messages,
        uiControlsFlow
    ) { engine, messages, controls ->
        WendyDropUiState(
            roomMode = engine.roomMode,
            localHubIp = engine.localHubIp,
            sessionPin = controls.sessionPin,
            hubQrBitmap = controls.hubQrBitmap,
            onlineCount = engine.onlineCount,
            connectedPcs = engine.connectedPcs,
            connectedHubLabel = engine.connectedHubLabel,
            nearbyDevices = engine.nearbyDevices,
            messages = messages,
            manualHubIpInput = controls.join.manualHubIpInput,
            joinPinInput = controls.join.joinPinInput,
            joinError = controls.join.joinError,
            pcPinInput = controls.pcPinInput,
            isConnectingClient = engine.isConnectingClient,
            isSearchingPc = engine.isSearchingPc,
            activeQrScanMode = controls.activeQrScanMode,
            isConnectSheetVisible = controls.isConnectSheetVisible,
            connectSheetTabIndex = controls.connectSheetTabIndex,
            pendingSharedCount = controls.join.pendingSharedCount
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = WendyDropUiState(
            localHubIp = hubEngine.localHubIp.value,
            sessionPin = _sessionPin.value,
            messages = chatRepository.messages.value
        )
    )

    init {
        regenerateHubQr(hubEngine.localHubIp.value)
        viewModelScope.launch {
            hubEngine.roomMode.collect { mode ->
                if (mode != RoomMode.Home) {
                    val queued = _pendingSharedFiles.value
                    if (queued.isNotEmpty()) {
                        _pendingSharedFiles.value = emptyList()
                        hubEngine.sendFiles(queued)
                    }
                }
            }
        }
    }

    fun setLobbyBgImage(uri: Uri) = themePreferences.setLobbyBgImageFromUri(uri)
    fun clearLobbyBgImage() = themePreferences.clearLobbyBgImage()
    fun setLobbyBgColor(color: Long) = themePreferences.updateConfig { it.copy(lobbyBgColor = color) }
    fun setLobbyBgDim(alpha: Float) = themePreferences.updateConfig { it.copy(lobbyBgDimAlpha = alpha) }

    fun setChatBgImage(uri: Uri) = themePreferences.setChatBgImageFromUri(uri)
    fun clearChatBgImage() = themePreferences.clearChatBgImage()
    fun setChatBgColor(color: Long) = themePreferences.updateConfig { it.copy(chatBgColor = color) }
    fun setChatBgDim(alpha: Float) = themePreferences.updateConfig { it.copy(chatBgDimAlpha = alpha) }

    fun setCardAndButtonColor(color: Long) = themePreferences.updateConfig { it.copy(cardAndButtonColor = color) }
    fun setCardAndButtonAlpha(alpha: Float) = themePreferences.updateConfig { it.copy(cardAndButtonAlpha = alpha) }
    fun setTextAndAccentColor(color: Long) = themePreferences.updateConfig { it.copy(textAndAccentColor = color) }
    fun resetThemeDefaults() = themePreferences.resetToDefaults()

    fun regenerateSessionPin() {
        _sessionPin.value = generateRandomPin()
        val ip = hubEngine.refreshLocalIp()
        regenerateHubQr(ip)
    }

    fun openHubRoom() {
        hubEngine.startHubServer(_sessionPin.value)
        val ip = hubEngine.refreshLocalIp()
        regenerateHubQr(ip)
        _isConnectSheetVisible.value = false
    }

    fun refreshHubIp() {
        val ip = hubEngine.refreshLocalIp()
        regenerateHubQr(ip)
    }

    fun connectToPeer(
        ip: String,
        port: Int,
        pin: String,
        deviceName: String = "Устройство",
        deviceType: String = "android"
    ) {
        _manualHubIpInput.value = ip
        _joinError.value = null
        val isPc = deviceType.equals("windows", ignoreCase = true) || port == 8765
        if (isPc) {
            hubEngine.startHubServer(_sessionPin.value)
            hubEngine.connectToPc(
                PcDiscoveryTarget(
                    ip = ip,
                    port = port,
                    pin = pin,
                    name = deviceName
                )
            )
        } else {
            hubEngine.connectAsClientToHub(HubTarget(ip = ip, port = port), pin = pin)
        }
    }

    fun onJoinPinChange(value: String) {
        _joinPinInput.value = value.filter { it.isDigit() }.take(5)
        _joinError.value = null
    }

    fun connectByRoomPin() {
        val cleanPin = _joinPinInput.value.filter { it.isDigit() }.take(5)
        if (cleanPin.length != 5) {
            _joinError.value = "Введите 5-значный PIN-код"
            return
        }
        _joinError.value = null
        viewModelScope.launch {
            val found = hubEngine.findNearbyDeviceByPin(cleanPin)
            if (found != null) {
                connectToPeer(
                    ip = found.ip,
                    port = found.port,
                    pin = found.pin,
                    deviceName = found.deviceName,
                    deviceType = found.deviceType
                )
            } else {
                _joinError.value = "Комната с таким PIN не найдена в Wi-Fi"
            }
        }
    }

    fun cancelClientConnecting() {
        hubEngine.cancelClientConnecting()
    }

    fun openConnectDeviceSheet(initialTab: Int = TAB_CONNECT_PC) {
        refreshHubIp()
        _connectSheetTabIndex.value = initialTab
        _isConnectSheetVisible.value = true
    }

    fun closeConnectDeviceSheet() {
        _isConnectSheetVisible.value = false
    }

    fun selectConnectSheetTab(index: Int) {
        _connectSheetTabIndex.value = index.coerceIn(0, 1)
        if (index == TAB_CONNECT_PHONE) {
            refreshHubIp()
        }
    }

    fun onPcPinInputChange(raw: String) {
        _pcPinInput.value = raw.filter { it.isDigit() }.take(5)
    }

    fun connectPcWithPin() {
        val pin = _pcPinInput.value
        if (pin.length != 5) return
        hubEngine.connectPcByPin(pin)
    }

    fun openQrScanner(mode: QrScanMode) {
        _isConnectSheetVisible.value = false
        _activeQrScanMode.value = mode
    }

    fun closeQrScanner() {
        _activeQrScanMode.value = null
    }

    fun onQrCodeDetected(rawValue: String) {
        val mode = _activeQrScanMode.value
        _activeQrScanMode.value = null

        when (mode) {
            QrScanMode.Hub -> {
                val hubTarget = QrCodeUtils.parseHubQr(rawValue)
                if (hubTarget != null) {
                    _joinError.value = null
                    _manualHubIpInput.value = "${hubTarget.ip}:${hubTarget.port}"
                    hubEngine.connectAsClientToHub(hubTarget)
                }
            }
            QrScanMode.Pc -> {
                val pcTarget = QrCodeUtils.parsePcQr(rawValue)
                if (pcTarget != null) {
                    _pcPinInput.value = pcTarget.pin
                    hubEngine.connectToPc(pcTarget)
                }
            }
            null -> Unit
        }
    }

    fun sendTextMessage(text: String) {
        hubEngine.sendTextMessage(text)
    }

    fun sendFile(uri: Uri) {
        hubEngine.sendFile(uri)
    }

    fun sendFiles(uris: List<Uri>) {
        hubEngine.sendFiles(uris)
    }

    fun enqueueSharedFiles(uris: List<Uri>) {
        if (uris.isEmpty()) return
        if (hubEngine.roomMode.value != RoomMode.Home) {
            hubEngine.sendFiles(uris)
        } else {
            _pendingSharedFiles.value = _pendingSharedFiles.value + uris
        }
    }

    fun clearHistory() {
        chatRepository.clearHistory()
    }

    fun deleteMessage(messageId: String) {
        chatRepository.deleteMessage(messageId)
    }

    fun leaveRoom() {
        _isConnectSheetVisible.value = false
        hubEngine.leaveRoom()
    }

    private fun regenerateHubQr(ip: String?) {
        val pin = _sessionPin.value
        val resolvedIp = ip?.takeIf { it.isNotBlank() }
        viewModelScope.launch(Dispatchers.Default) {
            val content = if (resolvedIp != null) {
                QrCodeUtils.buildHubQrContent(resolvedIp, WendyHubEngine.HUB_PORT, pin)
            } else {
                "WENDYDROP_PIN:$pin"
            }
            _hubQrBitmap.value = QrCodeUtils.generateQrBitmap(content, sizePx = 640)
        }
    }

    private fun generateRandomPin(): String = ((10000..99999).random()).toString()

    override fun onCleared() {
        super.onCleared()
        hubEngine.release()
    }

    private data class EngineSnapshot(
        val roomMode: RoomMode,
        val localHubIp: String?,
        val onlineCount: Int,
        val connectedPcs: List<ConnectedPcInfo>,
        val connectedHubLabel: String?,
        val isConnectingClient: Boolean,
        val isSearchingPc: Boolean,
        val nearbyDevices: List<NearbyDevice>
    )

    private data class JoinControlsSnapshot(
        val manualHubIpInput: String,
        val joinPinInput: String,
        val joinError: String?,
        val pendingSharedCount: Int
    )

    private data class UiControlsSnapshot(
        val sessionPin: String,
        val hubQrBitmap: Bitmap?,
        val pcPinInput: String,
        val activeQrScanMode: QrScanMode?,
        val isConnectSheetVisible: Boolean,
        val connectSheetTabIndex: Int,
        val join: JoinControlsSnapshot
    )

    companion object {
        const val TAB_CONNECT_PC = 0
        const val TAB_CONNECT_PHONE = 1
    }
}
