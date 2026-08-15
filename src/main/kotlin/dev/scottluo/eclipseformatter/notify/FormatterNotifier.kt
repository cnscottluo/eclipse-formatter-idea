package dev.scottluo.eclipseformatter.notify

import com.intellij.notification.NotificationGroupManager
import com.intellij.notification.NotificationType
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.project.Project
import com.intellij.psi.PsiFile
import dev.scottluo.eclipseformatter.EclipseFormatterBundle
import dev.scottluo.eclipseformatter.settings.EclipseFormatterSettings
import java.util.Locale
import java.util.concurrent.TimeUnit

object FormatterNotifier {
    fun success(project: Project, file: PsiFile, elapsedNanos: Long) {
        success(project, file.name, elapsedNanos)
    }

    fun success(project: Project, fileName: String, elapsedNanos: Long) {
        show(
            project,
            EclipseFormatterBundle.message(project, "notify.success.title"),
            EclipseFormatterBundle.message(
                project,
                "notify.success.content",
                fileName,
                formatElapsedTime(elapsedNanos),
            ),
        )
    }

    fun intellijForNonJava(project: Project, file: PsiFile) {
        show(
            project,
            EclipseFormatterBundle.message(project, "notify.intellij.nonjava.title"),
            EclipseFormatterBundle.message(project, "notify.intellij.nonjava.content", file.name),
        )
    }

    fun error(project: Project, content: String) {
        show(
            project,
            EclipseFormatterBundle.message(project, "error.title"),
            content,
            NotificationType.ERROR,
            honorNotifySetting = false,
        )
    }

    private fun show(
        project: Project,
        title: String,
        content: String,
        type: NotificationType = NotificationType.INFORMATION,
        honorNotifySetting: Boolean = true,
    ) {
        if (honorNotifySetting && !EclipseFormatterSettings.getInstance(project).state.notifyEnabled) {
            return
        }
        ApplicationManager.getApplication().invokeLater {
            if (project.isDisposed) {
                return@invokeLater
            }
            NotificationGroupManager.getInstance()
                .getNotificationGroup(EclipseFormatterBundle.NOTIFICATION_GROUP_ID)
                .createNotification(title, content, type)
                .notify(project)
        }
    }
}

internal fun formatElapsedTime(elapsedNanos: Long): String {
    val elapsedMillis = TimeUnit.NANOSECONDS.toMillis(elapsedNanos)
    return if (elapsedMillis < 1_000) {
        "$elapsedMillis ms"
    } else {
        String.format(Locale.ROOT, "%.2f s", elapsedNanos / 1_000_000_000.0)
    }
}
