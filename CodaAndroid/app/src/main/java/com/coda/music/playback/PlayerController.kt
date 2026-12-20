package com.coda.music.playback

import android.content.Context
import android.net.Uri
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import com.coda.music.data.library.LibraryStore
import com.coda.music.data.lyrics.LyricsRepository
import com.coda.music.data.model.JsonCodec
import com.coda.music.data.model.PlayMode
import com.coda.music.data.model.Song
import com.coda.music.data.playback.AudioResolver
import com.coda.music.data.playback.ResolvedAudio
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import org.json.JSONArray
import org.json.JSONObject

data class PlaybackUiState(
    val song: Song? = null,
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val queue: List<Song> = emptyList(),
    val index: Int = 0,
    val mode: PlayMode = PlayMode.SEQUENCE,
    val quality: String = "standard",
    val error: String? = null,
    val sleepTimerEndsAt: Long? = null,
)

/**
 * Playback engine. One ExoPlayer for the whole app, async source resolution on
 * every track change, queue management and the listening bookkeeping Coda shows
 * in 听歌报告.
 */
@UnstableApi
class PlayerController(
    private val context: Context,
    private val library: LibraryStore,
    private val resolver: AudioResolver,
    private val lyrics: LyricsRepository,
    private val scope: CoroutineScope,
    private val plugins: com.coda.music.plugin.PluginManager? = null,
) {
    private val httpClient = OkHttpClient.Builder().build()

    val player: ExoPlayer = ExoPlayer.Builder(context)
        .setMediaSourceFactory(
            DefaultMediaSourceFactory(
                DefaultDataSource.Factory(context, OkHttpDataSource.Factory(httpClient)),
            ),
        )
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(C.USAGE_MEDIA)
                .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                .build(),
            true,
        )
        .setHandleAudioBecomingNoisy(true)
        .build()

    private val _state = MutableStateFlow(PlaybackUiState(mode = library.settings.value.playMode))
    val state: StateFlow<PlaybackUiState> = _state

    private var loadJob: Job? = null
    private var loadToken = 0
    private var loadPending = false
    private var failStreak = 0
    private var tickerJob: Job? = null
    private var sleepJob: Job? = null
    private var lastStatAt = 0L
    private var playStartedAt = 0L

    /** 已解析过的直链缓存：切歌/来回切换不必再等插件，key = song.uid。 */
    private val resolvedCache = java.util.concurrent.ConcurrentHashMap<String, Pair<String, String>>()

    private fun cacheResolved(uid: String, audio: ResolvedAudio) {
        if (resolvedCache.size > 40) resolvedCache.clear()
        resolvedCache[uid] = audio.uri to audio.quality
    }

    init {
        player.volume = library.settings.value.volume
        player.addListener(object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                push()
                if (!isPlaying) {
                    persistQueue()
                    flushListening()
                } else {
                    playStartedAt = System.currentTimeMillis()
                    startTicker()
                }
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                push()
                if (playbackState == Player.STATE_ENDED) {
                    next(auto = true)
                }
            }

            override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
                _state.value = _state.value.copy(error = error.message ?: "播放失败")
                push()
            }
        })
        restoreQueue()
    }

    // ------------------------------------------------------------------ queue

    fun playQueue(songs: List<Song>, startIndex: Int = 0) {
        if (songs.isEmpty()) return
        val index = startIndex.coerceIn(0, songs.lastIndex)
        _state.value = _state.value.copy(queue = songs, index = index, error = null)
        loadCurrent(autoPlay = true)
        persistQueue()
    }

    fun playNow(song: Song, queue: List<Song> = listOf(song)) {
        val index = queue.indexOfFirst { it.uid == song.uid }.coerceAtLeast(0)
        playQueue(queue, index)
    }

    fun enqueueNext(song: Song) {
        val current = _state.value
        val updated = current.queue.toMutableList().also { it.add(current.index + 1, song) }
        _state.value = current.copy(queue = updated)
        persistQueue()
    }

    fun addToQueue(songs: List<Song>) {
        val current = _state.value
        _state.value = current.copy(queue = current.queue + songs)
        persistQueue()
    }

    fun removeQueueItem(index: Int) {
        val current = _state.value
        if (index !in current.queue.indices) return
        val updated = current.queue.toMutableList().also { it.removeAt(index) }
        val newIndex = when {
            updated.isEmpty() -> 0
            index < current.index -> current.index - 1
            else -> current.index
        }
        _state.value = current.copy(queue = updated, index = newIndex.coerceIn(0, (updated.size - 1).coerceAtLeast(0)))
        if (index == current.index && updated.isNotEmpty()) {
            loadCurrent(autoPlay = current.isPlaying)
        }
        persistQueue()
    }

    fun clearQueue() {
        player.stop()
        _state.value = PlaybackUiState(mode = _state.value.mode)
        persistQueue()
    }

    fun playAt(index: Int) {
        val current = _state.value
        if (index !in current.queue.indices) return
        _state.value = current.copy(index = index, error = null)
        loadCurrent(autoPlay = true)
        persistQueue()
    }

    fun next(auto: Boolean = false) {
        val current = _state.value
        if (current.queue.isEmpty()) return
        val nextIndex = when (current.mode) {
            PlayMode.REPEAT_ONE -> if (auto) current.index else (current.index + 1) % current.queue.size
            PlayMode.SHUFFLE -> if (current.queue.size <= 1) current.index
                else generateSequence { (current.queue.indices).random() }.first { it != current.index }
            PlayMode.SEQUENCE -> (current.index + 1) % current.queue.size
        }
        _state.value = current.copy(index = nextIndex, error = null)
        loadCurrent(autoPlay = true)
        persistQueue()
    }

    fun previous() {
        val current = _state.value
        if (current.positionMs > 3_000) {
            seekTo(0)
            return
        }
        if (current.queue.isEmpty()) return
        val prevIndex = when (current.mode) {
            PlayMode.SHUFFLE -> if (current.queue.size <= 1) current.index
                else generateSequence { current.queue.indices.random() }.first { it != current.index }
            else -> if (current.index == 0) current.queue.lastIndex else current.index - 1
        }
        _state.value = current.copy(index = prevIndex, error = null)
        loadCurrent(autoPlay = true)
        persistQueue()
    }

    // --------------------------------------------------------------- transport

    fun togglePlayPause() {
        // 正在解析新歌地址时忽略，否则会把上一首的媒体项重新播起来
        if (loadPending) return
        if (player.isPlaying) player.pause() else {
            if (player.mediaItemCount == 0) loadCurrent(autoPlay = true) else player.play()
        }
    }

    fun play() {
        if (loadPending) return
        if (player.mediaItemCount == 0) loadCurrent(autoPlay = true) else player.play()
    }

    fun pause() = player.pause()

    fun stopPlayback() {
        player.pause()
        seekTo(0)
    }

    fun seekTo(positionMs: Long) {
        player.seekTo(positionMs.coerceAtLeast(0))
        push()
    }

    fun seekBy(deltaMs: Long) {
        seekTo(player.currentPosition + deltaMs)
    }

    fun setMode(mode: PlayMode) {
        _state.value = _state.value.copy(mode = mode)
        library.updateSettings { it.copy(playMode = mode) }
        persistQueue()
    }

    fun cycleMode() {
        val next = when (_state.value.mode) {
            PlayMode.SEQUENCE -> PlayMode.REPEAT_ONE
            PlayMode.REPEAT_ONE -> PlayMode.SHUFFLE
            PlayMode.SHUFFLE -> PlayMode.SEQUENCE
        }
        setMode(next)
    }

    fun setVolume(volume: Float) {
        player.volume = volume.coerceIn(0f, 1f)
        library.updateSettings { it.copy(volume = player.volume) }
    }

    /**
     * 播放页上直接换音质：把偏好写回设置，并用新音质重新解析当前这首，
     * 保持播放位置与播放状态不变。
     */
    fun changeQuality(quality: String) {
        if (library.settings.value.preferredQuality == quality) return
        library.updateSettings { it.copy(preferredQuality = quality) }
        val current = _state.value
        val song = current.song ?: return
        val position = runCatching { player.currentPosition }.getOrDefault(current.positionMs)
        val playing = runCatching { player.isPlaying }.getOrDefault(false)
        _state.value = current.copy(quality = quality)
        loadCurrent(autoPlay = playing, seekToMs = position, songOverride = song)
    }

    fun setSleepTimer(minutes: Int) {
        sleepJob?.cancel()
        val endsAt = if (minutes > 0) System.currentTimeMillis() + minutes * 60_000L else null
        _state.value = _state.value.copy(sleepTimerEndsAt = endsAt)
        library.updateSettings { it.copy(sleepTimerMinutes = minutes) }
        if (minutes > 0) {
            sleepJob = scope.launch(Dispatchers.Main) {
                delay(minutes * 60_000L)
                player.pause()
                _state.value = _state.value.copy(sleepTimerEndsAt = null)
            }
        }
    }

    // ------------------------------------------------------------------ loading

    private fun loadCurrent(
        autoPlay: Boolean,
        seekToMs: Long = 0L,
        songOverride: Song? = null,
    ) {
        val current = _state.value
        val song = songOverride ?: current.queue.getOrNull(current.index) ?: return
        loadToken += 1
        val token = loadToken
        loadJob?.cancel()
        // 立刻让 UI 切到新歌并停掉旧音频：等插件解析的 3–5 秒里不再出现「按了没反应、旧歌还在响」。
        if (songOverride == null) runCatching { player.pause(); player.stop() }
        _state.value = current.copy(
            song = song,
            isPlaying = false,
            isBuffering = true,
            error = null,
            positionMs = seekToMs.coerceAtLeast(0L),
            durationMs = song.durationMs,
            quality = library.settings.value.preferredQuality,
        )
        loadPending = true
        loadJob = scope.launch(Dispatchers.Main) {
            launch(Dispatchers.IO) { runCatching { lyrics.lyrics(song) } }
            val cached = resolvedCache[song.uid]
            val audio: ResolvedAudio
            if (cached != null) {
                audio = ResolvedAudio(cached.first, cached.second, song.sourceId, fromCache = true)
            } else {
                val resolved = runCatching { kotlinx.coroutines.withTimeout(12_000) { resolver.resolve(song) } }
                if (token != loadToken) return@launch
                loadPending = false
                val resolvedAudio = resolved.getOrElse { error ->
                    _state.value = _state.value.copy(
                        isBuffering = false,
                        error = error.message ?: "无法获取播放地址",
                    )
                    // 单曲拿不到直链时自动跳过，最多连跳 3 首，避免一直卡在 0:00
                    failStreak += 1
                    if (failStreak <= 3) {
                        scope.launch(Dispatchers.Main) {
                            delay(1200)
                            next(auto = true)
                        }
                    }
                    return@launch
                }
                audio = resolvedAudio.also { cacheResolved(song.uid, it) }
            }
            if (token != loadToken) return@launch
            loadPending = false
            val metadata = MediaMetadata.Builder()
                .setTitle(song.title)
                .setArtist(song.artistText)
                .setAlbumTitle(song.albumName)
                .apply { song.coverUrl?.let { setArtworkUri(Uri.parse(it)) } }
                .build()
            val item = MediaItem.Builder()
                .setUri(audio.uri)
                .setMediaId(song.uid)
                .setMediaMetadata(metadata)
                .build()
            player.setMediaItem(item)
            player.prepare()
            if (seekToMs > 0) player.seekTo(seekToMs)
            if (autoPlay) player.play()
            _state.value = _state.value.copy(
                isBuffering = false,
                quality = audio.quality,
                song = song,
                durationMs = if (player.duration > 0) player.duration else song.durationMs,
                positionMs = seekToMs.coerceAtLeast(0L),
            )
            failStreak = 0
            library.recordPlay(song)
            // 通知平台插件：写入最近播放 / 上报播放事件（QQ、酷我等需要）。
            val source = plugins?.source(song.sourceId)
            if (source != null) {
                scope.launch(Dispatchers.IO) {
                    runCatching { source.recentPlay(song) }
                    runCatching {
                        source.reportPlayback(
                            JSONObject()
                                .put("type", "start")
                                .put("song", JsonCodec.songToJson(song))
                                .put("position", 0)
                                .put("quality", audio.quality),
                        )
                    }
                }
            }
            if (library.settings.value.crossfadeEnabled) fadeIn()
            startTicker()
            // 预解析下一首，切歌时直接命中缓存
            val queue = _state.value.queue
            queue.getOrNull((_state.value.index + 1) % queue.size.coerceAtLeast(1))?.let { nextSong ->
                if (nextSong.uid != song.uid && resolvedCache[nextSong.uid] == null) {
                    launch(Dispatchers.IO) {
                        runCatching { resolver.resolve(nextSong) }
                            .onSuccess { cacheResolved(nextSong.uid, it) }
                    }
                }
            }
        }
    }

    private fun fadeIn() {
        val target = library.settings.value.volume
        player.volume = 0f
        scope.launch(Dispatchers.Main) {
            val steps = 12
            repeat(steps) { step ->
                delay(60)
                player.volume = target * (step + 1) / steps
            }
            player.volume = target
        }
    }

    private fun startTicker() {
        if (tickerJob?.isActive == true) return
        tickerJob = scope.launch(Dispatchers.Main) {
            while (isActive) {
                push()
                val current = _state.value
                if (current.isPlaying) {
                    val now = System.currentTimeMillis()
                    if (playStartedAt > 0 && now - lastStatAt > 5_000) {
                        val seconds = ((now - lastStatAt).coerceAtMost(15_000)) / 1000
                        if (lastStatAt > 0 && seconds > 0) {
                            current.song?.let { library.addListeningSeconds(it, seconds) }
                        }
                        lastStatAt = now
                    }
                }
                delay(200)
            }
        }
    }

    private fun flushListening() {
        val current = _state.value
        val now = System.currentTimeMillis()
        if (lastStatAt > 0 && now - lastStatAt > 1_000) {
            current.song?.let { library.addListeningSeconds(it, (now - lastStatAt) / 1000) }
        }
        lastStatAt = 0
        if (current.song != null) library.save()
    }

    private fun push() {
        val current = _state.value
        _state.value = current.copy(
            isPlaying = player.isPlaying,
            // 解析地址期间 player 还没有媒体项，播放器状态是 IDLE，不能把「加载中」误判成空闲
            isBuffering = loadPending || player.playbackState == Player.STATE_BUFFERING,
            positionMs = if (loadPending) current.positionMs else player.currentPosition.coerceAtLeast(0),
            durationMs = if (player.duration > 0) player.duration else current.durationMs,
        )
    }

    // --------------------------------------------------------------- persistence

    private fun persistQueue() {
        val current = _state.value
        val prefs = context.getSharedPreferences("coda_player", Context.MODE_PRIVATE)
        val json = JSONObject().apply {
            put("queue", JSONArray().also { arr -> current.queue.forEach { arr.put(JsonCodec.songToJson(it)) } })
            put("index", current.index)
            put("mode", current.mode.name)
        }
        prefs.edit().putString("queue", json.toString()).apply()
    }

    private fun restoreQueue() {
        val prefs = context.getSharedPreferences("coda_player", Context.MODE_PRIVATE)
        val raw = prefs.getString("queue", null) ?: return
        runCatching {
            val json = JSONObject(raw)
            val array = json.optJSONArray("queue") ?: return
            val songs = (0 until array.length()).mapNotNull { JsonCodec.song(array.optJSONObject(it), "local") }
            val index = json.optInt("index", 0).coerceIn(0, (songs.size - 1).coerceAtLeast(0))
            val mode = runCatching { PlayMode.valueOf(json.optString("mode", "SEQUENCE")) }
                .getOrDefault(PlayMode.SEQUENCE)
            _state.value = _state.value.copy(
                queue = songs,
                index = index,
                mode = mode,
                song = songs.getOrNull(index),
                durationMs = songs.getOrNull(index)?.durationMs ?: 0L,
            )
        }
    }

    fun release() {
        loadJob?.cancel()
        tickerJob?.cancel()
        sleepJob?.cancel()
        player.release()
    }
}




