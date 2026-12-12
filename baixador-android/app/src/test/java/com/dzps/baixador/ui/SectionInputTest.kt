package com.dzps.baixador.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class SectionInputTest {

    @Test
    fun disabledMeansWholeVideo() {
        assertEquals(Triple(null, null, null), SectionInput(false, "1:00", "2:00").parse(300))
    }

    @Test
    fun validRanges() {
        assertEquals(Triple(90L, 165L, null), SectionInput(true, "1:30", "2:45").parse(300))
        assertEquals(Triple(null, 45L, null), SectionInput(true, "", "0:45").parse(300))
        assertEquals(Triple(60L, null, null), SectionInput(true, "1:00", "").parse(300))
        // Fim depois da duração = até o final
        assertEquals(Triple(60L, null, null), SectionInput(true, "1:00", "9:00").parse(300))
    }

    @Test
    fun invalidRanges() {
        assertNotNull(SectionInput(true, "2:00", "1:00").parse(300).third)
        assertNotNull(SectionInput(true, "", "").parse(300).third)
        assertNotNull(SectionInput(true, "abc", "").parse(300).third)
        assertNotNull(SectionInput(true, "6:00", "").parse(300).third)
        assertNull(SectionInput(true, "6:00", "").parse(null).third) // duração desconhecida
    }
}
