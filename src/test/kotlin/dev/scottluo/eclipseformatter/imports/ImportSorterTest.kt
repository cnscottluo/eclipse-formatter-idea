package dev.scottluo.eclipseformatter.imports

import org.junit.jupiter.api.Assertions.assertEquals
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
        val sorted = ImportSorter.sort(imports, listOf("java|javax", "org"))
        assertEquals(listOf("java.util.List", "javax.inject.Inject", "", "org.junit.Test", "", "com.example.App"), sorted)
    }

    @Test
    fun `prefers longer package match`() {
        val sorted = ImportSorter.sort(listOf("com.Simple", "com.example.App"), listOf("com.example", "com"))
        assertEquals(listOf("com.example.App", "", "com.Simple"), sorted)
    }
}
