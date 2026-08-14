package dev.scottluo.eclipseformatter.settings

import com.intellij.DynamicBundle
import java.util.Locale

enum class UiLanguage {
    FOLLOW_IDE,
    CHINESE,
    ENGLISH,
    ;

    fun displayName(uiLanguage: UiLanguage): String = when (this) {
        FOLLOW_IDE -> if (uiLanguage.usesChinese()) "自动" else "Auto"
        CHINESE -> "中文"
        ENGLISH -> "English"
    }

    override fun toString(): String = displayName(FOLLOW_IDE)

    private fun usesChinese(): Boolean = when (this) {
        CHINESE -> true
        ENGLISH -> false
        FOLLOW_IDE -> ideLanguage() == CHINESE
    }

    companion object {
        fun ideLanguage(): UiLanguage = ideLanguage(DynamicBundle.getLocale())

        internal fun ideLanguage(locale: Locale): UiLanguage =
            if (locale.language == "zh") CHINESE else ENGLISH
    }
}
