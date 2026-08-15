package dev.scottluo.eclipseformatter.settings

import com.intellij.openapi.project.ProjectManager
import com.intellij.testFramework.junit5.RunInEdt
import com.intellij.testFramework.junit5.TestApplication
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.awt.Component
import java.awt.Container
import javax.swing.AbstractButton
import javax.swing.JComboBox
import javax.swing.JEditorPane
import javax.swing.JLabel

@TestApplication
@RunInEdt(allMethods = true)
class EclipseFormatterConfigurableTest {
    @Test
    fun `language changes only after apply and rebuilds the settings page`() {
        val project = ProjectManager.getInstance().defaultProject
        val settings = EclipseFormatterSettings.getInstance(project)
        val originalLanguage = settings.state.resolvedUiLanguage()
        val configurable = EclipseFormatterConfigurable(project)

        try {
            settings.state.setUiLanguage(UiLanguage.ENGLISH)
            val component = configurable.createComponent()
            configurable.reset()
            assertTrue(component.containsText("Interface language"))
            assertTrue(component.containsText("Format Java files on save"))

            component.languageComboBox().selectedItem = UiLanguage.CHINESE
            assertTrue(configurable.isModified())
            assertFalse(component.containsText("界面语言"))

            configurable.apply()
            assertEquals(UiLanguage.CHINESE, settings.state.resolvedUiLanguage())
            assertTrue(component.containsText("界面语言"))
            assertTrue(component.containsText("保存时格式化 Java 文件"))
        } finally {
            configurable.disposeUIResources()
            settings.state.setUiLanguage(originalLanguage)
        }
    }
}

private fun Component.languageComboBox(): JComboBox<*> {
    return descendants()
        .filterIsInstance<JComboBox<*>>()
        .first { comboBox ->
            (0 until comboBox.itemCount).all { index -> comboBox.getItemAt(index) is UiLanguage }
        }
}

private fun Component.containsText(expected: String): Boolean {
    return descendants().any { component ->
        when (component) {
            is AbstractButton -> component.text == expected
            is JEditorPane -> component.text.contains(expected)
            is JLabel -> component.text == expected
            else -> false
        }
    }
}

private fun Component.descendants(): Sequence<Component> = sequence {
    yield(this@descendants)
    if (this@descendants is Container) {
        for (child in components) {
            yieldAll(child.descendants())
        }
    }
}
