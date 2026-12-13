package com.coda.music.data.model

import androidx.compose.runtime.Immutable
import org.json.JSONArray
import org.json.JSONObject

@Immutable
data class ArtistRef(
    val id: String = "",
    val name: String = "",
)

@Immutable
data class AlbumRef(
    val id: String = "",
    val name: String = "",
)

/** Song payload described by PluginSDK GUIDE §6. */
@Immutable
data class Song(
    val id: String,
    val sourceId: String,
    val title: String,
    val artists: List<ArtistRef> = emptyList(),
    val album: AlbumRef? = null,
    val durationMs: Long = 0L,
    val coverUrl: String? = null,
    val fee: Int = 0,
    val kind: String? = null,
    val data: Map<String, Any?> = emptyMap(),
) {
    val uid: String get() = "$sourceId:$id"
    val artistText: String
        get() = artists
            .map { it.name.trim() }
            .filter { it.isNotEmpty() && it != "<unknown>" && !it.equals("unknown", true) }
            .joinToString(" / ")
    val albumName: String
        get() = album?.name?.trim().orEmpty().let {
            if (it == "<unknown>" || it.equals("unknown", true)) "" else it
        }

    fun copyWithData(extra: Map<String, Any?>): Song = copy(data = data + extra)
}

@Immutable
data class Album(
    val id: String,
    val sourceId: String,
    val title: String,
    val artists: List<ArtistRef> = emptyList(),
    val coverUrl: String? = null,
    val trackCount: Int = 0,
    val releaseDate: Long = 0L,
    val description: String? = null,
    val company: String? = null,
    val data: Map<String, Any?> = emptyMap(),
) {
    val uid: String get() = "$sourceId:$id"
    val artistText: String get() = artists.joinToString(" / ") { it.name }
}

@Immutable
data class Artist(
    val id: String,
    val sourceId: String,
    val name: String,
    val coverUrl: String? = null,
    val description: String? = null,
    val aliases: List<String> = emptyList(),
    val songCount: Int = 0,
    val albumCount: Int = 0,
    val data: Map<String, Any?> = emptyMap(),
) {
    val uid: String get() = "$sourceId:$id"
}

@Immutable
data class Playlist(
    val id: String,
    val sourceId: String,
    val title: String,
    val coverUrl: String? = null,
    val trackCount: Int = 0,
    val playCount: Long = 0L,
    val description: String? = null,
    val copywriter: String? = null,
    val creatorName: String? = null,
    val creatorAvatarUrl: String? = null,
    val ownerId: String? = null,
    val type: String = "playlist",
    val isLiked: Boolean = false,
    val isOwned: Boolean = false,
    val isSubscribed: Boolean = false,
    val isDaily: Boolean = false,
    val subscribable: Boolean = true,
    val subtitle: String? = null,
    val data: Map<String, Any?> = emptyMap(),
) {
    val uid: String get() = "$sourceId:$id"
}

@Immutable
data class Page<T>(
    val items: List<T> = emptyList(),
    val total: Int? = null,
    val hasMore: Boolean = false,
)

@Immutable
data class PlaylistDetail(
    val playlist: Playlist,
    val songs: List<Song> = emptyList(),
    val isLiked: Boolean = false,
    val isOwned: Boolean = false,
    val isSubscribed: Boolean = false,
)

@Immutable
data class AlbumDetail(
    val album: Album,
    val songs: List<Song> = emptyList(),
)

@Immutable
data class ArtistDetail(
    val artist: Artist,
    val songs: List<Song> = emptyList(),
    val albums: List<Album> = emptyList(),
)

@Immutable
data class SongComment(
    val id: String,
    val content: String,
    val time: Long = 0L,
    val likedCount: Int = 0,
    val liked: Boolean = false,
    val nickname: String = "",
    val avatarUrl: String? = null,
    val userId: String = "",
    val replyToNickname: String? = null,
    val replyToContent: String? = null,
)

@Immutable
data class CommentsPage(
    val comments: List<SongComment> = emptyList(),
    val hotComments: List<SongComment> = emptyList(),
    val total: Int = 0,
    val hasMore: Boolean = false,
)

@Immutable
data class AudioSourceInfo(
    val url: String,
    val quality: String = "standard",
    val format: String? = null,
    val bitrate: Int? = null,
    val size: Long? = null,
    val durationMs: Long? = null,
    val encryptionScheme: String? = null,
    val encryptionKey: String? = null,
)

@Immutable
data class QualityOption(
    val quality: String,
    val title: String,
    val restriction: String? = null,
    val actual: String? = null,
)

@Immutable
data class HomeBlock(
    val slot: String,
    val title: String,
    val layout: String,
    val requiresLogin: Boolean = false,
    val optional: Boolean = false,
)

@Immutable
data class Shelf(
    val id: String,
    val title: String,
    val tier: String = "popular",
)

@Immutable
data class ListeningScene(
    val title: String,
    val mode: String,
    val sceneId: String,
)

@Immutable
data class CloudTrack(val song: Song, val cloudId: String?, val fileSize: Long = 0L)

@Immutable
data class CloudPage(val items: List<CloudTrack>, val size: Long = 0L, val maxSize: Long = 0L)

@Immutable
data class UserProfile(
    val userId: String,
    val nickname: String,
    val avatarUrl: String? = null,
)

@Immutable
data class Membership(val name: String = "会员状态未知", val isMember: Boolean = false)

/** 插件 `auth@1.qrChannels` 里的一路扫码通道（QQ 的 QQ / 微信）。 */
@Immutable
data class AuthChannel(
    val id: String,
    val name: String,
    val prompt: String? = null,
    val hint: String? = null,
)

@Immutable
data class LyricsPayload(
    val lrc: String? = null,
    val mainFormat: String? = null,
    val mainText: String? = null,
    val translation: String? = null,
    val romanization: String? = null,
    val instrumental: Boolean = false,
)

enum class Quality(val id: String, val title: String) {
    STANDARD("standard", "标准"),
    HIGHER("higher", "较高"),
    EXHIGH("exhigh", "极高"),
    LOSSLESS("lossless", "无损"),
    HIRES("hires", "Hi-Res"),
    JYEFFECT("jyeffect", "高清臻音"),
    SKY("sky", "全景声"),
    JYMASTER("jymaster", "母带");

    companion object {
        fun titleOf(id: String?): String = entries.firstOrNull { it.id == id }?.title ?: (id ?: "标准")
        fun from(id: String?): Quality = entries.firstOrNull { it.id == id } ?: STANDARD
    }
}

enum class PlayMode { SEQUENCE, REPEAT_ONE, SHUFFLE }

// ---------------------------------------------------------------------------
// JSON mapping. All plugin boundaries exchange plain JSON objects.
// ---------------------------------------------------------------------------

object JsonCodec {

    fun toJson(value: Any?): Any? = when (value) {
        null -> null
        is Song -> songToJson(value)
        is Album -> albumToJson(value)
        is Artist -> artistToJson(value)
        is Playlist -> playlistToJson(value)
        is Map<*, *> -> JSONObject().also { obj ->
            value.forEach { (k, v) -> if (k is String) obj.put(k, toJson(v)) }
        }
        is List<*> -> JSONArray().also { arr -> value.forEach { arr.put(toJson(it)) } }
        is JSONObject, is JSONArray -> value
        else -> value
    }

    fun songToJson(song: Song): JSONObject = JSONObject().apply {
        put("id", song.id)
        if (song.sourceId.isNotBlank()) put("sourceId", song.sourceId)
        put("title", song.title)
        put("artists", JSONArray().also { arr ->
            song.artists.forEach { arr.put(JSONObject().put("id", it.id).put("name", it.name)) }
        })
        song.album?.let { put("album", JSONObject().put("id", it.id).put("name", it.name)) }
        put("durationMs", song.durationMs)
        song.coverUrl?.let { put("coverUrl", it) }
        if (song.fee != 0) put("fee", song.fee)
        song.kind?.let { put("kind", it) }
        if (song.data.isNotEmpty()) put("data", toJson(song.data))
    }

    fun albumToJson(album: Album): JSONObject = JSONObject().apply {
        put("id", album.id)
        put("title", album.title)
        put("artists", JSONArray().also { arr ->
            album.artists.forEach { arr.put(JSONObject().put("id", it.id).put("name", it.name)) }
        })
        album.coverUrl?.let { put("coverUrl", it) }
        put("trackCount", album.trackCount)
        if (album.releaseDate > 0) put("releaseDate", album.releaseDate)
        album.description?.let { put("description", it) }
        album.company?.let { put("company", it) }
        if (album.data.isNotEmpty()) put("data", toJson(album.data))
    }

    fun artistToJson(artist: Artist): JSONObject = JSONObject().apply {
        put("id", artist.id)
        put("name", artist.name)
        artist.coverUrl?.let { put("coverUrl", it) }
        artist.description?.let { put("description", it) }
        if (artist.aliases.isNotEmpty()) put("aliases", JSONArray(artist.aliases))
        put("songCount", artist.songCount)
        put("albumCount", artist.albumCount)
        if (artist.data.isNotEmpty()) put("data", toJson(artist.data))
    }

    fun playlistToJson(playlist: Playlist): JSONObject = JSONObject().apply {
        put("id", playlist.id)
        put("title", playlist.title)
        playlist.coverUrl?.let { put("coverUrl", it) }
        put("trackCount", playlist.trackCount)
        put("playCount", playlist.playCount)
        playlist.description?.let { put("description", it) }
        playlist.copywriter?.let { put("copywriter", it) }
        playlist.creatorName?.let { put("creatorName", it) }
        playlist.creatorAvatarUrl?.let { put("creatorAvatarUrl", it) }
        playlist.ownerId?.let { put("ownerId", it) }
        put("type", playlist.type)
        put("isLiked", playlist.isLiked)
        put("isOwned", playlist.isOwned)
        put("isSubscribed", playlist.isSubscribed)
        put("isDaily", playlist.isDaily)
        put("subscribable", playlist.subscribable)
        playlist.subtitle?.let { put("subtitle", it) }
        if (playlist.data.isNotEmpty()) put("data", toJson(playlist.data))
    }

    fun mapOf(json: JSONObject?): Map<String, Any?> {
        if (json == null) return emptyMap()
        val result = LinkedHashMap<String, Any?>()
        json.keys().forEach { key -> result[key] = fromJsonValue(json.opt(key)) }
        return result
    }

    fun fromJsonValue(value: Any?): Any? = when (value) {
        null, JSONObject.NULL -> null
        is JSONArray -> (0 until value.length()).map { fromJsonValue(value.opt(it)) }
        is JSONObject -> mapOf(value)
        else -> value
    }

    // ---- model parsing -----------------------------------------------------

    fun song(json: JSONObject?, sourceId: String): Song? {
        if (json == null) return null
        val id = json.optString("id").ifBlank { json.optString("songId") }
        if (id.isBlank()) return null
        val title = json.optString("title").ifBlank { json.optString("name") }
        val artistsJson = json.opt("artists")
        val artists = when (artistsJson) {
            is JSONArray -> (0 until artistsJson.length()).mapNotNull { i ->
                when (val item = artistsJson.opt(i)) {
                    is JSONObject -> ArtistRef(
                        id = item.optString("id"),
                        name = item.optString("name").ifBlank { item.optString("title") },
                    )
                    is String -> ArtistRef(name = item)
                    else -> null
                }
            }
            is String -> listOf(ArtistRef(name = artistsJson))
            else -> emptyList()
        }.filter { it.name.isNotBlank() }
        val albumJson = json.opt("album")
        val album = when (albumJson) {
            is JSONObject -> AlbumRef(albumJson.optString("id"), albumJson.optString("name"))
            is String -> AlbumRef("", albumJson)
            else -> null
        }
        return Song(
            id = id,
            sourceId = json.optString("sourceId").ifBlank { sourceId },
            title = title,
            artists = artists,
            album = album,
            durationMs = json.optLong("durationMs", 0L),
            coverUrl = json.optString("coverUrl").takeIf { it.isNotBlank() },
            fee = json.optInt("fee", 0),
            kind = json.optString("kind").takeIf { it.isNotBlank() },
            data = JsonCodec.mapOf(json.optJSONObject("data")),
        )
    }

    fun songs(array: JSONArray?, sourceId: String): List<Song> {
        if (array == null) return emptyList()
        return (0 until array.length()).mapNotNull { song(array.optJSONObject(it), sourceId) }
    }

    fun pageOfSongs(json: JSONObject?, sourceId: String): Page<Song> {
        if (json == null) return Page()
        return Page(
            items = songs(json.optJSONArray("items"), sourceId),
            total = json.optInt("total", -1).takeIf { it >= 0 },
            hasMore = json.optBoolean("hasMore", false),
        )
    }

    fun album(json: JSONObject?, sourceId: String): Album? {
        if (json == null) return null
        val id = json.optString("id")
        if (id.isBlank()) return null
        val artists = when (val a = json.opt("artists")) {
            is JSONArray -> (0 until a.length()).mapNotNull { i ->
                when (val item = a.opt(i)) {
                    is JSONObject -> ArtistRef(item.optString("id"), item.optString("name"))
                    is String -> ArtistRef(name = item)
                    else -> null
                }
            }
            is String -> listOf(ArtistRef(name = a))
            else -> emptyList()
        }
        return Album(
            id = id,
            sourceId = sourceId,
            title = json.optString("title").ifBlank { json.optString("name") },
            artists = artists,
            coverUrl = json.optString("coverUrl").takeIf { it.isNotBlank() },
            trackCount = json.optInt("trackCount", 0),
            releaseDate = json.optLong("releaseDate", 0L),
            description = json.optString("description").takeIf { it.isNotBlank() },
            company = json.optString("company").takeIf { it.isNotBlank() },
            data = JsonCodec.mapOf(json.optJSONObject("data")),
        )
    }

    fun artist(json: JSONObject?, sourceId: String): Artist? {
        if (json == null) return null
        val id = json.optString("id")
        if (id.isBlank()) return null
        return Artist(
            id = id,
            sourceId = sourceId,
            name = json.optString("name"),
            coverUrl = json.optString("coverUrl").takeIf { it.isNotBlank() },
            description = json.optString("description").takeIf { it.isNotBlank() },
            aliases = json.optJSONArray("aliases")?.let { arr ->
                (0 until arr.length()).mapNotNull { arr.optString(it).takeIf { s -> s.isNotBlank() } }
            } ?: emptyList(),
            songCount = json.optInt("songCount", 0),
            albumCount = json.optInt("albumCount", 0),
            data = JsonCodec.mapOf(json.optJSONObject("data")),
        )
    }

    fun playlist(json: JSONObject?, sourceId: String): Playlist? {
        if (json == null) return null
        val id = json.optString("id")
        if (id.isBlank()) return null
        return Playlist(
            id = id,
            sourceId = sourceId,
            title = json.optString("title").ifBlank { json.optString("name") },
            coverUrl = json.optString("coverUrl").takeIf { it.isNotBlank() },
            trackCount = json.optInt("trackCount", 0),
            playCount = json.optLong("playCount", 0L),
            description = json.optString("description").takeIf { it.isNotBlank() },
            copywriter = json.optString("copywriter").takeIf { it.isNotBlank() },
            creatorName = json.optString("creatorName").takeIf { it.isNotBlank() },
            creatorAvatarUrl = json.optString("creatorAvatarUrl").takeIf { it.isNotBlank() },
            ownerId = json.optString("ownerId").takeIf { it.isNotBlank() },
            type = json.optString("type", "playlist"),
            isLiked = json.optBoolean("isLiked", false),
            isOwned = json.optBoolean("isOwned", false),
            isSubscribed = json.optBoolean("isSubscribed", false),
            isDaily = json.optBoolean("isDaily", false),
            subscribable = json.optBoolean("subscribable", true),
            subtitle = json.optString("subtitle").takeIf { it.isNotBlank() },
            data = JsonCodec.mapOf(json.optJSONObject("data")),
        )
    }

    fun playlists(array: JSONArray?, sourceId: String): List<Playlist> {
        if (array == null) return emptyList()
        return (0 until array.length()).mapNotNull { playlist(array.optJSONObject(it), sourceId) }
    }

    fun albums(array: JSONArray?, sourceId: String): List<Album> {
        if (array == null) return emptyList()
        return (0 until array.length()).mapNotNull { album(array.optJSONObject(it), sourceId) }
    }

    fun artists(array: JSONArray?, sourceId: String): List<Artist> {
        if (array == null) return emptyList()
        return (0 until array.length()).mapNotNull { artist(array.optJSONObject(it), sourceId) }
    }

    fun comment(json: JSONObject?): SongComment? {
        if (json == null) return null
        val id = json.optString("id")
        if (id.isBlank()) return null
        val user = json.optJSONObject("user")
        val reply = json.optJSONObject("replyTo")
        return SongComment(
            id = id,
            content = json.optString("content"),
            time = json.optLong("time", 0L),
            likedCount = json.optInt("likedCount", 0),
            liked = json.optBoolean("liked", false),
            nickname = user?.optString("nickname").orEmpty(),
            avatarUrl = user?.optString("avatarUrl")?.takeIf { it.isNotBlank() },
            userId = user?.optString("id").orEmpty(),
            replyToNickname = reply?.optString("nickname")?.takeIf { it.isNotBlank() },
            replyToContent = reply?.optString("content")?.takeIf { it.isNotBlank() },
        )
    }

    fun commentsPage(json: JSONObject?): CommentsPage {
        if (json == null) return CommentsPage()
        fun list(key: String): List<SongComment> {
            val arr = json.optJSONArray(key) ?: return emptyList()
            return (0 until arr.length()).mapNotNull { comment(arr.optJSONObject(it)) }
        }
        return CommentsPage(
            comments = list("comments"),
            hotComments = list("hotComments"),
            total = json.optInt("total", 0),
            hasMore = json.optBoolean("hasMore", false),
        )
    }

    fun audioSource(json: JSONObject?): AudioSourceInfo? {
        if (json == null) return null
        val url = json.optString("url")
        if (url.isBlank()) return null
        val encryption = json.optJSONObject("encryption")
        return AudioSourceInfo(
            url = url,
            quality = json.optString("quality", "standard"),
            format = json.optString("format").takeIf { it.isNotBlank() },
            bitrate = json.optInt("bitrate", 0).takeIf { it > 0 },
            size = json.optLong("size", -1L).takeIf { it >= 0 },
            durationMs = json.optLong("durationMs", -1L).takeIf { it >= 0 },
            encryptionScheme = encryption?.optString("scheme")?.takeIf { it.isNotBlank() },
            encryptionKey = encryption?.optString("key")?.takeIf { it.isNotBlank() },
        )
    }

    fun lyrics(json: JSONObject?): LyricsPayload {
        if (json == null) return LyricsPayload()
        val main = json.optJSONObject("main")
        return LyricsPayload(
            lrc = json.optString("lrc").takeIf { it.isNotBlank() },
            mainFormat = main?.optString("format")?.takeIf { it.isNotBlank() },
            mainText = main?.optString("text")?.takeIf { it.isNotBlank() },
            translation = json.optString("translation").takeIf { it.isNotBlank() },
            romanization = json.optString("romanization").takeIf { it.isNotBlank() },
            instrumental = json.optBoolean("instrumental", false),
        )
    }
}
