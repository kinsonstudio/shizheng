package studio.kinson.framepick

import android.app.Activity
import android.app.Application
import android.app.LocaleManager
import android.content.Context
import android.content.res.Configuration
import android.content.res.Resources
import android.os.Build
import android.os.LocaleList
import androidx.annotation.StringRes
import java.util.Locale

class FramePickApp : Application() {
    override fun onCreate() {
        super.onCreate()
        AppLanguage.refresh(this)
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        AppLanguage.refresh(this)
    }
}

/** Use the same resources for Compose, background task summaries and notifications. */
internal object AppLanguage {
    val options = linkedMapOf("" to "", "zh-Hans" to "简体中文", "zh-Hant" to "繁體中文", "en" to "English")
    @Volatile private lateinit var strings: Resources
    val locale: Locale get() = strings.configuration.locales[0]

    fun supported(language: Locale): String = when (language.language) {
        "en" -> "en"
        "zh" -> if (language.script == "Hant" || (language.script.isEmpty() &&
            language.country in setOf("HK", "TW", "MO"))) "zh-Hant" else "zh-Hans"
        else -> "zh-Hans"
    }

    fun choice(context: Context): String {
        if (Build.VERSION.SDK_INT >= 33) {
            val locales = context.getSystemService(LocaleManager::class.java).applicationLocales
            return if (locales.isEmpty) "" else supported(locales[0])
        }
        return context.getSharedPreferences("local.v1", Context.MODE_PRIVATE)
            .getString("language", "").orEmpty().takeIf { it in options }.orEmpty()
    }

    fun refresh(context: Context) {
        val app = context.applicationContext
        val tag = choice(app).ifEmpty { supported(app.resources.configuration.locales[0]) }
        val config = Configuration().apply { setLocale(Locale.forLanguageTag(tag)) }
        strings = app.createConfigurationContext(config).resources
    }

    fun select(activity: Activity, tag: String) {
        require(tag in options)
        if (Build.VERSION.SDK_INT >= 33) {
            activity.getSystemService(LocaleManager::class.java).applicationLocales =
                LocaleList.forLanguageTags(tag)
        } else {
            activity.getSharedPreferences("local.v1", Context.MODE_PRIVATE)
                .edit().putString("language", tag).apply()
            refresh(activity)
            activity.recreate()
        }
    }

    fun text(@StringRes id: Int, args: Array<out Any?>): String =
        if (args.isEmpty()) strings.getString(id) else strings.getString(id, *args)
}

internal fun tr(@StringRes id: Int, vararg args: Any?) = AppLanguage.text(id, args)
