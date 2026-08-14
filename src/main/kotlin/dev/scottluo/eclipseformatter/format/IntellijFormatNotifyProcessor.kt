package dev.scottluo.eclipseformatter.format

import com.intellij.ide.highlighter.JavaFileType
import com.intellij.openapi.util.TextRange
import com.intellij.psi.PsiElement
import com.intellij.psi.PsiFile
import com.intellij.psi.codeStyle.CodeStyleSettings
import com.intellij.psi.impl.source.codeStyle.PostFormatProcessor
import dev.scottluo.eclipseformatter.notify.FormatterNotifier
import dev.scottluo.eclipseformatter.settings.EclipseFormatterSettings
import java.util.concurrent.ConcurrentHashMap

class IntellijFormatNotifyProcessor : PostFormatProcessor {
    override fun processElement(source: PsiElement, settings: CodeStyleSettings): PsiElement = source

    override fun processText(source: PsiFile, rangeToReformat: TextRange, settings: CodeStyleSettings): TextRange {
        val project = source.project
        val state = EclipseFormatterSettings.getInstance(project).state
        val virtualFile = source.virtualFile
        if (!state.formatterEnabled || source.fileType == JavaFileType.INSTANCE || virtualFile == null) {
            return rangeToReformat
        }
        val now = System.currentTimeMillis()
        prune(now)
        val previous = lastNotified.put(virtualFile.path, now)
        if (previous == null || now - previous > DEBOUNCE_MS) {
            FormatterNotifier.intellijForNonJava(project, source)
        }
        return rangeToReformat
    }

    private companion object {
        const val DEBOUNCE_MS = 800L
        const val MAX_TRACKED = 256
        val lastNotified = ConcurrentHashMap<String, Long>()

        fun prune(now: Long) {
            if (lastNotified.size <= MAX_TRACKED) {
                return
            }
            val cutoff = now - DEBOUNCE_MS * 4
            lastNotified.entries.removeIf { it.value < cutoff }
        }
    }
}
