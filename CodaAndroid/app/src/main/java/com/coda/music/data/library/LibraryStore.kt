package com.coda.music.data.library

import android.content.Context
import com.coda.music.data.model.JsonCodec
import com.coda.music.data.model.PlayMode
import com.coda.music.data.model.Song
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

data class LocalPlaylist(
    val id: String,
    val name: String,
    val songUids: List<String> = emptyList(),
    val createdAt: Long = System.currentTimeMillis(),
    val coverUrl: String? = null,
)

data class HistoryEntry(val song: Song, val playedAt: Long)

data class DownloadEntry(
    val song: Song,
    val path: String,
    val quality: String,
    val size: Long,
    val savedAt: Long,
)

data class ListenStat(
    val song: Song,
    val playCount: Int = 0,
    val seconds: Long = 0L,
    val lastPlayed: Long = 0L,
)

data class CodaSettings(
    val preferredQuality: String = "exhigh",
    val crossfadeSeconds: Int = 4,
    val crossfadeEnabled: Boolean = true,
    val gapless: Boolean = true,
    val showTranslation: Boolean = true,
    val showRomanization: Boolean = true,
    val lyricOffsetMs: Long = 0L,
    val sleepTimerMinutes: Int = 0,
    val autoCache: Boolean = true,
    val cacheLimitMb: Int = 2048,
    val showLyricsOnPlayer: Boolean = true,
    val playMode: PlayMode = PlayMode.SEQUENCE,
    val volume: Float = 0.8f,
    /** 界面缩放百分比：新的 100% = 旧版 115% 的视觉大小。 */
    val uiScalePercent: Int = 100,
    /** 车机方向盘方控（媒体键）开关。 */
    val steeringWheelEnabled: Boolean = true,
)

data class AccountState(
    val sourceId: String,
    val userId: String,
    val nickname: String,
    val avatarUrl: String? = null,
    val membership: String = "会员状态未知",
    val credentials: Map<String, String> = emptyMap(),
)

/**
 * Local library: likes, playlists, history, downloads, listening stats,
 * settings and signed-in accounts. Persisted as one JSON document.
 */
class LibraryStore(private val context: Context) {

    private val file = File(context.filesDir, "library.json")
    private val lock = Any()

    private val _liked = MutableStateFlow<List<Song>>(emptyList())
    val liked: StateFlow<List<Song>> = _liked

    private val _playlists = MutableStateFlow<List<LocalPlaylist>>(emptyList())
    val playlists: StateFlow<List<LocalPlaylist>> = _playlists

    private val _history = MutableStateFlow<List<HistoryEntry>>(emptyList())
    val history: StateFlow<List<HistoryEntry>> = _history

    private val _downloads = MutableStateFlow<Map<String, DownloadEntry>>(emptyMap())
    val downloads: StateFlow<Map<String, DownloadEntry>> = _downloads

    private val _stats = MutableStateFlow<Map<String, ListenStat>>(emptyMap())
    val stats: StateFlow<Map<String, ListenStat>> = _stats

    private val _settings = MutableStateFlow(CodaSettings())
    val settings: StateFlow<CodaSettings> = _settings

    private val _accounts = MutableStateFlow<Map<String, AccountState>>(emptyMap())
    val accounts: StateFlow<Map<String, AccountState>> = _accounts

    private val _searchHistory = MutableStateFlow<List<String>>(emptyList())
    val searchHistory: StateFlow<List<String>> = _searchHistory

    private val _onboardingDone = MutableStateFlow(false)
    val onboardingDone: StateFlow<Boolean> = _onboardingDone

    fun load() {
        if (!file.exists()) return
        runCatching {
            val root = JSONObject(file.readText())
            _liked.value = JsonCodec.songs(root.optJSONArray("liked"), "local")
            _playlists.value = root.optJSONArray("playlists")?.let { arr ->
                (0 until arr.length()).mapNotNull { i ->
                    val obj = arr.optJSONObject(i) ?: return@mapNotNull null
                    LocalPlaylist(
                        id = obj.optString("id"),
                        name = obj.optString("name"),
                        songUids = obj.optJSONArray("songs")?.let { s ->
                            (0 until s.length()).mapNotNull { s.optString(it).takeIf { v -> v.isNotBlank() } }
                        } ?: emptyList(),
                        createdAt = obj.optLong("createdAt", System.currentTimeMillis()),
                        coverUrl = obj.optString("coverUrl").takeIf { it.isNotBlank() },
                    )
                }
            } ?: emptyList()
            _history.value = root.optJSONArray("history")?.let { arr ->
                (0 until arr.length()).mapNotNull { i ->
                    val obj = arr.optJSONObject(i) ?: return@mapNotNull null
                    val song = JsonCodec.song(obj.optJSONObject("song"), obj.optString("sourceId", "local"))
                        ?: return@mapNotNull null
                    HistoryEntry(song, obj.optLong("playedAt", 0L))
                }
            } ?: emptyList()
            _downloads.value = root.optJSONObject("downloads")?.let { obj ->
                obj.keys().asSequence().mapNotNull { uid ->
                    val entry = obj.optJSONObject(uid) ?: return@mapNotNull null
                    val song = JsonCodec.song(entry.optJSONObject("song"), "local") ?: return@mapNotNull null
                    uid to DownloadEntry(
                        song = song,
                        path = entry.optString("path"),
                        quality = entry.optString("quality", "standard"),
                        size = entry.optLong("size", 0L),
                        savedAt = entry.optLong("savedAt", 0L),
                    )
                }.toMap()
            } ?: emptyMap()
            _stats.value = root.optJSONObject("stats")?.let { obj ->
                obj.keys().asSequence().mapNotNull { uid ->
                    val entry = obj.optJSONObject(uid) ?: return@mapNotNull null
                    val song = JsonCodec.song(entry.optJSONObject("song"), "local") ?: return@mapNotNull null
                    uid to ListenStat(
                        song = song,
                        playCount = entry.optInt("playCount", 0),
                        seconds = entry.optLong("seconds", 0L),
                        lastPlayed = entry.optLong("lastPlayed", 0L),
                    )
                }.toMap()
            } ?: emptyMap()
            root.optJSONObject("settings")?.let { obj ->
                _settings.value = CodaSettings(
                    preferredQuality = obj.optString("preferredQuality", "exhigh"),
                    crossfadeSeconds = obj.optInt("crossfadeSeconds", 4),
                    crossfadeEnabled = obj.optBoolean("crossfadeEnabled", true),
                    gapless = obj.optBoolean("gapless", true),
                    showTranslation = obj.optBoolean("showTranslation", true),
                    showRomanization = obj.optBoolean("showRomanization", true),
                    lyricOffsetMs = obj.optLong("lyricOffsetMs", 0L),
                    sleepTimerMinutes = obj.optInt("sleepTimerMinutes", 0),
                    autoCache = obj.optBoolean("autoCache", true),
                    cacheLimitMb = obj.optInt("cacheLimitMb", 2048),
                    showLyricsOnPlayer = obj.optBoolean("showLyricsOnPlayer", true),
                    playMode = runCatching { PlayMode.valueOf(obj.optString("playMode", "SEQUENCE")) }
                        .getOrDefault(PlayMode.SEQUENCE),
                    volume = obj.optDouble("volume", 0.8).toFloat(),
                    uiScalePercent = obj.optInt("uiScalePercent", 100).coerceIn(60, 180),
                    steeringWheelEnabled = obj.optBoolean("steeringWheelEnabled", true),
                )
            }
            root.optJSONObject("accounts")?.let { obj ->
                _accounts.value = obj.keys().asSequence().mapNotNull { key ->
                    val entry = obj.optJSONObject(key) ?: return@mapNotNull null
                    val creds = entry.optJSONObject("credentials")?.let { c ->
                        c.keys().asSequence().associateWith { c.optString(it) }
                    } ?: emptyMap()
                    key to AccountState(
                        sourceId = key,
                        userId = entry.optString("userId"),
                        nickname = entry.optString("nickname"),
                        avatarUrl = entry.optString("avatarUrl").takeIf { it.isNotBlank() },
                        membership = entry.optString("membership", "会员状态未知"),
                        credentials = creds,
                    )
                }.toMap()
            }
            _searchHistory.value = root.optJSONArray("searchHistory")?.let { arr ->
                (0 until arr.length()).mapNotNull { arr.optString(it).takeIf { v -> v.isNotBlank() } }
            } ?: emptyList()
            _onboardingDone.value = root.optBoolean("onboardingDone", false)
        }
    }

    fun save() {
        synchronized(lock) {
            val root = JSONObject()
            root.put("liked", JSONArray().also { arr ->
                _liked.value.forEach { arr.put(JsonCodec.songToJson(it)) }
            })
            root.put("playlists", JSONArray().also { arr ->
                _playlists.value.forEach { p ->
                    arr.put(
                        JSONObject()
                            .put("id", p.id)
                            .put("name", p.name)
                            .put("songs", JSONArray(p.songUids))
                            .put("createdAt", p.createdAt)
                            .put("coverUrl", p.coverUrl ?: JSONObject.NULL),
                    )
                }
            })
            root.put("history", JSONArray().also { arr ->
                _history.value.forEach {
                    arr.put(
                        JSONObject()
                            .put("song", JsonCodec.songToJson(it.song))
                            .put("playedAt", it.playedAt),
                    )
                }
            })
            root.put("downloads", JSONObject().also { obj ->
                _downloads.value.forEach { (uid, entry) ->
                    obj.put(
                        uid,
                        JSONObject()
                            .put("song", JsonCodec.songToJson(entry.song))
                            .put("path", entry.path)
                            .put("quality", entry.quality)
                            .put("size", entry.size)
                            .put("savedAt", entry.savedAt),
                    )
                }
            })
            root.put("stats", JSONObject().also { obj ->
                _stats.value.forEach { (uid, stat) ->
                    obj.put(
                        uid,
                        JSONObject()
                            .put("song", JsonCodec.songToJson(stat.song))
                            .put("playCount", stat.playCount)
                            .put("seconds", stat.seconds)
                            .put("lastPlayed", stat.lastPlayed),
                    )
                }
            })
            val settings = _settings.value
            root.put(
                "settings",
                JSONObject()
                    .put("preferredQuality", settings.preferredQuality)
                    .put("crossfadeSeconds", settings.crossfadeSeconds)
                    .put("crossfadeEnabled", settings.crossfadeEnabled)
                    .put("gapless", settings.gapless)
                    .put("showTranslation", settings.showTranslation)
                    .put("showRomanization", settings.showRomanization)
                    .put("lyricOffsetMs", settings.lyricOffsetMs)
                    .put("sleepTimerMinutes", settings.sleepTimerMinutes)
                    .put("autoCache", settings.autoCache)
                    .put("cacheLimitMb", settings.cacheLimitMb)
                    .put("showLyricsOnPlayer", settings.showLyricsOnPlayer)
                    .put("playMode", settings.playMode.name)
                    .put("volume", settings.volume.toDouble())
                    .put("uiScalePercent", settings.uiScalePercent)
                    .put("steeringWheelEnabled", settings.steeringWheelEnabled),
            )
            root.put("accounts", JSONObject().also { obj ->
                _accounts.value.forEach { (key, account) ->
                    obj.put(
                        key,
                        JSONObject()
                            .put("userId", account.userId)
                            .put("nickname", account.nickname)
                            .put("avatarUrl", account.avatarUrl ?: JSONObject.NULL)
                            .put("membership", account.membership)
                            .put(
                                "credentials",
                                JSONObject().also { c -> account.credentials.forEach { (k, v) -> c.put(k, v) } },
                            ),
                    )
                }
            })
            root.put("searchHistory", JSONArray(_searchHistory.value.take(20)))
            root.put("onboardingDone", _onboardingDone.value)
            runCatching {
                val temp = File(file.parentFile, "library.json.tmp")
                temp.writeText(root.toString())
                if (file.exists()) file.delete()
                temp.renameTo(file)
            }
        }
    }

    // ------------------------------------------------------------------ liked

    fun isLiked(song: Song): Boolean = _liked.value.any { it.uid == song.uid }

    fun toggleLike(song: Song): Boolean {
        val likedNow = !isLiked(song)
        _liked.value = if (likedNow) _liked.value + song else _liked.value.filterNot { it.uid == song.uid }
        save()
        return likedNow
    }

    // -------------------------------------------------------------- playlists

    fun createPlaylist(name: String, songs: List<Song> = emptyList()): LocalPlaylist {
        val playlist = LocalPlaylist(
            id = UUID.randomUUID().toString(),
            name = name,
            songUids = songs.map { it.uid },
            coverUrl = songs.firstOrNull()?.coverUrl,
        )
        _playlists.value = _playlists.value + playlist
        save()
        return playlist
    }

    fun addToPlaylist(playlistId: String, song: Song): Boolean {
        val list = _playlists.value
        val index = list.indexOfFirst { it.id == playlistId }
        if (index < 0) return false
        val playlist = list[index]
        if (playlist.songUids.contains(song.uid)) return false
        val updated = playlist.copy(songUids = playlist.songUids + song.uid)
        _playlists.value = list.toMutableList().also { it[index] = updated }
        save()
        return true
    }

    fun removeFromPlaylist(playlistId: String, song: Song) {
        _playlists.value = _playlists.value.map { playlist ->
            if (playlist.id == playlistId) playlist.copy(songUids = playlist.songUids - song.uid) else playlist
        }
        save()
    }

    fun renamePlaylist(playlistId: String, name: String) {
        _playlists.value = _playlists.value.map { if (it.id == playlistId) it.copy(name = name) else it }
        save()
    }

    fun deletePlaylist(playlistId: String) {
        _playlists.value = _playlists.value.filterNot { it.id == playlistId }
        save()
    }

    // ---------------------------------------------------------------- history

    fun recordPlay(song: Song) {
        if (song.sourceId == "local" && song.id.isBlank()) return
        val entry = HistoryEntry(song, System.currentTimeMillis())
        _history.value = (listOf(entry) + _history.value.filterNot { it.song.uid == song.uid }).take(300)
        val stat = _stats.value[song.uid] ?: ListenStat(song)
        _stats.value = _stats.value + (song.uid to stat.copy(
            song = song,
            playCount = stat.playCount + 1,
            lastPlayed = System.currentTimeMillis(),
        ))
        save()
    }

    fun addListeningSeconds(song: Song, seconds: Long) {
        if (seconds <= 0) return
        val stat = _stats.value[song.uid] ?: ListenStat(song)
        _stats.value = _stats.value + (song.uid to stat.copy(seconds = stat.seconds + seconds, song = song))
    }

    fun clearHistory() {
        _history.value = emptyList()
        save()
    }

    // -------------------------------------------------------------- downloads

    fun addDownload(entry: DownloadEntry) {
        _downloads.value = _downloads.value + (entry.song.uid to entry)
        save()
    }

    fun removeDownload(song: Song) {
        _downloads.value[ song.uid]?.let { entry -> runCatching { File(entry.path).delete() } }
        _downloads.value = _downloads.value - song.uid
        save()
    }

    fun downloadedSongs(): List<Song> = _downloads.value.values
        .sortedByDescending { it.savedAt }
        .filter { File(it.path).exists() }
        .map { it.song }

    fun downloadOf(song: Song): DownloadEntry? = _downloads.value[song.uid]

    // --------------------------------------------------------------- settings

    fun updateSettings(transform: (CodaSettings) -> CodaSettings) {
        _settings.value = transform(_settings.value)
        save()
    }

    // --------------------------------------------------------------- accounts

    fun saveAccount(account: AccountState) {
        _accounts.value = _accounts.value + (account.sourceId to account)
        save()
    }

    fun removeAccount(sourceId: String) {
        _accounts.value = _accounts.value - sourceId
        save()
    }

    // --------------------------------------------------------- search history

    fun pushSearch(keyword: String) {
        val trimmed = keyword.trim()
        if (trimmed.isBlank()) return
        _searchHistory.value = (listOf(trimmed) + _searchHistory.value.filterNot { it == trimmed }).take(20)
        save()
    }

    fun clearSearchHistory() {
        _searchHistory.value = emptyList()
        save()
    }

    // -------------------------------------------------------------- onboarding

    fun completeOnboarding() {
        _onboardingDone.value = true
        save()
    }

    // ------------------------------------------------------------------ lyrics

    suspend fun ensureDirectories() = withContext(Dispatchers.IO) {
        File(context.filesDir, "downloads").mkdirs()
        File(context.cacheDir, "audio").mkdirs()
    }
}

