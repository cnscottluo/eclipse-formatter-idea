package dev.scottluo.eclipseformatter.format

import dev.scottluo.eclipseformatter.settings.ConfigType
import dev.scottluo.eclipseformatter.settings.EclipseFormatterState
import dev.scottluo.eclipseformatter.settings.ImportOrderSource
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class SpotlessJavaPipelineTest {
    @Test
    fun `import order keeps pipe groups without extra blank lines`() {
        val state = EclipseFormatterState().apply {
            setImportOrderSource(ImportOrderSource.MANUAL)
            importOrderManual = "java|javax;org|com;cn;"
            notifyEnabled = false
        }
        val source = """
            package demo;

            import cn.demo.A;
            import java.util.List;
            import javax.annotation.Nullable;
            import com.example.B;
            import org.junit.Test;

            public class Sample {
                @Test
                public void run(@Nullable List<A> a, B b) {
                }
            }
        """.trimIndent() + "\n"
        val formatted = SpotlessJavaPipeline.applyImportsOnly(source, null, state)
        val imports = formatted.lines().filter { it.startsWith("import ") }
        assertEquals(
            listOf(
                "import java.util.List;",
                "import javax.annotation.Nullable;",
                "import org.junit.Test;",
                "import com.example.B;",
                "import cn.demo.A;",
            ),
            imports,
        )
        assertFalse(formatted.contains("import java.util.List;\n\nimport javax.annotation.Nullable;"))
    }

    @Test
    fun `trims trailing whitespace after eclipse format`() {
        val state = EclipseFormatterState().apply {
            setConfigType(ConfigType.ECLIPSE)
            setImportOrderSource(ImportOrderSource.MANUAL)
            importOrderManual = "java;javax;org;com;"
            notifyEnabled = false
        }
        val source = "public class Sample { int x; }   \n"
        val formatted = SpotlessJavaPipeline.apply(source, null, state)
        assertTrue(formatted.lines().none { it.endsWith(" ") || it.endsWith("\t") })
        assertTrue(formatted.contains("public class Sample"))
    }

    @Test
    fun `preserves crlf line endings when organizing imports`() {
        val state = EclipseFormatterState().apply {
            setImportOrderSource(ImportOrderSource.MANUAL)
            importOrderManual = "java;javax;org;com;"
        }
        val source = "package demo;\r\n\r\nimport java.util.List;\r\n\r\npublic class Sample {}\r\n"
        val formatted = SpotlessJavaPipeline.applyImportsOnly(source, null, state)
        assertTrue(formatted.contains("\r\n"))
        assertFalse(formatted.replace("\r\n", "").contains("\n"))
    }

    @Test
    fun `manual static group uses hash not escaped hash`() {
        assertEquals("#", ConfigLoader.unescapeStaticGroup("\\#"))
        assertEquals("#java", ConfigLoader.unescapeStaticGroup("\\#java"))
        assertEquals("java", ConfigLoader.unescapeStaticGroup("java"))
    }
}
