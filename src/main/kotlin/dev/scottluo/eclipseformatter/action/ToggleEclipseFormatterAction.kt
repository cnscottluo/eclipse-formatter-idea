package dev.scottluo.eclipseformatter.action

import com.intellij.icons.AllIcons
import com.intellij.openapi.actionSystem.ActionUpdateThread
import com.intellij.openapi.actionSystem.AnActionEvent
import com.intellij.openapi.project.DumbAwareAction
import dev.scottluo.eclipseformatter.EclipseFormatterBundle
import dev.scottluo.eclipseformatter.settings.EclipseFormatterSettings
import dev.scottluo.eclipseformatter.ui.FormatterStatusBarWidget

class ToggleEclipseFormatterAction : DumbAwareAction() {
    override fun actionPerformed(e: AnActionEvent) {
        val project = e.project ?: return
        val state = EclipseFormatterSettings.getInstance(project).state
        state.formatterEnabled = !state.formatterEnabled
        FormatterStatusBarWidget.refresh(project)
    }

    override fun update(e: AnActionEvent) {
        val project = e.project
        e.presentation.isEnabledAndVisible = project != null
        if (project == null) {
            return
        }
        val enabled = EclipseFormatterSettings.getInstance(project).state.formatterEnabled
        e.presentation.text = if (enabled) {
            EclipseFormatterBundle.message(project, "action.use.intellij")
        } else {
            EclipseFormatterBundle.message(project, "action.use.eclipse")
        }
        e.presentation.description = EclipseFormatterBundle.message(project, "action.toggle.description")
        e.presentation.icon = if (enabled) AllIcons.Actions.PrettyPrint else AllIcons.Actions.Lightning
    }

    override fun getActionUpdateThread(): ActionUpdateThread = ActionUpdateThread.BGT
}
