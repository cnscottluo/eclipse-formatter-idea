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
import dev.scottluo.eclipseformatter.settings.ConfigType
import dev.scottluo.eclipseformatter.settings.EclipseFormatterState
import dev.scottluo.eclipseformatter.settings.ImportOrderSource
import java.io.File
import java.nio.file.Files
import java.util.concurrent.atomic.AtomicReference

/**
 * 与 spotless-maven-plugin 3.9.0（spotless-lib 4.9.0）相同的 Java 步骤顺序：
 * removeUnusedImports → importOrder(wildcardsLast=false) → eclipse → trimTrailingWhitespace
 */
object SpotlessJavaPipeline {
    private val log = Logger.getInstance(SpotlessJavaPipeline::class.java)
    private val unusedStep = AtomicReference<FormatterStep>()

    fun apply(raw: String, file: File?, state: EclipseFormatterState): String {
        val separator = detectLineSeparator(raw)
        val unix = toUnix(raw)
        var current = unix
        if (state.importOrganizeEnabled) {
            current = applyStep(unusedImportsStep(), current, file)
            current = applyStep(importOrderStep(state), current, file)
        }
        current = eclipseFormat(current, state)
        current = applyStep(TrimTrailingWhitespaceStep.create(), current, file)
        return restoreLineSeparator(current, separator)
    }

    fun applyImportsOnly(raw: String, file: File?, state: EclipseFormatterState): String {
        val separator = detectLineSeparator(raw)
        val unix = toUnix(raw)
        var current = unix
        current = applyStep(unusedImportsStep(), current, file)
        current = applyStep(importOrderStep(state), current, file)
        return restoreLineSeparator(current, separator)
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

    private fun importOrderStep(state: EclipseFormatterState): FormatterStep {
        val wildcardsLast = false
        val semanticSort = false
        val empty = emptySet<String>()
        return if (state.resolvedImportOrderSource() == ImportOrderSource.FILE) {
            val path = state.importOrderPath
            if (path.isBlank() || !File(path).isFile) {
                throw FormatterException(EclipseFormatterBundle.message("error.config.not.found", path))
            }
            ImportOrderStep.forJava().createFrom(wildcardsLast, semanticSort, empty, empty, File(path))
        } else {
            val groups = ConfigLoader.loadImportOrderGroups(state.importOrderManual)
            ImportOrderStep.forJava().createFrom(wildcardsLast, semanticSort, empty, empty, *groups.toTypedArray())
        }
    }

    private fun eclipseFormat(source: String, state: EclipseFormatterState): String {
        val runtime = IsolatedEclipseRuntime.getInstance()
        val options = LinkedHashMap(
            when (state.resolvedConfigType()) {
                ConfigType.ECLIPSE -> runtime.eclipseDefaultOptions()
                ConfigType.JAVA_CONVENTIONS -> runtime.javaConventionsOptions()
                ConfigType.CUSTOM -> ConfigLoader.load(state.formatterConfigPath, state.formatterProfile).options
            },
        )
        val formatter = runtime.createFormatter(options)
        return formatter.format(source, 0, source.length, "\n", options["org.eclipse.jdt.core.compiler.source"] ?: "")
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
