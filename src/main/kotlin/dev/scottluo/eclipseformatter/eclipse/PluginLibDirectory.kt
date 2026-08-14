package dev.scottluo.eclipseformatter.eclipse

import dev.scottluo.eclipseformatter.EclipseFormatterBundle
import dev.scottluo.eclipseformatter.format.FormatterException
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
        val pluginJar = PluginLibDirectory::class.java.protectionDomain.codeSource?.location
            ?.toURI()
            ?.let(Path::of)
            ?: throw FormatterException(
                EclipseFormatterBundle.message(
                    "error.eclipse.runtime",
                    EclipseFormatterBundle.message("error.eclipse.plugin.not.loaded"),
                ),
            )
        val pluginPath = pluginJar.parent?.parent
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
}
