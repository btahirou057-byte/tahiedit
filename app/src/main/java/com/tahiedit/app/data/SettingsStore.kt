package com.tahiedit.app.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

enum class ThemeMode(val label: String) { SYSTEM("Système"), LIGHT("Clair"), DARK("Sombre") }

class SettingsStore(context: Context) {
    private val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    private val _theme = MutableStateFlow(
        runCatching { ThemeMode.valueOf(prefs.getString("theme", ThemeMode.DARK.name)!!) }.getOrDefault(ThemeMode.DARK)
    )
    val theme: StateFlow<ThemeMode> = _theme

    fun setTheme(mode: ThemeMode) {
        prefs.edit().putString("theme", mode.name).apply()
        _theme.value = mode
    }

    var subtitleLanguage: String
        get() = prefs.getString("stt_lang", "fr") ?: "fr"
        set(v) = prefs.edit().putString("stt_lang", v).apply()

    var skippedAccount: Boolean
        get() = prefs.getBoolean("skipped_account", false)
        set(v) = prefs.edit().putBoolean("skipped_account", v).apply()
}
