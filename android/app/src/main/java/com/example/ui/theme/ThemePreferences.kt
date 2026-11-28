package com.example.ui.theme

import android.content.Context
import android.net.Uri
import androidx.compose.runtime.staticCompositionLocalOf
import java.io.File
import java.io.FileOutputStream
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.json.JSONObject

data class ThemeConfig(
    val lobbyBgColor: Long = DEFAULT_BG_COLOR,
    val lobbyBgImagePath: String? = null,
    val lobbyBgDimAlpha: Float = DEFAULT_LOBBY_DIM,
    val lobbyBgVersion: Long = 0L,
    val chatBgColor: Long = DEFAULT_BG_COLOR,
    val chatBgImagePath: String? = null,
    val chatBgDimAlpha: Float = DEFAULT_CHAT_DIM,
    val chatBgVersion: Long = 0L,
    val cardAndButtonColor: Long = DEFAULT_CARD_COLOR,
    val cardAndButtonAlpha: Float = DEFAULT_CARD_ALPHA,
    val textAndAccentColor: Long = DEFAULT_TEXT_COLOR
) {
    val isDefaultMetallic: Boolean
        get() = cardAndButtonColor == DEFAULT_CARD_COLOR

    companion object {
        const val DEFAULT_BG_COLOR = 0xFF000000L
        const val DEFAULT_LOBBY_DIM = 0.35f
        const val DEFAULT_CHAT_DIM = 0.45f
        const val DEFAULT_CARD_COLOR = 0xFF1C1E21L
        const val DEFAULT_CARD_ALPHA = 1.0f
        const val DEFAULT_TEXT_COLOR = 0xFFFFFFFFL
    }
}

val LocalThemeConfig = staticCompositionLocalOf { ThemeConfig() }

class ThemePreferences(context: Context) {

    private val appContext = context.applicationContext
    private val configFile = File(appContext.filesDir, CONFIG_FILE_NAME)
    private val lobbyBgFile = File(appContext.filesDir, LOBBY_BG_FILE_NAME)
    private val chatBgFile = File(appContext.filesDir, CHAT_BG_FILE_NAME)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _config = MutableStateFlow(loadConfig())
    val config: StateFlow<ThemeConfig> = _config.asStateFlow()

    fun updateConfig(transform: (ThemeConfig) -> ThemeConfig) {
        val next = transform(_config.value).let { raw ->
            raw.copy(
                lobbyBgDimAlpha = raw.lobbyBgDimAlpha.coerceIn(0.0f, 0.85f),
                chatBgDimAlpha = raw.chatBgDimAlpha.coerceIn(0.0f, 0.85f),
                cardAndButtonAlpha = raw.cardAndButtonAlpha.coerceIn(0.15f, 1.0f)
            )
        }
        _config.value = next
        persistAsync(next)
    }

    fun setLobbyBgImageFromUri(uri: Uri) {
        scope.launch {
            if (copyImageToFile(uri, lobbyBgFile)) {
                updateConfig {
                    it.copy(
                        lobbyBgImagePath = lobbyBgFile.absolutePath,
                        lobbyBgVersion = System.currentTimeMillis()
                    )
                }
            }
        }
    }

    fun clearLobbyBgImage() {
        scope.launch {
            runCatching { lobbyBgFile.delete() }
            updateConfig { it.copy(lobbyBgImagePath = null, lobbyBgVersion = System.currentTimeMillis()) }
        }
    }

    fun setChatBgImageFromUri(uri: Uri) {
        scope.launch {
            if (copyImageToFile(uri, chatBgFile)) {
                updateConfig {
                    it.copy(
                        chatBgImagePath = chatBgFile.absolutePath,
                        chatBgVersion = System.currentTimeMillis()
                    )
                }
            }
        }
    }

    fun clearChatBgImage() {
        scope.launch {
            runCatching { chatBgFile.delete() }
            updateConfig { it.copy(chatBgImagePath = null, chatBgVersion = System.currentTimeMillis()) }
        }
    }

    fun resetToDefaults() {
        scope.launch {
            runCatching { lobbyBgFile.delete() }
            runCatching { chatBgFile.delete() }
            val defaults = ThemeConfig()
            _config.value = defaults
            persistBlocking(defaults)
        }
    }

    private fun copyImageToFile(uri: Uri, target: File): Boolean {
        return try {
            val input = appContext.contentResolver.openInputStream(uri) ?: return false
            val tmp = File(appContext.filesDir, "${target.name}.tmp")
            input.use { src ->
                FileOutputStream(tmp).use { dst ->
                    src.copyTo(dst, bufferSize = 64 * 1024)
                    dst.flush()
                }
            }
            if (target.exists()) target.delete()
            if (!tmp.renameTo(target)) {
                tmp.copyTo(target, overwrite = true)
                tmp.delete()
            }
            true
        } catch (_: Exception) {
            false
        }
    }

    private fun persistAsync(cfg: ThemeConfig) {
        scope.launch {
            persistBlocking(cfg)
        }
    }

    private fun persistBlocking(cfg: ThemeConfig) {
        try {
            val json = JSONObject().apply {
                put("lobbyBgColor", cfg.lobbyBgColor)
                put("lobbyBgImagePath", cfg.lobbyBgImagePath ?: JSONObject.NULL)
                put("lobbyBgDimAlpha", cfg.lobbyBgDimAlpha.toDouble())
                put("chatBgColor", cfg.chatBgColor)
                put("chatBgImagePath", cfg.chatBgImagePath ?: JSONObject.NULL)
                put("chatBgDimAlpha", cfg.chatBgDimAlpha.toDouble())
                put("cardAndButtonColor", cfg.cardAndButtonColor)
                put("cardAndButtonAlpha", cfg.cardAndButtonAlpha.toDouble())
                put("textAndAccentColor", cfg.textAndAccentColor)
            }
            configFile.writeText(json.toString(), Charsets.UTF_8)
        } catch (_: Exception) {
        }
    }

    private fun loadConfig(): ThemeConfig {
        if (!configFile.exists()) return ThemeConfig()
        return try {
            val obj = JSONObject(configFile.readText(Charsets.UTF_8))
            val lobbyPath = if (obj.isNull("lobbyBgImagePath")) null else obj.optString("lobbyBgImagePath").takeIf {
                it.isNotBlank() && File(it).exists()
            }
            val chatPath = if (obj.isNull("chatBgImagePath")) null else obj.optString("chatBgImagePath").takeIf {
                it.isNotBlank() && File(it).exists()
            }
            ThemeConfig(
                lobbyBgColor = obj.optLong("lobbyBgColor", ThemeConfig.DEFAULT_BG_COLOR),
                lobbyBgImagePath = lobbyPath,
                lobbyBgDimAlpha = obj.optDouble("lobbyBgDimAlpha", ThemeConfig.DEFAULT_LOBBY_DIM.toDouble())
                    .toFloat().coerceIn(0.0f, 0.85f),
                lobbyBgVersion = if (lobbyPath != null) File(lobbyPath).lastModified() else 0L,
                chatBgColor = obj.optLong("chatBgColor", ThemeConfig.DEFAULT_BG_COLOR),
                chatBgImagePath = chatPath,
                chatBgDimAlpha = obj.optDouble("chatBgDimAlpha", ThemeConfig.DEFAULT_CHAT_DIM.toDouble())
                    .toFloat().coerceIn(0.0f, 0.85f),
                chatBgVersion = if (chatPath != null) File(chatPath).lastModified() else 0L,
                cardAndButtonColor = obj.optLong("cardAndButtonColor", ThemeConfig.DEFAULT_CARD_COLOR),
                cardAndButtonAlpha = obj.optDouble("cardAndButtonAlpha", ThemeConfig.DEFAULT_CARD_ALPHA.toDouble())
                    .toFloat().coerceIn(0.15f, 1.0f),
                textAndAccentColor = obj.optLong("textAndAccentColor", ThemeConfig.DEFAULT_TEXT_COLOR)
            )
        } catch (_: Exception) {
            ThemeConfig()
        }
    }

    companion object {
        private const val CONFIG_FILE_NAME = "theme_config.json"
        private const val LOBBY_BG_FILE_NAME = "bg_lobby.jpg"
        private const val CHAT_BG_FILE_NAME = "bg_chat.jpg"
    }
}
