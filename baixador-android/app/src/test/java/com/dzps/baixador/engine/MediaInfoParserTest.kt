package com.dzps.baixador.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MediaInfoParserTest {

    @Test
    fun parsesYoutubeVideo() {
        val json = """
            {"id":"abc","title":"Meu vídeo","uploader":"Canal","duration":212.5,
             "thumbnail":"https://i.ytimg.com/vi/abc/maxresdefault.jpg","extractor_key":"Youtube",
             "webpage_url":"https://www.youtube.com/watch?v=abc",
             "formats":[
               {"format_id":"sb0","ext":"mhtml","vcodec":"none","format_note":"storyboard","width":160,"height":90},
               {"format_id":"140","ext":"m4a","vcodec":"none","acodec":"mp4a.40.2"},
               {"format_id":"137","ext":"mp4","vcodec":"avc1.640028","acodec":"none","width":1920,"height":1080},
               {"format_id":"136","ext":"mp4","vcodec":"avc1.4d401f","acodec":"none","width":1280,"height":720},
               {"format_id":"313","ext":"webm","vcodec":"vp9","acodec":"none","width":3840,"height":2160},
               {"format_id":"18","ext":"mp4","vcodec":"avc1.42001E","acodec":"mp4a.40.2","width":640,"height":360}
             ]}
        """.trimIndent()
        val info = MediaInfoParser.parse("WARNING: algo\n$json\n", "https://youtu.be/abc")
        assertEquals("Meu vídeo", info.title)
        assertEquals("Canal", info.uploader)
        assertEquals(212L, info.durationSeconds)
        assertEquals(listOf(2160, 1080, 720, 360), info.resolutions)
        assertTrue(info.hasVideo)
        assertEquals(1, info.itemCount)
        assertEquals("https://www.youtube.com/watch?v=abc", info.url)
    }

    @Test
    fun verticalShortUsesSmallestSide() {
        val json = """{"id":"s","title":"Short","formats":[
            {"vcodec":"avc1","width":1080,"height":1920},{"vcodec":"avc1","width":720,"height":1280}]}"""
        val info = MediaInfoParser.parse(json, "u")
        assertEquals(listOf(1080, 720), info.resolutions)
    }

    @Test
    fun parsesInstagramCarousel() {
        val json = """{"_type":"playlist","id":"C1","title":"Post by fulano","uploader":"fulano",
            "entries":[
              {"id":"1","title":"Video 1 by fulano","thumbnail":"https://x/1.jpg","duration":10,
               "formats":[{"vcodec":"avc1","width":720,"height":1280}]},
              {"id":"2","title":"Video 2 by fulano","formats":[{"vcodec":"avc1","width":1080,"height":1350}]}
            ]}"""
        val info = MediaInfoParser.parse(json, "https://www.instagram.com/p/C1/")
        assertEquals(2, info.itemCount)
        assertEquals("Post by fulano", info.title)
        assertEquals("https://x/1.jpg", info.thumbnail)
        assertEquals(listOf(1080, 720), info.resolutions)
        assertEquals(10L, info.durationSeconds)
        assertTrue(info.hasVideo)
    }

    @Test
    fun audioOnlyHasNoVideo() {
        val json = """{"id":"a","title":"Som","formats":[{"vcodec":"none","acodec":"opus"}]}"""
        val info = MediaInfoParser.parse(json, "u")
        assertFalse(info.hasVideo)
        assertTrue(info.resolutions.isEmpty())
    }

    @Test
    fun formatsDuration() {
        assertEquals("3:32", 212L.formatDuration())
        assertEquals("1:01:05", 3665L.formatDuration())
    }
}
