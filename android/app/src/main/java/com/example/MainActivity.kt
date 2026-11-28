package com.example

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.IntentCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.model.QrScanMode
import com.example.model.RoomMode
import com.example.ui.components.ConnectDeviceSheet
import com.example.ui.components.CustomizationSheet
import com.example.ui.components.QrScannerOverlay
import com.example.ui.screens.ChatScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.theme.LocalThemeConfig
import com.example.ui.theme.WendyDropTheme
import com.example.util.FileActionsHelper
import com.example.util.PermissionHelper
import com.example.viewmodel.WendyDropViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {

    private val viewModel: WendyDropViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT)
        )
        handleIncomingShareIntent(intent)
        setContent {
            WendyDropTheme {
                WendyDropApp(viewModel = viewModel)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingShareIntent(intent)
    }

    private fun handleIncomingShareIntent(incoming: Intent?) {
        if (incoming == null) return
        val action = incoming.action ?: return
        val uris = mutableListOf<Uri>()

        when (action) {
            Intent.ACTION_SEND -> {
                val single = IntentCompat.getParcelableExtra(incoming, Intent.EXTRA_STREAM, Uri::class.java)
                if (single != null) {
                    uris.add(single)
                } else {
                    val clip = incoming.clipData
                    if (clip != null) {
                        for (i in 0 until clip.itemCount) {
                            clip.getItemAt(i).uri?.let { uris.add(it) }
                        }
                    }
                }
            }
            Intent.ACTION_SEND_MULTIPLE -> {
                val list = IntentCompat.getParcelableArrayListExtra(incoming, Intent.EXTRA_STREAM, Uri::class.java)
                if (!list.isNullOrEmpty()) {
                    uris.addAll(list)
                } else {
                    val clip = incoming.clipData
                    if (clip != null) {
                        for (i in 0 until clip.itemCount) {
                            clip.getItemAt(i).uri?.let { uris.add(it) }
                        }
                    }
                }
            }
        }

        if (uris.isNotEmpty()) {
            incoming.action = null
            viewModel.enqueueSharedFiles(uris)
            if (viewModel.uiState.value.roomMode == RoomMode.Home) {
                Toast.makeText(
                    applicationContext,
                    "Файлы в очереди (${uris.size}): войдите или создайте сессию для отправки",
                    Toast.LENGTH_SHORT
                ).show()
            }
        }
    }
}

@Composable
fun WendyDropApp(
    viewModel: WendyDropViewModel
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val themeConfig by viewModel.themeConfig.collectAsStateWithLifecycle()
    var pendingQrScanMode by remember { mutableStateOf<QrScanMode?>(null) }
    var pendingSaveFile by remember { mutableStateOf<Pair<String, String>?>(null) }
    var isCustomizationVisible by remember { mutableStateOf(false) }

    val saveDocumentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("*/*")
    ) { destUri ->
        val pending = pendingSaveFile
        pendingSaveFile = null
        if (destUri != null && pending != null) {
            val (srcUri, fileName) = pending
            coroutineScope.launch {
                val ok = withContext(Dispatchers.IO) {
                    FileActionsHelper.copyUriToDestination(context, srcUri, destUri)
                }
                val msg = if (ok) "Файл сохранён: $fileName" else "Не удалось сохранить файл"
                Toast.makeText(context.applicationContext, msg, Toast.LENGTH_SHORT).show()
            }
        }
    }

    val pickLobbyBgLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri != null) {
            viewModel.setLobbyBgImage(uri)
        }
    }

    val pickChatBgLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri != null) {
            viewModel.setChatBgImage(uri)
        }
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        val requestedMode = pendingQrScanMode
        pendingQrScanMode = null
        if (granted && requestedMode != null) {
            viewModel.openQrScanner(requestedMode)
        } else if (!granted) {
            Toast.makeText(
                context.applicationContext,
                context.getString(R.string.camera_permission_denied),
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    val multiFilePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode != Activity.RESULT_OK) return@rememberLauncherForActivityResult
        val data = result.data ?: return@rememberLauncherForActivityResult
        val collected = mutableListOf<Uri>()
        val clip = data.clipData
        if (clip != null) {
            for (i in 0 until clip.itemCount) {
                clip.getItemAt(i).uri?.let { collected.add(it) }
            }
        } else {
            data.data?.let { collected.add(it) }
        }
        if (collected.isNotEmpty()) {
            viewModel.sendFiles(collected)
        }
    }

    fun launchMultiFilePicker() {
        val intent = Intent(Intent.ACTION_GET_CONTENT).apply {
            type = "*/*"
            addCategory(Intent.CATEGORY_OPENABLE)
            putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
        }
        multiFilePickerLauncher.launch(Intent.createChooser(intent, "Выберите файловый менеджер"))
    }

    fun requestCameraAndScan(mode: QrScanMode) {
        if (PermissionHelper.hasCameraPermission(context)) {
            viewModel.openQrScanner(mode)
        } else {
            pendingQrScanMode = mode
            cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    CompositionLocalProvider(LocalThemeConfig provides themeConfig) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(androidx.compose.ui.graphics.Color.Black)
        ) {
            AnimatedContent(
                targetState = uiState.roomMode != RoomMode.Home,
                transitionSpec = {
                    val enterOffset = if (targetState) 1 else -1
                    (fadeIn(animationSpec = tween(260, easing = FastOutSlowInEasing)) +
                        slideInHorizontally(animationSpec = tween(280, easing = FastOutSlowInEasing)) { width ->
                            enterOffset * (width / 10)
                        }) togetherWith
                        (fadeOut(animationSpec = tween(200, easing = FastOutSlowInEasing)) +
                            slideOutHorizontally(animationSpec = tween(260, easing = FastOutSlowInEasing)) { width ->
                                -enterOffset * (width / 14)
                            })
                },
                label = "home_to_chat"
            ) { inRoom ->
                if (inRoom) {
                    ChatScreen(
                        roomMode = uiState.roomMode,
                        onlineCount = uiState.onlineCount,
                        connectedHubLabel = uiState.connectedHubLabel,
                        messages = uiState.messages,
                        onConnectDeviceClick = {
                            viewModel.openConnectDeviceSheet(WendyDropViewModel.TAB_CONNECT_PC)
                        },
                        onSendText = viewModel::sendTextMessage,
                        onAttachFileClick = { launchMultiFilePicker() },
                        onOpenFile = { uriString, fileName, mimeType ->
                            FileActionsHelper.openOrInstallFile(context, uriString, fileName, mimeType)
                        },
                        onShareFile = { uriString, fileName, mimeType ->
                            FileActionsHelper.shareFile(context, uriString, fileName, mimeType)
                        },
                        onSaveFileAs = { uriString, fileName ->
                            pendingSaveFile = uriString to fileName
                            saveDocumentLauncher.launch(fileName.ifBlank { "wendydrop_file" })
                        },
                        onOpenDownloads = {
                            FileActionsHelper.openDownloadsFolder(context)
                        },
                        onDeleteMessage = viewModel::deleteMessage,
                        onClearHistory = viewModel::clearHistory,
                        onLeaveRoom = viewModel::leaveRoom
                    )
                } else {
                    HomeScreen(
                        uiState = uiState,
                        onOpenCustomization = { isCustomizationVisible = true },
                        onConnectToPeer = { device ->
                            viewModel.connectToPeer(
                                ip = device.ip,
                                port = device.port,
                                pin = device.pin,
                                deviceName = device.deviceName,
                                deviceType = device.deviceType
                            )
                        },
                        onRegenerateSessionPin = viewModel::regenerateSessionPin,
                        onOpenHubRoom = viewModel::openHubRoom,
                        onJoinPinChange = viewModel::onJoinPinChange,
                        onConnectByPin = viewModel::connectByRoomPin,
                        onScanHubQrClick = { requestCameraAndScan(QrScanMode.Hub) },
                        onCancelConnecting = viewModel::cancelClientConnecting
                    )
                }
            }

            if (uiState.isConnectSheetVisible && uiState.roomMode == RoomMode.Hub) {
                ConnectDeviceSheet(
                    selectedTabIndex = uiState.connectSheetTabIndex,
                    onSelectTab = viewModel::selectConnectSheetTab,
                    pcPinInput = uiState.pcPinInput,
                    onPcPinChange = viewModel::onPcPinInputChange,
                    isSearchingPc = uiState.isSearchingPc,
                    connectedPcs = uiState.connectedPcs,
                    onScanPcQrClick = { requestCameraAndScan(QrScanMode.Pc) },
                    onConnectPcPinClick = viewModel::connectPcWithPin,
                    localHubIp = uiState.localHubIp,
                    hubQrBitmap = uiState.hubQrBitmap,
                    onRefreshHubIp = viewModel::refreshHubIp,
                    onDismiss = viewModel::closeConnectDeviceSheet
                )
            }

            if (isCustomizationVisible) {
                CustomizationSheet(
                    onPickLobbyImage = { pickLobbyBgLauncher.launch("image/*") },
                    onClearLobbyImage = viewModel::clearLobbyBgImage,
                    onLobbyBgColorChange = viewModel::setLobbyBgColor,
                    onLobbyDimChange = viewModel::setLobbyBgDim,
                    onPickChatImage = { pickChatBgLauncher.launch("image/*") },
                    onClearChatImage = viewModel::clearChatBgImage,
                    onChatBgColorChange = viewModel::setChatBgColor,
                    onChatDimChange = viewModel::setChatBgDim,
                    onCardColorChange = viewModel::setCardAndButtonColor,
                    onCardAlphaChange = viewModel::setCardAndButtonAlpha,
                    onTextColorChange = viewModel::setTextAndAccentColor,
                    onResetDefaults = viewModel::resetThemeDefaults,
                    onDismiss = { isCustomizationVisible = false }
                )
            }

            val scanMode = uiState.activeQrScanMode
            if (scanMode != null) {
                QrScannerOverlay(
                    scanMode = scanMode,
                    onQrCodeDetected = viewModel::onQrCodeDetected,
                    onClose = viewModel::closeQrScanner
                )
            }
        }
    }
}
