package com.dzps.baixador.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class OutputParserTest {

    @Test
    fun parsesProgressWithSpeedSizeAndEta() {
        val p = OutputParser.parseProgress("[download]  45.2% of ~ 120.50MiB at    2.50MiB/s ETA 00:30 (frag 5/20)")!!
        assertEquals(45.2f, p.percent, 0.01f)
        assertEquals((120.5 * 1024 * 1024).toLong(), p.totalBytes)
        assertEquals((2.5 * 1024 * 1024).toLong(), p.speedBytesPerSecond)
        assertEquals(30L, p.etaSeconds)
    }

    @Test
    fun parsesProgressWithUnknownSpeedAndHourEta() {
        val p = OutputParser.parseProgress("[download]   1.0% of 1.20GiB at Unknown B/s ETA 01:02:03")!!
        assertEquals(1.0f, p.percent, 0.01f)
        assertNull(p.speedBytesPerSecond)
        assertEquals(3723L, p.etaSeconds)
        assertNull(OutputParser.parseProgress("[Merger] Merging formats into \"x.mp4\""))
    }

    @Test
    fun extractsTitleAndIdFromDestination() {
        val line = "[download] Destination: /data/cache/downloads/1/Meu vídeo: parte 2 [dQw4w9WgXcQ].f137.mp4"
        val path = OutputParser.destination(line)!!
        assertEquals("Meu vídeo: parte 2" to "dQw4w9WgXcQ", OutputParser.titleAndId(path))
        assertEquals(
            "Música" to "abc",
            OutputParser.titleAndId("/x/Música [abc] (trecho 1m30s-2m45s).mp3"),
        )
        assertEquals("sem id" to null, OutputParser.titleAndId("/x/sem id.mp4"))
    }

    @Test
    fun formatsBytes() {
        assertEquals("85 MB", 85_000_000L.formatBytes())
        assertEquals("1,2 GB", 1_234_000_000L.formatBytes())
        assertEquals("950 KB", 950_000L.formatBytes())
        assertEquals("2,5 MB", 2_500_000L.formatBytes())
    }

    @Test
    fun parsesTypedTimes() {
        assertEquals(90L, TimeInput.parseSeconds("1:30"))
        assertEquals(90L, TimeInput.parseSeconds("90"))
        assertEquals(3723L, TimeInput.parseSeconds("1:02:03"))
        assertEquals(90L, TimeInput.parseSeconds("1.30"))
        assertNull(TimeInput.parseSeconds("  "))
        assertEquals(-1L, TimeInput.parseSeconds("1:75"))
        assertEquals(-1L, TimeInput.parseSeconds("abc"))
        assertEquals("1m30s", TimeInput.compactLabel(90))
        assertEquals("1h02m03s", TimeInput.compactLabel(3723))
        assertEquals("45s", TimeInput.compactLabel(45))
    }
}
