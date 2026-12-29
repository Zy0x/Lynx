package com.noir.lynx.core.locale

import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.os.Build
import android.os.LocaleList
import android.service.quicksettings.TileService
import android.content.ComponentName
import java.util.Locale
import androidx.annotation.StringRes

/** Stores the Companion-only language override and applies it to Activity/Service resources. */
object AppLocale {
    private const val PREFS = "lynx_app_preferences"
    private const val KEY_OVERRIDE = "language_override"
    private const val HUD_PREFS = "lynx_hud_prefs"
    private const val KEY_HUD_OVERRIDE = "hud_language_override"
    const val ACTION_LOCALE_CHANGED = "com.noir.lynx.ACTION_LOCALE_CHANGED"
    const val EXTRA_LANGUAGE_OVERRIDE = "extra_language_override"
    const val SYSTEM = "system"
    const val INDONESIAN = "id"
    const val ENGLISH = "en"

    private fun normalize(tag: String?): String =
        tag?.takeIf { it == INDONESIAN || it == ENGLISH } ?: SYSTEM

    fun selected(context: Context): String = context
        .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        .getString(KEY_OVERRIDE, SYSTEM)
        ?.takeIf { it == INDONESIAN || it == ENGLISH }
        ?: SYSTEM

    fun setSelected(context: Context, languageTag: String) {
        val normalized = normalize(languageTag)
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_OVERRIDE, normalized)
            .commit()
    }

    /**
     * Propagates language changes to other processes (:hud), active services,
     * notification channels, and Quick Settings tiles.
     */
    fun notifyLocaleChanged(context: Context, languageTag: String) {
        val normalized = normalize(languageTag)
        setSelected(context, normalized)
        runCatching {
            context.getSharedPreferences(HUD_PREFS, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_HUD_OVERRIDE, normalized)
                .apply()
        }
        runCatching {
            context.sendBroadcast(
                Intent(ACTION_LOCALE_CHANGED)
                    .setPackage(context.packageName)
                    .putExtra(EXTRA_LANGUAGE_OVERRIDE, normalized)
            )
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            listOf(
                "com.noir.lynx.service.LynxProfileTileService",
                "com.noir.lynx.service.LynxHudTileService"
            ).forEach { className ->
                runCatching {
                    TileService.requestListeningState(
                        context.applicationContext,
                        ComponentName(context.packageName, className)
                    )
                }
            }
        }
    }

    fun isEnglish(context: Context): Boolean {
        val loc = wrap(context).resources.configuration.locales[0] ?: Locale.getDefault()
        return loc.language.equals("en", ignoreCase = true)
    }

    fun getString(context: Context, @StringRes resourceId: Int, vararg formatArgs: Any): String {
        val resources = wrap(context).resources
        return formatLocalizedString(
            resources.getString(resourceId),
            resources.configuration.locales[0] ?: Locale.getDefault(),
            *formatArgs
        )
    }

    fun profileBadgeLabel(context: Context, profile: String): String {
        val normalized = profile.trim().lowercase(Locale.ROOT)
        val sourceIdLabel = when (normalized) {
            "powersave", "battery", "hemat" -> "Hemat"
            "balance", "balanced", "seimbang" -> "Seimbang"
            "performance", "gaming", "performa" -> "Performa"
            "extreme", "ekstrem" -> "Ekstrem"
            "auto", "ai", "otomatis" -> "Otomatis"
            "dormant", "standby", "siaga" -> "Siaga"
            else -> return profile.uppercase(Locale.ROOT)
        }
        val locale = wrap(context).resources.configuration.locales[0] ?: Locale.getDefault()
        return localizeUiText(context, sourceIdLabel).uppercase(locale)
    }

    fun wrap(context: Context): Context {
        val languageTag = selected(context)
        if (languageTag == SYSTEM) {
            val systemLocale = context.resources.configuration.locales[0]
                ?: LocaleList.getDefault().get(0)
                ?: Locale.forLanguageTag("id")
            Locale.setDefault(systemLocale)
            return context
        }

        val locale = Locale.forLanguageTag(languageTag)
        Locale.setDefault(locale)
        val configuration = Configuration(context.resources.configuration).apply {
            setLocale(locale)
            setLocales(LocaleList(locale))
            setLayoutDirection(locale)
        }
        return context.createConfigurationContext(configuration)
    }
}
