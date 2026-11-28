package com.example.ui.components

import android.graphics.Bitmap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Computer
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Smartphone
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRowDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.model.ConnectedPcInfo
import com.example.network.WendyHubEngine
import com.example.ui.theme.AmoledBlack
import com.example.ui.theme.AmoledBorderStrong
import com.example.ui.theme.AmoledSurface
import com.example.ui.theme.AmoledSurfaceElevated
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.PureWhite
import com.example.ui.theme.TextSecondary

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ConnectDeviceSheet(
    selectedTabIndex: Int,
    onSelectTab: (Int) -> Unit,
    pcPinInput: String,
    onPcPinChange: (String) -> Unit,
    isSearchingPc: Boolean,
    connectedPcs: List<ConnectedPcInfo>,
    onScanPcQrClick: () -> Unit,
    onConnectPcPinClick: () -> Unit,
    localHubIp: String?,
    hubQrBitmap: Bitmap?,
    onRefreshHubIp: () -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val haptic = LocalHapticFeedback.current

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
        containerColor = AmoledSurface,
        contentColor = PureWhite,
        scrimColor = Color.Black.copy(alpha = 0.72f),
        dragHandle = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                HorizontalDivider(
                    thickness = 1.dp,
                    color = PureWhite.copy(alpha = 0.25f)
                )
                Spacer(modifier = Modifier.height(10.dp))
                Box(
                    modifier = Modifier
                        .width(40.dp)
                        .height(4.dp)
                        .background(PureWhite.copy(alpha = 0.45f), RoundedCornerShape(2.dp))
                )
                Spacer(modifier = Modifier.height(10.dp))
            }
        }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Text(
                text = stringResource(R.string.sheet_title),
                style = MaterialTheme.typography.titleLarge,
                color = PureWhite
            )

            PrimaryTabRow(
                selectedTabIndex = selectedTabIndex,
                containerColor = AmoledBlack,
                contentColor = PureWhite,
                indicator = {
                    TabRowDefaults.PrimaryIndicator(
                        modifier = Modifier.tabIndicatorOffset(selectedTabIndex, matchContentSize = false),
                        color = PureWhite
                    )
                },
                divider = { HorizontalDivider(color = AmoledBorderStrong) }
            ) {
                Tab(
                    selected = selectedTabIndex == 0,
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onSelectTab(0)
                    },
                    selectedContentColor = PureWhite,
                    unselectedContentColor = TextSecondary,
                    text = { Text(stringResource(R.string.sheet_tab_pc)) },
                    icon = {
                        Icon(
                            imageVector = Icons.Rounded.Computer,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                    },
                    modifier = Modifier.testTag("sheet_tab_pc")
                )
                Tab(
                    selected = selectedTabIndex == 1,
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onSelectTab(1)
                    },
                    selectedContentColor = PureWhite,
                    unselectedContentColor = TextSecondary,
                    text = { Text(stringResource(R.string.sheet_tab_phone)) },
                    icon = {
                        Icon(
                            imageVector = Icons.Rounded.Smartphone,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                    },
                    modifier = Modifier.testTag("sheet_tab_phone")
                )
            }

            if (selectedTabIndex == 0) {
                ConnectPcTabContent(
                    pcPinInput = pcPinInput,
                    onPcPinChange = onPcPinChange,
                    isSearchingPc = isSearchingPc,
                    connectedPcs = connectedPcs,
                    onScanPcQrClick = onScanPcQrClick,
                    onConnectPcPinClick = onConnectPcPinClick
                )
            } else {
                ConnectPhoneTabContent(
                    localHubIp = localHubIp,
                    hubQrBitmap = hubQrBitmap,
                    onRefreshHubIp = onRefreshHubIp
                )
            }
        }
    }
}

@Composable
private fun ConnectPcTabContent(
    pcPinInput: String,
    onPcPinChange: (String) -> Unit,
    isSearchingPc: Boolean,
    connectedPcs: List<ConnectedPcInfo>,
    onScanPcQrClick: () -> Unit,
    onConnectPcPinClick: () -> Unit
) {
    val haptic = LocalHapticFeedback.current

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text(
            text = stringResource(R.string.sheet_pc_desc),
            style = MaterialTheme.typography.bodyMedium,
            color = TextSecondary
        )

        OutlinedButton(
            onClick = {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onScanPcQrClick()
            },
            shape = RoundedCornerShape(14.dp),
            border = BorderStroke(1.dp, PureWhite.copy(alpha = 0.6f)),
            colors = ButtonDefaults.outlinedButtonColors(
                containerColor = AmoledBlack,
                contentColor = PureWhite
            ),
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp)
                .testTag("scan_pc_qr_button")
        ) {
            Icon(
                imageVector = Icons.Rounded.QrCodeScanner,
                contentDescription = null,
                tint = PureWhite,
                modifier = Modifier.size(20.dp)
            )
            Spacer(modifier = Modifier.width(10.dp))
            Text(
                text = stringResource(R.string.sheet_pc_scan_qr_button),
                style = MaterialTheme.typography.labelLarge,
                color = PureWhite
            )
        }

        if (isSearchingPc) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = AmoledSurfaceElevated,
                border = BorderStroke(1.dp, PureWhite.copy(alpha = 0.4f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(20.dp),
                        strokeWidth = 2.5.dp,
                        color = PureWhite
                    )
                    Text(
                        text = stringResource(R.string.sheet_pc_searching, pcPinInput),
                        style = MaterialTheme.typography.bodyMedium,
                        color = PureWhite
                    )
                }
            }
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = pcPinInput,
                    onValueChange = onPcPinChange,
                    singleLine = true,
                    label = { Text(stringResource(R.string.sheet_pc_pin_label)) },
                    placeholder = {
                        Text(
                            text = stringResource(R.string.sheet_pc_pin_placeholder),
                            fontFamily = JetBrainsMonoFontFamily
                        )
                    },
                    textStyle = MaterialTheme.typography.titleLarge.copy(
                        fontFamily = JetBrainsMonoFontFamily,
                        letterSpacing = 5.sp,
                        textAlign = TextAlign.Center,
                        color = PureWhite
                    ),
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Number,
                        imeAction = ImeAction.Done
                    ),
                    keyboardActions = KeyboardActions(
                        onDone = {
                            if (pcPinInput.length == 5) {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onConnectPcPinClick()
                            }
                        }
                    ),
                    shape = RoundedCornerShape(14.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = PureWhite,
                        unfocusedBorderColor = AmoledBorderStrong,
                        focusedLabelColor = PureWhite,
                        unfocusedLabelColor = TextSecondary,
                        cursorColor = PureWhite,
                        focusedContainerColor = AmoledBlack,
                        unfocusedContainerColor = AmoledBlack
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("pc_pin_input")
                )

                OutlinedButton(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onConnectPcPinClick()
                    },
                    enabled = pcPinInput.length == 5,
                    shape = RoundedCornerShape(14.dp),
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = AmoledBlack,
                        contentColor = PureWhite,
                        disabledContentColor = TextSecondary
                    ),
                    border = BorderStroke(
                        1.dp,
                        if (pcPinInput.length == 5) PureWhite else AmoledBorderStrong
                    ),
                    modifier = Modifier
                        .height(56.dp)
                        .testTag("connect_pc_pin_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                        contentDescription = stringResource(R.string.sheet_pc_connect_pin_button)
                    )
                }
            }
        }

        if (connectedPcs.isNotEmpty()) {
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = stringResource(R.string.sheet_pc_connected_list_title),
                style = MaterialTheme.typography.labelMedium,
                color = PureWhite
            )
            connectedPcs.forEach { pc ->
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = AmoledSurfaceElevated,
                    border = BorderStroke(1.dp, AmoledBorderStrong),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Computer,
                            contentDescription = null,
                            tint = PureWhite,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = "${pc.name} · ${pc.ip}:${pc.port}",
                            style = MaterialTheme.typography.labelMedium,
                            color = PureWhite
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ConnectPhoneTabContent(
    localHubIp: String?,
    hubQrBitmap: Bitmap?,
    onRefreshHubIp: () -> Unit
) {
    val haptic = LocalHapticFeedback.current

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text(
            text = stringResource(R.string.sheet_phone_desc),
            style = MaterialTheme.typography.bodyMedium,
            color = TextSecondary,
            textAlign = TextAlign.Center
        )

        Surface(
            shape = RoundedCornerShape(20.dp),
            color = Color.White,
            modifier = Modifier
                .size(220.dp)
                .testTag("hub_qr_code")
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(14.dp),
                contentAlignment = Alignment.Center
            ) {
                val qrImage = remember(hubQrBitmap) { hubQrBitmap?.asImageBitmap() }
                if (qrImage != null) {
                    Image(
                        bitmap = qrImage,
                        contentDescription = stringResource(R.string.sheet_phone_qr_cd),
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Text(
                        text = stringResource(R.string.sheet_phone_ip_unavailable),
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color.DarkGray,
                        textAlign = TextAlign.Center
                    )
                }
            }
        }

        Surface(
            shape = RoundedCornerShape(14.dp),
            color = AmoledBlack,
            border = BorderStroke(1.dp, AmoledBorderStrong),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.sheet_phone_ip_label),
                        style = MaterialTheme.typography.labelSmall,
                        color = TextSecondary
                    )
                    Text(
                        text = if (localHubIp != null) {
                            "$localHubIp:${WendyHubEngine.HUB_PORT}"
                        } else {
                            stringResource(R.string.sheet_phone_ip_unavailable)
                        },
                        fontFamily = JetBrainsMonoFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 18.sp,
                        color = PureWhite,
                        modifier = Modifier.testTag("hub_local_ip_text")
                    )
                }
                IconButton(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onRefreshHubIp()
                    },
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("refresh_hub_ip_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = stringResource(R.string.sheet_phone_refresh_ip_cd),
                        tint = PureWhite
                    )
                }
            }
        }
    }
}
