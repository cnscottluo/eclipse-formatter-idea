package dev.scottluo.eclipseformatter.format

import dev.scottluo.eclipseformatter.EclipseFormatterBundle
import dev.scottluo.eclipseformatter.eclipse.JAVA_FORMATTER_ID_OPTION
import org.w3c.dom.Element
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path
import java.util.Properties
import java.util.TreeMap
import javax.xml.parsers.DocumentBuilderFactory

data class LoadedConfig(
    val options: Map<String, String>,
    val profiles: List<String>,
)

object ConfigLoader {
    private const val MIN_PROPERTY_COUNT = 100
    private const val EPF_PREFIX = "/instance/org.eclipse.jdt.core/"

    fun load(path: String, profileName: String?): LoadedConfig {
        if (path.isBlank()) {
            throw FormatterException(EclipseFormatterBundle.message("error.config.missing"))
        }
        val file = Path.of(path)
        if (!Files.isRegularFile(file)) {
            throw FormatterException(EclipseFormatterBundle.message("error.config.not.found", path))
        }
        val name = file.fileName.toString().lowercase()
        return when {
            name.endsWith(".xml") -> loadXml(file, profileName)
            name.endsWith(".epf") -> LoadedConfig(validate(convertEpf(loadProperties(file)), path), emptyList())
            else -> LoadedConfig(validate(toMap(loadProperties(file)), path), emptyList())
        }
    }

    fun listProfiles(path: String): List<String> {
        if (path.isBlank()) {
            return emptyList()
        }
        val file = Path.of(path)
        if (!Files.isRegularFile(file) || !file.fileName.toString().lowercase().endsWith(".xml")) {
            return emptyList()
        }
        return readProfileNames(file)
    }

    fun loadImportOrder(text: String): List<String> {
        return loadImportOrderGroups(text).flatMap { expandImportOrderEntry(it) }
    }

    fun loadImportOrderGroups(text: String): List<String> {
        return text.split(';').map { unescapeStaticGroup(it.trim()) }
    }

    internal fun unescapeStaticGroup(entry: String): String {
        return if (entry.startsWith("\\#")) entry.removePrefix("\\") else entry
    }

    internal fun expandImportOrderEntry(entry: String): List<String> {
        val trimmed = entry.trim()
        if (trimmed.isEmpty()) {
            return listOf("")
        }
        return trimmed.split('|').map { it.trim() }
    }

    fun loadImportOrderFile(path: String): List<String> =
        loadImportOrderFileGroups(path).flatMap { expandImportOrderEntry(it) }

    internal fun loadImportOrderFileGroups(path: String): List<String> {
        val file = Path.of(path)
        if (!Files.isRegularFile(file)) {
            throw FormatterException(EclipseFormatterBundle.message("error.config.not.found", path))
        }
        val properties = loadProperties(file)
        val fromPrefs = properties.getProperty("org.eclipse.jdt.ui.importorder")
        if (fromPrefs != null) {
            // Eclipse writes a semicolon after each group, including an empty catch-all group.
            return loadImportOrderGroups(fromPrefs.trimEnd().removeSuffix(";"))
        }
        if (file.fileName.toString().lowercase().endsWith(".importorder")) {
            val ordered = TreeMap<Int, String>()
            for ((key, value) in properties) {
                val name = key.toString()
                if (name.startsWith("#")) {
                    continue
                }
                val index = name.toIntOrNull()
                    ?: throw FormatterException(EclipseFormatterBundle.message("error.config.invalid", path))
                ordered[index] = value.toString()
            }
            return ordered.values.toList()
        }
        throw FormatterException(EclipseFormatterBundle.message("error.config.invalid", path))
    }

    private fun loadXml(file: Path, profileName: String?): LoadedConfig {
        val xml = Files.readString(file, StandardCharsets.UTF_8)
        val profiles = readProfileNames(file)
        if (profiles.isEmpty()) {
            throw FormatterException(EclipseFormatterBundle.message("error.config.invalid", file))
        }
        val selected = when {
            profiles.size == 1 -> profiles.first()
            !profileName.isNullOrBlank() -> profileName
            else -> throw FormatterException(EclipseFormatterBundle.message("error.profile.required"))
        }
        if (selected !in profiles) {
            throw FormatterException(EclipseFormatterBundle.message("error.profile.not.found", selected))
        }
        val options = LinkedHashMap<String, String>()
        val document = secureDocumentBuilder().parse(xml.byteInputStream(StandardCharsets.UTF_8))
        document.documentElement.normalize()
        val profileNodes = document.getElementsByTagName("profile")
        for (i in 0 until profileNodes.length) {
            val element = profileNodes.item(i) as Element
            if (element.getAttribute("name") != selected) {
                continue
            }
            val settings = element.getElementsByTagName("setting")
            for (j in 0 until settings.length) {
                val setting = settings.item(j) as Element
                options[setting.getAttribute("id").trim()] = setting.getAttribute("value").trim()
            }
        }
        return LoadedConfig(validate(options, file.toString()), profiles)
    }

    private fun readProfileNames(file: Path): List<String> {
        val document = secureDocumentBuilder().parse(file.toFile())
        document.documentElement.normalize()
        val nodes = document.getElementsByTagName("profile")
        return buildList {
            for (i in 0 until nodes.length) {
                val element = nodes.item(i) as Element
                val name = element.getAttribute("name")
                if (name.isNotBlank()) {
                    add(name)
                }
            }
        }
    }

    private fun loadProperties(file: Path): Properties {
        val raw = Files.readString(file, StandardCharsets.UTF_8).replace("=\\#", "=#")
        return Properties().apply { load(raw.reader()) }
    }

    private fun convertEpf(properties: Properties): Map<String, String> {
        val result = LinkedHashMap<String, String>()
        for (name in properties.stringPropertyNames()) {
            if (name.startsWith("${EPF_PREFIX}org.eclipse.jdt.core.formatter") ||
                name == "$EPF_PREFIX$JAVA_FORMATTER_ID_OPTION"
            ) {
                result[name.substring(EPF_PREFIX.length)] = properties.getProperty(name).trim()
            }
        }
        return result
    }

    private fun toMap(properties: Properties): Map<String, String> {
        return properties.stringPropertyNames().associateWith { properties.getProperty(it).trim() }
    }

    private fun secureDocumentBuilder(): javax.xml.parsers.DocumentBuilder {
        val factory = DocumentBuilderFactory.newInstance()
        factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
        factory.setFeature("http://xml.org/sax/features/external-general-entities", false)
        factory.setFeature("http://xml.org/sax/features/external-parameter-entities", false)
        factory.setExpandEntityReferences(false)
        factory.isXIncludeAware = false
        return factory.newDocumentBuilder()
    }

    private fun validate(options: Map<String, String>, source: String): Map<String, String> {
        if (options.size < MIN_PROPERTY_COUNT) {
            throw FormatterException(
                EclipseFormatterBundle.message(
                    "error.config.invalid",
                    "$source (${options.size} < $MIN_PROPERTY_COUNT)",
                ),
            )
        }
        return options
    }
}
