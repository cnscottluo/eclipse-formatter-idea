package dev.scottluo.eclipseformatter.eclipse

import dev.scottluo.eclipseformatter.EclipseFormatterBundle
import dev.scottluo.eclipseformatter.format.FormatterException
import java.net.JarURLConnection
import java.net.URL
import java.nio.file.Files
import java.nio.file.Path

internal object PluginLibDirectory {
    fun resolve(systemProperty: String, pluginRelative: String): Path {
        System.getProperty(systemProperty)?.let { property ->
            val path = Path.of(property)
            if (Files.isDirectory(path)) {
                return path
            }
        }
        val pluginPath = pluginRootFromJarResource(
            PluginLibDirectory::class.java.getResource("PluginLibDirectory.class"),
        ) ?: PluginLibDirectory::class.java.protectionDomain.codeSource?.location
            ?.toURI()
            ?.let(Path::of)
            ?.parent
            ?.parent
            ?: throw FormatterException(
                EclipseFormatterBundle.message(
                    "error.eclipse.runtime",
                    EclipseFormatterBundle.message("error.eclipse.plugin.not.loaded"),
                ),
            )
        val candidates = listOf(
            pluginPath.resolve(pluginRelative),
            pluginPath.resolve("lib").resolve(pluginRelative.substringAfterLast('/')),
        )
        return candidates.firstOrNull { Files.isDirectory(it) }
            ?: throw FormatterException(
                EclipseFormatterBundle.message("error.eclipse.runtime", pluginPath.resolve(pluginRelative)),
            )
    }

    internal fun pluginRootFromJarResource(resource: URL?): Path? {
        val jarUrl = (resource?.openConnection() as? JarURLConnection)?.jarFileURL ?: return null
        return Path.of(jarUrl.toURI()).parent?.parent
    }
}
