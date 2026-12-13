package com.coda.music.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.coda.music.AppContainer
import com.coda.music.data.model.Album
import com.coda.music.data.model.Artist
import com.coda.music.data.model.Playlist
import com.coda.music.data.model.Song

enum class IOSTab(val title: String) {
    HOME("推荐"),
    EXPLORE("探索"),
    LIBRARY("音乐库"),
}

sealed interface Screen {
    data object Search : Screen
    data class AlbumDetail(val album: Album) : Screen
    data class ArtistDetail(val artist: Artist) : Screen
    data class PlaylistDetail(val playlist: Playlist) : Screen
    data class LocalPlaylistDetail(val playlistId: String) : Screen
    data object LikedSongs : Screen
    data object RecentPlays : Screen
    data object Downloads : Screen
    data object LocalSongs : Screen
    data object ListeningReport : Screen
    data object Settings : Screen
    data object Plugins : Screen
    data object CustomSources : Screen
    data object PluginIndexes : Screen
    data class PluginDetail(val pluginId: String) : Screen
    data object About : Screen
    data object Storage : Screen
    data class Login(val sourceId: String = "") : Screen
    data class SceneFeed(val title: String, val mode: String, val sceneId: String) : Screen
}

class CodaState(val container: AppContainer) {
    var tab by mutableStateOf(IOSTab.HOME)
    val stack = mutableStateListOf<Screen>()
    var nowPlayingOpen by mutableStateOf(false)
    var showQueue by mutableStateOf(false)
    var showComments by mutableStateOf(false)
    var showLyrics by mutableStateOf(true)
    var searchSeed by mutableStateOf<String?>(null)
    var songMenu by mutableStateOf<Song?>(null)
    var playlistPickerFor by mutableStateOf<Song?>(null)
    var platformId by mutableStateOf<String?>(null)
    var toast by mutableStateOf<String?>(null)
    var onboardingOverride by mutableStateOf(false)

    /** 登录 sheet 打开的平台（空串＝当前平台）；null＝未打开。与上游一样是弹在页面上的 sheet。 */
    var loginSourceId by mutableStateOf<String?>(null)

    fun openLogin(sourceId: String = "") {
        loginSourceId = sourceId
    }

    fun closeLogin() {
        loginSourceId = null
    }

    val currentScreen: Screen? get() = stack.lastOrNull()

    fun push(screen: Screen) {
        if (stack.lastOrNull() == screen) return
        stack.add(screen)
    }

    fun pop(): Boolean {
        if (stack.isEmpty()) return false
        stack.removeAt(stack.lastIndex)
        return true
    }

    fun popToRoot() {
        stack.clear()
    }

    fun play(songs: List<Song>, index: Int = 0) {
        if (songs.isEmpty()) return
        container.player.playQueue(songs, index)
    }

    fun showToast(message: String) {
        toast = message
    }

    fun activePlatformId(): String? {
        platformId?.let { id -> return if (container.plugins.platforms.any { it.id == id }) id else null }
        return container.plugins.platforms.firstOrNull()?.id
    }

    fun platform() = activePlatformId()?.let { container.plugins.source(it) }
}

@Composable
fun rememberCodaState(container: AppContainer): CodaState = remember(container) { CodaState(container) }
