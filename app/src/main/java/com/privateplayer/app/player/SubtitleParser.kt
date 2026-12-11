package com.privateplayer.app.player

/**
 * Parser subtitle SRT dan WebVTT (.vtt) serta pencari cue aktif dengan dukungan
 * offset sinkronisasi (positif/negatif dalam milidetik) secara real-time.
 */
data class SubtitleCue(
    val startMs: Long,
    val endMs: Long,
    val text: String
)

object SubtitleParser {

    private val TIME_LINE_REGEX = Regex(
        """(\d{1,2}:)?\d{2}:\d{2}[.,]\d{3}\s*-->\s*(\d{1,2}:)?\d{2}:\d{2}[.,]\d{3}.*"""
    )
    private val HTML_TAG_REGEX = Regex("""<[^>]+>""")

    fun parse(content: String, formatHint: String? = null): List<SubtitleCue> {
        val normalized = content
            .removePrefix("\uFEFF")
            .replace("\r\n", "\n")
            .replace('\r', '\n')

        val isVtt = formatHint.equals("VTT", ignoreCase = true) ||
            normalized.trimStart().startsWith("WEBVTT", ignoreCase = true)

        val blocks = normalized.split(Regex("""\n{2,}"""))
        val cues = mutableListOf<SubtitleCue>()

        for (rawBlock in blocks) {
            val lines = rawBlock.lines()
                .map { it.trimEnd() }
                .filter { it.isNotBlank() }
            if (lines.isEmpty()) continue

            if (isVtt) {
                val head = lines.first().trim()
                if (head.startsWith("WEBVTT", ignoreCase = true) ||
                    head.startsWith("NOTE", ignoreCase = true) ||
                    head.startsWith("STYLE", ignoreCase = true) ||
                    head.startsWith("REGION", ignoreCase = true)
                ) {
                    continue
                }
            }

            val timeIdx = lines.indexOfFirst { TIME_LINE_REGEX.matches(it.trim()) }
            if (timeIdx < 0) continue

            val timeParts = lines[timeIdx].trim().split("-->")
            if (timeParts.size < 2) continue

            val startMs = parseTimestampMs(timeParts[0].trim()) ?: continue
            val endToken = timeParts[1].trim().split(Regex("""\s+""")).firstOrNull() ?: continue
            val endMs = parseTimestampMs(endToken) ?: continue
            if (endMs <= startMs) continue

            val textLines = lines.drop(timeIdx + 1)
            if (textLines.isEmpty()) continue

            val cleaned = textLines
                .joinToString("\n") { it.replace(HTML_TAG_REGEX, "").trim() }
                .trim()
            if (cleaned.isNotEmpty()) {
                cues.add(SubtitleCue(startMs = startMs, endMs = endMs, text = cleaned))
            }
        }

        return cues.sortedBy { it.startMs }
    }

    /**
     * Mengembalikan teks subtitle yang aktif pada [playbackPositionMs] setelah disesuaikan
     * dengan [syncOffsetMs].
     *
     * Konvensi:
     * - [syncOffsetMs] positif (+500ms) -> subtitle muncul lebih cepat 500ms
     *   (sama dengan mengevaluasi cue pada posisi playback + offset).
     * - [syncOffsetMs] negatif (-500ms) -> subtitle muncul lebih lambat 500ms.
     */
    fun findActiveText(
        cues: List<SubtitleCue>,
        playbackPositionMs: Long,
        syncOffsetMs: Long
    ): String? {
        if (cues.isEmpty()) return null
        val targetMs = playbackPositionMs + syncOffsetMs
        if (targetMs < 0L) return null

        val active = cues.filter { targetMs in it.startMs..it.endMs }
        if (active.isEmpty()) return null
        return active.joinToString("\n") { it.text }
    }

    private fun parseTimestampMs(raw: String): Long? {
        val clean = raw.replace(',', '.').trim()
        val parts = clean.split(':')
        return when (parts.size) {
            2 -> {
                val minutes = parts[0].toLongOrNull() ?: return null
                val secParts = parts[1].split('.')
                val seconds = secParts[0].toLongOrNull() ?: return null
                val millis = secParts.getOrNull(1)?.padEnd(3, '0')?.take(3)?.toLongOrNull() ?: 0L
                (minutes * 60_000L) + (seconds * 1_000L) + millis
            }
            3 -> {
                val hours = parts[0].toLongOrNull() ?: return null
                val minutes = parts[1].toLongOrNull() ?: return null
                val secParts = parts[2].split('.')
                val seconds = secParts[0].toLongOrNull() ?: return null
                val millis = secParts.getOrNull(1)?.padEnd(3, '0')?.take(3)?.toLongOrNull() ?: 0L
                (hours * 3_600_000L) + (minutes * 60_000L) + (seconds * 1_000L) + millis
            }
            else -> null
        }
    }
}
