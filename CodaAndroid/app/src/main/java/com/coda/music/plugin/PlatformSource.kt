package com.coda.music.plugin

import com.coda.music.data.model.Album
import com.coda.music.data.model.AlbumDetail
import com.coda.music.data.model.AlbumRef
import com.coda.music.data.model.AudioSourceInfo
import com.coda.music.data.model.Artist
import com.coda.music.data.model.ArtistDetail
import com.coda.music.data.model.ArtistRef
import com.coda.music.data.model.CloudPage
import com.coda.music.data.model.CloudTrack
import com.coda.music.data.model.CommentsPage
import com.coda.music.data.model.HomeBlock
import com.coda.music.data.model.JsonCodec
import com.coda.music.data.model.ListeningScene
import com.coda.music.data.model.LyricsPayload
import com.coda.music.data.model.AuthChannel
import com.coda.music.data.model.Membership
import com.coda.music.data.model.Page
import com.coda.music.data.model.Playlist
import com.coda.music.data.model.PlaylistDetail
import com.coda.music.data.model.QualityOption
import com.coda.music.data.model.Shelf
import com.coda.music.data.model.Song
import com.coda.music.data.model.UserProfile
import org.json.JSONArray
import org.json.JSONObject

/**
 * A registered source from a plugin, with typed access to every capability the
 * PluginSDK defines. Missing capabilities simply return null/empty so the UI can
 * hide the corresponding feature — same contract as Coda.
 */
class PlatformSource(
    val plugin: InstalledPlugin,
    val source: PluginSource,
    val state: SourceState,
    private val runtimeProvider: (String) -> PluginRuntime?,
) {
    val id: String = source.id
    val name: String = source.name
    val pluginId: String = plugin.manifest.id
    val pluginName: String = plugin.manifest.name
    val palette: List<String> = source.markPalette
    val isPlatform: Boolean get() = state == SourceState.ENABLED
    val isAvailable: Boolean get() = state != SourceState.DISABLED

    private fun runtime(): PluginRuntime =
        runtimeProvider(pluginId) ?: throw PluginError("script", "插件未运行")

    fun has(capability: String, member: String): Boolean = runtime().supports(id, capability, member)

    fun hasCapability(capability: String): Boolean = runtime().supportsAny(id, capability)

    /** 插件的 cookie 罐：宿主网页登录兜底时用来灌入 cookie。 */
    fun cookieJar(): PluginCookieJar? = runtimeProvider(pluginId)?.cookieJar()

    fun constant(capability: String, key: String): Any? = runtime().constant(id, capability, key)

    private suspend fun call(capability: String, member: String, args: List<Any?>, timeoutMs: Long = 20_000L): Any? =
        runtime().call(id, capability, member, args, timeoutMs)

    // ------------------------------------------------------------------ search

    suspend fun searchSongs(keyword: String, limit: Int = 30, offset: Int = 0): Page<Song> {
        if (!has("search@1", "searchSongs")) return Page()
        val raw = call("search@1", "searchSongs", listOf(keyword, limit, offset))
        return JsonCodec.pageOfSongs(raw as? JSONObject, id)
    }

    suspend fun searchAlbums(keyword: String, limit: Int = 30, offset: Int = 0): Page<Album> {
        if (!has("search@1", "searchAlbums")) return Page()
        val raw = call("search@1", "searchAlbums", listOf(keyword, limit, offset)) as? JSONObject
        return Page(JsonCodec.albums(raw?.optJSONArray("items"), id), raw?.optInt("total"), raw?.optBoolean("hasMore") ?: false)
    }

    suspend fun searchArtists(keyword: String, limit: Int = 30, offset: Int = 0): Page<Artist> {
        if (!has("search@1", "searchArtists")) return Page()
        val raw = call("search@1", "searchArtists", listOf(keyword, limit, offset)) as? JSONObject
        return Page(JsonCodec.artists(raw?.optJSONArray("items"), id), raw?.optInt("total"), raw?.optBoolean("hasMore") ?: false)
    }

    suspend fun searchPlaylists(keyword: String, limit: Int = 30, offset: Int = 0): Page<Playlist> {
        if (!has("search@1", "searchPlaylists")) return Page()
        val raw = call("search@1", "searchPlaylists", listOf(keyword, limit, offset)) as? JSONObject
        return Page(JsonCodec.playlists(raw?.optJSONArray("items"), id), raw?.optInt("total"), raw?.optBoolean("hasMore") ?: false)
    }

    suspend fun suggestions(keyword: String, limit: Int = 8): List<String> {
        if (!has("search@1", "suggestions")) return emptyList()
        val raw = call("search@1", "suggestions", listOf(keyword, limit)) as? JSONArray ?: return emptyList()
        return (0 until raw.length()).mapNotNull { raw.optString(it).takeIf { s -> s.isNotBlank() } }
    }

    // ------------------------------------------------------------------ playback

    val qualities: List<String>
        get() {
            val raw = constant("playback.audio@1", "qualities")
            if (raw is JSONArray) {
                return (0 until raw.length()).mapNotNull { raw.optString(it).takeIf { s -> s.isNotBlank() } }
            }
            return listOf("standard")
        }

    suspend fun qualityOptions(song: Song): List<QualityOption> {
        if (!has("playback.audio@1", "qualityOptions")) return emptyList()
        val raw = call("playback.audio@1", "qualityOptions", listOf(JsonCodec.songToJson(song))) as? JSONArray ?: return emptyList()
        return (0 until raw.length()).mapNotNull { i ->
            val obj = raw.optJSONObject(i) ?: return@mapNotNull null
            QualityOption(
                quality = obj.optString("quality"),
                title = obj.optString("title").ifBlank { obj.optString("quality") },
                restriction = obj.optString("restriction").takeIf { it.isNotBlank() },
                actual = obj.optString("actual").takeIf { it.isNotBlank() },
            )
        }
    }

    suspend fun getAudioSource(song: Song, quality: String): AudioSourceInfo? {
        if (!has("playback.audio@1", "getAudioSource")) return null
        val timeout = (constant("playback.audio@1", "timeoutMs") as? Number)?.toLong() ?: 30_000L
        val raw = call(
            "playback.audio@1",
            "getAudioSource",
            listOf(JsonCodec.songToJson(song), quality),
            timeoutMs = timeout.coerceAtMost(60_000L),
        ) as? JSONObject
        return JsonCodec.audioSource(raw)
    }

    val foreignSongs: Boolean get() = constant("playback.audio@1", "foreignSongs") == true
    val wholeFile: Boolean get() = constant("playback.audio@1", "wholeFile") == true

    // -------------------------------------------------------------------- lyrics

    suspend fun getLyrics(song: Song): LyricsPayload? {
        if (!has("lyrics@1", "getLyrics")) return null
        val raw = call("lyrics@1", "getLyrics", listOf(JsonCodec.songToJson(song))) as? JSONObject ?: return null
        return JsonCodec.lyrics(raw)
    }

    // -------------------------------------------------------------- library

    suspend fun userPlaylists(): List<Playlist> {
        if (!has("library@1", "getUserPlaylists")) return emptyList()
        val raw = call("library@1", "getUserPlaylists", emptyList()) as? JSONArray ?: return emptyList()
        return JsonCodec.playlists(raw, id)
    }

    suspend fun likedSongs(): List<Song> {
        if (!has("library@1", "getLikedSongs")) return emptyList()
        val raw = call("library@1", "getLikedSongs", emptyList()) as? JSONArray ?: return emptyList()
        return JsonCodec.songs(raw, id)
    }

    suspend fun userAlbums(): List<Album> {
        if (!has("library@1", "getUserAlbums")) return emptyList()
        val raw = call("library@1", "getUserAlbums", emptyList()) as? JSONArray ?: return emptyList()
        return JsonCodec.albums(raw, id)
    }

    suspend fun followedArtists(): List<Artist> {
        if (!has("library@1", "getFollowedArtists")) return emptyList()
        val raw = call("library@1", "getFollowedArtists", emptyList()) as? JSONArray ?: return emptyList()
        return JsonCodec.artists(raw, id)
    }

    suspend fun recentSongs(limit: Int = 100): List<Pair<Song, Long>> {
        if (!has("library@1", "getRecentSongs")) return emptyList()
        val raw = call("library@1", "getRecentSongs", listOf(limit)) as? JSONArray ?: return emptyList()
        return (0 until raw.length()).mapNotNull { i ->
            val obj = raw.optJSONObject(i) ?: return@mapNotNull null
            val song = JsonCodec.song(obj.optJSONObject("song"), id) ?: return@mapNotNull null
            song to obj.optLong("playedAt", 0L)
        }
    }

    // --------------------------------------------------------------- catalog

    suspend fun playlistDetail(playlist: Playlist): PlaylistDetail? {
        if (!has("catalog@1", "getPlaylistDetail")) return null
        val raw = call("catalog@1", "getPlaylistDetail", listOf(JsonCodec.playlistToJson(playlist))) as? JSONObject
            ?: return null
        val detailPlaylist = JsonCodec.playlist(raw.optJSONObject("playlist"), id) ?: playlist
        return PlaylistDetail(
            playlist = detailPlaylist,
            songs = JsonCodec.songs(raw.optJSONArray("songs"), id),
            isLiked = raw.optBoolean("isLiked", detailPlaylist.isLiked),
            isOwned = raw.optBoolean("isOwned", detailPlaylist.isOwned),
            isSubscribed = raw.optBoolean("isSubscribed", detailPlaylist.isSubscribed),
        )
    }

    suspend fun albumDetail(album: Album): AlbumDetail? {
        if (!has("catalog@1", "getAlbumDetail")) return null
        val raw = call("catalog@1", "getAlbumDetail", listOf(JsonCodec.albumToJson(album))) as? JSONObject
            ?: return null
        return AlbumDetail(
            album = JsonCodec.album(raw.optJSONObject("album"), id) ?: album,
            songs = JsonCodec.songs(raw.optJSONArray("songs"), id),
        )
    }

    suspend fun artistDetail(artist: Artist): ArtistDetail? {
        if (!has("catalog@1", "getArtistDetail")) return null
        val raw = call("catalog@1", "getArtistDetail", listOf(JsonCodec.artistToJson(artist))) as? JSONObject
            ?: return null
        return ArtistDetail(
            artist = JsonCodec.artist(raw.optJSONObject("artist"), id) ?: artist,
            songs = JsonCodec.songs(raw.optJSONArray("songs"), id),
        )
    }

    suspend fun artistAlbums(artist: Artist, limit: Int = 30, offset: Int = 0): Page<Album> {
        if (!has("catalog@1", "getArtistAlbums")) return Page()
        val raw = call("catalog@1", "getArtistAlbums", listOf(JsonCodec.artistToJson(artist), limit, offset)) as? JSONObject
        return Page(JsonCodec.albums(raw?.optJSONArray("items"), id), raw?.optInt("total"), raw?.optBoolean("hasMore") ?: false)
    }

    suspend fun similarArtists(artist: Artist): List<Artist> {
        if (!has("catalog@1", "getSimilarArtists")) return emptyList()
        val raw = call("catalog@1", "getSimilarArtists", listOf(JsonCodec.artistToJson(artist))) as? JSONArray
            ?: return emptyList()
        return JsonCodec.artists(raw, id)
    }

    suspend fun similarSongs(song: Song, limit: Int = 20): List<Song> {
        if (!has("catalog@1", "getSimilarSongs")) return emptyList()
        val raw = call("catalog@1", "getSimilarSongs", listOf(JsonCodec.songToJson(song), limit)) as? JSONArray
            ?: return emptyList()
        return JsonCodec.songs(raw, id)
    }

    // ------------------------------------------------------- recommendations

    suspend fun dailySongs(): List<Song> {
        if (!has("recommendations@1", "getDailySongs")) return emptyList()
        return JsonCodec.songs(call("recommendations@1", "getDailySongs", emptyList()) as? JSONArray, id)
    }

    suspend fun recommendedSongs(): List<Song> {
        if (!has("recommendations@1", "getRecommendedSongs")) return emptyList()
        return JsonCodec.songs(call("recommendations@1", "getRecommendedSongs", emptyList()) as? JSONArray, id)
    }

    suspend fun personalFm(): List<Song> {
        if (!has("recommendations@1", "getPersonalFm")) return emptyList()
        return JsonCodec.songs(call("recommendations@1", "getPersonalFm", emptyList()) as? JSONArray, id)
    }

    suspend fun recommendedCollections(limit: Int = 12): List<Playlist> {
        if (!has("recommendations@1", "getRecommendedCollections")) return emptyList()
        return JsonCodec.playlists(
            call("recommendations@1", "getRecommendedCollections", listOf(limit)) as? JSONArray,
            id,
        )
    }

    suspend fun dislikeSong(song: Song, from: String): Song? {
        if (!has("recommendations@1", "dislikeSong")) return null
        val raw = call("recommendations@1", "dislikeSong", listOf(JsonCodec.songToJson(song), from))
        return JsonCodec.song(raw as? JSONObject, id)
    }

    // ------------------------------------------------------------------ explore

    fun shelves(): List<Shelf> {
        val raw = constant("explore@1", "shelves") as? JSONArray ?: return emptyList()
        return (0 until raw.length()).mapNotNull { i ->
            val obj = raw.optJSONObject(i) ?: return@mapNotNull null
            Shelf(obj.optString("id"), obj.optString("title"), obj.optString("tier", "popular"))
        }
    }

    suspend fun dynamicShelves(): List<Shelf> {
        if (!has("explore@1", "getShelves")) return emptyList()
        val raw = call("explore@1", "getShelves", emptyList()) as? JSONArray ?: return emptyList()
        return (0 until raw.length()).mapNotNull { i ->
            val obj = raw.optJSONObject(i) ?: return@mapNotNull null
            Shelf(obj.optString("id"), obj.optString("title"), obj.optString("tier", "popular"))
        }
    }

    suspend fun sectionItems(shelfId: String, offset: Int = 0, limit: Int = 30): Page<Playlist> {
        if (!has("explore@1", "getSectionItems")) return Page()
        val raw = call("explore@1", "getSectionItems", listOf(shelfId, offset, limit)) as? JSONObject
        return Page(JsonCodec.playlists(raw?.optJSONArray("items"), id), raw?.optInt("total"), raw?.optBoolean("hasMore") ?: false)
    }

    // --------------------------------------------------------------------- home

    fun blocks(): List<HomeBlock> {
        val raw = constant("coda.home@1", "blocks") as? JSONArray ?: return emptyList()
        return (0 until raw.length()).mapNotNull { i ->
            val obj = raw.optJSONObject(i) ?: return@mapNotNull null
            HomeBlock(
                slot = obj.optString("slot"),
                title = obj.optString("title"),
                layout = obj.optString("layout", "songs"),
                requiresLogin = obj.optBoolean("requiresLogin", false),
                optional = obj.optBoolean("optional", false),
            )
        }
    }

    suspend fun homeFeed(refresh: Boolean = false): Map<String, List<Any>> {
        if (!has("coda.home@1", "getHomeFeed")) return emptyMap()
        val raw = call("coda.home@1", "getHomeFeed", listOf(refresh)) as? JSONObject ?: return emptyMap()
        val result = LinkedHashMap<String, List<Any>>()
        raw.keys().forEach { key ->
            val array = raw.optJSONArray(key) ?: return@forEach
            val layout = blocks().firstOrNull { it.slot == key }?.layout ?: "songs"
            result[key] = if (layout == "playlists") JsonCodec.playlists(array, id) else JsonCodec.songs(array, id)
        }
        return result
    }

    fun homeModules(): List<String> {
        val raw = constant("coda.home@1", "modules") as? JSONArray ?: return emptyList()
        return (0 until raw.length()).mapNotNull { raw.optString(it).takeIf { s -> s.isNotBlank() } }
    }

    suspend fun listeningScenes(): List<ListeningScene> {
        if (!has("coda.home@1", "getListeningScenes")) return emptyList()
        val raw = call("coda.home@1", "getListeningScenes", emptyList()) as? JSONArray ?: return emptyList()
        return (0 until raw.length()).mapNotNull { i ->
            val obj = raw.optJSONObject(i) ?: return@mapNotNull null
            ListeningScene(obj.optString("title"), obj.optString("mode"), obj.optString("sceneId"))
        }
    }

    suspend fun sceneFeed(mode: String, sceneId: String, state: JSONObject?): Pair<List<Song>, JSONObject?>? {
        if (!has("coda.home@1", "getSceneFeed")) return null
        val request = JSONObject().put("mode", mode).put("sceneId", sceneId).put("state", state ?: JSONObject.NULL)
        val raw = call("coda.home@1", "getSceneFeed", listOf(request)) as? JSONObject ?: return null
        return JsonCodec.songs(raw.optJSONArray("songs"), id) to raw.optJSONObject("state")
    }

    // -------------------------------------------------------------------- charts

    suspend fun toplists(): List<Playlist> {
        if (!has("coda.charts@1", "getToplists")) return emptyList()
        return JsonCodec.playlists(call("coda.charts@1", "getToplists", emptyList()) as? JSONArray, id)
    }

    suspend fun toplistPreview(chart: Playlist): List<Song> {
        if (!has("coda.charts@1", "getToplistPreview")) return emptyList()
        val raw = call("coda.charts@1", "getToplistPreview", listOf(JsonCodec.playlistToJson(chart))) as? JSONArray
            ?: return emptyList()
        val first = raw.opt(0)
        return if (first is JSONObject && first.has("song")) {
            (0 until raw.length()).mapNotNull { JsonCodec.song(raw.optJSONObject(it)?.optJSONObject("song"), id) }
        } else {
            JsonCodec.songs(raw, id)
        }
    }

    // -------------------------------------------------------------------- browse

    suspend fun newAlbums(limit: Int = 12, offset: Int = 0): List<Album> {
        if (!has("coda.browse@1", "getNewAlbums")) return emptyList()
        return JsonCodec.albums(call("coda.browse@1", "getNewAlbums", listOf(limit, offset)) as? JSONArray, id)
    }

    suspend fun topArtists(limit: Int = 12): List<Artist> {
        if (!has("coda.browse@1", "getTopArtists")) return emptyList()
        return JsonCodec.artists(call("coda.browse@1", "getTopArtists", listOf(limit)) as? JSONArray, id)
    }

    suspend fun categoryPlaylists(category: String, order: String = "hot", limit: Int = 30, offset: Int = 0): Page<Playlist> {
        if (!has("coda.browse@1", "getCategoryPlaylists")) return Page()
        val raw = call("coda.browse@1", "getCategoryPlaylists", listOf(category, order, limit, offset)) as? JSONObject
        return Page(JsonCodec.playlists(raw?.optJSONArray("items"), id), raw?.optInt("total"), raw?.optBoolean("hasMore") ?: false)
    }

    suspend fun dailyCollections(): List<Playlist> {
        if (!has("coda.browse@1", "getDailyCollections")) return emptyList()
        return JsonCodec.playlists(call("coda.browse@1", "getDailyCollections", emptyList()) as? JSONArray, id)
    }

    // ------------------------------------------------------------------ comments

    suspend fun comments(song: Song, sort: String = "hot", offset: Int = 0, limit: Int = 20, before: Long? = null): CommentsPage {
        if (!has("coda.comments@1", "getComments")) return CommentsPage()
        val raw = call(
            "coda.comments@1",
            "getComments",
            listOf(JsonCodec.songToJson(song), sort, offset, limit, before ?: JSONObject.NULL),
        ) as? JSONObject
        return JsonCodec.commentsPage(raw)
    }

    suspend fun postComment(song: Song, content: String, replyTo: String?): Boolean {
        if (!has("coda.comments@1", "postComment")) throw PluginError("unsupported", "该平台不支持发表评论")
        call("coda.comments@1", "postComment", listOf(JsonCodec.songToJson(song), content, replyTo ?: JSONObject.NULL))
        return true
    }

    suspend fun likeComment(song: Song, commentId: String, liked: Boolean) {
        if (!has("coda.comments@1", "likeComment")) return
        call("coda.comments@1", "likeComment", listOf(JsonCodec.songToJson(song), commentId, liked))
    }

    // ---------------------------------------------------------------------- cloud

    suspend fun cloudTracks(): CloudPage? {
        if (!has("coda.cloud@1", "getCloudTracks")) return null
        val raw = call("coda.cloud@1", "getCloudTracks", emptyList()) as? JSONObject ?: return null
        val items = raw.optJSONArray("items") ?: JSONArray()
        val tracks = (0 until items.length()).mapNotNull { i ->
            val obj = items.optJSONObject(i) ?: return@mapNotNull null
            val song = JsonCodec.song(obj.optJSONObject("song"), id) ?: return@mapNotNull null
            CloudTrack(song, obj.optString("cloudId").takeIf { it.isNotBlank() }, obj.optLong("fileSize", 0L))
        }
        return CloudPage(tracks, raw.optLong("size", 0L), raw.optLong("maxSize", 0L))
    }

    // ----------------------------------------------------------------- mutations

    suspend fun likeSong(song: Song, liked: Boolean) {
        if (!has("mutations@1", "likeSong")) throw PluginError("unsupported", "该平台不支持收藏")
        call("mutations@1", "likeSong", listOf(JsonCodec.songToJson(song), liked))
    }

    suspend fun createPlaylist(name: String, isPrivate: Boolean): Playlist? {
        if (!has("mutations@1", "createPlaylist")) throw PluginError("unsupported", "该平台不支持新建歌单")
        val raw = call("mutations@1", "createPlaylist", listOf(name, isPrivate)) as? JSONObject
        return JsonCodec.playlist(raw, id)
    }

    suspend fun subscribePlaylist(playlist: Playlist, subscribed: Boolean) {
        if (!has("mutations@1", "subscribePlaylist")) throw PluginError("unsupported", "该平台不支持收藏歌单")
        call("mutations@1", "subscribePlaylist", listOf(JsonCodec.playlistToJson(playlist), subscribed))
    }

    suspend fun subscribeAlbum(album: Album, saved: Boolean) {
        if (!has("mutations@1", "subscribeAlbum")) throw PluginError("unsupported", "该平台不支持收藏专辑")
        call("mutations@1", "subscribeAlbum", listOf(JsonCodec.albumToJson(album), saved))
    }

    suspend fun followArtist(artist: Artist, followed: Boolean) {
        if (!has("mutations@1", "followArtist")) throw PluginError("unsupported", "该平台不支持关注歌手")
        call("mutations@1", "followArtist", listOf(JsonCodec.artistToJson(artist), followed))
    }

    // -------------------------------------------------------------------- stats

    suspend fun playRanking(week: Boolean): List<Pair<Song, Int>> {
        if (!has("coda.stats@1", "getPlayRanking")) return emptyList()
        val raw = call("coda.stats@1", "getPlayRanking", listOf(JSONObject.NULL, week)) as? JSONArray ?: return emptyList()
        return (0 until raw.length()).mapNotNull { i ->
            val obj = raw.optJSONObject(i) ?: return@mapNotNull null
            val song = JsonCodec.song(obj.optJSONObject("song"), id) ?: return@mapNotNull null
            song to obj.optInt("playCount", 0)
        }
    }

    // ------------------------------------------------------------------- reports

    suspend fun reportPlayback(event: JSONObject) {
        if (!has("reports@1", "reportPlayback")) return
        call("reports@1", "reportPlayback", listOf(event))
    }

    suspend fun recentPlay(song: Song) {
        if (!has("reports@1", "recentPlay")) return
        call("reports@1", "recentPlay", listOf(JsonCodec.songToJson(song)))
    }

    suspend fun deleteCloudTrack(song: Song, cloudId: Any?) {
        if (!has("coda.cloud@1", "deleteCloudTrack")) return
        call("coda.cloud@1", "deleteCloudTrack", listOf(JsonCodec.songToJson(song), cloudId ?: JSONObject.NULL))
    }

    // ---------------------------------------------------------------------- auth

    val hasAuth: Boolean get() = hasCapability("auth@1")

    val hasQrLogin: Boolean get() = has("auth@1", "createQr")

    val hasWebLogin: Boolean get() = has("auth@1", "webLogin")

    suspend fun webLogin(): JSONObject? {
        if (!hasWebLogin) return null
        return call("auth@1", "webLogin", emptyList(), 300_000L) as? JSONObject
    }

    suspend fun createQr(channel: String?): JSONObject? {
        if (!has("auth@1", "createQr")) return null
        return call("auth@1", "createQr", listOf(channel ?: JSONObject.NULL), 60_000L) as? JSONObject
    }

    suspend fun checkLogin(key: String): JSONObject? {
        if (!has("auth@1", "checkLogin")) return null
        return call("auth@1", "checkLogin", listOf(key), 30_000L) as? JSONObject
    }

    suspend fun cancelQr(key: String) {
        if (has("auth@1", "cancelQr")) call("auth@1", "cancelQr", listOf(key))
    }

    suspend fun authChannels(): List<AuthChannel> {
        val raw = constant("auth@1", "qrChannels") as? JSONArray ?: return emptyList()
        return (0 until raw.length()).mapNotNull { i ->
            val obj = raw.optJSONObject(i) ?: return@mapNotNull null
            AuthChannel(
                id = obj.optString("id"),
                name = obj.optString("name"),
                prompt = obj.optString("prompt").takeIf { it.isNotBlank() },
                hint = obj.optString("singleDeviceHint").takeIf { it.isNotBlank() },
            )
        }
    }

    suspend fun profile(credentials: Map<String, String>): UserProfile? {
        if (!has("auth@1", "getProfile")) return null
        val json = JSONObject().apply { credentials.forEach { (k, v) -> put(k, v) } }
        val raw = call("auth@1", "getProfile", listOf(json)) as? JSONObject ?: return null
        return UserProfile(
            userId = raw.optString("userId"),
            nickname = raw.optString("nickname"),
            avatarUrl = raw.optString("avatarUrl").takeIf { it.isNotBlank() },
        )
    }

    suspend fun membership(credentials: Map<String, String>): Membership? {
        if (!has("auth@1", "getMembership")) return null
        val json = JSONObject().apply { credentials.forEach { (k, v) -> put(k, v) } }
        val raw = call("auth@1", "getMembership", listOf(json)) as? JSONObject ?: return null
        return Membership(raw.optString("name", "会员状态未知"), raw.optBoolean("isMember", false))
    }

    suspend fun restoreSession(credentials: Map<String, String>) {
        if (!has("auth@1", "restoreSession")) return
        val json = JSONObject().apply { credentials.forEach { (k, v) -> put(k, v) } }
        call("auth@1", "restoreSession", listOf(json))
    }

    suspend fun logout() {
        if (has("auth@1", "logout")) call("auth@1", "logout", emptyList())
    }

    fun displayArtistRefs(song: Song): List<ArtistRef> = song.artists
}
