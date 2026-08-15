package dev.scottluo.eclipseformatter.settings

import com.intellij.openapi.fileChooser.FileChooser
import com.intellij.openapi.fileChooser.FileChooserDescriptor
import com.intellij.openapi.fileChooser.FileChooserDescriptorFactory
import com.intellij.openapi.options.Configurable
import com.intellij.openapi.options.SearchableConfigurable
import com.intellij.openapi.project.Project
import com.intellij.openapi.project.guessProjectDir
import com.intellij.openapi.ui.DialogPanel
import com.intellij.openapi.ui.TextFieldWithBrowseButton
import com.intellij.openapi.vfs.LocalFileSystem
import com.intellij.ui.CollectionComboBoxModel
import com.intellij.ui.dsl.builder.AlignX
import com.intellij.ui.dsl.builder.AlignY
import com.intellij.ui.dsl.builder.Cell
import com.intellij.ui.dsl.builder.bindItem
import com.intellij.ui.dsl.builder.bindSelected
import com.intellij.ui.dsl.builder.bindText
import com.intellij.ui.dsl.builder.panel
import com.intellij.ui.dsl.builder.selected
import com.intellij.ui.layout.ComponentPredicate
import dev.scottluo.eclipseformatter.EclipseFormatterBundle
import dev.scottluo.eclipseformatter.format.ConfigLoader
import dev.scottluo.eclipseformatter.ui.FormatterStatusBarWidget
import java.awt.BorderLayout
import java.awt.Component
import java.awt.Container
import java.nio.file.Files
import java.nio.file.Path
import javax.swing.DefaultListCellRenderer
import javax.swing.JCheckBox
import javax.swing.JComboBox
import javax.swing.JComponent
import javax.swing.JLabel
import javax.swing.JList
import javax.swing.JPanel
import javax.swing.SwingUtilities

private const val SETTINGS_TREE_VIEW_CLASS = "com.intellij.openapi.options.newEditor.SettingsTreeView"

class EclipseFormatterConfigurable(private val project: Project) : SearchableConfigurable {
    private val holder = JPanel(BorderLayout())
    private var panel: DialogPanel? = null
    private var renderedLanguage: UiLanguage? = null

    override fun getId(): String = "io.github.cnscottluo.eclipseformatter.settings"

    override fun getDisplayName(): String = msg("settings.display.name")

    override fun createComponent(): JComponent {
        if (panel == null) {
            rebuildPanel()
        }
        return holder
    }

    override fun isModified(): Boolean = panel?.isModified() == true

    override fun apply() {
        val current = panel ?: return
        val previousDisplayName = getDisplayName()
        current.apply()
        FormatterStatusBarWidget.refresh(project)
        if (renderedLanguage != settings().state.resolvedUiLanguage()) {
            rebuildPanel()
            panel?.reset()
            refreshSettingsTitle(previousDisplayName)
        }
    }

    override fun reset() {
        panel?.reset()
    }

    override fun disposeUIResources() {
        panel = null
        renderedLanguage = null
        holder.removeAll()
    }

    private fun settings(): EclipseFormatterSettings = EclipseFormatterSettings.getInstance(project)

    private fun rebuildPanel() {
        val created = createPanel()
        holder.removeAll()
        holder.add(created, BorderLayout.CENTER)
        holder.revalidate()
        holder.repaint()
        panel = created
        renderedLanguage = settings().state.resolvedUiLanguage()
    }

    private fun createPanel(): DialogPanel {
        val state = EclipseFormatterSettings.getInstance(project).state
        val profilesModel = CollectionComboBoxModel(mutableListOf<String>())
        refreshProfiles(state.formatterConfigPath, state.formatterProfile, profilesModel)
        val importOrderEditor = ImportOrderEditorPanel(project)

        return panel {
            onReset { importOrderEditor.load(state.importOrderManual) }
            onApply { state.importOrderManual = importOrderEditor.toStorage() }
            onIsModified { importOrderEditor.toStorage() != state.importOrderManual }
            group(msg("settings.group.general")) {
                lateinit var useEclipseFormatter: Cell<JCheckBox>
                row {
                    useEclipseFormatter = checkBox(msg("settings.enable"))
                        .bindSelected(state::formatterEnabled)
                        .comment(msg("settings.enable.comment"))
                }
                row {
                    checkBox(msg("settings.format.on.save"))
                        .bindSelected(state::formatOnSaveEnabled)
                        .comment(msg("settings.format.on.save.comment"))
                }.enabledIf(useEclipseFormatter.selected)
                row {
                    checkBox(msg("settings.notify"))
                        .bindSelected(state::notifyEnabled)
                        .comment(msg("settings.notify.comment"))
                }
                row(msg("settings.language")) {
                    comboBox(UiLanguage.entries)
                        .applyToComponent {
                            renderer = languageRenderer(state.resolvedUiLanguage())
                        }
                        .bindItem(
                            { state.resolvedUiLanguage() },
                            { value -> if (value != null) state.setUiLanguage(value) },
                        )
                        .comment(msg("settings.language.comment"))
                }
                lateinit var configType: Cell<JComboBox<ConfigType>>
                row(msg("settings.config.type")) {
                    configType = comboBox(ConfigType.entries)
                        .bindItem(
                            { state.resolvedConfigType() },
                            { value -> if (value != null) state.setConfigType(value) },
                        )
                }
                row(msg("settings.config.path")) {
                    cell(
                        projectPathFileField(
                            FileChooserDescriptorFactory.createSingleFileNoJarsDescriptor()
                                .withTitle(msg("settings.browse.config")),
                        ),
                    )
                        .bindText(state::formatterConfigPath)
                        .align(AlignX.FILL)
                        .comment(msg("settings.config.path.comment"))
                        .onChanged { field ->
                            refreshProfiles(field.text, state.formatterProfile, profilesModel)
                        }
                }.visibleIf(comboEquals(configType, ConfigType.CUSTOM))
                row(msg("settings.profile")) {
                    comboBox(profilesModel)
                        .bindItem(
                            { state.formatterProfile.ifBlank { null } },
                            { value -> state.formatterProfile = value.orEmpty() },
                        )
                        .align(AlignX.FILL)
                }.visibleIf(comboEquals(configType, ConfigType.CUSTOM))
            }
            group(msg("settings.group.imports")) {
                lateinit var processImports: Cell<JCheckBox>
                lateinit var importSource: Cell<JComboBox<ImportOrderSource>>
                row {
                    processImports = checkBox(msg("settings.optimize.imports"))
                        .bindSelected(state::importOrganizeEnabled)
                        .comment(msg("settings.optimize.imports.comment"))
                }
                row(msg("settings.import.source")) {
                    importSource = comboBox(ImportOrderSource.entries)
                        .bindItem(
                            { state.resolvedImportOrderSource() },
                            { value -> if (value != null) state.setImportOrderSource(value) },
                        )
                        .comment(msg("settings.import.source.comment"))
                }.visibleIf(processImports.selected)
                group(msg("settings.import.order.manual.title")) {
                    row {
                        cell(importOrderEditor.component)
                            .align(AlignX.FILL)
                            .align(AlignY.FILL)
                            .resizableColumn()
                            .comment(msg("settings.import.order.manual.comment"))
                    }.resizableRow()
                }.visibleIf(
                    andPredicate(
                        processImports.selected,
                        comboEquals(importSource, ImportOrderSource.MANUAL),
                    ),
                )
                row(msg("settings.import.order.path")) {
                    textFieldWithBrowseButton(
                        project = project,
                        fileChooserDescriptor = FileChooserDescriptorFactory.createSingleFileNoJarsDescriptor()
                            .withTitle(msg("settings.browse.import")),
                    )
                        .bindText(state::importOrderPath)
                        .align(AlignX.FILL)
                        .comment(msg("settings.import.order.path.comment"))
                }.visibleIf(
                    andPredicate(
                        processImports.selected,
                        comboEquals(importSource, ImportOrderSource.FILE),
                    ),
                )
            }
            group(msg("settings.group.runtime")) {
                row {
                    comment(msg("settings.runtime.eclipse"))
                }
                row {
                    comment(msg("settings.runtime.spotless"))
                }
            }
        }
    }

    private fun projectPathFileField(descriptor: FileChooserDescriptor): TextFieldWithBrowseButton {
        return TextFieldWithBrowseButton().apply {
            addActionListener {
                val initialDirectory = existingPathDirectory(text) ?: project.guessProjectDir()
                FileChooser.chooseFile(descriptor, project, this, initialDirectory) { selected ->
                    text = selected.path
                }
            }
        }
    }

    private fun existingPathDirectory(pathText: String) = pathText.trim()
        .takeIf { it.isNotEmpty() }
        ?.let { runCatching { Path.of(it) }.getOrNull() }
        ?.takeIf { Files.exists(it) }
        ?.let { path -> if (Files.isDirectory(path)) path else path.parent }
        ?.let { LocalFileSystem.getInstance().refreshAndFindFileByNioFile(it) }

    private fun msg(key: String, vararg params: Any): String {
        return EclipseFormatterBundle.message(project, key, *params)
    }

    private fun languageRenderer(uiLanguage: UiLanguage): DefaultListCellRenderer {
        return object : DefaultListCellRenderer() {
            override fun getListCellRendererComponent(
                list: JList<*>?,
                value: Any?,
                index: Int,
                isSelected: Boolean,
                cellHasFocus: Boolean,
            ): Component {
                val text = (value as? UiLanguage)?.displayName(uiLanguage).orEmpty()
                return super.getListCellRendererComponent(list, text, index, isSelected, cellHasFocus)
            }
        }
    }

    private fun refreshSettingsTitle(previousDisplayName: String) {
        SwingUtilities.invokeLater {
            val root = SwingUtilities.getRoot(holder) ?: return@invokeLater
            val currentDisplayName = getDisplayName()
            root.descendants()
                .filterIsInstance<JLabel>()
                .filter { it.text == previousDisplayName }
                .forEach { it.text = currentDisplayName }
            root.reloadSettingsTree(getId())
            root.revalidate()
            root.repaint()
        }
    }

    private fun refreshProfiles(
        path: String,
        selected: String?,
        model: CollectionComboBoxModel<String>,
    ) {
        val profiles = try {
            ConfigLoader.listProfiles(path)
        } catch (_: Exception) {
            emptyList()
        }
        model.removeAll()
        if (profiles.isEmpty()) {
            model.selectedItem = null
            return
        }
        model.add(profiles)
        model.selectedItem = when {
            selected != null && selected in profiles -> selected
            profiles.size == 1 -> profiles.first()
            else -> null
        }
    }

    private fun <T> comboEquals(cell: Cell<JComboBox<T>>, expected: T): ComponentPredicate {
        return object : ComponentPredicate() {
            override fun invoke(): Boolean = cell.component.selectedItem == expected

            override fun addListener(listener: (Boolean) -> Unit) {
                cell.component.addItemListener { listener(invoke()) }
            }
        }
    }

    private fun andPredicate(left: ComponentPredicate, right: ComponentPredicate): ComponentPredicate {
        return object : ComponentPredicate() {
            override fun invoke(): Boolean = left() && right()

            override fun addListener(listener: (Boolean) -> Unit) {
                val notify = { listener(invoke()) }
                left.addListener { notify() }
                right.addListener { notify() }
            }
        }
    }
}

private fun Component.descendants(): Sequence<Component> = sequence {
    yield(this@descendants)
    if (this@descendants is Container) {
        for (child in components) {
            yieldAll(child.descendants())
        }
    }
}

private fun Component.reloadSettingsTree(configurableId: String) {
    val treeView = descendants().firstOrNull { it.javaClass.name == SETTINGS_TREE_VIEW_CLASS } ?: return
    val configurableMapField = treeView.javaClass.getDeclaredField("myConfigurableToNodeMap")
    if (!configurableMapField.trySetAccessible()) return
    val configurables = (configurableMapField.get(treeView) as? Map<*, *>)?.keys.orEmpty()
    val configurable = configurables
        .filterIsInstance<SearchableConfigurable>()
        .firstOrNull { it.id == configurableId }
        ?: return
    val reloadMethod = treeView.javaClass.getDeclaredMethod("reloadWithSelection", Configurable::class.java)
    if (!reloadMethod.trySetAccessible()) return
    reloadMethod.invoke(treeView, configurable)
}
