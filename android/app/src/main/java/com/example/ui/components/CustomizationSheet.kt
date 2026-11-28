package com.example.ui.components

import android.graphics.BitmapFactory
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.ui.theme.AmoledBlack
import com.example.ui.theme.AmoledBorder
import com.example.ui.theme.AmoledSurface
import com.example.ui.theme.LocalThemeConfig
import com.example.ui.theme.PureWhite
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.ThemeConfig
import java.io.File
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private val BG_COLOR_PRESETS = listOf(
    0xFF000000L,
    0xFF0B0F17L,
    0xFF121212L,
    0xFF141A24L,
    0xFF1A1424L,
    0xFF0E1F1AL,
    0xFF241215L
)

private val CARD_COLOR_PRESETS = listOf(
    0xFF1C1E21L, // Матовый металлик
    0xFF0A0A0AL, // Чёрный
    0xFF2C313AL, // Стальной
    0xFF152847L, // Синий
    0xFF271842L, // Фиолетовый
    0xFF133329L, // Изумрудный
    0xFF3B151AL, // Красный
    0xFFFFFFFFL  // Белый
)

private val TEXT_COLOR_PRESETS = listOf(
    0xFFFFFFFFL,
    0xFFD1D1D6L,
    0xFF00E5FFL,
    0xFF32D74BL,
    0xFFFFD60AL,
    0xFFFF453AL,
    0xFF000000L
)

@Composable
fun rememberDecodedBgBitmap(imagePath: String?, version: Long): ImageBitmap? {
    return produceState<ImageBitmap?>(initialValue = null, imagePath, version) {
        value = if (imagePath.isNullOrBlank()) {
            null
        } else {
            withContext(Dispatchers.IO) {
                runCatching {
                    val file = File(imagePath)
                    if (!file.exists()) return@runCatching null
                    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    BitmapFactory.decodeFile(file.absolutePath, bounds)
                    var sample = 1
                    val maxDim = 1920
                    while (bounds.outWidth / sample > maxDim || bounds.outHeight / sample > maxDim) {
                        sample *= 2
                    }
                    val opts = BitmapFactory.Options().apply { inSampleSize = sample }
                    BitmapFactory.decodeFile(file.absolutePath, opts)?.asImageBitmap()
                }.getOrNull()
            }
        }
    }.value
}

@Composable
fun ThemeBackgroundLayer(
    bgColorLong: Long,
    bgImagePath: String?,
    bgVersion: Long,
    dimAlpha: Float,
    modifier: Modifier = Modifier
) {
    val bgBitmap = rememberDecodedBgBitmap(bgImagePath, bgVersion)
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color(bgColorLong))
    ) {
        if (bgBitmap != null) {
            Image(
                bitmap = bgBitmap,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            if (dimAlpha > 0f) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = dimAlpha.coerceIn(0f, 0.85f)))
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CustomizationSheet(
    onPickLobbyImage: () -> Unit,
    onClearLobbyImage: () -> Unit,
    onLobbyBgColorChange: (Long) -> Unit,
    onLobbyDimChange: (Float) -> Unit,
    onPickChatImage: () -> Unit,
    onClearChatImage: () -> Unit,
    onChatBgColorChange: (Long) -> Unit,
    onChatDimChange: (Float) -> Unit,
    onCardColorChange: (Long) -> Unit,
    onCardAlphaChange: (Float) -> Unit,
    onTextColorChange: (Long) -> Unit,
    onResetDefaults: () -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val theme = LocalThemeConfig.current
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
                HorizontalDivider(thickness = 1.dp, color = PureWhite.copy(alpha = 0.25f))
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
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            Text(
                text = "Кастомизация",
                style = MaterialTheme.typography.titleLarge,
                color = PureWhite
            )

            // Live mini preview
            CustomizationMiniPreview(theme = theme)

            // 1. Lobby Background
            SectionCard(title = "Фон главного меню") {
                ImageActionRow(
                    hasImage = theme.lobbyBgImagePath != null,
                    onPick = onPickLobbyImage,
                    onClear = onClearLobbyImage
                )
                ColorPaletteRow(
                    colors = BG_COLOR_PRESETS,
                    selectedColor = theme.lobbyBgColor,
                    onSelect = onLobbyBgColorChange
                )
                DimSlider(
                    label = "Затемнение фото: ${(theme.lobbyBgDimAlpha * 100).roundToInt()}%",
                    value = theme.lobbyBgDimAlpha,
                    valueRange = 0f..0.85f,
                    onValueChange = onLobbyDimChange
                )
            }

            // 2. Chat Background
            SectionCard(title = "Фон чата") {
                ImageActionRow(
                    hasImage = theme.chatBgImagePath != null,
                    onPick = onPickChatImage,
                    onClear = onClearChatImage
                )
                ColorPaletteRow(
                    colors = BG_COLOR_PRESETS,
                    selectedColor = theme.chatBgColor,
                    onSelect = onChatBgColorChange
                )
                DimSlider(
                    label = "Затемнение фото: ${(theme.chatBgDimAlpha * 100).roundToInt()}%",
                    value = theme.chatBgDimAlpha,
                    valueRange = 0f..0.85f,
                    onValueChange = onChatDimChange
                )
            }

            // 3. Cards, buttons & bubbles
            SectionCard(title = "Кнопки, блоки и пузыри") {
                ColorPaletteRow(
                    colors = CARD_COLOR_PRESETS,
                    selectedColor = theme.cardAndButtonColor,
                    onSelect = onCardColorChange
                )
                DimSlider(
                    label = "Прозрачность блоков и кнопок: ${(theme.cardAndButtonAlpha * 100).roundToInt()}%",
                    value = theme.cardAndButtonAlpha,
                    valueRange = 0.15f..1.0f,
                    onValueChange = onCardAlphaChange
                )
            }

            // 4. Text & icons color
            SectionCard(title = "Цвет текста и иконок") {
                ColorPaletteRow(
                    colors = TEXT_COLOR_PRESETS,
                    selectedColor = theme.textAndAccentColor,
                    onSelect = onTextColorChange
                )
            }

            // 5. Reset button
            OutlinedButton(
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    onResetDefaults()
                },
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, PureWhite.copy(alpha = 0.4f)),
                colors = ButtonDefaults.outlinedButtonColors(
                    containerColor = AmoledBlack,
                    contentColor = PureWhite
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.RestartAlt,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text("Сбросить по умолчанию", style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

@Composable
private fun CustomizationMiniPreview(theme: ThemeConfig) {
    val textColor = Color(theme.textAndAccentColor)
    val cardModifier = if (theme.isDefaultMetallic) {
        Modifier.background(
            Brush.verticalGradient(
                colors = listOf(
                    Color(0xFF232528).copy(alpha = theme.cardAndButtonAlpha),
                    Color(0xFF16181A).copy(alpha = theme.cardAndButtonAlpha)
                )
            )
        )
    } else {
        Modifier.background(Color(theme.cardAndButtonColor).copy(alpha = theme.cardAndButtonAlpha))
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(104.dp)
            .clip(RoundedCornerShape(16.dp))
            .border(1.dp, AmoledBorder, RoundedCornerShape(16.dp))
    ) {
        ThemeBackgroundLayer(
            bgColorLong = theme.lobbyBgColor,
            bgImagePath = theme.lobbyBgImagePath,
            bgVersion = theme.lobbyBgVersion,
            dimAlpha = theme.lobbyBgDimAlpha
        )
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = Color.Transparent,
                border = BorderStroke(1.dp, Color(0xFF3A3D42)),
                modifier = Modifier.weight(1f)
            ) {
                Column(
                    modifier = cardModifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Text(
                        text = "WendyDrop",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = textColor
                    )
                    Text(
                        text = "Предпросмотр стиля",
                        style = MaterialTheme.typography.labelSmall,
                        color = textColor.copy(alpha = 0.78f)
                    )
                }
            }
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = Color.Transparent,
                border = BorderStroke(1.dp, Color(0xFF3A3D42))
            ) {
                Box(
                    modifier = cardModifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "73914",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = textColor
                    )
                }
            }
        }
    }
}

@Composable
private fun SectionCard(
    title: String,
    content: @Composable () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = AmoledBlack,
        border = BorderStroke(1.dp, AmoledBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = PureWhite
            )
            content()
        }
    }
}

@Composable
private fun ImageActionRow(
    hasImage: Boolean,
    onPick: () -> Unit,
    onClear: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        OutlinedButton(
            onClick = onPick,
            shape = RoundedCornerShape(12.dp),
            border = BorderStroke(1.dp, PureWhite.copy(alpha = 0.35f)),
            colors = ButtonDefaults.outlinedButtonColors(
                containerColor = AmoledSurface,
                contentColor = PureWhite
            ),
            modifier = Modifier.weight(1f)
        ) {
            Icon(imageVector = Icons.Rounded.Image, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text("Выбрать фото", style = MaterialTheme.typography.labelMedium)
        }
        if (hasImage) {
            OutlinedButton(
                onClick = onClear,
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, Color(0xFF3A3D42)),
                colors = ButtonDefaults.outlinedButtonColors(
                    containerColor = AmoledSurface,
                    contentColor = PureWhite
                )
            ) {
                Icon(imageVector = Icons.Rounded.Close, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text("Убрать фото", style = MaterialTheme.typography.labelMedium)
            }
        }
    }
}

@Composable
private fun ColorPaletteRow(
    colors: List<Long>,
    selectedColor: Long,
    onSelect: (Long) -> Unit
) {
    val haptic = LocalHapticFeedback.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        colors.forEach { colorVal ->
            val selected = colorVal == selectedColor
            val swatch = Color(colorVal)
            val isLight = colorVal == 0xFFFFFFFFL || colorVal == 0xFFD1D1D6L || colorVal == 0xFFFFD60AL
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(swatch)
                    .border(
                        width = if (selected) 2.5.dp else 1.dp,
                        color = if (selected) PureWhite else Color(0xFF3A3D42),
                        shape = CircleShape
                    )
                    .clickable {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onSelect(colorVal)
                    },
                contentAlignment = Alignment.Center
            ) {
                if (selected) {
                    Icon(
                        imageVector = Icons.Rounded.Check,
                        contentDescription = null,
                        tint = if (isLight) Color.Black else PureWhite,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun DimSlider(
    label: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = TextSecondary
        )
        Slider(
            value = value,
            onValueChange = onValueChange,
            valueRange = valueRange,
            colors = SliderDefaults.colors(
                thumbColor = PureWhite,
                activeTrackColor = PureWhite,
                inactiveTrackColor = Color(0xFF2C2C2E)
            )
        )
    }
}
