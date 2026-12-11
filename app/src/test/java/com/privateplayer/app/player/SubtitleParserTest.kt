package com.privateplayer.app.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SubtitleParserTest {

    @Test
    fun parseSrtAndApplySyncOffset() {
        val srt = """
            1
            00:00:01,000 --> 00:00:03,000
            Halo <i>dunia</i>

            2
            00:00:05,500 --> 00:00:07,000
            Baris kedua
        """.trimIndent()

        val cues = SubtitleParser.parse(srt, "SRT")
        assertEquals(2, cues.size)
        assertEquals(1000L, cues[0].startMs)
        assertEquals(3000L, cues[0].endMs)
        assertEquals("Halo dunia", cues[0].text)

        // Pada posisi 1500ms tanpa offset -> aktif cue 1
        assertEquals("Halo dunia", SubtitleParser.findActiveText(cues, 1500L, 0L))

        // Pada posisi 800ms dengan offset +500ms -> 1300ms -> aktif cue 1
        assertEquals("Halo dunia", SubtitleParser.findActiveText(cues, 800L, 500L))

        // Pada posisi 1200ms dengan offset -500ms -> 700ms -> belum aktif
        assertNull(SubtitleParser.findActiveText(cues, 1200L, -500L))
    }

    @Test
    fun parseVttWithoutHours() {
        val vtt = """
            WEBVTT

            00:02.000 --> 00:04.500 align:middle
            Subtitle VTT
        """.trimIndent()

        val cues = SubtitleParser.parse(vtt, "VTT")
        assertEquals(1, cues.size)
        assertEquals(2000L, cues[0].startMs)
        assertEquals(4500L, cues[0].endMs)
        assertEquals("Subtitle VTT", cues[0].text)
    }
}
