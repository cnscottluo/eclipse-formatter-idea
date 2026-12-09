package dev.scottluo.eclipseformatter.format

import com.intellij.openapi.application.WriteIntentReadAction
import com.intellij.openapi.command.WriteCommandAction
import com.intellij.openapi.editor.Document
import com.intellij.openapi.fileEditor.FileDocumentManager
import com.intellij.openapi.project.ProjectLocator
import com.intellij.openapi.vfs.LocalFileSystem
import com.intellij.testFramework.PlatformTestUtil
import com.intellij.testFramework.junit5.RunInEdt
import com.intellij.testFramework.junit5.TestApplication
import com.intellij.testFramework.junit5.fixture.TestFixtures
import com.intellij.testFramework.junit5.fixture.projectFixture
import dev.scottluo.eclipseformatter.settings.EclipseFormatterSettings
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path

class EclipseFormatOnSaveListenerTest {
    @Test
    fun `does not replace unchanged text`() {
        assertNull(textChange("class Sample {}", "class Sample {}"))
    }

    @Test
    fun `replaces only the changed range`() {
        assertEquals(TextChange(3, 6, "NEW"), textChange("abcOLDxyz", "abcNEWxyz"))
        assertEquals(TextChange(3, 3, "-"), textChange("abcxyz", "abc-xyz"))
        assertEquals(TextChange(3, 4, ""), textChange("abc-xyz", "abcxyz"))
    }
}

@TestApplication
@TestFixtures
@RunInEdt(allMethods = true)
class EclipseFormatOnSaveIntegrationTest {
    private val project by projectFixture()

    @Test
    fun `saves java formatted with the eclipse formatter selected by an epf`(@TempDir directory: Path) {
        val config = requireNotNull(javaClass.getResource("/fixtures/mechanic-formatter.epf"))
        EclipseFormatterSettings.getInstance(project).state.apply {
            formatterEnabled = true
            formatOnSaveEnabled = true
            notifyEnabled = false
            importOrganizeEnabled = false
            formatterConfigPath = Path.of(config.toURI()).toString()
        }
        val source = Files.writeString(directory.resolve("Sample.java"), "class Sample {}")
        val file = requireNotNull(LocalFileSystem.getInstance().refreshAndFindFileByNioFile(source))
        val documents = FileDocumentManager.getInstance()
        val document = WriteIntentReadAction.compute<Document, RuntimeException> {
            requireNotNull(documents.getDocument(file))
        }
        WriteCommandAction.runWriteCommandAction(project, Runnable { document.setText("class Sample{int x;}") })
        ProjectLocator.withPreferredProject(file, project).use {
            WriteIntentReadAction.run(Runnable { documents.saveDocument(document) })
        }

        val expected = "class Sample {\n  int x;\n}"
        PlatformTestUtil.waitWithEventsDispatching(
            { "Expected formatted Java on disk, found: ${Files.readString(source)}" },
            { Files.readString(source).trimEnd() == expected },
            10,
        )
        assertEquals(expected, document.text.trimEnd())
    }
}
