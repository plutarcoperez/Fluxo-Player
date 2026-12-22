package com.ppf.fluxo.ui.library

import org.junit.Assert.assertEquals
import org.junit.Test

class ScanNumberFormatTest {

    @Test
    fun `formats thousands with dots`() {
        assertEquals("0", 0.formatWithDots())
        assertEquals("12", 12.formatWithDots())
        assertEquals("1.234", 1234.formatWithDots())
        assertEquals("3.994", 3994.formatWithDots())
        assertEquals("1.234.567", 1234567.formatWithDots())
    }
}
