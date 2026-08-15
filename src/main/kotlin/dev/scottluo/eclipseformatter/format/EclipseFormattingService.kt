package dev.scottluo.eclipseformatter.format

import com.intellij.formatting.service.AsyncDocumentFormattingService
import com.intellij.formatting.service.AsyncFormattingRequest
import com.intellij.formatting.service.FormattingService
import com.intellij.ide.highlighter.JavaFileType
import com.intellij.psi.PsiFile
import com.intellij.openapi.diagnostic.Logger
import dev.scottluo.eclipseformatter.EclipseFormatterBundle
import dev.scottluo.eclipseformatter.notify.FormatterNotifier
import dev.scottluo.eclipseformatter.settings.EclipseFormatterSettings
import java.util.EnumSet

class EclipseFormattingService : AsyncDocumentFormattingService() {
    private val log = Logger.getInstance(EclipseFormattingService::class.java)

    override fun canFormat(file: PsiFile): Boolean {
        val settings = EclipseFormatterSettings.getInstance(file.project).state
        return settings.formatterEnabled && file.fileType == JavaFileType.INSTANCE && file.virtualFile != null
    }

    override fun createFormattingTask(formattingRequest: AsyncFormattingRequest): FormattingTask {
        val context = formattingRequest.context
        val psiFile = context.containingFile
        return object : FormattingTask {
            override fun run() {
                val startedAt = System.nanoTime()
                try {
                    val formatted = EclipseFormatterEngine.getInstance(psiFile.project)
                        .format(psiFile, formattingRequest.documentText)
                    log.info("Formatted ${psiFile.name} with Eclipse JDT 2026-03")
                    FormatterNotifier.success(psiFile.project, psiFile, System.nanoTime() - startedAt)
                    formattingRequest.onTextReady(formatted)
                } catch (e: FormatterException) {
                    formattingRequest.onError(
                        EclipseFormatterBundle.message(psiFile.project, "error.title"),
                        e.message ?: EclipseFormatterBundle.message(psiFile.project, "error.format.failed", ""),
                    )
                } catch (e: Exception) {
                    formattingRequest.onError(
                        EclipseFormatterBundle.message(psiFile.project, "error.title"),
                        EclipseFormatterBundle.message(
                            psiFile.project,
                            "error.format.failed",
                            e.message ?: e.javaClass.simpleName,
                        ),
                    )
                }
            }

            override fun cancel(): Boolean = false
        }
    }

    override fun getNotificationGroupId(): String = EclipseFormatterBundle.NOTIFICATION_GROUP_ID

    override fun getName(): String = EclipseFormatterBundle.message("settings.display.name")

    override fun getFeatures(): Set<FormattingService.Feature> {
        return EnumSet.of(FormattingService.Feature.AD_HOC_FORMATTING)
    }
}
