package dev.levyvix.anitupi.domain

import dev.levyvix.anitupi.data.model.AppSettings

/** Pure player/settings rules shared by ViewModels, screens and settings defaults. */
object SettingsRules {
    const val MIN_SPEED = 1f
    const val MAX_SPEED = 2.5f
    const val DEFAULT_PLAYBACK_SPEED = 1f
    const val POSITION_SAVE_INTERVAL_MS = 2_000L
    val SPEED_OPTIONS = listOf(1f, 1.25f, 1.5f, 1.75f, 2f, 2.25f, 2.5f)

    const val ORIENTATION_AUTO = "auto"
    const val ORIENTATION_PORTRAIT = "portrait"
    const val ORIENTATION_LANDSCAPE = "landscape"
    const val DEFAULT_ORIENTATION = ORIENTATION_LANDSCAPE
    val ORIENTATION_OPTIONS = listOf(ORIENTATION_AUTO, ORIENTATION_PORTRAIT, ORIENTATION_LANDSCAPE)

    fun clampSpeed(speed: Float): Float = speed.coerceIn(MIN_SPEED, MAX_SPEED)

    fun isValidOrientation(orientation: String): Boolean = orientation in ORIENTATION_OPTIONS

    fun isPluginEnabled(
        settings: AppSettings,
        name: String,
    ): Boolean {
        val enabled = settings.enabledPlugins ?: return true
        return name in enabled
    }

    fun togglePlugin(
        current: List<String>?,
        name: String,
        enabled: Boolean,
        allPlugins: List<String>,
    ): List<String> {
        val base = current ?: allPlugins
        val next = if (enabled) base + name else base - name
        return next.distinct()
    }
}
