package dev.scottluo.eclipseformatter.format

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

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
