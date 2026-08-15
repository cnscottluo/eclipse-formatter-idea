package dev.scottluo.eclipseformatter.notify

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class FormatterNotifierTest {
    @Test
    fun `formats elapsed time in milliseconds and seconds`() {
        assertEquals("86 ms", formatElapsedTime(86_000_000))
        assertEquals("1.24 s", formatElapsedTime(1_240_000_000))
    }
}
