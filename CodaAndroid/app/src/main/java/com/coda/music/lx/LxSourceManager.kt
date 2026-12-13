package com.coda.music.lx

import android.content.Context
import com.coda.music.data.model.Quality
import com.coda.music.data.model.Song
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap

/**
 * 自定义音源（音乐源脚本）的总管：加载启用的脚本、收集能力、测延迟，
 * 并在插件拿不到地址时用它们换源。
 */
class LxSourceManager(
    private val context: Context,
    val store: LxSourceStore,
    private val scope: CoroutineScope,
) {
    /** 脚本加载状态，与上游一致：idle / loading / ready / failed。 */
    sealed interface Status {
        data object Idle : Status
        data object Loading : Status
        data object Ready : Status
        data class Failed(val message: String) : Status
    }

    data class Latency(val milliseconds: Int? = null, val error: String? = null, val measuring: Boolean = false)

    private val _statuses = MutableStateFlow<Map<String, Status>>(emptyMap())
    val statuses: StateFlow<Map<String, Status>> = _statuses

    private val _latencies = MutableStateFlow<Map<String, Latency>>(emptyMap())
    val latencies: StateFlow<Map<String, Latency>> = _latencies

    private val runtimes = ConcurrentHashMap<String, LxRuntime>()
    private val loading = ConcurrentHashMap<String, kotlinx.coroutines.Deferred<Map<String, List<String>>>>()

    suspend fun initialize() {
        withContext(Dispatchers.IO) { store.load() }
        loadEnabled()
    }

    /** 把所有启用的脚本加载一遍，让设置页能显示它们支持什么。 */
    suspend fun loadEnabled() {
        // 每条音源一个 WebView，串行加载：并发开太多会把模拟器/低配车机拖垮。
        val permits = kotlinx.coroutines.sync.Semaphore(1)
        supervisorScope {
            store.enabledSources.forEach { source ->
                launch(Dispatchers.IO) {
                    permits.withPermit { runCatching { capabilities(source.id) } }
                }
            }
        }
    }

    fun setEnabled(id: String, enabled: Boolean) {
        store.setEnabled(id, enabled)
        if (!enabled) unload(id)
        scope.launch(Dispatchers.IO) { if (enabled) runCatching { capabilities(id) } }
    }

    fun remove(id: String) {
        unload(id)
        store.remove(id)
    }

    fun reload(id: String) {
        unload(id)
        scope.launch(Dispatchers.IO) { runCatching { capabilities(id) } }
    }

    suspend fun importScript(text: String, fileName: String, sourceURL: String? = null): LxSource {
        val source = store.importScript(text, fileName, sourceURL)
        runCatching { capabilities(source.id) }
        return source
    }

    suspend fun importOnline(address: String): LxSource {
        val source = store.importOnline(address)
        runCatching { capabilities(source.id) }
        return source
    }

    fun measureLatencies() {
        store.enabledSources.forEach { measureLatency(it.id) }
    }

    fun measureLatency(id: String) {
        val source = store.find(id) ?: return
        if (!source.isEnabled) return
        _latencies.value = _latencies.value + (id to Latency(measuring = true))
        scope.launch(Dispatchers.IO) {
            val result = runCatching { latencyOf(source) }
            _latencies.value = _latencies.value + (
                id to (result.getOrNull()?.let { Latency(milliseconds = it) }
                    ?: Latency(error = result.exceptionOrNull()?.message ?: "检测失败"))
                )
        }
    }

    /** 支持某个平台（wy/tx/kg/kw/mg/qs）的启用音源，按列表顺序。 */
    fun sourcesFor(platform: String): List<LxSource> =
        store.enabledSources.filter { it.capabilities.containsKey(platform) }

    /** 换源：让支持该平台的自定义音源解析出播放地址。 */
    suspend fun resolve(platform: String, quality: String, musicInfo: JSONObject): String? {
        val candidates = sourcesFor(platform)
        if (candidates.isEmpty()) return null
        var lastError: String? = null
        for (source in candidates) {
            val qualities = source.capabilities[platform].orEmpty()
            val tokens = tokensFor(quality, qualities)
            for (token in tokens) {
                val result = runCatching {
                    val runtime = runtimeFor(source.id).first
                    runtime.musicUrl(platform, token, musicInfo)
                }
                result.getOrNull()?.let { return it }
                lastError = result.exceptionOrNull()?.message
            }
        }
        if (lastError != null) throw IllegalStateException(lastError)
        return null
    }

    // ------------------------------------------------------------------ internals

    private suspend fun capabilities(id: String): Map<String, List<String>> {
        loading[id]?.let { return it.await() }
        val source = store.find(id) ?: throw IllegalStateException("音源不存在")
        val deferred = scope.async { load(source) }
        loading[id] = deferred
        return try {
            deferred.await()
        } finally {
            loading.remove(id)
        }
    }

    private suspend fun load(source: LxSource): Map<String, List<String>> {
        _statuses.value = _statuses.value + (source.id to Status.Loading)
        val runtime = LxRuntime(context, source)
        return try {
            val capabilities = runtime.load()
            runtimes[source.id] = runtime
            store.updateCapabilities(source.id, capabilities)
            _statuses.value = _statuses.value + (
                source.id to if (capabilities.isEmpty()) Status.Failed("脚本没有声明可用的平台") else Status.Ready
                )
            capabilities
        } catch (t: Throwable) {
            runtime.close()
            _statuses.value = _statuses.value + (source.id to Status.Failed(t.message ?: "加载失败"))
            throw t
        }
    }

    private suspend fun runtimeFor(id: String): Pair<LxRuntime, Map<String, List<String>>> {
        runtimes[id]?.let { runtime ->
            val source = store.find(id)
            return runtime to (source?.capabilities ?: emptyMap())
        }
        val capabilities = capabilities(id)
        val runtime = runtimes[id] ?: throw IllegalStateException("音源脚本未加载")
        return runtime to capabilities
    }

    private fun unload(id: String) {
        runtimes.remove(id)?.close()
        loading.remove(id)?.cancel()
        _statuses.value = _statuses.value + (id to Status.Idle)
        _latencies.value = _latencies.value - id
    }

    /** 让脚本解析一次地址，量往返耗时。 */
    private suspend fun latencyOf(source: LxSource): Int {
        val platform = LxSource.searchablePlatforms.firstOrNull { source.capabilities.containsKey(it) }
            ?: throw IllegalStateException("脚本没有声明可用的平台")
        val token = source.capabilities[platform].orEmpty().lastOrNull { it.isNotBlank() } ?: "128k"
        val info = JSONObject().apply {
            put("name", "晴天")
            put("singer", "周杰伦")
            put("albumName", "叶惠美")
            put("interval", "04:29")
            put("source", platform)
            put("img", "")
            put("albumId", "")
            put("types", JSONArray())
            put("_types", JSONObject())
            put("typeUrl", JSONObject())
            put("songmid", "186016")
            put("hash", "186016")
            put("strMediaMid", "186016")
            put("songId", 186016)
        }
        val started = System.currentTimeMillis()
        val runtime = runtimeFor(source.id).first
        runtime.musicUrl(platform, token, info)
        return (System.currentTimeMillis() - started).toInt()
    }

    /** 用户音质偏好 → 脚本声明的 token，按从高到低重排。 */
    private fun tokensFor(quality: String, declared: List<String>): List<String> {
        if (declared.isEmpty()) return listOf(defaultToken(quality))
        val ordered = declared.sortedByDescending { rank(it) }
        val preferred = defaultToken(quality)
        val index = ordered.indexOfFirst { it.equals(preferred, true) || family(it) == family(preferred) }
        return if (index >= 0) ordered.drop(index) else ordered
    }

    private fun family(token: String): String = when (token.lowercase()) {
        "128k", "192k", "256k", "320k", "999k" -> "lossy"
        "flac", "flac24bit", "hires" -> "lossless"
        "master", "atmos", "dolby" -> "immersive"
        else -> token.lowercase()
    }

    private fun rank(token: String): Int = when (token.lowercase()) {
        "128k" -> 1
        "192k" -> 2
        "256k" -> 3
        "320k" -> 4
        "999k" -> 5
        "flac" -> 6
        "flac24bit" -> 7
        "hires" -> 8
        "master" -> 9
        "atmos" -> 10
        "dolby" -> 11
        else -> 0
    }

    private fun defaultToken(quality: String): String = when (Quality.from(quality)) {
        Quality.STANDARD -> "128k"
        Quality.HIGHER, Quality.EXHIGH -> "320k"
        Quality.LOSSLESS -> "flac"
        Quality.HIRES -> "flac24bit"
        Quality.JYMASTER -> "master"
        Quality.SKY -> "atmos"
        Quality.JYEFFECT -> "320k"
    }

    /** 插件 id / 歌曲来源 → LX 平台代码。 */
    fun platformOf(sourceId: String): String? = when (sourceId.lowercase()) {
        "wy", "netease", "wangyi", "cloudmusic" -> "wy"
        "tx", "qq", "qqmusic", "tencent" -> "tx"
        "kg", "kugou", "kgmusic" -> "kg"
        "kw", "kuwo", "kuwomusic" -> "kw"
        "mg", "migu" -> "mg"
        "qs", "qishui" -> "qs"
        else -> null
    }

    /**
     * 用歌曲自带的平台 id 组装 LX 的 musicInfo；拿不到 id 时返回 null，
     * 由调用方决定要不要先用插件搜一首同平台的歌。
     */
    fun musicInfo(platform: String, song: Song): JSONObject? {
        val data = song.data
        fun text(vararg keys: String): String? {
            keys.forEach { key ->
                val value = data[key]
                val text = when (value) {
                    is String -> value
                    is Number -> value.toString()
                    else -> null
                }
                if (!text.isNullOrBlank()) return text
            }
            return null
        }

        val info = JSONObject().apply {
            put("name", song.title)
            put("singer", song.artists.joinToString("、") { it.name })
            put("albumName", song.albumName)
            put("interval", interval(song.durationMs))
            put("source", platform)
            put("img", song.coverUrl ?: "")
            put("albumId", song.album?.id ?: "")
            put("types", JSONArray())
            put("_types", JSONObject())
            put("typeUrl", JSONObject())
        }
        when (platform) {
            "wy" -> {
                val id = text("songmid", "songId", "mid") ?: song.id.takeIf { it.toLongOrNull() != null }
                ?: return null
                info.put("songmid", id)
            }
            "tx" -> {
                val mid = text("songmid", "mid", "qqMid", "strMediaMid") ?: return null
                info.put("songmid", mid)
                info.put("strMediaMid", text("strMediaMid", "mediaMid", "qqMediaMid") ?: mid)
                info.put("songId", text("songId", "qqSongId")?.toLongOrNull() ?: 0L)
            }
            "kg" -> {
                val hash = text("hash", "songmid", "kugouHash") ?: return null
                info.put("hash", hash.uppercase())
                info.put("songmid", text("albumAudioId", "kugouAlbumAudioId") ?: hash.uppercase())
                info.put("albumAudioId", text("albumAudioId", "kugouAlbumAudioId") ?: "")
            }
            "kw", "mg", "qs" -> {
                val id = text("songmid", "rid", "copyrightId", "id") ?: return null
                info.put("songmid", id)
                if (platform == "qs") info.put("id", id)
                if (platform == "mg") {
                    info.put("copyrightId", text("copyrightId") ?: "")
                    info.put("albumId", text("albumId") ?: "")
                }
            }
            else -> return null
        }
        return info
    }

    private fun interval(durationMs: Long): String {
        val seconds = (durationMs / 1000).coerceAtLeast(0)
        return "%02d:%02d".format(seconds / 60, seconds % 60)
    }
}
