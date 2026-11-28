package com.example.util

import android.graphics.Bitmap
import android.graphics.Color
import com.example.model.HubTarget
import com.example.model.PcDiscoveryTarget
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel

object QrCodeUtils {
    const val HUB_PREFIX = "WENDYDROP_HUB:"
    const val PC_PREFIX = "WENDYDROP_PC:"
    private val PC_PIN_REGEX = Regex("^\\d{5}$")

    fun buildHubQrContent(ip: String, port: Int = 8080, pin: String? = null): String =
        if (pin.isNullOrBlank()) "$HUB_PREFIX$ip:$port" else "$HUB_PREFIX$ip:$port:$pin"

    fun parseHubQr(rawValue: String?): HubTarget? {
        if (rawValue.isNullOrBlank()) return null
        val trimmed = rawValue.trim()
        if (!trimmed.startsWith(HUB_PREFIX, ignoreCase = true)) return null
        val body = trimmed.substring(HUB_PREFIX.length).trim()
        val parts = body.split(':')
        if (parts.isEmpty()) return null
        val ip = parts[0].trim()
        if (!NetworkUtils.isValidLanIpv4(ip)) return null
        val port = parts.getOrNull(1)?.trim()?.toIntOrNull() ?: 8080
        if (port !in 1..65535) return null
        return HubTarget(ip = ip, port = port)
    }

    fun parsePcQr(rawValue: String?): PcDiscoveryTarget? {
        if (rawValue.isNullOrBlank()) return null
        val trimmed = rawValue.trim()
        if (!trimmed.startsWith(PC_PREFIX, ignoreCase = true)) return null
        val body = trimmed.substring(PC_PREFIX.length).trim()
        val parts = body.split(':')
        if (parts.size < 3) return null
        val ip = parts[0].trim()
        val port = parts[1].trim().toIntOrNull() ?: return null
        val pin = parts[2].trim()
        if (!NetworkUtils.isValidLanIpv4(ip)) return null
        if (port !in 1..65535) return null
        if (!PC_PIN_REGEX.matches(pin)) return null
        return PcDiscoveryTarget(ip = ip, port = port, pin = pin, name = "Windows PC")
    }

    fun generateQrBitmap(content: String, sizePx: Int = 512): Bitmap? {
        return try {
            val hints = mapOf(
                EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.M,
                EncodeHintType.MARGIN to 1,
                EncodeHintType.CHARACTER_SET to "UTF-8"
            )
            val bitMatrix = QRCodeWriter().encode(
                content,
                BarcodeFormat.QR_CODE,
                sizePx,
                sizePx,
                hints
            )
            val width = bitMatrix.width
            val height = bitMatrix.height
            val pixels = IntArray(width * height)
            val darkColor = Color.BLACK
            val lightColor = Color.WHITE
            for (y in 0 until height) {
                val offset = y * width
                for (x in 0 until width) {
                    pixels[offset + x] = if (bitMatrix.get(x, y)) darkColor else lightColor
                }
            }
            Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).apply {
                setPixels(pixels, 0, width, 0, 0, width, height)
            }
        } catch (_: Exception) {
            null
        }
    }
}
