package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.InsertDriveFile
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.AddLink
import androidx.compose.material.icons.rounded.AttachFile
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.SaveAlt
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.WifiTethering
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.model.ChatMessage
import com.example.model.RoomMode
import com.example.model.TransferStatus
import com.example.ui.components.ThemeBackgroundLayer
import com.example.ui.theme.AmoledBlack
import com.example.ui.theme.AmoledBorder
import com.example.ui.theme.AmoledBorderStrong
import com.example.ui.theme.AmoledSurface
import com.example.ui.theme.AmoledSurfaceElevated
import com.example.ui.theme.LocalThemeConfig
import com.example.ui.theme.PureWhite
import com.example.ui.theme.SignalError
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.ThemeConfig
import com.example.util.FileStorageHelper
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private fun chatSurfaceColor(theme: ThemeConfig, isElevated: Boolean = false): Color {
    return if (theme.isDefaultMetallic) {
        val base = if (isElevated) AmoledSurfaceElevated else AmoledSurface
        base.copy(alpha = theme.cardAndButtonAlpha)
    } else {
        Color(theme.cardAndButtonColor).copy(alpha = theme.cardAndButtonAlpha)
    }
}

private fun chatTextColor(theme: ThemeConfig): Color = Color(theme.textAndAccentColor)

private fun chatSubTextColor(theme: ThemeConfig): Color {
    return if (theme.textAndAccentColor == ThemeConfig.DEFAULT_TEXT_COLOR) {
        TextSecondary
    } else {
        Color(theme.textAndAccentColor).copy(alpha = 0.72f)
    }
}

private fun chatBorderColor(theme: ThemeConfig, isMine: Boolean = false): Color {
    return if (theme.isDefaultMetallic) {
        if (isMine) AmoledBorderStrong else AmoledBorder
    } else {
        Color(theme.textAndAccentColor).copy(alpha = if (isMine) 0.32f else 0.20f)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatScreen(
    roomMode: RoomMode,
    onlineCount: Int,
    connectedHubLabel: String?,
    messages: List<ChatMessage>,
    onConnectDeviceClick: () -> Unit,
    onSendText: (String) -> Unit,
    onAttachFileClick: () -> Unit,
    onOpenFile: (uriString: String, fileName: String, mimeType: String) -> Unit,
    onShareFile: (uriString: String, fileName: String, mimeType: String) -> Unit,
    onSaveFileAs: (uriString: String, fileName: String) -> Unit,
    onOpenDownloads: () -> Unit,
    onDeleteMessage: (String) -> Unit,
    onClearHistory: () -> Unit,
    onLeaveRoom: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onLeaveRoom)

    val theme = LocalThemeConfig.current
    val haptic = LocalHapticFeedback.current
    var messageDraft by rememberSaveable { mutableStateOf("") }
    var showClearDialog by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()

    LaunchedEffect(messages.size) {
        if (messages.isNotEmpty()) {
            listState.animateScrollToItem(messages.lastIndex)
        }
    }

    if (showClearDialog) {
        AlertDialog(
            onDismissRequest = { showClearDialog = false },
            containerColor = AmoledSurface,
            title = { Text(stringResource(R.string.chat_clear_dialog_title), color = PureWhite) },
            text = { Text(stringResource(R.string.chat_clear_dialog_message), color = TextSecondary) },
            confirmButton = {
                TextButton(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        showClearDialog = false
                        onClearHistory()
                    },
                    modifier = Modifier.testTag("confirm_clear_history_button")
                ) {
                    Text(
                        text = stringResource(R.string.chat_clear_confirm),
                        color = SignalError
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearDialog = false }) {
                    Text(stringResource(R.string.chat_clear_cancel), color = PureWhite)
                }
            }
        )
    }

    Box(modifier = modifier.fillMaxSize()) {
        ThemeBackgroundLayer(
            bgColorLong = theme.chatBgColor,
            bgImagePath = theme.chatBgImagePath,
            bgVersion = theme.chatBgVersion,
            dimAlpha = theme.chatBgDimAlpha
        )

        Scaffold(
            modifier = Modifier
                .fillMaxSize()
                .testTag("chat_screen"),
            containerColor = Color.Transparent,
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            topBar = {
                ChatTopBar(
                    roomMode = roomMode,
                    onlineCount = onlineCount,
                    connectedHubLabel = connectedHubLabel,
                    onConnectDeviceClick = onConnectDeviceClick,
                    onClearHistoryClick = { showClearDialog = true },
                    onLeaveRoom = onLeaveRoom
                )
            },
            bottomBar = {
                ChatComposerBar(
                    draft = messageDraft,
                    onDraftChange = { messageDraft = it },
                    onAttachClick = onAttachFileClick,
                    onSendClick = {
                        val trimmed = messageDraft.trim()
                        if (trimmed.isNotEmpty()) {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onSendText(trimmed)
                            messageDraft = ""
                        }
                    }
                )
            }
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentAlignment = Alignment.TopCenter
            ) {
                if (messages.isEmpty()) {
                    ChatEmptyState(
                        modifier = Modifier
                            .align(Alignment.Center)
                            .padding(horizontal = 32.dp)
                    )
                } else {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier
                            .fillMaxSize()
                            .widthIn(max = 720.dp)
                            .testTag("chat_message_list"),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        items(items = messages, key = { it.id }) { message ->
                            val canOpenFile = message.type == ChatMessage.TYPE_FILE &&
                                message.localUri != null &&
                                (message.status == TransferStatus.Completed || message.isMine)

                            val dismissState = rememberSwipeToDismissBoxState(
                                confirmValueChange = { value ->
                                    when (value) {
                                        SwipeToDismissBoxValue.EndToStart -> {
                                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                            onDeleteMessage(message.id)
                                            true
                                        }
                                        SwipeToDismissBoxValue.StartToEnd -> {
                                            if (canOpenFile && message.localUri != null) {
                                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                onOpenFile(message.localUri, message.filename, message.mimeType)
                                            }
                                            false
                                        }
                                        SwipeToDismissBoxValue.Settled -> false
                                    }
                                }
                            )

                            SpringMessageEntry(
                                modifier = Modifier.animateItem()
                            ) {
                                SwipeToDismissBox(
                                    state = dismissState,
                                    enableDismissFromStartToEnd = canOpenFile,
                                    enableDismissFromEndToStart = true,
                                    backgroundContent = {
                                        SwipeActionBackground(
                                            direction = dismissState.dismissDirection,
                                            canOpenFile = canOpenFile
                                        )
                                    }
                                ) {
                                    if (message.type == ChatMessage.TYPE_FILE) {
                                        FileMessageCard(
                                            message = message,
                                            onOpenClick = {
                                                val uri = message.localUri
                                                if (uri != null && (message.status == TransferStatus.Completed || message.isMine)) {
                                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                    onOpenFile(uri, message.filename, message.mimeType)
                                                }
                                            },
                                            onShareClick = {
                                                val uri = message.localUri
                                                if (uri != null) {
                                                    onShareFile(uri, message.filename, message.mimeType)
                                                }
                                            },
                                            onSaveAsClick = {
                                                val uri = message.localUri
                                                if (uri != null) {
                                                    onSaveFileAs(uri, message.filename)
                                                }
                                            },
                                            onOpenDownloadsClick = onOpenDownloads
                                        )
                                    } else {
                                        TextMessageBubble(message = message)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SpringMessageEntry(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val anim = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        anim.animateTo(
            targetValue = 1f,
            animationSpec = spring(
                dampingRatio = 0.78f,
                stiffness = Spring.StiffnessMedium
            )
        )
    }

    Box(
        modifier = modifier.graphicsLayer {
            val p = anim.value
            alpha = p.coerceIn(0f, 1f)
            translationY = (1f - p) * 26f
            val scale = 0.96f + 0.04f * p
            scaleX = scale
            scaleY = scale
        }
    ) {
        content()
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SwipeActionBackground(
    direction: SwipeToDismissBoxValue,
    canOpenFile: Boolean
) {
    val theme = LocalThemeConfig.current
    val textColor = chatTextColor(theme)

    when (direction) {
        SwipeToDismissBoxValue.EndToStart -> {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 4.dp),
                contentAlignment = Alignment.CenterEnd
            ) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = chatSurfaceColor(theme, isElevated = true),
                    border = BorderStroke(1.dp, chatBorderColor(theme, isMine = true))
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.DeleteOutline,
                            contentDescription = null,
                            tint = textColor,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "Удалить",
                            style = MaterialTheme.typography.labelMedium,
                            color = textColor
                        )
                    }
                }
            }
        }
        SwipeToDismissBoxValue.StartToEnd -> {
            if (canOpenFile) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 4.dp),
                    contentAlignment = Alignment.CenterStart
                ) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = chatSurfaceColor(theme, isElevated = true),
                        border = BorderStroke(1.dp, textColor.copy(alpha = 0.35f))
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                                contentDescription = null,
                                tint = textColor,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = "Открыть",
                                style = MaterialTheme.typography.labelMedium,
                                color = textColor
                            )
                        }
                    }
                }
            }
        }
        SwipeToDismissBoxValue.Settled -> Unit
    }
}

@Composable
private fun ChatTopBar(
    roomMode: RoomMode,
    onlineCount: Int,
    connectedHubLabel: String?,
    onConnectDeviceClick: () -> Unit,
    onClearHistoryClick: () -> Unit,
    onLeaveRoom: () -> Unit
) {
    val theme = LocalThemeConfig.current
    val textColor = chatTextColor(theme)
    val subColor = chatSubTextColor(theme)
    val haptic = LocalHapticFeedback.current
    var menuExpanded by remember { mutableStateOf(false) }

    Surface(
        color = chatSurfaceColor(theme)
    ) {
        Column(modifier = Modifier.statusBarsPadding()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 6.dp, end = 6.dp, top = 8.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    IconButton(
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onLeaveRoom()
                        },
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("chat_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.chat_back_cd),
                            tint = textColor
                        )
                    }

                    Column(modifier = Modifier.weight(1f)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.app_name),
                                style = MaterialTheme.typography.titleLarge,
                                color = textColor,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = chatSurfaceColor(theme, isElevated = true),
                                border = BorderStroke(1.dp, chatBorderColor(theme))
                            ) {
                                Text(
                                    text = if (roomMode == RoomMode.Hub) {
                                        stringResource(R.string.chat_role_hub)
                                    } else {
                                        stringResource(R.string.chat_role_client)
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = textColor,
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                )
                            }
                        }

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(textColor)
                            )
                            Text(
                                text = if (onlineCount <= 1) {
                                    "Онлайн: 1 • Ожидание подключения"
                                } else {
                                    stringResource(R.string.chat_online_count, onlineCount)
                                },
                                style = MaterialTheme.typography.labelMedium,
                                color = textColor,
                                modifier = Modifier.testTag("chat_online_counter")
                            )
                            if (roomMode == RoomMode.Client && !connectedHubLabel.isNullOrBlank()) {
                                Text(
                                    text = "· ${stringResource(R.string.chat_hub_ip_label, connectedHubLabel)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = subColor,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }

                Box {
                    IconButton(
                        onClick = { menuExpanded = true },
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("chat_menu_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.MoreVert,
                            contentDescription = stringResource(R.string.chat_menu_cd),
                            tint = textColor
                        )
                    }

                    DropdownMenu(
                        expanded = menuExpanded,
                        onDismissRequest = { menuExpanded = false },
                        containerColor = AmoledSurface
                    ) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.chat_clear_history), color = PureWhite) },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Rounded.DeleteOutline,
                                    contentDescription = null,
                                    tint = SignalError
                                )
                            },
                            onClick = {
                                menuExpanded = false
                                onClearHistoryClick()
                            },
                            modifier = Modifier.testTag("menu_clear_history_item")
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.chat_leave_room), color = PureWhite) },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.Logout,
                                    contentDescription = null,
                                    tint = PureWhite
                                )
                            },
                            onClick = {
                                menuExpanded = false
                                onLeaveRoom()
                            },
                            modifier = Modifier.testTag("menu_leave_room_item")
                        )
                    }
                }
            }

            if (roomMode == RoomMode.Hub) {
                OutlinedButton(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onConnectDeviceClick()
                    },
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, textColor.copy(alpha = 0.35f)),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = chatSurfaceColor(theme, isElevated = true),
                        contentColor = textColor
                    ),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .padding(bottom = 10.dp)
                        .height(48.dp)
                        .testTag("connect_device_pc_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AddLink,
                        contentDescription = null,
                        tint = textColor,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.chat_connect_device_button),
                        style = MaterialTheme.typography.labelLarge,
                        color = textColor
                    )
                }
            }

            HorizontalDivider(color = chatBorderColor(theme))
        }
    }
}

@Composable
private fun ChatEmptyState(modifier: Modifier = Modifier) {
    val theme = LocalThemeConfig.current
    val textColor = chatTextColor(theme)
    val subColor = chatSubTextColor(theme)

    Column(
        modifier = modifier.widthIn(max = 360.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Surface(
            shape = CircleShape,
            color = chatSurfaceColor(theme),
            border = BorderStroke(1.dp, textColor.copy(alpha = 0.28f)),
            modifier = Modifier.size(64.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.Rounded.WifiTethering,
                    contentDescription = null,
                    tint = textColor,
                    modifier = Modifier.size(32.dp)
                )
            }
        }
        Text(
            text = stringResource(R.string.chat_empty_title),
            style = MaterialTheme.typography.titleLarge,
            color = textColor,
            textAlign = TextAlign.Center
        )
        Text(
            text = stringResource(R.string.chat_empty_subtitle),
            style = MaterialTheme.typography.bodyMedium,
            color = subColor,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
private fun TextMessageBubble(message: ChatMessage) {
    val theme = LocalThemeConfig.current
    val textColor = chatTextColor(theme)
    val subColor = chatSubTextColor(theme)
    val alignment = if (message.isMine) Alignment.End else Alignment.Start
    val bubbleColor = chatSurfaceColor(theme, isElevated = message.isMine)
    val borderColor = chatBorderColor(theme, isMine = message.isMine)
    val bubbleShape = if (message.isMine) {
        RoundedCornerShape(topStart = 18.dp, topEnd = 4.dp, bottomStart = 18.dp, bottomEnd = 18.dp)
    } else {
        RoundedCornerShape(topStart = 4.dp, topEnd = 18.dp, bottomStart = 18.dp, bottomEnd = 18.dp)
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = alignment
    ) {
        Surface(
            shape = bubbleShape,
            color = bubbleColor,
            border = BorderStroke(1.dp, borderColor),
            modifier = Modifier.widthIn(max = 300.dp)
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                if (!message.isMine && message.sender.isNotBlank()) {
                    Text(
                        text = message.sender,
                        style = MaterialTheme.typography.labelSmall,
                        color = textColor
                    )
                }
                Text(
                    text = message.text,
                    style = MaterialTheme.typography.bodyLarge,
                    color = textColor
                )
                Text(
                    text = formatTimestamp(message.timestamp),
                    style = MaterialTheme.typography.labelSmall,
                    color = subColor,
                    modifier = Modifier.align(Alignment.End)
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FileMessageCard(
    message: ChatMessage,
    onOpenClick: () -> Unit,
    onShareClick: () -> Unit,
    onSaveAsClick: () -> Unit,
    onOpenDownloadsClick: () -> Unit
) {
    val theme = LocalThemeConfig.current
    val textColor = chatTextColor(theme)
    val subColor = chatSubTextColor(theme)
    val haptic = LocalHapticFeedback.current
    var menuExpanded by remember { mutableStateOf(false) }
    val alignment = if (message.isMine) Alignment.End else Alignment.Start
    val canOpen = message.localUri != null &&
        (message.status == TransferStatus.Completed || message.isMine)

    val containerColor = chatSurfaceColor(theme, isElevated = message.isMine)
    val borderColor = when (message.status) {
        TransferStatus.Completed -> chatBorderColor(theme, isMine = message.isMine)
        TransferStatus.Failed -> SignalError.copy(alpha = 0.6f)
        TransferStatus.InProgress -> textColor.copy(alpha = 0.55f)
    }

    val animatedProgress by animateFloatAsState(
        targetValue = (message.progressPercent / 100f).coerceIn(0f, 1f),
        label = "file_progress"
    )

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = alignment
    ) {
        Box {
            Card(
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = containerColor),
                border = BorderStroke(1.dp, borderColor),
                modifier = Modifier
                    .widthIn(min = 240.dp, max = 310.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .combinedClickable(
                        enabled = canOpen,
                        onClick = onOpenClick,
                        onLongClick = {
                            if (canOpen) {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                menuExpanded = true
                            }
                        }
                    )
                    .testTag("file_message_card_${message.id}")
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (!message.isMine && message.sender.isNotBlank()) {
                        Text(
                            text = message.sender,
                            style = MaterialTheme.typography.labelSmall,
                            color = textColor
                        )
                    }

                    if (message.isImage && canOpen && message.localUri != null) {
                        AsyncImage(
                            model = message.localUri,
                            contentDescription = stringResource(R.string.chat_photo_preview_cd),
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(168.dp)
                                .clip(RoundedCornerShape(12.dp))
                        )
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = AmoledBlack.copy(alpha = 0.55f),
                            border = BorderStroke(1.dp, chatBorderColor(theme, isMine = true)),
                            modifier = Modifier.size(44.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = if (message.isImage) {
                                        Icons.Rounded.Image
                                    } else {
                                        Icons.AutoMirrored.Rounded.InsertDriveFile
                                    },
                                    contentDescription = stringResource(R.string.chat_file_icon_cd),
                                    tint = textColor,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                        }

                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = message.filename,
                                style = MaterialTheme.typography.titleMedium,
                                color = textColor,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = FileStorageHelper.formatFileSize(message.fileSize),
                                style = MaterialTheme.typography.labelMedium,
                                color = subColor
                            )
                        }

                        if (canOpen) {
                            IconButton(
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    menuExpanded = true
                                },
                                modifier = Modifier
                                    .size(36.dp)
                                    .testTag("file_menu_button_${message.id}")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.MoreVert,
                                    contentDescription = "Действия с файлом",
                                    tint = textColor,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }

                    if (message.status == TransferStatus.InProgress) {
                        LinearProgressIndicator(
                            progress = { animatedProgress },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(RoundedCornerShape(4.dp)),
                            color = textColor,
                            trackColor = chatBorderColor(theme),
                            strokeCap = StrokeCap.Round
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            when (message.status) {
                                TransferStatus.InProgress -> {
                                    Text(
                                        text = stringResource(
                                            R.string.chat_transfer_in_progress,
                                            message.progressPercent
                                        ),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = textColor
                                    )
                                }
                                TransferStatus.Completed -> {
                                    Icon(
                                        imageVector = Icons.Rounded.CheckCircle,
                                        contentDescription = null,
                                        tint = textColor,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Text(
                                        text = if (message.isMine) {
                                            stringResource(R.string.chat_transfer_sent)
                                        } else {
                                            stringResource(R.string.chat_transfer_saved)
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = subColor,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                TransferStatus.Failed -> {
                                    Icon(
                                        imageVector = Icons.Rounded.ErrorOutline,
                                        contentDescription = null,
                                        tint = SignalError,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Text(
                                        text = stringResource(R.string.chat_transfer_failed),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = SignalError
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.width(8.dp))

                        Text(
                            text = formatTimestamp(message.timestamp),
                            style = MaterialTheme.typography.labelSmall,
                            color = subColor
                        )
                    }
                }
            }

            DropdownMenu(
                expanded = menuExpanded,
                onDismissRequest = { menuExpanded = false },
                containerColor = Color(0xFF0A0A0A),
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, Color(0xFF2C2F33))
            ) {
                DropdownMenuItem(
                    text = { Text("Открыть / Установить", color = PureWhite) },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                            contentDescription = null,
                            tint = PureWhite
                        )
                    },
                    onClick = {
                        menuExpanded = false
                        onOpenClick()
                    }
                )
                DropdownMenuItem(
                    text = { Text("Поделиться", color = PureWhite) },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Rounded.Share,
                            contentDescription = null,
                            tint = PureWhite
                        )
                    },
                    onClick = {
                        menuExpanded = false
                        onShareClick()
                    }
                )
                DropdownMenuItem(
                    text = { Text("Копировать / Сохранить в...", color = PureWhite) },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Rounded.SaveAlt,
                            contentDescription = null,
                            tint = PureWhite
                        )
                    },
                    onClick = {
                        menuExpanded = false
                        onSaveAsClick()
                    }
                )
                DropdownMenuItem(
                    text = { Text("Открыть папку Загрузки", color = PureWhite) },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Rounded.FolderOpen,
                            contentDescription = null,
                            tint = PureWhite
                        )
                    },
                    onClick = {
                        menuExpanded = false
                        onOpenDownloadsClick()
                    }
                )
            }
        }
    }
}

@Composable
private fun ChatComposerBar(
    draft: String,
    onDraftChange: (String) -> Unit,
    onAttachClick: () -> Unit,
    onSendClick: () -> Unit
) {
    val theme = LocalThemeConfig.current
    val textColor = chatTextColor(theme)
    val subColor = chatSubTextColor(theme)
    val haptic = LocalHapticFeedback.current

    Surface(
        color = chatSurfaceColor(theme)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .imePadding()
        ) {
            HorizontalDivider(color = chatBorderColor(theme))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                IconButton(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onAttachClick()
                    },
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("attach_file_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AttachFile,
                        contentDescription = stringResource(R.string.chat_attach_cd),
                        tint = textColor
                    )
                }

                OutlinedTextField(
                    value = draft,
                    onValueChange = onDraftChange,
                    placeholder = {
                        Text(
                            text = stringResource(R.string.chat_input_placeholder),
                            color = subColor
                        )
                    },
                    textStyle = MaterialTheme.typography.bodyLarge.copy(color = textColor),
                    maxLines = 4,
                    shape = RoundedCornerShape(24.dp),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(onSend = { onSendClick() }),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = textColor,
                        unfocusedBorderColor = chatBorderColor(theme, isMine = true),
                        cursorColor = textColor,
                        focusedContainerColor = AmoledBlack.copy(alpha = 0.65f),
                        unfocusedContainerColor = AmoledBlack.copy(alpha = 0.65f)
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("chat_message_input")
                )

                FilledIconButton(
                    onClick = onSendClick,
                    enabled = draft.isNotBlank(),
                    shape = CircleShape,
                    colors = IconButtonDefaults.filledIconButtonColors(
                        containerColor = textColor,
                        contentColor = if (theme.textAndAccentColor == 0xFF000000L) PureWhite else AmoledBlack,
                        disabledContainerColor = chatSurfaceColor(theme, isElevated = true),
                        disabledContentColor = subColor
                    ),
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("send_message_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.Send,
                        contentDescription = stringResource(R.string.chat_send_cd)
                    )
                }
            }
        }
    }
}

private fun formatTimestamp(millis: Long): String {
    val formatter = SimpleDateFormat("HH:mm", Locale.getDefault())
    return formatter.format(Date(millis))
}
