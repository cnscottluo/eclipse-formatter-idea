package dev.scottluo.eclipseformatter

import com.intellij.openapi.project.Project
import com.intellij.openapi.project.ProjectManager
import dev.scottluo.eclipseformatter.settings.EclipseFormatterSettings
import dev.scottluo.eclipseformatter.settings.UiLanguage
import java.text.MessageFormat
import java.util.Locale
import java.util.ResourceBundle

private const val BUNDLE = "messages.EclipseFormatterBundle"
private val NO_LOCALE_FALLBACK = ResourceBundle.Control.getNoFallbackControl(ResourceBundle.Control.FORMAT_PROPERTIES)

object EclipseFormatterBundle {
    const val PLUGIN_ID: String = "io.github.cnscottluo.eclipseformatter"
    const val NOTIFICATION_GROUP_ID: String = "eclipse.formatter"

    @JvmStatic
    fun message(key: String, vararg params: Any): String = message(currentProject(), key, *params)

    fun message(project: Project?, key: String, vararg params: Any): String {
        val pattern = bundle(project).getString(key)
        return if (params.isEmpty()) pattern else MessageFormat.format(pattern, *params)
    }

    fun locale(): Locale = localeFor(currentProject())

    private fun bundle(project: Project?): ResourceBundle {
        return ResourceBundle.getBundle(
            BUNDLE,
            localeFor(project),
            EclipseFormatterBundle::class.java.classLoader,
            NO_LOCALE_FALLBACK,
        )
    }

    private fun localeFor(project: Project?): Locale {
        val language = project
            ?.takeUnless { it.isDisposed }
            ?.let { EclipseFormatterSettings.getInstance(it).state.resolvedUiLanguage() }
            ?: UiLanguage.FOLLOW_IDE
        return when (language) {
            UiLanguage.CHINESE -> Locale.SIMPLIFIED_CHINESE
            UiLanguage.ENGLISH -> Locale.ENGLISH
            UiLanguage.FOLLOW_IDE -> when (UiLanguage.ideLanguage()) {
                UiLanguage.CHINESE -> Locale.SIMPLIFIED_CHINESE
                UiLanguage.ENGLISH, UiLanguage.FOLLOW_IDE -> Locale.ENGLISH
            }
        }
    }

    private fun currentProject(): Project? {
        return try {
            ProjectManager.getInstance().openProjects.firstOrNull { !it.isDisposed }
        } catch (_: Exception) {
            null
        }
    }
}
