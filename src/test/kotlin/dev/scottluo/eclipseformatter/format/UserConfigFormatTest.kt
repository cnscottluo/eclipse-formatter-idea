package dev.scottluo.eclipseformatter.format

import dev.scottluo.eclipseformatter.eclipse.IsolatedEclipseRuntime
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths

class UserConfigFormatTest {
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
