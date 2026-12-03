package app.hub

import org.junit.Assert.assertEquals
import org.junit.Test

class UiFormattingTest {
    @Test
    fun formatsBytesAndKilobytes() {
        assertEquals("0 B", formatSize(0))
        assertEquals("512 B", formatSize(512))
        assertEquals("1023 B", formatSize(1023))
        assertEquals("1 KB", formatSize(1024))
    }

    @Test
    fun formatsMegabytesToOneDecimalPlace() {
        assertEquals("1.0 MB", formatSize(1024L * 1024L))
        assertEquals("1.5 MB", formatSize(1536L * 1024L))
        assertEquals("2.0 MB", formatSize(2L * 1024L * 1024L))
        assertEquals("1023 KB", formatSize(1024L * 1024L - 1L))
    }
}
