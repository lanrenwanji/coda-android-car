package com.coda.music.data.playback

import android.content.Context
import android.net.Uri
import com.coda.music.data.library.LibraryStore
import com.coda.music.data.model.JsonCodec
import com.coda.music.data.model.Quality
import com.coda.music.data.model.Song
import com.coda.music.plugin.PlatformSource
import com.coda.music.plugin.PluginError
import com.coda.music.plugin.PluginManager
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

data class ResolvedAudio(
    val uri: String,
    val quality: String,
    val sourceId: String,
    val fromCache: Boolean = false,
    val mimeType: String? = null,
)

/**
 * Turns a Song into a playable URL: downlods first, then the owning platform,
 * then any plugin that can provide audio for foreign songs (换源).
 */
class AudioResolver(
    private val context: Context,
    private val manager: PluginManager,
    private val library: LibraryStore,
    private val customSources: com.coda.music.lx.LxSourceManager? = null,
) {
    suspend fun resolve(song: Song, preferredQuality: String? = null): ResolvedAudio {
        library.downloadOf(song)?.let { entry ->
            val file = File(entry.path)
            if (file.exists()) {
                return ResolvedAudio(Uri.fromFile(file).toString(), entry.quality, song.sourceId, fromCache = true)
            }
        }
        if (song.sourceId == "local") {
            val uri = song.data["uri"] as? String
                ?: song.data["path"]?.let { Uri.fromFile(File(it as String)).toString() }
                ?: throw PluginError("no-stream", "本地文件不存在")
            return ResolvedAudio(uri, "lossless", "local", fromCache = true)
        }

        val quality = preferredQuality ?: library.settings.value.preferredQuality
        val own = manager.source(song.sourceId)
        val ownError = if (own != null && own.has("playback.audio@1", "getAudioSource")) {
            runCatching { resolveFrom(own, song, quality) }
                .onFailure { error -> lastError = error.message }
                .getOrNull()
        } else null
        if (ownError != null) return ownError

        // Fall back to other plugins: pure audio sources first, then platform matching.
        val candidates = manager.matchSources.filter { it.id != song.sourceId && it.has("playback.audio@1", "getAudioSource") }
        val foreign = candidates.filter { it.foreignSongs }
        foreign.forEach { candidate ->
            val converted = JSONObject().apply {
                put("source", song.sourceId)
                put("id", song.id)
                put("songId", song.id)
                put("title", song.title)
                put("artists", JSONArray(song.artists.map { it.name }))
                put("album", song.albumName)
                put("durationMs", song.durationMs)
                put("data", JsonCodec.toJson(song.data))
            }
            val direct = runCatching {
                candidate.getAudioSource(JsonCodec.song(converted, song.sourceId) ?: song, quality)
            }.getOrNull()
            if (direct != null) {
                return ResolvedAudio(direct.url, direct.quality, candidate.id)
            }
        }
        candidates.filterNot { it.foreignSongs }.forEach { candidate ->
            val matched = runCatching { matchOn(candidate, song) }.getOrNull() ?: return@forEach
            val resolved = runCatching { resolveFrom(candidate, matched, quality) }.getOrNull()
            if (resolved != null) return resolved
        }

        // 最后一层：用户导入的自定义音源（LX 脚本）换源。
        resolveFromCustomSource(song, quality)?.let { return it }

        throw PluginError("no-stream", lastError ?: "没有可用的音源")
    }

    /**
     * 插件都拿不到地址时，用启用的自定义音源脚本解析。
     * 优先用歌曲自带的平台 id；缺 id 时先让插件在目标平台搜一首同名歌。
     */
    private suspend fun resolveFromCustomSource(song: Song, quality: String): ResolvedAudio? {
        val lx = customSources ?: return null
        val platform = lx.platformOf(song.sourceId) ?: return null
        if (lx.sourcesFor(platform).isEmpty()) return null

        val direct = lx.musicInfo(platform, song)?.let { info ->
            runCatching { lx.resolve(platform, quality, info) }.getOrNull()
        }
        if (!direct.isNullOrBlank()) return ResolvedAudio(direct, quality, "lx:$platform")

        // 借插件搜一首对方平台的歌，用它的 id 再试一次。
        val searcher = manager.source(platform)
        if (searcher != null && searcher.has("search@1", "songs")) {
            val keyword = "${song.title} ${song.artists.firstOrNull()?.name.orEmpty()}".trim()
            val matched = runCatching { searcher.searchSongs(keyword, 5, 0) }.getOrNull()
                ?.items?.firstOrNull { it.title.contains(song.title, true) || song.title.contains(it.title, true) }
            if (matched != null) {
                val info = lx.musicInfo(platform, matched)
                if (info != null) {
                    val url = runCatching { lx.resolve(platform, quality, info) }.getOrNull()
                    if (!url.isNullOrBlank()) return ResolvedAudio(url, quality, "lx:$platform")
                }
            }
        }
        return null
    }

    private var lastError: String? = null

    private suspend fun matchOn(source: PlatformSource, song: Song): Song? {
        val page = source.searchSongs("${song.title} ${song.artists.firstOrNull()?.name.orEmpty()}".trim(), 10, 0)
        return page.items.firstOrNull { candidate ->
            candidate.title.contains(song.title, true) || song.title.contains(candidate.title, true)
        } ?: page.items.firstOrNull()
    }

    private suspend fun resolveFrom(source: PlatformSource, song: Song, quality: String): ResolvedAudio? {
        val qualities = qualifyChain(source, quality)
        var last: Throwable? = null
        for (candidateQuality in qualities) {
            val result = runCatching { source.getAudioSource(song, candidateQuality) }
            val info = result.getOrNull()
            if (info != null) {
                if (info.encryptionScheme != null) {
                    throw PluginError("no-stream", "该音质为加密音频（${info.encryptionScheme}），Android 版暂不支持解密")
                }
                return ResolvedAudio(info.url, info.quality, source.id, mimeType = info.format)
            }
            last = result.exceptionOrNull()
        }
        last?.let { throw it }
        return null
    }

    private fun qualifyChain(source: PlatformSource, preferred: String): List<String> {
        val available = source.qualities.ifEmpty { listOf("standard") }
        val ordered = available.sortedByDescending { Quality.from(it).ordinal }
        val preferredIndex = ordered.indexOf(preferred)
        return if (preferredIndex >= 0) ordered.drop(preferredIndex) else ordered
    }
}
