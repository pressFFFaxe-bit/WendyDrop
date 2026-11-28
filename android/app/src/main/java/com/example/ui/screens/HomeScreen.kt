package com.example.ui.screens

import android.graphics.Bitmap
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Computer
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Radar
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Smartphone
import androidx.compose.material.icons.rounded.WifiTethering
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.model.NearbyDevice
import com.example.ui.components.ThemeBackgroundLayer
import com.example.ui.theme.AmoledBlack
import com.example.ui.theme.AmoledBorder
import com.example.ui.theme.AmoledBorderStrong
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalThemeConfig
import com.example.ui.theme.PureWhite
import com.example.ui.theme.SignalError
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.ThemeConfig
import com.example.viewmodel.WendyDropUiState
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val MatteMetallicTop = Color(0xFF232528)
private val MatteMetallicBottom = Color(0xFF16181A)
private val MatteMetallicBorder = Color(0xFF3A3D42)

private fun themedBlockModifier(theme: ThemeConfig): Modifier {
    val alpha = theme.cardAndButtonAlpha
    return if (theme.isDefaultMetallic) {
        Modifier.background(
            Brush.verticalGradient(
                colors = listOf(
                    MatteMetallicTop.copy(alpha = alpha),
                    MatteMetallicBottom.copy(alpha = alpha)
                )
            )
        )
    } else {
        Modifier.background(Color(theme.cardAndButtonColor).copy(alpha = alpha))
    }
}

private fun themedContainerColor(theme: ThemeConfig): Color {
    return if (theme.isDefaultMetallic) {
        AmoledBlack.copy(alpha = theme.cardAndButtonAlpha)
    } else {
        Color(theme.cardAndButtonColor).copy(alpha = theme.cardAndButtonAlpha)
    }
}

private fun themedBorderColor(theme: ThemeConfig): Color {
    return if (theme.isDefaultMetallic) {
        MatteMetallicBorder
    } else {
        Color(theme.textAndAccentColor).copy(alpha = 0.24f)
    }
}

@Composable
fun HomeScreen(
    uiState: WendyDropUiState,
    onOpenCustomization: () -> Unit,
    onConnectToPeer: (NearbyDevice) -> Unit,
    onRegenerateSessionPin: () -> Unit,
    onOpenHubRoom: () -> Unit,
    onJoinPinChange: (String) -> Unit,
    onConnectByPin: () -> Unit,
    onScanHubQrClick: () -> Unit,
    onCancelConnecting: () -> Unit,
    modifier: Modifier = Modifier
) {
    val theme = LocalThemeConfig.current

    BoxWithConstraints(
        modifier = modifier.fillMaxSize()
    ) {
        ThemeBackgroundLayer(
            bgColorLong = theme.lobbyBgColor,
            bgImagePath = theme.lobbyBgImagePath,
            bgVersion = theme.lobbyBgVersion,
            dimAlpha = theme.lobbyBgDimAlpha
        )

        val isWide = maxWidth >= 760.dp

        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Column(
                modifier = Modifier.widthIn(max = if (isWide) 720.dp else 560.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                HomeHeader(
                    savedCount = uiState.messages.size,
                    onOpenCustomization = onOpenCustomization
                )

                Spacer(modifier = Modifier.height(2.dp))

                // Subfolder 1: "Устройства рядом" (collapsed by default)
                NearbyDevicesFolder(
                    devices = uiState.nearbyDevices,
                    onConnectToPeer = onConnectToPeer
                )

                // Subfolder 2: "Создать сессию" (collapsed by default)
                CreateSessionFolder(
                    sessionPin = uiState.sessionPin,
                    hubQrBitmap = uiState.hubQrBitmap,
                    onRegenerateSessionPin = onRegenerateSessionPin,
                    onOpenHubRoom = onOpenHubRoom
                )

                // Subfolder 3: "Подключиться к комнате" (collapsed by default)
                JoinRoomFolder(
                    uiState = uiState,
                    onJoinPinChange = onJoinPinChange,
                    onConnectByPin = onConnectByPin,
                    onScanHubQrClick = onScanHubQrClick,
                    onCancelConnecting = onCancelConnecting
                )

                Spacer(modifier = Modifier.height(12.dp))
            }
        }
    }
}

@Composable
private fun CollapsibleSubfolderCard(
    icon: ImageVector,
    title: String,
    badgeCount: Int? = null,
    testTag: String,
    content: @Composable () -> Unit
) {
    val theme = LocalThemeConfig.current
    val textColor = Color(theme.textAndAccentColor)
    val haptic = LocalHapticFeedback.current
    var expanded by rememberSaveable { mutableStateOf(false) }

    val chevronRotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing),
        label = "${testTag}_chevron"
    )

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = Color.Transparent,
            border = BorderStroke(1.dp, themedBorderColor(theme)),
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp)
                .clip(RoundedCornerShape(16.dp))
                .clickable {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    expanded = !expanded
                }
                .testTag(testTag)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .then(themedBlockModifier(theme))
                    .padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = textColor,
                        modifier = Modifier.size(21.dp)
                    )
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = textColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (badgeCount != null) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = textColor.copy(alpha = 0.14f),
                            border = BorderStroke(1.dp, textColor.copy(alpha = 0.25f))
                        ) {
                            Text(
                                text = "$badgeCount",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = textColor,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                    }
                }

                Icon(
                    imageVector = Icons.Rounded.KeyboardArrowDown,
                    contentDescription = null,
                    tint = textColor,
                    modifier = Modifier
                        .size(22.dp)
                        .graphicsLayer { rotationZ = chevronRotation }
                )
            }
        }

        AnimatedVisibility(
            visible = expanded,
            enter = expandVertically(
                animationSpec = spring(dampingRatio = 0.78f, stiffness = 400f)
            ) + fadeIn(tween(220)),
            exit = shrinkVertically(tween(200)) + fadeOut(tween(160))
        ) {
            content()
        }
    }
}

@Composable
private fun NearbyDevicesFolder(
    devices: List<NearbyDevice>,
    onConnectToPeer: (NearbyDevice) -> Unit
) {
    val theme = LocalThemeConfig.current
    val textColor = Color(theme.textAndAccentColor)
    val subColor = if (theme.textAndAccentColor == ThemeConfig.DEFAULT_TEXT_COLOR) {
        TextSecondary
    } else {
        textColor.copy(alpha = 0.72f)
    }
    val haptic = LocalHapticFeedback.current

    CollapsibleSubfolderCard(
        icon = Icons.Rounded.Radar,
        title = "Устройства рядом",
        badgeCount = devices.size,
        testTag = "nearby_devices_button"
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (devices.isEmpty()) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = Color.Transparent,
                    border = BorderStroke(1.dp, themedBorderColor(theme)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .then(themedBlockModifier(theme))
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = textColor
                        )
                        Text(
                            text = "Поиск устройств в локальной сети...",
                            style = MaterialTheme.typography.bodyMedium,
                            color = subColor
                        )
                    }
                }
            } else {
                devices.forEachIndexed { index, device ->
                    StaggeredNearbyDeviceCard(
                        device = device,
                        index = index,
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onConnectToPeer(device)
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun StaggeredNearbyDeviceCard(
    device: NearbyDevice,
    index: Int,
    onClick: () -> Unit
) {
    val theme = LocalThemeConfig.current
    val textColor = Color(theme.textAndAccentColor)
    val subColor = if (theme.textAndAccentColor == ThemeConfig.DEFAULT_TEXT_COLOR) {
        TextSecondary
    } else {
        textColor.copy(alpha = 0.72f)
    }

    val anim = remember(device.ip) { Animatable(0f) }
    LaunchedEffect(device.ip) {
        delay((index * 40L).coerceAtMost(240L))
        anim.animateTo(
            targetValue = 1f,
            animationSpec = spring(
                dampingRatio = 0.78f,
                stiffness = 400f
            )
        )
    }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = Color.Transparent,
        border = BorderStroke(1.dp, themedBorderColor(theme)),
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer {
                val p = anim.value
                alpha = p.coerceIn(0f, 1f)
                translationY = (1f - p) * 18f
            }
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .testTag("nearby_device_card_${device.ip}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .then(themedBlockModifier(theme))
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = AmoledBlack.copy(alpha = 0.55f),
                border = BorderStroke(1.dp, themedBorderColor(theme)),
                modifier = Modifier.size(40.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = if (device.deviceType == "windows") {
                            Icons.Rounded.Computer
                        } else {
                            Icons.Rounded.Smartphone
                        },
                        contentDescription = null,
                        tint = textColor,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = device.deviceName,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = textColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = device.ip,
                    style = MaterialTheme.typography.labelMedium,
                    fontFamily = JetBrainsMonoFontFamily,
                    color = subColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Icon(
                imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                contentDescription = "Войти",
                tint = textColor,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

@Composable
private fun CreateSessionFolder(
    sessionPin: String,
    hubQrBitmap: Bitmap?,
    onRegenerateSessionPin: () -> Unit,
    onOpenHubRoom: () -> Unit
) {
    val theme = LocalThemeConfig.current
    val textColor = Color(theme.textAndAccentColor)
    val subColor = if (theme.textAndAccentColor == ThemeConfig.DEFAULT_TEXT_COLOR) {
        TextSecondary
    } else {
        textColor.copy(alpha = 0.72f)
    }
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val spinRotation = remember { Animatable(0f) }

    CollapsibleSubfolderCard(
        icon = Icons.Rounded.WifiTethering,
        title = "Создать сессию",
        testTag = "open_room_folder"
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Card(
                shape = MaterialTheme.shapes.large,
                colors = CardDefaults.cardColors(containerColor = themedContainerColor(theme)),
                border = BorderStroke(
                    1.dp,
                    if (theme.isDefaultMetallic) AmoledBorderStrong else textColor.copy(alpha = 0.24f)
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("open_room_card")
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "PIN-КОД СЕССИИ",
                            style = MaterialTheme.typography.labelSmall.copy(
                                letterSpacing = 1.4.sp,
                                fontWeight = FontWeight.SemiBold
                            ),
                            color = subColor
                        )
                        IconButton(
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onRegenerateSessionPin()
                                scope.launch {
                                    spinRotation.snapTo(0f)
                                    spinRotation.animateTo(
                                        targetValue = 360f,
                                        animationSpec = tween(durationMillis = 360, easing = FastOutSlowInEasing)
                                    )
                                }
                            },
                            modifier = Modifier
                                .size(38.dp)
                                .testTag("refresh_session_pin_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = "Обновить код сессии",
                                tint = textColor,
                                modifier = Modifier.graphicsLayer { rotationZ = spinRotation.value }
                            )
                        }
                    }

                    val digits = sessionPin.padEnd(5, '0').take(5)
                    AnimatedContent(
                        targetState = digits,
                        transitionSpec = {
                            (fadeIn(tween(180)) + scaleIn(
                                initialScale = 0.94f,
                                animationSpec = spring(
                                    dampingRatio = Spring.DampingRatioLowBouncy,
                                    stiffness = Spring.StiffnessMedium
                                )
                            )) togetherWith fadeOut(tween(120))
                        },
                        label = "session_pin_anim"
                    ) { animatedDigits ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            animatedDigits.forEach { ch ->
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = Color.Transparent,
                                    border = BorderStroke(1.dp, themedBorderColor(theme)),
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(54.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .then(themedBlockModifier(theme)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = ch.toString(),
                                            fontFamily = JetBrainsMonoFontFamily,
                                            fontSize = 24.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = textColor
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            Surface(
                shape = RoundedCornerShape(22.dp),
                color = PureWhite,
                modifier = Modifier
                    .size(196.dp)
                    .testTag("home_session_qr_code")
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(14.dp),
                    contentAlignment = Alignment.Center
                ) {
                    AnimatedContent(
                        targetState = hubQrBitmap,
                        transitionSpec = { fadeIn(tween(220)) togetherWith fadeOut(tween(150)) },
                        label = "session_qr_anim"
                    ) { bmp ->
                        val qrImage = remember(bmp) { bmp?.asImageBitmap() }
                        if (qrImage != null) {
                            Image(
                                bitmap = qrImage,
                                contentDescription = stringResource(R.string.sheet_phone_qr_cd),
                                modifier = Modifier.fillMaxSize()
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.QrCode2,
                                contentDescription = null,
                                tint = AmoledBlack,
                                modifier = Modifier.size(96.dp)
                            )
                        }
                    }
                }
            }

            Surface(
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, themedBorderColor(theme)),
                color = Color.Transparent,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .clickable {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onOpenHubRoom()
                    }
                    .testTag("open_room_button")
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .then(themedBlockModifier(theme)),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.WifiTethering,
                        contentDescription = null,
                        tint = textColor,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = "Запустить сессию",
                        style = MaterialTheme.typography.labelLarge,
                        color = textColor
                    )
                }
            }
        }
    }
}

@Composable
private fun JoinRoomFolder(
    uiState: WendyDropUiState,
    onJoinPinChange: (String) -> Unit,
    onConnectByPin: () -> Unit,
    onScanHubQrClick: () -> Unit,
    onCancelConnecting: () -> Unit
) {
    val theme = LocalThemeConfig.current
    val textColor = Color(theme.textAndAccentColor)
    val subColor = if (theme.textAndAccentColor == ThemeConfig.DEFAULT_TEXT_COLOR) {
        TextSecondary
    } else {
        textColor.copy(alpha = 0.72f)
    }
    val haptic = LocalHapticFeedback.current

    CollapsibleSubfolderCard(
        icon = Icons.Rounded.Link,
        title = stringResource(R.string.home_join_room_title),
        testTag = "join_room_folder"
    ) {
        Card(
            shape = MaterialTheme.shapes.large,
            colors = CardDefaults.cardColors(containerColor = themedContainerColor(theme)),
            border = BorderStroke(
                1.dp,
                if (theme.isDefaultMetallic) AmoledBorder else textColor.copy(alpha = 0.2f)
            ),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("join_room_card")
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                if (uiState.isConnectingClient) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = themedContainerColor(theme),
                        border = BorderStroke(1.dp, textColor.copy(alpha = 0.45f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(20.dp),
                                    strokeWidth = 2.5.dp,
                                    color = textColor
                                )
                                Text(
                                    text = stringResource(
                                        R.string.home_connecting_status,
                                        uiState.manualHubIpInput.ifBlank { "WendyDrop" }
                                    ),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = textColor
                                )
                            }
                            IconButton(
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onCancelConnecting()
                                },
                                modifier = Modifier
                                    .size(48.dp)
                                    .testTag("cancel_join_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = stringResource(R.string.home_cancel_button),
                                    tint = subColor
                                )
                            }
                        }
                    }
                } else {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, themedBorderColor(theme)),
                        color = Color.Transparent,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .clickable {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onScanHubQrClick()
                            }
                            .testTag("scan_hub_qr_button")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxSize()
                                .then(themedBlockModifier(theme)),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.QrCodeScanner,
                                contentDescription = null,
                                tint = textColor,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = stringResource(R.string.home_scan_hub_qr_button),
                                style = MaterialTheme.typography.labelLarge,
                                color = textColor
                            )
                        }
                    }

                    Text(
                        text = stringResource(R.string.home_join_room_desc),
                        style = MaterialTheme.typography.bodySmall,
                        color = subColor
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            value = uiState.joinPinInput,
                            onValueChange = { raw -> onJoinPinChange(raw.filter { it.isDigit() }.take(5)) },
                            singleLine = true,
                            label = { Text(stringResource(R.string.home_join_pin_label)) },
                            placeholder = {
                                Text(
                                    text = stringResource(R.string.home_join_pin_placeholder),
                                    fontFamily = JetBrainsMonoFontFamily
                                )
                            },
                            textStyle = MaterialTheme.typography.bodyLarge.copy(
                                fontFamily = JetBrainsMonoFontFamily,
                                color = textColor
                            ),
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Number,
                                imeAction = ImeAction.Done
                            ),
                            keyboardActions = KeyboardActions(
                                onDone = {
                                    if (uiState.joinPinInput.isNotBlank()) {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        onConnectByPin()
                                    }
                                }
                            ),
                            shape = RoundedCornerShape(14.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = textColor,
                                unfocusedBorderColor = themedBorderColor(theme),
                                focusedLabelColor = textColor,
                                unfocusedLabelColor = subColor,
                                cursorColor = textColor,
                                focusedContainerColor = themedContainerColor(theme),
                                unfocusedContainerColor = themedContainerColor(theme)
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("join_pin_input")
                        )

                        Button(
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onConnectByPin()
                            },
                            enabled = uiState.joinPinInput.isNotBlank(),
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = textColor,
                                contentColor = if (theme.textAndAccentColor == 0xFF000000L) PureWhite else AmoledBlack,
                                disabledContainerColor = themedContainerColor(theme),
                                disabledContentColor = subColor
                            ),
                            contentPadding = PaddingValues(horizontal = 16.dp),
                            modifier = Modifier
                                .height(56.dp)
                                .testTag("connect_by_pin_button")
                        ) {
                            Text(
                                text = stringResource(R.string.home_join_button),
                                style = MaterialTheme.typography.labelLarge
                            )
                        }
                    }

                    if (!uiState.joinError.isNullOrBlank()) {
                        Text(
                            text = uiState.joinError,
                            style = MaterialTheme.typography.labelMedium,
                            color = SignalError
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun HomeHeader(
    savedCount: Int,
    onOpenCustomization: () -> Unit
) {
    val theme = LocalThemeConfig.current
    val textColor = Color(theme.textAndAccentColor)
    val subColor = if (theme.textAndAccentColor == ThemeConfig.DEFAULT_TEXT_COLOR) {
        TextSecondary
    } else {
        textColor.copy(alpha = 0.72f)
    }
    val haptic = LocalHapticFeedback.current

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 8.dp, bottom = 4.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                modifier = Modifier.weight(1f)
            ) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = themedContainerColor(theme),
                    border = BorderStroke(1.dp, textColor.copy(alpha = 0.28f)),
                    modifier = Modifier.size(52.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.WifiTethering,
                            contentDescription = null,
                            tint = textColor,
                            modifier = Modifier.size(28.dp)
                        )
                    }
                }

                Column {
                    Text(
                        text = stringResource(R.string.app_name),
                        style = MaterialTheme.typography.headlineMedium.copy(
                            fontSize = 32.sp,
                            fontWeight = FontWeight.Bold
                        ),
                        color = textColor,
                        modifier = Modifier.testTag("home_title")
                    )
                    Text(
                        text = stringResource(R.string.home_subtitle),
                        style = MaterialTheme.typography.bodyMedium,
                        color = subColor
                    )
                }
            }

            Surface(
                shape = RoundedCornerShape(14.dp),
                color = Color.Transparent,
                border = BorderStroke(1.dp, themedBorderColor(theme)),
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .clickable {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onOpenCustomization()
                    }
                    .testTag("open_customization_button")
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .then(themedBlockModifier(theme)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Palette,
                        contentDescription = "Кастомизация",
                        tint = textColor,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }

        if (savedCount > 0) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = Color.Transparent,
                border = BorderStroke(1.dp, themedBorderColor(theme))
            ) {
                Row(
                    modifier = Modifier
                        .then(themedBlockModifier(theme))
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.History,
                        contentDescription = null,
                        tint = textColor,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = stringResource(R.string.home_saved_messages_count, savedCount),
                        style = MaterialTheme.typography.labelMedium,
                        color = textColor
                    )
                }
            }
        }
    }
}
