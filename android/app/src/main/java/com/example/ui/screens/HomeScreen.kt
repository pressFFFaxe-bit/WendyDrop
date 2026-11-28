package com.example.ui.screens

import android.graphics.Bitmap
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Refresh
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
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.ui.components.ThemeBackgroundLayer
import com.example.ui.theme.AmoledBlack
import com.example.ui.theme.AmoledBorder
import com.example.ui.theme.AmoledBorderStrong
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalThemeConfig
import com.example.ui.theme.PureWhite
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.ThemeConfig
import com.example.viewmodel.WendyDropUiState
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
    onRegenerateSessionPin: () -> Unit,
    onOpenHubRoom: () -> Unit,
    onManualHubIpChange: (String) -> Unit,
    onConnectManualIp: () -> Unit,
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
                modifier = Modifier.widthIn(max = if (isWide) 960.dp else 560.dp),
                verticalArrangement = Arrangement.spacedBy(20.dp)
            ) {
                HomeHeader(
                    savedCount = uiState.messages.size,
                    onOpenCustomization = onOpenCustomization
                )

                if (isWide) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(18.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        CreateSessionSection(
                            sessionPin = uiState.sessionPin,
                            hubQrBitmap = uiState.hubQrBitmap,
                            onRegenerateSessionPin = onRegenerateSessionPin,
                            onOpenHubRoom = onOpenHubRoom,
                            modifier = Modifier.weight(1f)
                        )
                        JoinRoomCard(
                            uiState = uiState,
                            onManualHubIpChange = onManualHubIpChange,
                            onConnectManualIp = onConnectManualIp,
                            onScanHubQrClick = onScanHubQrClick,
                            onCancelConnecting = onCancelConnecting,
                            modifier = Modifier.weight(1f)
                        )
                    }
                } else {
                    CreateSessionSection(
                        sessionPin = uiState.sessionPin,
                        hubQrBitmap = uiState.hubQrBitmap,
                        onRegenerateSessionPin = onRegenerateSessionPin,
                        onOpenHubRoom = onOpenHubRoom,
                        modifier = Modifier.fillMaxWidth()
                    )
                    JoinRoomCard(
                        uiState = uiState,
                        onManualHubIpChange = onManualHubIpChange,
                        onConnectManualIp = onConnectManualIp,
                        onScanHubQrClick = onScanHubQrClick,
                        onCancelConnecting = onCancelConnecting,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                Spacer(modifier = Modifier.height(12.dp))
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
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onOpenCustomization()
                },
                shape = RoundedCornerShape(14.dp),
                color = Color.Transparent,
                border = BorderStroke(1.dp, themedBorderColor(theme)),
                modifier = Modifier
                    .size(44.dp)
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

@Composable
private fun CreateSessionSection(
    sessionPin: String,
    hubQrBitmap: Bitmap?,
    onRegenerateSessionPin: () -> Unit,
    onOpenHubRoom: () -> Unit,
    modifier: Modifier = Modifier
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

    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        // Upper card: ONLY title "Создать сессию", refresh button, "PIN-КОД СЕССИИ" caption, and PIN cells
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
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Создать сессию",
                        style = MaterialTheme.typography.titleLarge,
                        color = textColor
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
                            .size(40.dp)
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

                Text(
                    text = "PIN-КОД СЕССИИ",
                    style = MaterialTheme.typography.labelSmall.copy(
                        letterSpacing = 1.4.sp,
                        fontWeight = FontWeight.SemiBold
                    ),
                    color = subColor
                )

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

        // Directly on bare screen background (no card or border around them):
        // 1. White square QR code with rounded corners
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

        // 2. "Запустить сессию" button in matte dark gray metallic / themed block
        Surface(
            onClick = {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onOpenHubRoom()
            },
            shape = RoundedCornerShape(14.dp),
            border = BorderStroke(1.dp, themedBorderColor(theme)),
            color = Color.Transparent,
            contentColor = textColor,
            modifier = Modifier
                .fillMaxWidth()
                .height(54.dp)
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

@Composable
private fun JoinRoomCard(
    uiState: WendyDropUiState,
    onManualHubIpChange: (String) -> Unit,
    onConnectManualIp: () -> Unit,
    onScanHubQrClick: () -> Unit,
    onCancelConnecting: () -> Unit,
    modifier: Modifier = Modifier
) {
    val theme = LocalThemeConfig.current
    val textColor = Color(theme.textAndAccentColor)
    val subColor = if (theme.textAndAccentColor == ThemeConfig.DEFAULT_TEXT_COLOR) {
        TextSecondary
    } else {
        textColor.copy(alpha = 0.72f)
    }
    val haptic = LocalHapticFeedback.current

    Card(
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = themedContainerColor(theme)),
        border = BorderStroke(
            1.dp,
            if (theme.isDefaultMetallic) AmoledBorder else textColor.copy(alpha = 0.2f)
        ),
        modifier = modifier.testTag("join_room_card")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(22.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Link,
                    contentDescription = null,
                    tint = textColor,
                    modifier = Modifier.size(24.dp)
                )
                Text(
                    text = stringResource(R.string.home_join_room_title),
                    style = MaterialTheme.typography.titleLarge,
                    color = textColor
                )
            }

            Text(
                text = stringResource(R.string.home_join_room_desc),
                style = MaterialTheme.typography.bodyMedium,
                color = subColor
            )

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
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onScanHubQrClick()
                    },
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, themedBorderColor(theme)),
                    color = Color.Transparent,
                    contentColor = textColor,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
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

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = uiState.manualHubIpInput,
                        onValueChange = onManualHubIpChange,
                        singleLine = true,
                        label = { Text(stringResource(R.string.home_join_ip_label)) },
                        placeholder = {
                            Text(
                                text = stringResource(R.string.home_join_ip_placeholder),
                                fontFamily = JetBrainsMonoFontFamily
                            )
                        },
                        textStyle = MaterialTheme.typography.bodyLarge.copy(
                            fontFamily = JetBrainsMonoFontFamily,
                            color = textColor
                        ),
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Uri,
                            imeAction = ImeAction.Done
                        ),
                        keyboardActions = KeyboardActions(
                            onDone = {
                                if (uiState.manualHubIpInput.isNotBlank()) {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onConnectManualIp()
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
                            .testTag("manual_hub_ip_input")
                    )

                    Button(
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onConnectManualIp()
                        },
                        enabled = uiState.manualHubIpInput.isNotBlank(),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = textColor,
                            contentColor = if (theme.textAndAccentColor == 0xFF000000L) PureWhite else AmoledBlack,
                            disabledContainerColor = themedContainerColor(theme),
                            disabledContentColor = subColor
                        ),
                        contentPadding = PaddingValues(horizontal = 18.dp),
                        modifier = Modifier
                            .height(56.dp)
                            .testTag("connect_manual_ip_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                            contentDescription = stringResource(R.string.home_join_button)
                        )
                    }
                }
            }
        }
    }
}
