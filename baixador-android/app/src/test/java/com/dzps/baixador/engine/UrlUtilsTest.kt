package com.dzps.baixador.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UrlUtilsTest {
    @Test
    fun extractsUrlFromSharedText() {
        assertEquals(
            "https://youtu.be/dQw4w9WgXcQ?si=abc",
            UrlUtils.extractUrl("Olha isso! https://youtu.be/dQw4w9WgXcQ?si=abc"),
        )
        assertEquals(
            "https://www.instagram.com/reel/C1a2b3/?igsh=xyz",
            UrlUtils.extractUrl("https://www.instagram.com/reel/C1a2b3/?igsh=xyz."),
        )
        assertNull(UrlUtils.extractUrl("sem link aqui"))
        assertNull(UrlUtils.extractUrl(null))
    }

    @Test
    fun detectsPlatform() {
        assertEquals(Platform.YOUTUBE, UrlUtils.platformOf("https://youtu.be/abc"))
        assertEquals(Platform.YOUTUBE, UrlUtils.platformOf("https://m.youtube.com/watch?v=abc"))
        assertEquals(Platform.YOUTUBE, UrlUtils.platformOf("https://music.youtube.com/watch?v=abc"))
        assertEquals(Platform.YOUTUBE, UrlUtils.platformOf("https://www.youtube.com/shorts/abc"))
        assertEquals(Platform.INSTAGRAM, UrlUtils.platformOf("https://www.instagram.com/p/abc/"))
        assertEquals(Platform.INSTAGRAM, UrlUtils.platformOf("https://instagram.com/reel/abc"))
        assertEquals(Platform.OTHER, UrlUtils.platformOf("https://vimeo.com/123"))
        assertEquals(Platform.OTHER, UrlUtils.platformOf("https://notyoutube.com/x"))
    }

    @Test
    fun validatesUrls() {
        assertTrue(UrlUtils.isValidHttpUrl("https://youtu.be/abc"))
        assertFalse(UrlUtils.isValidHttpUrl("youtu.be/abc"))
        assertFalse(UrlUtils.isValidHttpUrl("ftp://x.com/a"))
    }
}
