package com.dzps.baixador.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SizeAndSectionsTest {

    private fun info(vararg formats: FormatInfo) = MediaInfo(
        url = "https://youtu.be/x", title = "t", uploader = null, thumbnail = null,
        durationSeconds = 100, extractor = "Youtube", itemCount = 1,
        resolutions = formats.mapNotNull { it.resolution }.distinct().sortedDescending(),
        hasVideo = true, isLive = false, formats = formats.toList(),
    )

    private val youtube = info(
        FormatInfo(2160, "vp09", "none", 12000.0, null, 150_000_000),
        FormatInfo(1080, "vp09", "none", 2500.0, null, 30_000_000),
        FormatInfo(1080, "avc1.640028", "none", 4000.0, null, 50_000_000),
        FormatInfo(720, "avc1.4d401f", "none", 2000.0, null, 25_000_000),
        FormatInfo(null, "none", "mp4a.40.2", 128.0, 128.0, 1_600_000),
        FormatInfo(null, "none", "opus", 160.0, 160.0, 2_000_000),
    )

    @Test
    fun estimatesLikeYtDlpChooses() {
        // Melhor: 4K VP9 + áudio AAC (preferência H.264/AAC só desempata)
        assertEquals(151_600_000L, SizeEstimator.video(youtube, null, preferH264 = true))
        // Até 1080p com H.264: avc1 + AAC
        assertEquals(51_600_000L, SizeEstimator.video(youtube, 1080, preferH264 = true))
        // Até 1080p sem preferência: o de maior bitrate (avc1 aqui) + opus
        assertEquals(52_000_000L, SizeEstimator.video(youtube, 1080, preferH264 = false))
        assertEquals(26_600_000L, SizeEstimator.video(youtube, 720, preferH264 = true))
    }

    @Test
    fun estimatesFromBitrateWhenSizeUnknown() {
        val i = info(FormatInfo(720, "avc1", "mp4a", 1000.0, null, null))
        assertEquals(12_500_000L, SizeEstimator.video(i, null, true)) // 1000 kbit/s * 100 s
        assertEquals(4_000_000L, SizeEstimator.mp3(100, 320))
        assertNull(SizeEstimator.mp3(null, 320))
    }

    @Test
    fun scalesForSection() {
        assertEquals(25L, SizeEstimator.forSection(100, 100, 50, 75))
        assertEquals(50L, SizeEstimator.forSection(100, 100, 50, null))
        assertEquals(100L, SizeEstimator.forSection(100, 100, null, null))
    }

    @Test
    fun sectionArgsAndFileName() {
        val o = DownloadOptions("u", Mode.AUDIO, sectionStart = 90, sectionEnd = 165)
        val args = YtDlpArgs.downloadArgs(o, "/o", null)
        val i = args.indexOf("--download-sections")
        assertEquals("*90-165", args[i + 1])
        assertTrue(args.contains("%(title).130B [%(id)s] (trecho 1m30s-2m45s).%(ext)s"))
        assertEquals("1:30–2:45", o.sectionLabel())

        val openEnd = DownloadOptions("u", Mode.VIDEO, sectionStart = 30)
        assertEquals("*30-inf", YtDlpArgs.sectionSpec(openEnd))
        assertNull(YtDlpArgs.sectionSpec(DownloadOptions("u", Mode.VIDEO)))
        assertTrue(!YtDlpArgs.downloadArgs(DownloadOptions("u", Mode.VIDEO), "/o", null).contains("--download-sections"))
    }

    @Test
    fun picksDefaultResolution() {
        assertEquals(1080, pickResolution(listOf(2160, 1440, 1080, 720), 1080))
        assertNull(pickResolution(listOf(1080, 720), 1080)) // "Melhor" já é 1080p
        assertNull(pickResolution(listOf(2160, 1080), null))
        assertEquals(720, pickResolution(listOf(2160, 720), 1080))
        assertEquals(1440, pickResolution(listOf(1440), 720)) // nada abaixo: menor disponível
    }

    @Test
    fun errorKinds() {
        assertEquals(
            ErrorKind.YOUTUBE_BLOCKED,
            ErrorMessages.classify("ERROR: [youtube] x: Sign in to confirm you’re not a bot.").kind,
        )
        assertEquals(
            ErrorKind.INSTAGRAM_LOGIN,
            ErrorMessages.classify("ERROR: [Instagram] x: login required").kind,
        )
        assertEquals(ErrorKind.NETWORK, ErrorMessages.classify("Unable to resolve host \"www.youtube.com\"").kind)
        assertEquals(ErrorKind.OTHER, ErrorMessages.classify("ERROR: Private video").kind)
    }
}
