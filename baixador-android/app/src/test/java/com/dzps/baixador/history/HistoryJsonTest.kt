package com.dzps.baixador.history

import com.dzps.baixador.engine.ErrorKind
import com.dzps.baixador.engine.Mode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HistoryJsonTest {

    @Test
    fun roundTrip() {
        val entries = listOf(
            HistoryEntry(
                id = "a", url = "https://youtu.be/x", title = "Título \"com\" aspas", mode = Mode.AUDIO,
                qualityLabel = "320 kbps · trecho 1:30–2:45", thumbnail = "https://i.ytimg.com/vi/x/hqdefault.jpg",
                finishedAt = 123, success = true,
                files = listOf(SavedFile("content://media/external/downloads/1", "a.mp3", "audio/mpeg")),
                audioKbps = 320, sectionStart = 90, sectionEnd = 165,
            ),
            HistoryEntry(
                id = "b", url = "https://instagram.com/p/y", title = "Post", mode = Mode.VIDEO,
                qualityLabel = "1080p", thumbnail = null, finishedAt = 456, success = false,
                error = "O Instagram pediu login", errorDetails = "ERROR: login required",
                errorKind = ErrorKind.INSTAGRAM_LOGIN, resolution = 1080, preferH264 = false,
            ),
        )
        val decoded = HistoryJson.decode(HistoryJson.encode(entries))
        assertEquals(entries, decoded)
        assertEquals(90L, decoded[0].toOptions().sectionStart)
        assertEquals(1080, decoded[1].toOptions().maxResolution)
    }

    @Test
    fun ignoresGarbage() {
        assertTrue(HistoryJson.decode("not json").isEmpty())
        assertEquals(0, HistoryJson.decode("""[{"x":1}]""").size)
    }
}
