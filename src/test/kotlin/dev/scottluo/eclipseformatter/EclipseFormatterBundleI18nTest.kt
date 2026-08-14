package dev.scottluo.eclipseformatter

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path
import java.util.Properties

class EclipseFormatterBundleI18nTest {
    @Test
    fun `english and chinese bundles have the same keys`() {
        val english = loadBundle("EclipseFormatterBundle.properties")
        val chinese = loadBundle("EclipseFormatterBundle_zh.properties")
        assertEquals(english.keys, chinese.keys)
        assertTrue(english.isNotEmpty())
    }

    @Test
    fun `source message keys exist in the default bundle`() {
        val defined = loadBundle("EclipseFormatterBundle.properties").keys
        val used = messageKeysInSource()
        assertTrue(used.isNotEmpty())
        assertEquals(emptySet<String>(), used - defined)
    }

    private fun loadBundle(fileName: String): Properties {
        val path = messagesDir().resolve(fileName)
        assertTrue(Files.isRegularFile(path), "missing $path")
        val properties = Properties()
        Files.newInputStream(path).use { properties.load(it.reader(StandardCharsets.UTF_8)) }
        return properties
    }

    private fun messageKeysInSource(): Set<String> {
        val pattern = Regex(
            """(?:message|msg)\(\s*(?:[^"]+,\s*)?"([^"]+)"""",
            setOf(RegexOption.DOT_MATCHES_ALL),
        )
        val keys = linkedSetOf<String>()
        Files.walk(sourceDir()).use { files ->
            files.filter { it.toString().endsWith(".kt") }
                .forEach { file ->
                    pattern.findAll(Files.readString(file)).forEach { match ->
                        keys.add(match.groupValues[1])
                    }
                }
        }
        return keys
    }

    private fun sourceDir(): Path = projectRoot().resolve("src/main/kotlin")

    private fun messagesDir(): Path = projectRoot().resolve("src/main/resources/messages")

    private fun projectRoot(): Path {
        var current = Path.of("").toAbsolutePath()
        repeat(6) {
            if (Files.isDirectory(current.resolve("src/main/resources/messages"))) {
                return current
            }
            current = current.parent
        }
        return Path.of("").toAbsolutePath()
    }
}
