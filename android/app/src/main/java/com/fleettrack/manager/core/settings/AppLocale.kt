package com.fleettrack.manager.core.settings

import android.content.Context
import android.content.res.Configuration
import java.util.Locale

/**
 * In-app language. Stored in plain SharedPreferences because it must be read
 * synchronously before the activity creates its views.
 */
object AppLocale {
    private const val PREFS = "app_locale"
    private const val KEY = "language"

    /** Languages the app is translated into; an empty code follows the phone. */
    val supported = listOf(
        "" to "System",
        "en" to "English",
        "hi" to "हिन्दी",
        "kn" to "ಕನ್ನಡ",
        "te" to "తెలుగు",
        "ta" to "தமிழ்",
        "mr" to "मराठी",
    )

    fun get(context: Context): String =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, "") ?: ""

    fun set(context: Context, language: String) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, language).apply()
    }

    /** Returns a context using the chosen language, or [base] when following the phone. */
    fun wrap(base: Context): Context {
        val language = get(base)
        if (language.isBlank()) return base
        val locale = Locale.forLanguageTag(language)
        Locale.setDefault(locale)
        val configuration = Configuration(base.resources.configuration)
        configuration.setLocale(locale)
        return base.createConfigurationContext(configuration)
    }
}
