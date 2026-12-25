package app.vellum.launcher.data

import android.content.Context
import android.content.SharedPreferences

class LauncherPrefs(context: Context) {
    private val prefs: SharedPreferences =
        context.getSharedPreferences("vellum_prefs", Context.MODE_PRIVATE)

    var hasSeededFavorites: Boolean
        get() = prefs.getBoolean(KEY_SEEDED, false)
        set(value) = prefs.edit().putBoolean(KEY_SEEDED, value).apply()

    var focusModeEnabled: Boolean
        get() = prefs.getBoolean(KEY_FOCUS_MODE, false)
        set(value) = prefs.edit().putBoolean(KEY_FOCUS_MODE, value).apply()

    var monochromeIcons: Boolean
        get() = prefs.getBoolean(KEY_MONO_ICONS, true)
        set(value) = prefs.edit().putBoolean(KEY_MONO_ICONS, value).apply()

    var instantMotion: Boolean
        get() = prefs.getBoolean(KEY_INSTANT_MOTION, false)
        set(value) = prefs.edit().putBoolean(KEY_INSTANT_MOTION, value).apply()

    var scrimAlpha: Int
        get() = prefs.getInt(KEY_SCRIM_ALPHA, 40)
        set(value) = prefs.edit().putInt(KEY_SCRIM_ALPHA, value.coerceIn(0, 180)).apply()

    var useVellumWallpaper: Boolean
        get() = prefs.getBoolean(KEY_VELLUM_WALLPAPER, true)
        set(value) = prefs.edit().putBoolean(KEY_VELLUM_WALLPAPER, value).apply()

    var dismissedDefaultPrompt: Boolean
        get() = prefs.getBoolean(KEY_DISMISSED_DEFAULT, false)
        set(value) = prefs.edit().putBoolean(KEY_DISMISSED_DEFAULT, value).apply()

    fun getPinnedPackages(): List<String> {
        val raw = prefs.getString(KEY_PINNED, "").orEmpty()
        if (raw.isBlank()) return emptyList()
        return raw.split('|').filter { it.isNotBlank() }
    }

    fun setPinnedPackages(packages: List<String>) {
        prefs.edit().putString(KEY_PINNED, packages.distinct().take(MAX_PINNED).joinToString("|")).apply()
    }

    fun togglePinned(packageName: String): Boolean {
        val current = getPinnedPackages().toMutableList()
        val nowPinned = if (current.remove(packageName)) {
            false
        } else {
            if (current.size >= MAX_PINNED) {
                current.removeAt(current.lastIndex)
            }
            current.add(packageName)
            true
        }
        setPinnedPackages(current)
        return nowPinned
    }

    fun getFocusHiddenPackages(): Set<String> {
        return prefs.getStringSet(KEY_FOCUS_HIDDEN, emptySet())?.toSet() ?: emptySet()
    }

    fun toggleFocusHidden(packageName: String): Boolean {
        val set = getFocusHiddenPackages().toMutableSet()
        val nowHidden = if (set.remove(packageName)) false else set.add(packageName)
        prefs.edit().putStringSet(KEY_FOCUS_HIDDEN, set).apply()
        return nowHidden
    }

    companion object {
        const val MAX_PINNED = 8
        private const val KEY_SEEDED = "seeded_favorites"
        private const val KEY_PINNED = "pinned_packages"
        private const val KEY_FOCUS_HIDDEN = "focus_hidden"
        private const val KEY_FOCUS_MODE = "focus_mode"
        private const val KEY_MONO_ICONS = "mono_icons"
        private const val KEY_INSTANT_MOTION = "instant_motion"
        private const val KEY_SCRIM_ALPHA = "scrim_alpha"
        private const val KEY_VELLUM_WALLPAPER = "vellum_wallpaper"
        private const val KEY_DISMISSED_DEFAULT = "dismissed_default_home"
    }
}
