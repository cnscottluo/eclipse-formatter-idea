package dev.scottluo.eclipseformatter.format

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import java.nio.file.Paths

class ConfigLoaderTest {
    @Test
    fun `loads prefs with more than 100 properties`() {
        val loaded = ConfigLoader.load(fixture("org.eclipse.jdt.core.prefs"), null)
        assertTrue(loaded.options.size >= 100)
        assertTrue(loaded.profiles.isEmpty())
    }

    @Test
    fun `loads xml profile names`() {
        val path = fixture("format.xml")
        val names = ConfigLoader.listProfiles(path)
        assertTrue(names.isNotEmpty())
        val loaded = ConfigLoader.load(path, names.first())
        assertTrue(loaded.options.size >= 100)
    }

    @Test
    fun `loads epf formatter keys`() {
        val loaded = ConfigLoader.load(fixture("mechanic-formatter.epf"), null)
        assertEquals("org.eclipse.jdt.core.defaultJavaFormatter", loaded.options["org.eclipse.jdt.core.javaFormatter"])
        assertTrue(loaded.options.keys.any { it.startsWith("org.eclipse.jdt.core.formatter") })
        assertTrue(loaded.options.size >= 100)
    }

    @Test
    fun `loads import order file`() {
        val order = ConfigLoader.loadImportOrderFile(fixture("eclipse.importorder"))
        assertTrue(order.isNotEmpty())
        assertTrue(order.none { it.contains("|") })
    }

    @Test
    fun `rejects missing file`() {
        assertThrows<FormatterException> {
            ConfigLoader.load("/tmp/does-not-exist-eclipse-formatter.prefs", null)
        }
    }

    @Test
    fun `unescapes stored static import groups for spotless`() {
        val groups = ConfigLoader.loadImportOrderGroups("java;javax;\\#;\\#java")
        assertEquals(listOf("java", "javax", "#", "#java"), groups)
    }

    @Test
    fun `rejects importorder entries that are not indexes`() {
        val file = kotlin.io.path.createTempFile(suffix = ".importorder")
        file.toFile().writeText("0=java\nnot-a-number=org\n")
        assertThrows<FormatterException> {
            ConfigLoader.loadImportOrderFile(file.toString())
        }
    }

    private fun fixture(name: String): String {
        val url = requireNotNull(javaClass.classLoader.getResource("fixtures/$name"))
        return Paths.get(url.toURI()).toString()
    }
}
