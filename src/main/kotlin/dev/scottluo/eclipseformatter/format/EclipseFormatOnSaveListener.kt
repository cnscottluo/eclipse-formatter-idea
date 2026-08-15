package dev.scottluo.eclipseformatter.format

import com.intellij.ide.highlighter.JavaFileType
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.command.WriteCommandAction
import com.intellij.openapi.editor.Document
import com.intellij.openapi.fileEditor.FileDocumentManager
import com.intellij.openapi.fileEditor.FileDocumentManagerListener
import com.intellij.openapi.project.Project
import com.intellij.openapi.project.ProjectLocator
import dev.scottluo.eclipseformatter.EclipseFormatterBundle
import dev.scottluo.eclipseformatter.notify.FormatterNotifier
import dev.scottluo.eclipseformatter.settings.EclipseFormatterSettings
import dev.scottluo.eclipseformatter.settings.EclipseFormatterState
import java.io.File
import java.util.concurrent.ConcurrentHashMap

class EclipseFormatOnSaveListener : FileDocumentManagerListener {
    private val formattingDocuments = ConcurrentHashMap.newKeySet<Document>()

    override fun beforeDocumentSaving(document: Document) {
        if (document in formattingDocuments) {
            return
        }
        val request = createRequest(document) ?: return
        if (!formattingDocuments.add(document)) {
            return
        }
        ApplicationManager.getApplication().executeOnPooledThread {
            val startedAt = System.nanoTime()
            try {
                val formatted = SpotlessJavaPipeline.apply(request.text, request.file, request.state)
                ApplicationManager.getApplication().invokeLater {
                    applyResult(document, request, formatted, startedAt)
                }
            } catch (e: Exception) {
                formattingDocuments.remove(document)
                FormatterNotifier.error(
                    request.project,
                    e.message ?: EclipseFormatterBundle.message(request.project, "error.format.failed", ""),
                )
            }
        }
    }

    private fun createRequest(document: Document): FormatRequest? {
        val fileDocumentManager = FileDocumentManager.getInstance()
        if (fileDocumentManager.isPartialPreviewOfALargeFile(document)) {
            return null
        }
        val virtualFile = fileDocumentManager.getFile(document)
            ?.takeIf { it.isValid && it.fileType == JavaFileType.INSTANCE }
            ?: return null
        val project = ProjectLocator.getInstance().guessProjectForFile(virtualFile)
            ?.takeIf { !it.isDisposed }
            ?: return null
        val state = EclipseFormatterSettings.getInstance(project).state
        if (!state.formatterEnabled || !state.formatOnSaveEnabled) {
            return null
        }
        return FormatRequest(
            project = project,
            file = File(virtualFile.path),
            text = document.immutableCharSequence.toString(),
            modificationStamp = document.modificationStamp,
            state = state.snapshot(),
        )
    }

    private fun applyResult(document: Document, request: FormatRequest, formatted: String, startedAt: Long) {
        try {
            if (request.project.isDisposed || document.modificationStamp != request.modificationStamp) {
                return
            }
            val state = EclipseFormatterSettings.getInstance(request.project).state
            if (!state.formatterEnabled || !state.formatOnSaveEnabled) {
                return
            }
            val change = textChange(request.text, formatted) ?: return
            var applied = false
            WriteCommandAction.runWriteCommandAction(
                request.project,
                EclipseFormatterBundle.message(request.project, "action.format.on.save"),
                null,
                Runnable {
                    if (document.modificationStamp == request.modificationStamp) {
                        document.replaceString(change.startOffset, change.endOffset, change.replacement)
                        applied = true
                    }
                },
            )
            if (applied) {
                FileDocumentManager.getInstance().saveDocument(document)
                FormatterNotifier.success(request.project, request.file.name, System.nanoTime() - startedAt)
            }
        } finally {
            formattingDocuments.remove(document)
        }
    }
}

private data class FormatRequest(
    val project: Project,
    val file: File,
    val text: String,
    val modificationStamp: Long,
    val state: EclipseFormatterState,
)

internal data class TextChange(
    val startOffset: Int,
    val endOffset: Int,
    val replacement: String,
)

internal fun textChange(before: String, after: String): TextChange? {
    if (before == after) {
        return null
    }
    var start = 0
    val commonLength = minOf(before.length, after.length)
    while (start < commonLength && before[start] == after[start]) {
        start++
    }
    var beforeEnd = before.length
    var afterEnd = after.length
    while (beforeEnd > start && afterEnd > start && before[beforeEnd - 1] == after[afterEnd - 1]) {
        beforeEnd--
        afterEnd--
    }
    return TextChange(start, beforeEnd, after.substring(start, afterEnd))
}
