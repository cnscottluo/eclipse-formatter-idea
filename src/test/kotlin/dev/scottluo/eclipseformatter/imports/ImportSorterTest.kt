package dev.scottluo.eclipseformatter.imports

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class ImportSorterTest {
    @Test
    fun `groups imports by eclipse order and appends unmatched`() {
        val imports = listOf(
            "com.example.App",
            "java.util.List",
            "javax.inject.Inject",
            "org.junit.Test",
        )
        val sorted = ImportSorter.sort(imports, listOf("java", "javax", "org", "com"), naturalOrder())
        val text = sorted.joinToString("")
        assertTrue(text.indexOf("java.util.List") < text.indexOf("javax.inject.Inject"))
        assertTrue(text.indexOf("javax.inject.Inject") < text.indexOf("org.junit.Test"))
        assertTrue(text.indexOf("org.junit.Test") < text.indexOf("com.example.App"))
    }

    @Test
    fun `prefers longer package match`() {
        assertEquals("com.example", ImportSorter.betterMatching("com", "com.example", "com.example.App"))
    }
}
