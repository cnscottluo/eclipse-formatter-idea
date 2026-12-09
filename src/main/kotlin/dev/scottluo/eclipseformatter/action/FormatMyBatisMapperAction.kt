    package dev.scottluo.eclipseformatter.action

import com.intellij.openapi.actionSystem.ActionUpdateThread
import com.intellij.openapi.actionSystem.AnActionEvent
import com.intellij.openapi.actionSystem.CommonDataKeys
import com.intellij.openapi.application.ReadAction
import com.intellij.openapi.command.WriteCommandAction
import com.intellij.openapi.fileEditor.FileDocumentManager
import com.intellij.openapi.progress.ProgressManager
import com.intellij.openapi.project.DumbAwareAction
import com.intellij.openapi.ui.Messages
import com.intellij.psi.PsiDocumentManager
import com.intellij.psi.xml.XmlFile
import dev.scottluo.eclipseformatter.EclipseFormatterBundle
import dev.scottluo.eclipseformatter.format.MapperFormatting
import dev.scottluo.eclipseformatter.format.formatMapper
import dev.scottluo.eclipseformatter.format.myBatisMapper

class FormatMyBatisMapperAction : DumbAwareAction() {
    override fun getActionUpdateThread(): ActionUpdateThread = ActionUpdateThread.BGT

    override fun update(e: AnActionEvent) {
        val file = e.getData(CommonDataKeys.PSI_FILE) as? XmlFile
        val editor = e.getData(CommonDataKeys.EDITOR)
        e.presentation.isEnabledAndVisible = editor != null && file?.myBatisMapper != null
        if (e.presentation.isVisible) {
            e.presentation.text = EclipseFormatterBundle.message(
                e.project, "action.io.github.cnscottluo.eclipseformatter.FormatMyBatisMapper.text",
            )
        }
    }

    override fun actionPerformed(e: AnActionEvent) {
        val project = e.project ?: return
        val editor = e.getData(CommonDataKeys.EDITOR) ?: return
        val document = editor.document
        val psi = PsiDocumentManager.getInstance(project)
        val file = psi.getPsiFile(document) as? XmlFile ?: return
        if (!FileDocumentManager.getInstance().requestWriting(document, project)) {
            return
        }
        psi.commitDocument(document)
        val mapper = file.myBatisMapper ?: return
        val stamp = document.modificationStamp
        val title = EclipseFormatterBundle.message(
            project, "action.io.github.cnscottluo.eclipseformatter.FormatMyBatisMapper.text",
        )
        var result: MapperFormatting? = null
        val finished = ProgressManager.getInstance().runProcessWithProgressSynchronously(Runnable {
            result = ReadAction.compute<MapperFormatting?, RuntimeException> {
                if (!mapper.isValid || document.modificationStamp != stamp) {
                    null
                } else {
                    formatMapper(mapper, document.immutableCharSequence)
                }
            }
        }, title, true, project)
        val formatting = result?.takeIf { finished && document.modificationStamp == stamp } ?: return
        if (formatting.edits.isNotEmpty()) {
            WriteCommandAction.runWriteCommandAction(project, title, null, Runnable {
                for (edit in formatting.edits.asReversed()) {
                    document.replaceString(edit.range.startOffset, edit.range.endOffset, edit.text)
                }
            }, file)
        }
        if (formatting.skippedIds.isNotEmpty()) {
            Messages.showWarningDialog(
                project,
                EclipseFormatterBundle.message(project, "action.mybatis.skipped", formatting.skippedIds.joinToString()),
                title,
            )
        }
    }
}
