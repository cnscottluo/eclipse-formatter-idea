package dev.scottluo.eclipseformatter.format

import com.intellij.openapi.components.Service
import com.intellij.openapi.components.service
import com.intellij.openapi.project.Project
import com.intellij.psi.PsiFile
import dev.scottluo.eclipseformatter.settings.EclipseFormatterSettings

@Service(Service.Level.PROJECT)
class EclipseFormatterEngine(private val project: Project) {
    fun format(psiFile: PsiFile, text: String): String {
        val settings = EclipseFormatterSettings.getInstance(project).state
        val file = psiFile.virtualFile?.path?.let { java.io.File(it) }
        return SpotlessJavaPipeline.apply(text, file, settings)
    }

    companion object {
        fun getInstance(project: Project): EclipseFormatterEngine = project.service()
    }
}
