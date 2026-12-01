package dev.akkhor.reader

import android.app.Activity
import android.app.LocaleManager
import android.content.Context
import android.content.res.Configuration
import android.os.Build
import android.os.LocaleList
import java.util.Locale

/**
 * The interface language: English, Bangla or Hindi (T02). Android 13 and
 * later keep it as the app's own language (the system settings show it
 * too); older versions keep it here and apply it to each activity.
 * Without a choice the phone's language decides: Bangla or Hindi when the
 * phone uses one, else English (O02).
 */
object AppLanguage {
    /** The interface languages, in the order the picker shows them. */
    val supported = listOf("en", "bn", "hi")

    private const val PREFS = "language"
    private const val KEY = "tag"

    /** The language the interface shows now, one of [supported]. */
    fun current(context: Context): String = resolve(context.resources.configuration.locales[0]?.language)

    /** Makes [tag] the interface language and shows it at once. */
    fun set(activity: Activity, tag: String) {
        require(tag in supported) { "unsupported language $tag" }
        if (tag == current(activity)) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            // The system recreates the activity in the new language.
            activity.getSystemService(LocaleManager::class.java).applicationLocales = LocaleList.forLanguageTags(tag)
        } else {
            activity.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, tag).apply()
            activity.recreate()
        }
    }

    /** Before Android 13: [base] with the chosen language applied, for attachBaseContext. */
    fun wrap(base: Context): Context {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) return base
        val tag = base.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, null) ?: return base
        val locale = Locale.forLanguageTag(tag)
        val config = Configuration(base.resources.configuration)
        config.setLocales(LocaleList(locale))
        return base.createConfigurationContext(config)
    }

    /** Bangla and Hindi use the larger Indic type ladder (F01). */
    fun isIndic(tag: String): Boolean = tag == "bn" || tag == "hi"

    private fun resolve(language: String?): String = if (language == "bn" || language == "hi") language else "en"
}
