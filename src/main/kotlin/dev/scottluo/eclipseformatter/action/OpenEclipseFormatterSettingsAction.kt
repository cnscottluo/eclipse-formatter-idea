package dev.scottluo.eclipseformatter.action

import com.intellij.openapi.actionSystem.ActionUpdateThread
import com.intellij.openapi.actionSystem.AnActionEvent
import com.intellij.openapi.options.ShowSettingsUtil
import com.intellij.openapi.project.DumbAwareAction
import dev.scottluo.eclipseformatter.EclipseFormatterBundle
import dev.scottluo.eclipseformatter.settings.EclipseFormatterConfigurable

class OpenEclipseFormatterSettingsAction : DumbAwareAction() {
    override fun actionPerformed(e: AnActionEvent) {
        val project = e.project ?: return
        ShowSettingsUtil.getInstance().showSettingsDialog(project, EclipseFormatterConfigurable::class.java)
    }

    override fun update(e: AnActionEvent) {
        e.presentation.isEnabledAndVisible = e.project != null
        e.presentation.text = EclipseFormatterBundle.message(e.project, "action.open.settings")
        e.presentation.description = EclipseFormatterBundle.message(e.project, "action.open.settings.description")
    }

    override fun getActionUpdateThread(): ActionUpdateThread = ActionUpdateThread.BGT
}
