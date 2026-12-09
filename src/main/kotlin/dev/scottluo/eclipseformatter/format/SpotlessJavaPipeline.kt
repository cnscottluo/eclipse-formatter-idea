package dev.scottluo.eclipseformatter.format

import com.diffplug.spotless.Formatter
import com.diffplug.spotless.FormatterStep
import com.diffplug.spotless.Provisioner
import com.diffplug.spotless.generic.TrimTrailingWhitespaceStep
import com.diffplug.spotless.java.ImportOrderStep
import com.diffplug.spotless.java.RemoveUnusedImportsStep
import com.intellij.openapi.diagnostic.Logger
import dev.scottluo.eclipseformatter.EclipseFormatterBundle
import dev.scottluo.eclipseformatter.eclipse.IsolatedEclipseRuntime
import dev.scottluo.eclipseformatter.eclipse.PluginLibDirectory
import dev.scottluo.eclipseformatter.imports.FormatterTags
import dev.scottluo.eclipseformatter.imports.ImportSorter
import dev.scottluo.eclipseformatter.imports.JavaImportOrder
import dev.scottluo.eclipseformatter.settings.ConfigType
import dev.scottluo.eclipseformatter.settings.EclipseFormatterState
import dev.scottluo.eclipseformatter.settings.ImportOrderSource
import java.io.File
import java.nio.file.Files
import java.util.concurrent.atomic.AtomicReference

/**
 * removeUnusedImports → importOrder → eclipse → trimTrailingWhitespace
 */
object SpotlessJavaPipeline {
    private val log = Logger.getInstance(SpotlessJavaPipeline::class.java)
    private val unusedStep = AtomicReference<FormatterStep>()

    fun apply(raw: String, file: File?, state: EclipseFormatterState): String {
        val separator = detectLineSeparator(raw)
        val unix = toUnix(raw)
        val runtime = IsolatedEclipseRuntime.getInstance()
        val options = when (state.resolvedConfigType()) {
            ConfigType.ECLIPSE -> runtime.eclipseDefaultOptions()
            ConfigType.JAVA_CONVENTIONS -> runtime.javaConventionsOptions()
            ConfigType.CUSTOM -> customOptions(state)
        }
        val tags = formatterTags(options)
        val organized = if (state.importOrganizeEnabled) organizeImports(unix, file, state, tags) else unix
        val formatter = runtime.createFormatter(options)
        val formatted = formatter.format(organized, 0, organized.length, "\n", options["org.eclipse.jdt.core.compiler.source"] ?: "")
        val trimStep = TrimTrailingWhitespaceStep.create()
        val trim = { text: String -> applyStep(trimStep, text, file) }
        val trimmed = tags?.trimEnabledLines(formatted, trim) ?: trim(formatted)
        return restoreLineSeparator(trimmed, separator)
    }

    fun applyImportsOnly(raw: String, file: File?, state: EclipseFormatterState): String {
        val separator = detectLineSeparator(raw)
        val options = if (state.resolvedConfigType() == ConfigType.CUSTOM && File(state.formatterConfigPath).isFile) {
            // Optimize Imports can run independently of the formatter profile.
            try {
                customOptions(state)
            } catch (_: Exception) {
                emptyMap()
            }
        } else {
            emptyMap()
        }
        val organized = organizeImports(toUnix(raw), file, state, formatterTags(options))
        return restoreLineSeparator(organized, separator)
    }

    private fun organizeImports(source: String, file: File?, state: EclipseFormatterState, tags: FormatterTags?): String {
        val sortNames: (List<String>) -> List<String>
        if (state.resolvedImportOrderSource() == ImportOrderSource.FILE) {
            val groups = ConfigLoader.loadImportOrderFileGroups(state.importOrderPath)
            sortNames = { names -> ImportSorter.sort(names, groups) }
        } else {
            val step = ImportOrderStep.forJava().createFrom(*manualImportGroups(state.importOrderManual).toTypedArray())
            sortNames = { names ->
                val statements = names.joinToString("\n", postfix = "\n") { "import $it;" }
                applyStep(step, statements, file).trimEnd('\n').split('\n').map {
                    it.removePrefix("import ").removeSuffix(";")
                }
            }
        }
        return JavaImportOrder.organize(source, tags, { applyStep(unusedImportsStep(), it, file) }, sortNames)
    }

    private fun unusedImportsStep(): FormatterStep {
        unusedStep.get()?.let { return it }
        synchronized(this) {
            unusedStep.get()?.let { return it }
            val jars = loadJars("google.java.format.home", "lib/google-java-format")
            val provisioner = Provisioner { _, _ -> jars }
            val step = RemoveUnusedImportsStep.create(provisioner)
            unusedStep.set(step)
            return step
        }
    }

    private fun manualImportGroups(order: String): List<String> = ConfigLoader.loadImportOrderGroups(order).map { group ->
        if (group.startsWith('#')) {
            ConfigLoader.expandImportOrderEntry(group.drop(1)).joinToString("|") { prefix ->
                "\\#${ConfigLoader.unescapeStaticGroup(prefix).removePrefix("#")}"
            }
        } else {
            group
        }
    }

    private fun customOptions(state: EclipseFormatterState): Map<String, String> =
        ConfigLoader.load(state.formatterConfigPath, state.formatterProfile).options

    private fun formatterTags(options: Map<String, String>): FormatterTags? {
        val prefix = "org.eclipse.jdt.core.formatter."
        if (options["${prefix}use_on_off_tags"] == "false") return null
        return FormatterTags(
            options.getOrDefault("${prefix}disabling_tag", "@formatter:off").trim().ifEmpty { null },
            options.getOrDefault("${prefix}enabling_tag", "@formatter:on").trim().ifEmpty { null },
        )
    }

    private fun applyStep(step: FormatterStep, raw: String, file: File?): String {
        return try {
            step.format(raw, file ?: Formatter.NO_FILE_SENTINEL) ?: raw
        } catch (e: FormatterException) {
            throw e
        } catch (e: Exception) {
            log.warn("Spotless step ${step.name} failed", e)
            throw FormatterException(
                EclipseFormatterBundle.message("error.format.failed", e.message ?: e.javaClass.simpleName),
                e,
            )
        }
    }

    private fun loadJars(systemProperty: String, pluginRelative: String): Set<File> {
        val home = PluginLibDirectory.resolve(systemProperty, pluginRelative)
        return Files.list(home).use { stream ->
            stream.filter { it.fileName.toString().endsWith(".jar") }.map { it.toFile() }.toList().toSet()
        }.also { jars ->
            if (jars.isEmpty()) {
                throw FormatterException(EclipseFormatterBundle.message("error.eclipse.runtime", home))
            }
        }
    }

    private fun toUnix(raw: String): String = raw.replace("\r\n", "\n").replace("\r", "\n")

    internal fun detectLineSeparator(raw: String): String {
        val crlf = raw.indexOf("\r\n")
        val lf = raw.indexOf('\n')
        val cr = raw.indexOf('\r')
        return when {
            crlf >= 0 && (lf < 0 || crlf <= lf) && (cr < 0 || crlf <= cr) -> "\r\n"
            cr >= 0 && (lf < 0 || cr < lf) -> "\r"
            else -> "\n"
        }
    }

    internal fun restoreLineSeparator(unix: String, separator: String): String {
        return if (separator == "\n") unix else unix.replace("\n", separator)
    }
}
