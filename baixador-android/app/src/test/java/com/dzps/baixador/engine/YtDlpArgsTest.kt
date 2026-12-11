package com.dzps.baixador.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class YtDlpArgsTest {

    private fun List<String>.valueOf(flag: String): String? =
        indexOf(flag).takeIf { it >= 0 }?.let { getOrNull(it + 1) }

    @Test
    fun videoBestQualityPrefersH264AmongSameResolution() {
        val args = YtDlpArgs.downloadArgs(DownloadOptions("https://youtu.be/x", Mode.VIDEO), "/tmp/out", null)
        assertEquals("bv*+ba/b", args.valueOf("-f"))
        assertEquals("res,vcodec:h264,acodec:aac", args.valueOf("-S"))
        assertEquals("mp4", args.valueOf("--merge-output-format"))
        assertEquals("/tmp/out", args.valueOf("--paths"))
        assertFalse(args.contains("--extract-audio"))
        assertFalse(args.contains("--cookies"))
    }

    @Test
    fun videoWithResolutionLimit() {
        val args = YtDlpArgs.downloadArgs(
            DownloadOptions("u", Mode.VIDEO, maxResolution = 720, preferH264 = false), "/o", null
        )
        assertEquals("res:720", args.valueOf("-S"))
    }

    @Test
    fun audioIsMp3WithBitrateAndCover() {
        val args = YtDlpArgs.downloadArgs(DownloadOptions("u", Mode.AUDIO, audioKbps = 192), "/o", "/c.txt")
        assertEquals("ba/b", args.valueOf("-f"))
        assertTrue(args.contains("--extract-audio"))
        assertEquals("mp3", args.valueOf("--audio-format"))
        assertEquals("192K", args.valueOf("--audio-quality"))
        assertTrue(args.contains("--embed-thumbnail"))
        assertEquals("/c.txt", args.valueOf("--cookies"))
        assertFalse(args.contains("--merge-output-format"))
    }

    @Test
    fun infoArgsUseSingleJson() {
        val args = YtDlpArgs.infoArgs(null)
        assertTrue(args.contains("--dump-single-json"))
        assertTrue(args.contains("--no-playlist"))
    }
}
