package dev.scottluo.eclipseformatter.format

import dev.scottluo.eclipseformatter.eclipse.IsolatedEclipseRuntime
import dev.scottluo.eclipseformatter.settings.ConfigType
import dev.scottluo.eclipseformatter.settings.EclipseFormatterState
import dev.scottluo.eclipseformatter.settings.ImportOrderSource
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import java.util.Properties
import kotlin.io.path.bufferedWriter
import kotlin.io.path.writeText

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
    fun `reformat orders imports using Eclipse preferences`(@TempDir tempDir: Path) {
        val prefs = tempDir.resolve("org.eclipse.jdt.ui.prefs")
        prefs.writeText("eclipse.preferences.version=1\norg.eclipse.jdt.ui.importorder=java;javax;\n")
        val state = fileImportOrder(prefs)
        val source = """
            import javax.swing.JButton;
            import java.util.List;

            public class Sample {
                List<JButton> buttons;
            }
        """.trimIndent() + "\n"

        val formatted = SpotlessJavaPipeline.apply(source, null, state)

        assertTrue(formatted.startsWith("import java.util.List;\n\nimport javax.swing.JButton;\n"), formatted)
    }

    @Test
    fun `sorting preserves import comments and splits imports on the same line`(@TempDir tempDir: Path) {
        val prefs = tempDir.resolve("org.eclipse.jdt.ui.prefs")
        prefs.writeText("org.eclipse.jdt.ui.importorder=java;org;javax;\n")
        val state = fileImportOrder(prefs)
        val source = """
            import javax.swing.JButton; import java.util.List; // Collection type
            /* DOM node type */
            import org.w3c.dom.
                Node;

            class Sample {
                List<JButton> buttons;
                Node node;
            }
        """.trimIndent() + "\n"
        val expected = """
            import java.util.List; // Collection type

            /* DOM node type */
            import org.w3c.dom.
                Node;

            import javax.swing.JButton;

            class Sample {
                List<JButton> buttons;
                Node node;
            }
        """.trimIndent() + "\n"

        val sorted = SpotlessJavaPipeline.applyImportsOnly(source, null, state)

        assertEquals(expected, sorted)
        assertEquals(sorted, SpotlessJavaPipeline.applyImportsOnly(sorted, null, state))
        val reformatted = SpotlessJavaPipeline.apply(source, null, state)
        assertTrue(reformatted.contains("// Collection type"), reformatted)
        assertTrue(reformatted.contains("/* DOM node type */"), reformatted)
        assertTrue(reformatted.contains("import javax.swing.JButton;"), reformatted)
    }

    @Test
    fun `first import keeps its leading comment when reordered`() {
        val state = EclipseFormatterState().apply {
            setConfigType(ConfigType.ECLIPSE)
            importOrderManual = "java;javax;"
            importOrganizeEnabled = true
        }
        val leadingComment = "// Swing button type\nimport javax.swing.JButton;"
        val body = "\n\nclass Sample { List<JButton> buttons; }\n"
        val headers = listOf("/* License header */\n\n", "package demo; // Package note\n")

        for (header in headers) {
            val source = header + "$leadingComment\nimport java.util.List;" + body
            val expected = header + "import java.util.List;\n\n$leadingComment" + body

            val sorted = SpotlessJavaPipeline.applyImportsOnly(source, null, state)

            assertEquals(expected, sorted)
            assertEquals(sorted, SpotlessJavaPipeline.applyImportsOnly(sorted, null, state))
            val reformatted = SpotlessJavaPipeline.apply(source, null, state)
            assertTrue(reformatted.contains("import java.util.List;\n\n$leadingComment"), reformatted)
        }
    }

    @Test
    fun `license headers and comments from removed imports keep their locations`() {
        val state = EclipseFormatterState().apply { importOrderManual = "java;javax;" }
        val header = "// SPDX-License-Identifier: MIT\n// License notice\n"
        val body = "\n\nclass Sample { List<JButton> buttons; JLabel label; }\n"
        val unsorted = header + "import javax.swing.JButton;\nimport javax.swing.JLabel;\nimport java.util.List;" + body
        val sorted = header + "import java.util.List;\n\nimport javax.swing.JButton;\nimport javax.swing.JLabel;" + body
        assertEquals(sorted, SpotlessJavaPipeline.applyImportsOnly(unsorted, null, state))

        val source = header + "import javax.swing.JButton;\n// Used to export CSV\n" +
            "import java.io.File; // Legacy dependency\nimport javax.swing.JLabel;\nimport java.util.List;" + body
        val expected = header + "import javax.swing.JButton;\n// Used to export CSV\n// Legacy dependency\n\n" +
            "import java.util.List;\n\nimport javax.swing.JLabel;" + body
        val organized = SpotlessJavaPipeline.applyImportsOnly(source, null, state)
        assertEquals(expected, organized)
        assertEquals(organized, SpotlessJavaPipeline.applyImportsOnly(organized, null, state))
    }

    @Test
    fun `removing consecutive unused imports keeps internal comments and CRLF`() {
        val state = EclipseFormatterState().apply { importOrderManual = "java;javax;" }
        val source = """
            import javax.swing.JButton;
                import java.io. /* Cached file */ File;
                import java.io. // Legacy stream
                    InputStream;
            import java.io.Reader; import java.io.Writer; import java.util.List;

            class Sample { List<JButton> buttons; }
        """.trimIndent().replace("\n", "\r\n") + "\r\n"

        val organized = SpotlessJavaPipeline.applyImportsOnly(source, null, state)

        assertEquals(listOf("import javax.swing.JButton;", "import java.util.List;"),
            organized.lineSequence().map(String::trim).filter { it.startsWith("import ") }.toList())
        assertTrue(organized.contains("    /* Cached file */\r\n\r\n    // Legacy stream\r\n\r\n"), organized)
        assertFalse(organized.replace("\r\n", "").contains('\n'))
        assertEquals(organized, SpotlessJavaPipeline.applyImportsOnly(organized, null, state))
    }

    @Test
    fun `moving an import line comment keeps a same-line class declaration outside the comment`() {
        val state = EclipseFormatterState().apply { importOrderManual = "java;javax;" }
        for (delimiter in listOf("//", "\\u002f\\u002f")) {
            val source = """
                import javax.swing.JButton; $delimiter Swing type
                import java.util.List; class Sample { List<JButton> buttons; }
            """.trimIndent() + "\n"

            val formatted = SpotlessJavaPipeline.applyImportsOnly(source, null, state)

            assertTrue(formatted.contains("$delimiter Swing type\n class Sample"), formatted)
            assertEquals(formatted, SpotlessJavaPipeline.applyImportsOnly(formatted, null, state))
        }
    }

    @Test
    fun `formatter tags divide import runs and protect unused imports`(@TempDir tempDir: Path) {
        val profile = tempDir.resolve("format.prefs")
        val customOptions = Properties().apply {
            putAll(IsolatedEclipseRuntime.getInstance().eclipseDefaultOptions())
            setProperty("org.eclipse.jdt.core.formatter.use_on_off_tags", "true")
            setProperty("org.eclipse.jdt.core.formatter.disabling_tag", "@imports-off")
            setProperty("org.eclipse.jdt.core.formatter.enabling_tag", "@imports-on")
        }
        profile.bufferedWriter().use { customOptions.store(it, null) }
        val state = EclipseFormatterState().apply {
            importOrderManual = "java;javax;"
            importOrganizeEnabled = true
        }
        for (tag in listOf("@formatter:", "@imports-")) {
            state.setConfigType(if (tag == "@formatter:") ConfigType.ECLIPSE else ConfigType.CUSTOM)
            state.formatterConfigPath = profile.toString()
            val trailingSpaces = "  \t"
            val protectedImports = """
                // ${tag}off
                import javax.swing.JButton;
                import java.util.ArrayDeque;$trailingSpaces
                // ${tag}on
            """.trimIndent()
            val body = "class Sample { List<JButton>   buttons; JLabel label; Set<JPanel> panels; }\n"
            val source = "import javax.swing.JPanel;\nimport java.util.Set;\n$protectedImports\n" +
                "import javax.swing.JLabel;\nimport java.io.File;\nimport java.util.List;\n\n$body"
            val expected = "import java.util.Set;\n\nimport javax.swing.JPanel;\n$protectedImports\n" +
                "import java.util.List;\n\nimport javax.swing.JLabel;\n\n$body"

            val sorted = SpotlessJavaPipeline.applyImportsOnly(source, null, state)
            assertEquals(expected, sorted)
            assertEquals(sorted, SpotlessJavaPipeline.applyImportsOnly(sorted, null, state))
            val formatted = SpotlessJavaPipeline.apply(source, null, state)
            assertTrue(formatted.contains(protectedImports), formatted)
            assertTrue(formatted.contains("List<JButton> buttons;"), formatted)
        }

        customOptions.setProperty("org.eclipse.jdt.core.formatter.use_on_off_tags", "false")
        profile.bufferedWriter().use { customOptions.store(it, null) }
        val source = "// @imports-off\nimport java.util.ArrayDeque;\n// @imports-on\n\nclass Sample {}\n"
        assertFalse(SpotlessJavaPipeline.applyImportsOnly(source, null, state).contains("ArrayDeque"))
        assertFalse(SpotlessJavaPipeline.apply(source, null, state).contains("ArrayDeque"))
    }

    @Test
    fun `Eclipse preferences honor static group position and package boundaries`(@TempDir tempDir: Path) {
        val prefs = tempDir.resolve("org.eclipse.jdt.ui.prefs")
        prefs.writeText("org.eclipse.jdt.ui.importorder=java;#;org;\n")
        val state = fileImportOrder(prefs)
        val source = """
            import javax.swing.JButton;
            import org.w3c.dom.Node;
            import java.util.List;
            import static java.lang.Math.abs;

            class Sample {
                List<JButton> buttons;
                Node node;
                int value = abs(-1);
            }
        """.trimIndent() + "\n"
        val expectedImports = """
            import java.util.List;

            import static java.lang.Math.abs;

            import org.w3c.dom.Node;

            import javax.swing.JButton;
        """.trimIndent()

        val formatted = SpotlessJavaPipeline.applyImportsOnly(source, null, state)

        assertEquals(expectedImports, formatted.substringBefore("\n\nclass Sample"))
    }

    @Test
    fun `Eclipse preferences support specific prefixes and catch-all groups in CRLF files`(@TempDir tempDir: Path) {
        val prefs = tempDir.resolve("org.eclipse.jdt.ui.PREFS")
        prefs.writeText("org.eclipse.jdt.ui.importorder=java;;\\#java.lang.Math;java.util;\n")
        val state = fileImportOrder(prefs)
        val body = """
            class Sample {
                List<Node> nodes = emptyList();
                Instant time;
                int value = abs(-1);
            }
        """.trimIndent() + "\n"
        val source = """
            import java.util.*;
            import java.util.regex.Pattern;
            import static java.lang.Math.*;
            import org.w3c.dom.Node;
            import java.time.Instant;
            import static java.util.Collections.emptyList;
        """.trimIndent() + "\n\n" + body
        val expected = """
            import static java.util.Collections.emptyList;

            import java.time.Instant;

            import org.w3c.dom.Node;

            import static java.lang.Math.*;

            import java.util.*;
        """.trimIndent() + "\n\n" + body

        val formatted = SpotlessJavaPipeline.applyImportsOnly(source.replace("\n", "\r\n"), null, state)

        assertEquals(expected.replace("\n", "\r\n"), formatted)
        assertEquals(formatted, SpotlessJavaPipeline.applyImportsOnly(formatted, null, state))
    }

    @Test
    fun `Eclipse preferences require an import order property`(@TempDir tempDir: Path) {
        val prefs = tempDir.resolve("org.eclipse.jdt.ui.prefs")
        prefs.writeText("eclipse.preferences.version=1\n")

        val error = assertThrows<FormatterException> {
            SpotlessJavaPipeline.applyImportsOnly("class Sample {}\n", null, fileImportOrder(prefs))
        }

        assertTrue(error.message.orEmpty().contains(prefs.toString()))
    }

    @Test
    fun `indexed importorder keeps the configured static group position`(@TempDir tempDir: Path) {
        val order = tempDir.resolve("eclipse.importorder")
        order.writeText("2=java\n0=javax\n1=\\#\n")
        val source = """
            import java.util.List;
            import static java.lang.Math.abs;
            import javax.swing.JButton;

            class Sample {
                List<JButton> buttons;
                int value = abs(-1);
            }
        """.trimIndent() + "\n"
        val expectedImports = """
            import javax.swing.JButton;

            import static java.lang.Math.abs;

            import java.util.List;
        """.trimIndent()

        val formatted = SpotlessJavaPipeline.applyImportsOnly(source, null, fileImportOrder(order))

        assertEquals(expectedImports, formatted.substringBefore("\n\nclass Sample"))
    }

    @Test
    fun `Eclipse order files agree on exact groups package boundaries and static containers`(@TempDir tempDir: Path) {
        val prefs = tempDir.resolve("org.eclipse.jdt.ui.prefs")
        prefs.writeText("org.eclipse.jdt.ui.importorder=java.util.List;#;org;java;\n")
        val indexed = tempDir.resolve("eclipse.importorder")
        indexed.writeText("0=java.util.List\n1=\\#\n2=org\n3=java\n4=\n")
        val source = """
            import java.util.List;
            import java.util.Set;
            import javax.swing.JButton;
            import org.w3c.dom.Node;
            import static java.util.Map.Entry.comparingByKey;
            import static java.util.Map.entry;

            class Sample {
                List<Set<Node>> values;
                JButton button;
                Object first = entry("a", "b");
                Object second = comparingByKey();
            }
        """.trimIndent() + "\n"
        val expectedImports = """
            import java.util.List;

            import static java.util.Map.entry;
            import static java.util.Map.Entry.comparingByKey;

            import org.w3c.dom.Node;

            import java.util.Set;

            import javax.swing.JButton;
        """.trimIndent()

        for (path in listOf(prefs, indexed)) {
            val formatted = SpotlessJavaPipeline.applyImportsOnly(source, null, fileImportOrder(path))
            assertEquals(expectedImports, formatted.substringBefore("\n\nclass Sample"))
        }
    }

    @Test
    fun `Eclipse order files compare decoded names and use the last duplicate group`(@TempDir tempDir: Path) {
        val prefs = tempDir.resolve("org.eclipse.jdt.ui.prefs")
        val indexed = tempDir.resolve("eclipse.importorder")
        val javaImport = "\\u0069mport j\\u0061va.util.List\\u003b"
        val swingImport = "import javax.swing.JButton;"
        val body = "\n\nclass Sample { List<JButton> buttons; }\n"
        val source = "$swingImport\n$javaImport$body"

        for (groups in listOf(listOf("java", "javax", ""), listOf("java", "javax", "java", ""))) {
            prefs.writeText("org.eclipse.jdt.ui.importorder=" + groups.joinToString(";") + "\n")
            indexed.writeText(groups.mapIndexed { index, group -> "$index=$group\n" }.joinToString(""))
            val imports = if (groups.size == 3) listOf(javaImport, swingImport) else listOf(swingImport, javaImport)
            val expected = imports.joinToString("\n\n") + body

            for (path in listOf(prefs, indexed)) {
                val state = fileImportOrder(path)
                val organized = SpotlessJavaPipeline.applyImportsOnly(source, null, state)
                assertEquals(expected, organized)
                assertEquals(organized, SpotlessJavaPipeline.applyImportsOnly(organized, null, state))
            }
        }
    }

    @Test
    fun `module imports survive removing unused imports with JDK 21`() {
        val state = EclipseFormatterState().apply { importOrderManual = "java;javax;" }
        val moduleImport = "import module java.base;"
        val swingImport = "import javax.swing.JButton;"
        val javaImport = "import java.util.List;"
        val body = "\n\nclass Sample { List<JButton> buttons; }\n"
        val source = "$moduleImport\n$swingImport\nimport java.io.File;\n$javaImport$body"

        val organized = SpotlessJavaPipeline.applyImportsOnly(source, null, state)

        assertEquals("$moduleImport\n$javaImport\n\n$swingImport$body", organized)
        assertEquals(organized, SpotlessJavaPipeline.applyImportsOnly(organized, null, state))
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
    fun `full reformat preserves multiple protected ranges through the end of the file`() {
        val state = EclipseFormatterState().apply { setConfigType(ConfigType.ECLIPSE) }
        val trailingSpaces = " \t "
        val source = """
            class Sample {
                String tag = "@formatter:off";$trailingSpaces
                // @formatter:off
                int first;$trailingSpaces
                // @formatter:on
                int second;$trailingSpaces
                // @formatter:off
                int last;$trailingSpaces
            }
        """.trimIndent() + "\n"

        val formatted = SpotlessJavaPipeline.apply(source, null, state)
        assertTrue(formatted.contains("int first;$trailingSpaces\n"), formatted)
        assertTrue(formatted.contains("int last;$trailingSpaces\n"), formatted)
        assertTrue(formatted.contains("String tag = \"@formatter:off\";\n"), formatted)
        assertTrue(formatted.contains("int second;\n"), formatted)
        assertEquals(formatted, SpotlessJavaPipeline.apply(formatted, null, state))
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
    fun `manual static import group stays in its configured position`() {
        val state = EclipseFormatterState().apply { setImportOrderSource(ImportOrderSource.MANUAL) }
        val source = """
            import javax.swing.JButton;
            import static java.lang.Math.abs;
            import java.util.List;

            class Sample {
                List<JButton> buttons;
                int value = abs(-1);
            }
        """.trimIndent() + "\n"
        val expectedImports = """
            import java.util.List;

            import static java.lang.Math.abs;

            import javax.swing.JButton;
        """.trimIndent()

        for (staticGroup in listOf("#", "\\#")) {
            state.importOrderManual = "java;$staticGroup;javax;"
            val formatted = SpotlessJavaPipeline.applyImportsOnly(source, null, state)
            assertEquals(expectedImports, formatted.substringBefore("\n\nclass Sample"))
        }
    }

    @Test
    fun `manual static group applies to each pipe separated prefix`() {
        val state = EclipseFormatterState().apply {
            importOrderManual = "java;\\#java.lang.Math|java.util.Collections;javax;\\#;"
        }
        val source = """
            import static java.util.Collections.emptyList;
            import static java.util.Objects.requireNonNull;
            import javax.swing.JButton;
            import static java.lang.Math.abs;
            import java.util.List;

            class Sample {
                List<JButton> buttons = requireNonNull(emptyList());
                int value = abs(-1);
            }
        """.trimIndent() + "\n"
        val expectedImports = """
            import java.util.List;

            import static java.lang.Math.abs;
            import static java.util.Collections.emptyList;

            import javax.swing.JButton;

            import static java.util.Objects.requireNonNull;
        """.trimIndent()

        val formatted = SpotlessJavaPipeline.applyImportsOnly(source, null, state)

        assertEquals(expectedImports, formatted.substringBefore("\n\nclass Sample"))
    }

    private fun fileImportOrder(path: Path): EclipseFormatterState = EclipseFormatterState().apply {
        setConfigType(ConfigType.ECLIPSE)
        setImportOrderSource(ImportOrderSource.FILE)
        importOrderPath = path.toString()
    }
}
