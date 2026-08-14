package dev.scottluo.eclipseformatter.imports

import com.intellij.lang.ImportOptimizer
import com.intellij.openapi.command.WriteCommandAction
import com.intellij.openapi.util.EmptyRunnable
import com.intellij.psi.PsiDocumentManager
import com.intellij.psi.PsiFile
import com.intellij.psi.PsiJavaFile
import dev.scottluo.eclipseformatter.EclipseFormatterBundle
import dev.scottluo.eclipseformatter.format.SpotlessJavaPipeline
import dev.scottluo.eclipseformatter.notify.FormatterNotifier
import dev.scottluo.eclipseformatter.settings.EclipseFormatterSettings
import java.io.File

class EclipseImportOptimizer : ImportOptimizer {
    override fun supports(file: PsiFile): Boolean {
        val settings = EclipseFormatterSettings.getInstance(file.project).state
        return file is PsiJavaFile && settings.formatterEnabled && settings.importOrganizeEnabled
    }

    override fun processFile(file: PsiFile): Runnable {
        if (file !is PsiJavaFile) {
            return EmptyRunnable.getInstance()
        }
        val settings = EclipseFormatterSettings.getInstance(file.project).state
        if (!settings.formatterEnabled || !settings.importOrganizeEnabled) {
            return EmptyRunnable.getInstance()
        }
        return Runnable {
            try {
                val document = PsiDocumentManager.getInstance(file.project).getDocument(file) ?: return@Runnable
                val original = document.text
                val updated = SpotlessJavaPipeline.applyImportsOnly(
                    original,
                    file.virtualFile?.path?.let { File(it) },
                    settings,
                )
                if (updated != original) {
                    WriteCommandAction.runWriteCommandAction(file.project) {
                        document.setText(updated)
                        PsiDocumentManager.getInstance(file.project).commitDocument(document)
                    }
                }
            } catch (e: Exception) {
                FormatterNotifier.error(
                    file.project,
                    EclipseFormatterBundle.message(
                        file.project,
                        "error.import.failed",
                        e.message ?: e.javaClass.simpleName,
                    ),
                )
            }
        }
    }
}
