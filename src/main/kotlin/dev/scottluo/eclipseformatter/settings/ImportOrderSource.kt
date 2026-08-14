package dev.scottluo.eclipseformatter.settings

import dev.scottluo.eclipseformatter.EclipseFormatterBundle

enum class ImportOrderSource {
    MANUAL,
    FILE,
    ;

    fun displayName(): String = when (this) {
        MANUAL -> EclipseFormatterBundle.message("settings.import.source.manual")
        FILE -> EclipseFormatterBundle.message("settings.import.source.file")
    }

    override fun toString(): String = displayName()
}
