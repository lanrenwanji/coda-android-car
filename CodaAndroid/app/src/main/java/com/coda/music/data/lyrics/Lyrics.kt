package com.coda.music.data.lyrics

import com.coda.music.data.model.LyricsPayload
import com.coda.music.data.model.Song
import com.coda.music.plugin.PluginManager
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.StringReader

data class LyricWord(
    val text: String,
    val startMs: Long,
    val durationMs: Long,
)

data class LyricLine(
    val startMs: Long,
    val endMs: Long,
    val text: String,
    val words: List<LyricWord> = emptyList(),
    val translation: String? = null,
    val romanization: String? = null,
) {
    val durationMs: Long get() = (endMs - startMs).coerceAtLeast(0L)
}

data class LyricsTimeline(
    val lines: List<LyricLine>,
    val instrumental: Boolean = false,
    val sourceId: String? = null,
) {
    val isEmpty: Boolean get() = lines.isEmpty() && !instrumental

    fun activeIndex(positionMs: Long): Int {
        if (lines.isEmpty()) return -1
        var low = 0
        var high = lines.size - 1
        var result = -1
        while (low <= high) {
            val mid = (low + high) / 2
            if (lines[mid].startMs <= positionMs) {
                result = mid
                low = mid + 1
            } else {
                high = mid - 1
            }
        }
        return result
    }
}

/**
 * Lyrics engine: prefers the platform's word-level data (yrc / ttml / lrc),
 * falls back to plain LRC, merges translations and romanization by timestamp.
 */
class LyricsRepository(private val manager: PluginManager) {

    private val cache = mutableMapOf<String, LyricsTimeline?>()

    suspend fun lyrics(song: Song, forceRefresh: Boolean = false): LyricsTimeline? {
        if (!forceRefresh) cache[song.uid]?.let { return it }
        if (cache.containsKey(song.uid) && !forceRefresh) return null

        val own = manager.source(song.sourceId)
        if (own != null && own.has("lyrics@1", "getLyrics")) {
            runCatching { own.getLyrics(song) }.getOrNull()?.let { payload ->
                val timeline = build(payload, song.sourceId)
                if (timeline != null && !timeline.isEmpty) {
                    cache[song.uid] = timeline
                    return timeline
                }
            }
        }
        // Lyrics-only plugins: search the same song there, then fetch the lyrics.
        manager.matchSources
            .filter { it.id != song.sourceId && it.has("lyrics@1", "getLyrics") }
            .forEach { candidate ->
                val matched = if (candidate.has("search@1", "searchSongs")) {
                    runCatching {
                        candidate.searchSongs("${song.title} ${song.artists.firstOrNull()?.name.orEmpty()}".trim(), 6, 0)
                            .items.firstOrNull()
                    }.getOrNull()
                } else null
                if (matched != null) {
                    val payload = runCatching { candidate.getLyrics(matched) }.getOrNull()
                    if (payload != null) {
                        val timeline = build(payload, candidate.id)
                        if (timeline != null && !timeline.isEmpty) {
                            cache[song.uid] = timeline
                            return timeline
                        }
                    }
                }
                val direct = runCatching { candidate.getLyrics(song) }.getOrNull()
                if (direct != null) {
                    val timeline = build(direct, candidate.id)
                    if (timeline != null && !timeline.isEmpty) {
                        cache[song.uid] = timeline
                        return timeline
                    }
                }
            }
        cache[song.uid] = null
        return null
    }

    fun peek(song: Song?): LyricsTimeline? = song?.let { cache[it.uid] }

    fun invalidate(song: Song) {
        cache.remove(song.uid)
    }

    private fun build(payload: LyricsPayload, sourceId: String): LyricsTimeline? {
        if (payload.instrumental) return LyricsTimeline(emptyList(), instrumental = true, sourceId = sourceId)
        val translationMap = payload.translation?.let { LyricsParser.parseLrc(it).associate { line -> line.startMs to line.text } }.orEmpty()
        val romanMap = payload.romanization?.let {
            LyricsParser.parseLrc(it).associate { line -> line.startMs to line.text }
        }.orEmpty()

        val mainLines: List<LyricLine> = when (payload.mainFormat?.lowercase()) {
            "yrc", "lrcx" -> payload.mainText?.let { LyricsParser.parseYrc(it) }.orEmpty()
            "qrc", "krc" -> emptyList()
            "ttml" -> payload.mainText?.let { LyricsParser.parseTtml(it) }.orEmpty()
            else -> emptyList()
        }
        val base = if (mainLines.isNotEmpty()) mainLines else payload.lrc?.let { LyricsParser.parseLrc(it) }.orEmpty()
        if (base.isEmpty()) return LyricsTimeline(emptyList(), instrumental = false, sourceId = sourceId)
        val lines = LyricsParser.attachExtras(base, translationMap, romanMap)
        return LyricsTimeline(lines, sourceId = sourceId)
    }
}

object LyricsParser {

    private val timeTag = Regex("\\[(\\d{1,3}):(\\d{1,2})(?:[.:](\\d{1,3}))?]")
    private val creditPattern = Regex(
        "^(作词|作曲|编曲|制作人|制作|监制|混音|母带|录音|吉他|贝斯|鼓|键盘|和声|弦乐|出品|发行|统筹|策划|OP|SP|词|曲)\\s*[:：]",
        RegexOption.IGNORE_CASE,
    )

    fun parseLrc(raw: String): List<LyricLine> {
        val entries = mutableListOf<Pair<Long, String>>()
        raw.lineSequence().forEach { line ->
            val trimmed = line.trim()
            if (trimmed.isEmpty()) return@forEach
            val tags = timeTag.findAll(trimmed).toList()
            if (tags.isEmpty()) return@forEach
            val text = trimmed.substring(tags.last().range.last + 1).trim()
            if (text.isEmpty()) return@forEach
            if (creditPattern.containsMatchIn(text) && tags.size == 1) return@forEach
            tags.forEach { match ->
                val minutes = match.groupValues[1].toLongOrNull() ?: return@forEach
                val seconds = match.groupValues[2].toLongOrNull() ?: return@forEach
                val fractionRaw = match.groupValues[3]
                val fraction = when (fractionRaw.length) {
                    0 -> 0L
                    1 -> fractionRaw.toLong() * 100
                    2 -> fractionRaw.toLong() * 10
                    else -> fractionRaw.take(3).toLong()
                }
                entries += (minutes * 60_000 + seconds * 1_000 + fraction) to text
            }
        }
        val sorted = entries.sortedBy { it.first }
        return sorted.mapIndexed { index, (start, text) ->
            val end = sorted.getOrNull(index + 1)?.first ?: (start + 4_000)
            LyricLine(startMs = start, endMs = end, text = text)
        }
    }

    /** NetEase yrc: [lineStart,lineDuration](wordStart,wordDuration,0)word */
    fun parseYrc(raw: String): List<LyricLine> {
        val linePattern = Regex("^\\[(\\d+),(\\d+)](.*)$")
        val wordPattern = Regex("\\((\\d+),(\\d+),(-?\\d+)\\)([^()]*)")
        val result = mutableListOf<LyricLine>()
        raw.lineSequence().forEach { line ->
            val match = linePattern.find(line.trim()) ?: return@forEach
            val lineStart = match.groupValues[1].toLongOrNull() ?: return@forEach
            val lineDuration = match.groupValues[2].toLongOrNull() ?: 0L
            val body = match.groupValues[3]
            val words = wordPattern.findAll(body).map { word ->
                val start = word.groupValues[1].toLongOrNull() ?: 0L
                val duration = word.groupValues[2].toLongOrNull() ?: 0L
                val text = word.groupValues[4]
                LyricWord(text, (start - lineStart).coerceAtLeast(0L), duration)
            }.filter { it.text.isNotEmpty() }.toList()
            val text = words.joinToString("") { it.text }.ifBlank { body.trim() }
            if (text.isBlank()) return@forEach
            result += LyricLine(
                startMs = lineStart,
                endMs = lineStart + lineDuration.coerceAtLeast(1_000L),
                text = text,
                words = normalizeWords(words),
            )
        }
        return result.sortedBy { it.startMs }
    }

    private fun normalizeWords(words: List<LyricWord>): List<LyricWord> {
        if (words.isEmpty()) return words
        return words.mapIndexed { index, word ->
            val next = words.getOrNull(index + 1)
            val duration = if (word.durationMs > 0) word.durationMs
            else next?.let { (it.startMs - word.startMs).coerceAtLeast(120) } ?: 300
            word.copy(durationMs = duration)
        }
    }

    /** AMLL-style TTML with <p begin end> and optional per-word <span begin end>. */
    fun parseTtml(raw: String): List<LyricLine> {
        val result = mutableListOf<LyricLine>()
        runCatching {
            val factory = XmlPullParserFactory.newInstance()
            factory.isNamespaceAware = false
            val parser = factory.newPullParser()
            parser.setInput(StringReader(raw))
            var event = parser.eventType
            var lineStart = 0L
            var lineEnd = 0L
            var textBuilder = StringBuilder()
            val words = mutableListOf<LyricWord>()
            var wordStart = 0L
            var wordEnd = 0L
            var inLine = false
            var inSpan = false
            while (event != XmlPullParser.END_DOCUMENT) {
                when (event) {
                    XmlPullParser.START_TAG -> when (parser.name.lowercase()) {
                        "p" -> {
                            inLine = true
                            lineStart = parseTime(parser.getAttributeValue(null, "begin"))
                            lineEnd = parseTime(parser.getAttributeValue(null, "end"))
                            textBuilder = StringBuilder()
                            words.clear()
                        }
                        "span" -> {
                            inSpan = true
                            wordStart = parseTime(parser.getAttributeValue(null, "begin"))
                            wordEnd = parseTime(parser.getAttributeValue(null, "end"))
                        }
                    }
                    XmlPullParser.TEXT -> {
                        val text = parser.text ?: ""
                        if (inLine) {
                            if (inSpan) {
                                words += LyricWord(text, (wordStart - lineStart).coerceAtLeast(0L), (wordEnd - wordStart).coerceAtLeast(0L))
                            }
                            textBuilder.append(text)
                        }
                    }
                    XmlPullParser.END_TAG -> when (parser.name.lowercase()) {
                        "p" -> {
                            val text = textBuilder.toString().trim()
                            if (text.isNotBlank()) {
                                val end = if (lineEnd > lineStart) lineEnd else lineStart + 4_000
                                result += LyricLine(lineStart, end, text, normalizeWords(words.toList()))
                            }
                            inLine = false
                        }
                        "span" -> inSpan = false
                    }
                }
                event = parser.next()
            }
        }.onFailure {
            // Fall back to a tolerant regex scan for hand-written TTML.
            val lineRegex = Regex("<p[^>]*begin=\"([^\"]+)\"[^>]*>(.*?)</p>", RegexOption.DOT_MATCHES_ALL)
            val spanRegex = Regex("<span[^>]*begin=\"([^\"]+)\"[^>]*(?:end=\"([^\"]+)\")?[^>]*>(.*?)</span>", RegexOption.DOT_MATCHES_ALL)
            lineRegex.findAll(raw).forEach { m ->
                val start = parseTime(m.groupValues[1])
                val body = m.groupValues[2]
                val words = spanRegex.findAll(body).map { s ->
                    val ws = parseTime(s.groupValues[1])
                    val we = parseTime(s.groupValues[2])
                    LyricWord(s.groupValues[3].trim(), (ws - start).coerceAtLeast(0), (we - ws).coerceAtLeast(0))
                }.toList()
                val text = body.replace(Regex("<[^>]+>"), "").trim()
                if (text.isNotBlank()) {
                    result += LyricLine(start, start + 4_000, text, normalizeWords(words))
                }
            }
        }
        return result.sortedBy { it.startMs }
    }

    private fun parseTime(value: String?): Long {
        if (value.isNullOrBlank()) return 0L
        val cleaned = value.trim()
        return when {
            cleaned.endsWith("ms") -> cleaned.removeSuffix("ms").toDoubleOrNull()?.toLong() ?: 0L
            cleaned.endsWith("s") -> (cleaned.removeSuffix("s").toDoubleOrNull()?.times(1000))?.toLong() ?: 0L
            cleaned.contains(":") -> {
                val parts = cleaned.split(":")
                val hours = if (parts.size > 2) parts[0].toDoubleOrNull() ?: 0.0 else 0.0
                val minutes = parts[parts.size - 2].toDoubleOrNull() ?: 0.0
                val seconds = parts.last().toDoubleOrNull() ?: 0.0
                ((hours * 3600 + minutes * 60 + seconds) * 1000).toLong()
            }
            else -> cleaned.toDoubleOrNull()?.toLong() ?: 0L
        }
    }

    fun attachExtras(
        lines: List<LyricLine>,
        translations: Map<Long, String>,
        romanizations: Map<Long, String>,
    ): List<LyricLine> {
        if (translations.isEmpty() && romanizations.isEmpty()) return lines
        return lines.map { line ->
            val translation = nearest(translations, line.startMs)
            val romanization = nearest(romanizations, line.startMs)
            line.copy(translation = translation, romanization = romanization)
        }
    }

    private fun nearest(map: Map<Long, String>, time: Long): String? {
        if (map.isEmpty()) return null
        val closest = map.keys.minByOrNull { kotlin.math.abs(it - time) } ?: return null
        return if (kotlin.math.abs(closest - time) <= 600) map[closest] else null
    }
}
