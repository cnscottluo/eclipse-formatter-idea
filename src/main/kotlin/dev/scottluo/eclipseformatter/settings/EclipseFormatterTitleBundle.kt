package dev.scottluo.eclipseformatter.settings

import dev.scottluo.eclipseformatter.EclipseFormatterBundle
import java.util.Collections
import java.util.Enumeration
import java.util.ResourceBundle

private const val DISPLAY_NAME_KEY = "settings.display.name"

class EclipseFormatterTitleBundle : ResourceBundle() {
    override fun handleGetObject(key: String): Any? {
        return if (key == DISPLAY_NAME_KEY) EclipseFormatterBundle.message(key) else null
    }

    override fun getKeys(): Enumeration<String> = Collections.enumeration(listOf(DISPLAY_NAME_KEY))
}
