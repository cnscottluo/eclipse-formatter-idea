package dev.scottluo.eclipseformatter.settings

import com.intellij.openapi.components.PersistentStateComponent
import com.intellij.openapi.components.Service
import com.intellij.openapi.components.State
import com.intellij.openapi.components.Storage
import com.intellij.openapi.components.service
import com.intellij.openapi.project.Project
import dev.scottluo.eclipseformatter.EclipseFormatterBundle
import org.jdom.Element

enum class ConfigType {
    CUSTOM,
    ECLIPSE,
    JAVA_CONVENTIONS,
    ;

    fun displayName(): String = when (this) {
        CUSTOM -> EclipseFormatterBundle.message("config.type.custom")
        ECLIPSE -> EclipseFormatterBundle.message("config.type.eclipse")
        JAVA_CONVENTIONS -> EclipseFormatterBundle.message("config.type.java.conventions")
    }

    override fun toString(): String = displayName()
}

class EclipseFormatterState {
    var formatterEnabled: Boolean = false
    var formatOnSaveEnabled: Boolean = false
    var notifyEnabled: Boolean = true
    var uiLanguage: String = UiLanguage.FOLLOW_IDE.toStorageValue()
    var formatterConfigType: String = ConfigType.CUSTOM.toStorageValue()
    var formatterConfigPath: String = ""
    var formatterProfile: String = ""
    var importOrganizeEnabled: Boolean = true
    var importOrderType: String = ImportOrderSource.MANUAL.toStorageValue()
    var importOrderManual: String = "java;javax;org;com;"
    var importOrderPath: String = ""

    fun resolvedUiLanguage(): UiLanguage = enumFromStorage(uiLanguage, UiLanguage.FOLLOW_IDE)

    fun setUiLanguage(language: UiLanguage) {
        uiLanguage = language.toStorageValue()
    }

    fun resolvedConfigType(): ConfigType = enumFromStorage(formatterConfigType, ConfigType.CUSTOM)

    fun setConfigType(type: ConfigType) {
        formatterConfigType = type.toStorageValue()
    }

    fun resolvedImportOrderSource(): ImportOrderSource {
        return enumFromStorage(importOrderType, ImportOrderSource.MANUAL)
    }

    fun setImportOrderSource(source: ImportOrderSource) {
        importOrderType = source.toStorageValue()
    }

    internal fun snapshot(): EclipseFormatterState {
        return EclipseFormatterState().also { copy ->
            copy.formatterEnabled = formatterEnabled
            copy.formatOnSaveEnabled = formatOnSaveEnabled
            copy.notifyEnabled = notifyEnabled
            copy.uiLanguage = uiLanguage
            copy.formatterConfigType = formatterConfigType
            copy.formatterConfigPath = formatterConfigPath
            copy.formatterProfile = formatterProfile
            copy.importOrganizeEnabled = importOrganizeEnabled
            copy.importOrderType = importOrderType
            copy.importOrderManual = importOrderManual
            copy.importOrderPath = importOrderPath
        }
    }
}

@Service(Service.Level.PROJECT)
@State(
    name = "EclipseFormatterSettings",
    storages = [Storage("eclipseFormatter.xml")],
)
class EclipseFormatterSettings : PersistentStateComponent<Element> {
    var state: EclipseFormatterState = EclipseFormatterState()

    override fun getState(): Element {
        val root = Element("settings")
        write(root, "formatterEnabled", state.formatterEnabled.toString())
        write(root, "formatOnSaveEnabled", state.formatOnSaveEnabled.toString())
        write(root, "notifyEnabled", state.notifyEnabled.toString())
        write(root, "uiLanguage", state.resolvedUiLanguage().toStorageValue())
        write(root, "formatterConfigType", state.resolvedConfigType().toStorageValue())
        write(root, "formatterConfigPath", state.formatterConfigPath)
        write(root, "formatterProfile", state.formatterProfile)
        write(root, "importOrganizeEnabled", state.importOrganizeEnabled.toString())
        write(root, "importOrderType", state.resolvedImportOrderSource().toStorageValue())
        write(root, "importOrderManual", state.importOrderManual)
        write(root, "importOrderPath", state.importOrderPath)
        return root
    }

    override fun loadState(element: Element) {
        val source = element.getChild("settings") ?: element
        val loaded = EclipseFormatterState()
        loaded.formatterEnabled = bool(source, "formatterEnabled", bool(source, "enabled", false))
        loaded.formatOnSaveEnabled = bool(source, "formatOnSaveEnabled", false)
        loaded.notifyEnabled = bool(source, "notifyEnabled", true)
        loaded.setUiLanguage(enumFromStorage(firstText(source, "uiLanguage"), UiLanguage.FOLLOW_IDE))
        loaded.setConfigType(
            enumFromStorage(
                firstText(source, "formatterConfigType", "configType", "configTypeName"),
                ConfigType.CUSTOM,
            ),
        )
        loaded.formatterConfigPath = firstText(source, "formatterConfigPath", "configPath").orEmpty()
        loaded.formatterProfile = firstText(source, "formatterProfile", "profileName").orEmpty()
        loaded.importOrganizeEnabled = bool(source, "importOrganizeEnabled", bool(source, "optimizeImports", true))
        val importOrderType = firstText(source, "importOrderType", "importOrderSource")
        loaded.setImportOrderSource(
            if (importOrderType != null) {
                enumFromStorage(importOrderType, ImportOrderSource.MANUAL)
            } else if (bool(source, "importOrderFromFile", false)) {
                ImportOrderSource.FILE
            } else {
                ImportOrderSource.MANUAL
            },
        )
        loaded.importOrderManual = firstText(source, "importOrderManual", "importOrder") ?: "java;javax;org;com;"
        loaded.importOrderPath = firstText(source, "importOrderPath").orEmpty()
        state = loaded
    }

    private fun write(root: Element, name: String, value: String) {
        val option = Element("option")
        option.setAttribute("name", name)
        option.setAttribute("value", value)
        root.addContent(option)
    }

    private fun firstText(source: Element, vararg names: String): String? {
        return names.firstNotNullOfOrNull { name ->
            source.getChildren("option")
                .firstOrNull { it.getAttributeValue("name") == name }
                ?.getAttributeValue("value")
        }
    }

    private fun bool(source: Element, name: String, default: Boolean): Boolean {
        return firstText(source, name)?.toBooleanStrictOrNull() ?: default
    }

    companion object {
        fun getInstance(project: Project): EclipseFormatterSettings = project.service()
    }
}

internal fun Enum<*>.toStorageValue(): String = name.lowercase()

internal inline fun <reified T : Enum<T>> enumFromStorage(value: String?, default: T): T {
    return enumValues<T>().firstOrNull { it.toStorageValue() == value } ?: default
}
