package dev.scottluo.eclipseformatter.eclipse

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import java.net.URI
import java.nio.file.Files

class PluginLibDirectoryTest {
    @Test
    fun `resolves plugin root from installed jar resource`() {
        val pluginRoot = Files.createTempDirectory("eclipse formatter plugin ")
        val pluginJar = Files.createDirectories(pluginRoot.resolve("lib")).resolve("plugin.jar")
        Files.createFile(pluginJar)
        val resource = URI.create(
            "jar:${pluginJar.toUri()}!/dev/scottluo/eclipseformatter/eclipse/PluginLibDirectory.class",
        ).toURL()

        assertEquals(pluginRoot, PluginLibDirectory.pluginRootFromJarResource(resource))
    }
}
