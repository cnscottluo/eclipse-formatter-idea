package dev.scottluo.eclipseformatter.settings

import com.intellij.openapi.project.Project
import com.intellij.openapi.ui.DialogPanel
import com.intellij.openapi.ui.DialogWrapper
import com.intellij.openapi.ui.ValidationInfo
import com.intellij.ui.ToolbarDecorator
import com.intellij.ui.components.JBList
import com.intellij.ui.dsl.builder.AlignX
import com.intellij.ui.dsl.builder.Cell
import com.intellij.ui.dsl.builder.bind
import com.intellij.ui.dsl.builder.bindText
import com.intellij.ui.dsl.builder.panel
import com.intellij.ui.dsl.builder.selected
import com.intellij.ui.layout.ComponentPredicate
import dev.scottluo.eclipseformatter.EclipseFormatterBundle
import java.awt.Dimension
import javax.swing.JRadioButton
import javax.swing.DefaultListCellRenderer
import javax.swing.DefaultListModel
import javax.swing.JComponent
import javax.swing.JList
import javax.swing.ListSelectionModel
import java.awt.Component

/**
 * 对照 Eclipse Organize Imports：分组列表 + 新建 / 编辑 / 删除 / 上移 / 下移。
 * 一项 = 一组；组内多个前缀用 | 连接。
 */
class ImportOrderEditorPanel(private val project: Project? = null) {
    private val model = DefaultListModel<ImportOrderGroup>()
    private val list = JBList(model).apply {
        selectionMode = ListSelectionModel.SINGLE_SELECTION
        visibleRowCount = 8
        cellRenderer = object : DefaultListCellRenderer() {
            override fun getListCellRendererComponent(
                list: JList<*>,
                value: Any?,
                index: Int,
                isSelected: Boolean,
                cellHasFocus: Boolean,
            ): Component {
                val text = (value as? ImportOrderGroup)?.label(project) ?: ""
                return super.getListCellRendererComponent(list, text, index, isSelected, cellHasFocus)
            }
        }
    }

    val component: JComponent = ToolbarDecorator.createDecorator(list)
        .setAddAction { addOrEdit(null) }
        .setEditAction { addOrEdit(list.selectedValue) }
        .setRemoveAction {
            val index = list.selectedIndex
            if (index >= 0) {
                model.remove(index)
                if (model.size() > 0) {
                    list.selectedIndex = index.coerceAtMost(model.size() - 1)
                }
            }
        }
        .setMoveUpAction {
            moveSelected(-1)
        }
        .setMoveDownAction {
            moveSelected(1)
        }
        .createPanel()
        .also { it.preferredSize = Dimension(420, 180) }

    fun load(storage: String) {
        model.clear()
        ConfigLoaderCompat.splitGroups(storage).forEach { model.addElement(ImportOrderGroup.fromStorage(it)) }
    }

    fun toStorage(): String {
        return (0 until model.size()).joinToString(";") { model.get(it).toStorage() }
    }

    private fun addOrEdit(existing: ImportOrderGroup?) {
        val dialog = ImportOrderGroupDialog(project, existing)
        if (!dialog.showAndGet()) {
            return
        }
        val created = dialog.result()
        if (existing == null) {
            val insertAt = (list.selectedIndex + 1).coerceAtLeast(0)
            if (insertAt >= model.size()) {
                model.addElement(created)
                list.selectedIndex = model.size() - 1
            } else {
                model.add(insertAt, created)
                list.selectedIndex = insertAt
            }
        } else {
            val index = list.selectedIndex
            if (index >= 0) {
                model.set(index, created)
            }
        }
    }

    private fun moveSelected(delta: Int) {
        val index = list.selectedIndex
        val target = index + delta
        if (index < 0 || target < 0 || target >= model.size()) {
            return
        }
        val item = model.remove(index)
        model.add(target, item)
        list.selectedIndex = target
    }
}

data class ImportOrderGroup(
    val prefixes: String,
    val staticImport: Boolean,
    val others: Boolean,
) {
    fun label(project: Project? = null): String = when {
        others -> EclipseFormatterBundle.message(project, "settings.import.group.others")
        staticImport && prefixes.isBlank() -> EclipseFormatterBundle.message(project, "settings.import.group.static")
        staticImport -> EclipseFormatterBundle.message(project, "settings.import.group.static.prefix", displayPrefixes())
        else -> displayPrefixes()
    }

    fun toStorage(): String = when {
        others -> ""
        staticImport && prefixes.isBlank() -> "\\#"
        staticImport -> "\\#${prefixes.trim()}"
        else -> prefixes.trim()
    }

    private fun displayPrefixes(): String = prefixes.split('|').joinToString(" | ") { it.trim() }.ifBlank { prefixes }

    companion object {
        fun fromStorage(raw: String): ImportOrderGroup {
            val value = raw.trim()
            if (value.isEmpty()) {
                return ImportOrderGroup("", staticImport = false, others = true)
            }
            if (value == "\\#" || value == "#" || value == "static ") {
                return ImportOrderGroup("", staticImport = true, others = false)
            }
            if (value.startsWith("\\#")) {
                return ImportOrderGroup(value.removePrefix("\\#"), staticImport = true, others = false)
            }
            if (value.startsWith("#")) {
                return ImportOrderGroup(value.removePrefix("#"), staticImport = true, others = false)
            }
            return ImportOrderGroup(value, staticImport = false, others = false)
        }
    }
}

private object ConfigLoaderCompat {
    fun splitGroups(storage: String): List<String> {
        if (storage.isEmpty()) {
            return emptyList()
        }
        return storage.split(';')
    }
}

private enum class ImportOrderKind {
    PREFIX,
    STATIC,
    OTHERS,
}

private class ImportOrderGroupDialog(
    private val project: Project?,
    existing: ImportOrderGroup?,
) : DialogWrapper(true) {
    private var kind: ImportOrderKind = when {
        existing?.others == true -> ImportOrderKind.OTHERS
        existing?.staticImport == true -> ImportOrderKind.STATIC
        else -> ImportOrderKind.PREFIX
    }
    private var prefixes = existing?.prefixes ?: ""
    private lateinit var dialogPanel: DialogPanel

    init {
        title = if (existing == null) {
            msg("settings.import.group.add")
        } else {
            msg("settings.import.group.edit")
        }
        init()
    }

    override fun createCenterPanel(): JComponent {
        dialogPanel = panel {
            lateinit var prefixKind: Cell<JRadioButton>
            lateinit var staticKind: Cell<JRadioButton>
            buttonsGroup(msg("settings.import.group.kind")) {
                row {
                    prefixKind = radioButton(
                        msg("settings.import.group.kind.prefix"),
                        ImportOrderKind.PREFIX,
                    ).comment(msg("settings.import.group.kind.prefix.comment"))
                }
                row {
                    staticKind = radioButton(
                        msg("settings.import.group.kind.static"),
                        ImportOrderKind.STATIC,
                    ).comment(msg("settings.import.group.kind.static.comment"))
                }
                row {
                    radioButton(
                        msg("settings.import.group.kind.others"),
                        ImportOrderKind.OTHERS,
                    ).comment(msg("settings.import.group.kind.others.comment"))
                }
            }.bind({ kind }, { kind = it })
            row(msg("settings.import.group.prefixes")) {
                textField()
                    .bindText({ prefixes }, { prefixes = it })
                    .align(AlignX.FILL)
                    .focused()
            }.visibleIf(orPredicate(prefixKind.selected, staticKind.selected))
        }
        return dialogPanel
    }

    override fun doValidate(): ValidationInfo? {
        dialogPanel.apply()
        if (kind == ImportOrderKind.PREFIX && prefixes.isBlank()) {
            return ValidationInfo(msg("settings.import.group.prefixes.required"))
        }
        return null
    }

    override fun doOKAction() {
        dialogPanel.apply()
        super.doOKAction()
    }

    fun result(): ImportOrderGroup {
        return when (kind) {
            ImportOrderKind.OTHERS -> ImportOrderGroup("", staticImport = false, others = true)
            ImportOrderKind.STATIC -> ImportOrderGroup(prefixes.trim(), staticImport = true, others = false)
            ImportOrderKind.PREFIX -> ImportOrderGroup(prefixes.trim(), staticImport = false, others = false)
        }
    }

    private fun msg(key: String, vararg params: Any): String {
        return EclipseFormatterBundle.message(project, key, *params)
    }

    private fun orPredicate(left: ComponentPredicate, right: ComponentPredicate): ComponentPredicate {
        return object : ComponentPredicate() {
            override fun invoke(): Boolean = left() || right()

            override fun addListener(listener: (Boolean) -> Unit) {
                val notify = { listener(invoke()) }
                left.addListener { notify() }
                right.addListener { notify() }
            }
        }
    }
}
