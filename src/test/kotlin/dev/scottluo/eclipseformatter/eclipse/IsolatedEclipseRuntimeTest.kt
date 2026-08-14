package dev.scottluo.eclipseformatter.eclipse

import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.nio.file.Files
import java.nio.file.Path

class IsolatedEclipseRuntimeTest {
    @Test
    fun `formats a compilation unit with bundled Eclipse 2026-03`() {
        val home = requireNotNull(System.getProperty("eclipse.jdt.home"))
        require(Files.isDirectory(Path.of(home)))

        val runtime = IsolatedEclipseRuntime.fromHome(Path.of(home))
        val formatter = runtime.createFormatter(runtime.eclipseDefaultOptions())
        val source = "public class Sample{int x;void m(){if(x>0){x++;}}}"
        val formatted = formatter.format(source, 0, source.length, "\n", "21")
        assertNotEquals(source, formatted)
        assertTrue(formatted.contains("public class Sample"))
        assertTrue(formatted.contains("int x;"))
    }
}
