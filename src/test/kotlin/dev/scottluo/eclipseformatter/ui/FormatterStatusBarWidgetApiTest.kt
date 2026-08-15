package dev.scottluo.eclipseformatter.ui

import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class FormatterStatusBarWidgetApiTest {
    @Test
    fun `uses only the current presentation API`() {
        val presentationMethods = FormatterStatusBarWidget::class.java.declaredMethods
            .filter { it.name == "getPresentation" }

        assertTrue(presentationMethods.any { it.parameterCount == 0 })
        assertFalse(presentationMethods.any { it.parameterCount != 0 })
    }
}
