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
 * too); older versions keep it here and apply it to the application, to
 * each activity and to `Locale.getDefault()`, so workers, notifications,
 * numbers and dates follow it too. A choice stored before an upgrade to
 * Android 13 moves into the system once ([migrate]).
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
            applyToApplication(activity.applicationContext, tag)
            activity.recreate()
        }
    }

    /**
     * Before Android 13: [base] with the chosen language applied, for
     * attachBaseContext of the application and of each activity. Also
     * sets `Locale.getDefault()`.
     */
    fun wrap(base: Context): Context {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) return base
        val tag = stored(base) ?: return base
        val locale = Locale.forLanguageTag(tag)
        Locale.setDefault(locale)
        val config = Configuration(base.resources.configuration)
        config.setLocales(LocaleList(locale))
        return base.createConfigurationContext(config)
    }

    /**
     * On Android 13 and later, a choice stored by an older Android (before
     * an upgrade) becomes the system's per-app language once, unless the
     * user already chose one there. Call from Application.onCreate.
     */
    fun migrate(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        val tag = stored(context) ?: return
        val manager = context.getSystemService(LocaleManager::class.java)
        if (manager.applicationLocales.isEmpty && tag in supported) {
            manager.applicationLocales = LocaleList.forLanguageTags(tag)
        }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().remove(KEY).apply()
    }

    private fun stored(context: Context): String? =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, null)

    /** Before Android 13: the running application's resources and default locale follow [tag] at once. */
    @Suppress("DEPRECATION")
    private fun applyToApplication(app: Context, tag: String) {
        val locale = Locale.forLanguageTag(tag)
        Locale.setDefault(locale)
        val res = app.resources
        val config = Configuration(res.configuration)
        config.setLocales(LocaleList(locale))
        res.updateConfiguration(config, res.displayMetrics)
    }

    /** Bangla and Hindi use the larger Indic type ladder (F01). */
    fun isIndic(tag: String): Boolean = tag == "bn" || tag == "hi"

    private fun resolve(language: String?): String = if (language == "bn" || language == "hi") language else "en"
}
