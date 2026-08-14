package dev.scottluo.eclipseformatter.ui

import com.intellij.ide.highlighter.JavaFileType
import com.intellij.openapi.fileEditor.FileEditorManager
import com.intellij.openapi.fileEditor.FileEditorManagerEvent
import com.intellij.openapi.fileEditor.FileEditorManagerListener
import com.intellij.openapi.project.Project
import com.intellij.openapi.util.Disposer
import com.intellij.openapi.vfs.VirtualFile
import com.intellij.openapi.wm.StatusBar
import com.intellij.openapi.wm.StatusBarWidget
import com.intellij.openapi.wm.StatusBarWidgetFactory
import com.intellij.openapi.wm.WindowManager
import com.intellij.util.Consumer
import dev.scottluo.eclipseformatter.EclipseFormatterBundle
import dev.scottluo.eclipseformatter.settings.EclipseFormatterSettings
import java.awt.Component
import java.awt.event.MouseEvent

class FormatterStatusBarWidgetFactory : StatusBarWidgetFactory {
    override fun getId(): String = FormatterStatusBarWidget.ID

    override fun getDisplayName(): String = EclipseFormatterBundle.message("statusbar.display.name")

    override fun isAvailable(project: Project): Boolean = true

    override fun createWidget(project: Project): StatusBarWidget = FormatterStatusBarWidget(project)

    override fun disposeWidget(widget: StatusBarWidget) {
        Disposer.dispose(widget)
    }

    override fun canBeEnabledOn(statusBar: StatusBar): Boolean = true
}

class FormatterStatusBarWidget(private val project: Project) : StatusBarWidget, StatusBarWidget.TextPresentation {
    private var statusBar: StatusBar? = null

    init {
        project.messageBus.connect(this).subscribe(
            FileEditorManagerListener.FILE_EDITOR_MANAGER,
            object : FileEditorManagerListener {
                override fun selectionChanged(event: FileEditorManagerEvent) {
                    refreshBar()
                }
            },
        )
    }

    override fun ID(): String = ID

    override fun getPresentation(): StatusBarWidget.WidgetPresentation = this

    override fun install(statusBar: StatusBar) {
        this.statusBar = statusBar
    }

    override fun dispose() {
        statusBar = null
    }

    override fun getAlignment(): Float = Component.CENTER_ALIGNMENT

    override fun getText(): String {
        if (!javaFileSelected()) {
            return ""
        }
        return if (enabled()) {
            EclipseFormatterBundle.message(project, "statusbar.eclipse")
        } else {
            EclipseFormatterBundle.message(project, "statusbar.intellij")
        }
    }

    override fun getTooltipText(): String {
        if (!javaFileSelected()) {
            return ""
        }
        return if (enabled()) {
            EclipseFormatterBundle.message(project, "statusbar.eclipse.tooltip")
        } else {
            EclipseFormatterBundle.message(project, "statusbar.intellij.tooltip")
        }
    }

    override fun getClickConsumer(): Consumer<MouseEvent> {
        return Consumer {
            if (!javaFileSelected()) {
                return@Consumer
            }
            val state = EclipseFormatterSettings.getInstance(project).state
            state.formatterEnabled = !state.formatterEnabled
            refreshBar()
        }
    }

    private fun enabled(): Boolean = EclipseFormatterSettings.getInstance(project).state.formatterEnabled

    private fun javaFileSelected(): Boolean = isJavaFile(selectedFile())

    private fun selectedFile(): VirtualFile? {
        return FileEditorManager.getInstance(project).selectedEditor?.file
            ?: FileEditorManager.getInstance(project).selectedFiles.firstOrNull()
    }

    private fun refreshBar() {
        statusBar?.updateWidget(ID)
    }

    companion object {
        const val ID: String = "EclipseFormatterWidget"

        fun refresh(project: Project) {
            WindowManager.getInstance().getStatusBar(project)?.updateWidget(ID)
        }

        fun isJavaFile(file: VirtualFile?): Boolean {
            return file != null && file.isValid && file.fileType == JavaFileType.INSTANCE
        }
    }
}
