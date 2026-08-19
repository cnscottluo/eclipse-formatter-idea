package dev.scottluo.eclipseformatter.settings

import org.jdom.Element
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import java.util.Locale

class EclipseFormatterSettingsTest {
    @Test
    fun `formatter is disabled by default for an unconfigured project`() {
        val settings = EclipseFormatterSettings()

        assertEquals(false, settings.state.formatterEnabled)

        settings.loadState(Element("settings"))

        assertEquals(false, settings.state.formatterEnabled)
    }

    @Test
    fun `automatic language label follows effective IDE language`() {
        assertEquals(UiLanguage.CHINESE, UiLanguage.ideLanguage(Locale.SIMPLIFIED_CHINESE))
        assertEquals(UiLanguage.ENGLISH, UiLanguage.ideLanguage(Locale.ENGLISH))
    }

    @Test
    fun `automatic language label follows selected interface language`() {
        assertEquals("自动", UiLanguage.FOLLOW_IDE.displayName(UiLanguage.CHINESE))
        assertEquals("Auto", UiLanguage.FOLLOW_IDE.displayName(UiLanguage.ENGLISH))
    }

    @Test
    fun `writes enum values in lowercase`() {
        val settings = EclipseFormatterSettings()
        settings.state.setUiLanguage(UiLanguage.FOLLOW_IDE)
        settings.state.setConfigType(ConfigType.JAVA_CONVENTIONS)
        settings.state.setImportOrderSource(ImportOrderSource.FILE)
        settings.state.formatOnSaveEnabled = true

        val written = optionMap(settings.getState())

        assertEquals("follow_ide", written["uiLanguage"])
        assertEquals("java_conventions", written["formatterConfigType"])
        assertEquals("file", written["importOrderType"])
        assertEquals("true", written["formatOnSaveEnabled"])
    }

    @Test
    fun `reads allowed lowercase enum values`() {
        val loaded = Element("settings")
        loaded.addContent(option("uiLanguage", "chinese"))
        loaded.addContent(option("formatterConfigType", "eclipse"))
        loaded.addContent(option("importOrderType", "file"))
        loaded.addContent(option("formatOnSaveEnabled", "true"))

        val settings = EclipseFormatterSettings()
        settings.loadState(loaded)

        assertEquals(UiLanguage.CHINESE, settings.state.resolvedUiLanguage())
        assertEquals(ConfigType.ECLIPSE, settings.state.resolvedConfigType())
        assertEquals(ImportOrderSource.FILE, settings.state.resolvedImportOrderSource())
        assertEquals(true, settings.state.formatOnSaveEnabled)
    }

    @Test
    fun `falls back to defaults when enum values are not allowed`() {
        val loaded = Element("settings")
        loaded.addContent(option("uiLanguage", "FOLLOW_IDE"))
        loaded.addContent(option("formatterConfigType", "unknown"))
        loaded.addContent(option("importOrderType", ""))

        val settings = EclipseFormatterSettings()
        settings.loadState(loaded)

        assertEquals(UiLanguage.FOLLOW_IDE, settings.state.resolvedUiLanguage())
        assertEquals(ConfigType.CUSTOM, settings.state.resolvedConfigType())
        assertEquals(ImportOrderSource.MANUAL, settings.state.resolvedImportOrderSource())
        assertEquals(false, settings.state.formatOnSaveEnabled)

        val rewritten = optionMap(settings.getState())
        assertEquals("follow_ide", rewritten["uiLanguage"])
        assertEquals("custom", rewritten["formatterConfigType"])
        assertEquals("manual", rewritten["importOrderType"])
    }

    @Test
    fun `snapshot is independent from later state changes`() {
        val state = EclipseFormatterState().apply {
            formatOnSaveEnabled = true
            formatterConfigPath = "/tmp/eclipse.xml"
        }

        val snapshot = state.snapshot()
        state.formatOnSaveEnabled = false
        state.formatterConfigPath = ""

        assertEquals(true, snapshot.formatOnSaveEnabled)
        assertEquals("/tmp/eclipse.xml", snapshot.formatterConfigPath)
    }

    private fun optionMap(root: Element): Map<String, String> {
        return root.getChildren("option").associate { option ->
            option.getAttributeValue("name") to option.getAttributeValue("value")
        }
    }

    private fun option(name: String, value: String): Element {
        val option = Element("option")
        option.setAttribute("name", name)
        option.setAttribute("value", value)
        return option
    }
}
