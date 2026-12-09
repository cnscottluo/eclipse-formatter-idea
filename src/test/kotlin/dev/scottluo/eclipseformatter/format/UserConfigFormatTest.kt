package dev.scottluo.eclipseformatter.format

import dev.scottluo.eclipseformatter.EclipseFormatterBundle
import dev.scottluo.eclipseformatter.eclipse.IsolatedEclipseRuntime
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths

class UserConfigFormatTest {
    @Test
    fun `resolves the default formatter extension from eclipse prefs`() {
        val options = ConfigLoader.load(fixture("org.eclipse.jdt.core.prefs"), null).options
        val formatterId = options.getValue("org.eclipse.jdt.core.javaFormatter")
        val home = Path.of(requireNotNull(System.getProperty("eclipse.jdt.home")))
        val runtime = IsolatedEclipseRuntime.fromHome(home)

        val platform = runtime.classLoader.loadClass("org.eclipse.core.runtime.Platform")
        val registry = platform.getMethod("getExtensionRegistry").invoke(null)
        val registryType = runtime.classLoader.loadClass("org.eclipse.core.runtime.IExtensionRegistry")
        val elements = registryType.getMethod("getConfigurationElementsFor", String::class.java)
            .invoke(registry, "org.eclipse.jdt.core.javaFormatter") as Array<*>
        val elementType = runtime.classLoader.loadClass("org.eclipse.core.runtime.IConfigurationElement")
        val getAttribute = elementType.getMethod("getAttribute", String::class.java)
        assertEquals("org.eclipse.jdt.core.defaultJavaFormatter", formatterId)
        assertTrue(elements.any { getAttribute.invoke(it, "id") == formatterId })

        val source = "class Sample{int x;}"
        val formatted = runtime.createFormatter(options).format(source, 0, source.length, "\n", "1.6")
        assertTrue(formatted.startsWith("class Sample\n{\n\tint x;"), formatted)
    }

    @ParameterizedTest
    @CsvSource("'', error.formatter.id.blank", "example.missing.formatter, error.formatter.id.unavailable")
    fun `rejects unavailable formatter ids`(formatterId: String, messageKey: String) {
        val options = mapOf("org.eclipse.jdt.core.javaFormatter" to formatterId)
        val error = assertThrows<FormatterException> { IsolatedEclipseRuntime.getInstance().createFormatter(options) }
        assertEquals(EclipseFormatterBundle.message(messageKey, formatterId), error.message)
    }

    @Test
    fun `formats java with an eclipse xml profile`() {
        val xml = fixture("format.xml")
        val home = requireNotNull(System.getProperty("eclipse.jdt.home"))
        require(Files.isDirectory(Path.of(home)))

        val loaded = ConfigLoader.load(xml, "kuk")
        val options = LinkedHashMap(loaded.options)
        options["org.eclipse.jdt.core.compiler.source"] = "21"
        options["org.eclipse.jdt.core.compiler.codegen.targetPlatform"] = "21"
        options["org.eclipse.jdt.core.compiler.compliance"] = "21"

        val source = """
            import cn.demo.A;
            import java.util.List;
            import com.example.B;
            public class Sample{int x;void m(List<String> items){if(x>0){x++;}}}
        """.trimIndent()

        val runtime = IsolatedEclipseRuntime.fromHome(Path.of(home))
        val formatted = runtime.createFormatter(options).format(source, 0, source.length, "\n", "21")
        assertFalse(formatted.contains("public class Sample{"))
        assertTrue(formatted.contains("public class Sample {"))
        assertTrue(Regex("""\n\s+int x;""").containsMatchIn(formatted))
    }

    @Test
    fun `loads eclipse import order fixture`() {
        val order = ConfigLoader.loadImportOrderFile(fixture("eclipse.importorder"))
        assertTrue(order.contains("java"))
        assertTrue(order.contains("javax"))
        assertTrue(order.contains("com.google"))
    }

    private fun fixture(name: String): String {
        val url = requireNotNull(javaClass.classLoader.getResource("fixtures/$name"))
        return Paths.get(url.toURI()).toString()
    }
}
