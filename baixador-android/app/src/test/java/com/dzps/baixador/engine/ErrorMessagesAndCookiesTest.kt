package com.dzps.baixador.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ErrorMessagesAndCookiesTest {

    @Test
    fun youtubeBotCheckIsNotMistakenForInstagramLogin() {
        val raw = "ERROR: [youtube] abc: Sign in to confirm you're not a bot. Use --cookies-from-browser or --cookies for the authentication."
        assertTrue(ErrorMessages.friendly(raw).contains("YouTube"))
    }

    @Test
    fun instagramLoginRequired() {
        val raw = "ERROR: [Instagram] C1: Requested content is not available, rate-limit reached or login required. Use --cookies"
        assertTrue(ErrorMessages.friendly(raw).contains("Instagram pediu login"))
    }

    @Test
    fun unknownErrorShowsLastErrorLine() {
        val raw = "WARNING: x\nERROR: [generic] abcdef: Coisa estranha aconteceu"
        assertEquals("Coisa estranha aconteceu", ErrorMessages.friendly(raw))
    }

    @Test
    fun cookieHeaderToNetscape() {
        val out = CookieStore.toNetscape("csrftoken=abc; sessionid=123%3Axyz; ds_user_id=42", ".instagram.com", 1000)
        val lines = out.trim().lines()
        assertEquals("# Netscape HTTP Cookie File", lines[0])
        assertEquals(4, lines.size)
        assertTrue(lines.contains(".instagram.com\tTRUE\t/\tTRUE\t${1000 + 365L * 24 * 3600}\tsessionid\t123%3Axyz"))
    }
}
