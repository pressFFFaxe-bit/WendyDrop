package com.example

import android.Manifest
import android.graphics.Color
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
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
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT)
        )
        setContent {
            WendyDropTheme {
                WendyDropApp()
            }
        }
    }
}

@Composable
fun WendyDropApp(
    viewModel: WendyDropViewModel = viewModel()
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

    val openDocumentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.sendFile(uri)
        }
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
                        onAttachFileClick = { openDocumentLauncher.launch(arrayOf("*/*")) },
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
                        onRegenerateSessionPin = viewModel::regenerateSessionPin,
                        onOpenHubRoom = viewModel::openHubRoom,
                        onManualHubIpChange = viewModel::onManualHubIpChange,
                        onConnectManualIp = viewModel::connectToManualHubIp,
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
