package com.coda.music.ui.screens
import com.coda.music.ui.components.LocalChromeClearance
import androidx.compose.ui.focus.focusRequester

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import com.coda.music.ui.icons.Icon
import com.coda.music.ui.icons.Sf
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.coda.music.data.model.Album
import com.coda.music.data.model.Artist
import com.coda.music.data.model.Playlist
import com.coda.music.data.model.Song
import com.coda.music.ui.CodaState
import com.coda.music.ui.Screen
import com.coda.music.ui.components.CoverCard
import com.coda.music.ui.components.CoverImage
import com.coda.music.ui.components.EmptyState
import com.coda.music.ui.components.SongRow
import com.coda.music.ui.components.SuggestionChip
import com.coda.music.ui.components.formatDuration
import com.coda.music.ui.theme.Coda
import com.coda.music.ui.theme.Theme
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import com.coda.music.ui.components.plainCard

private data class SearchResults(
    val loading: Boolean = false,
    val searched: Boolean = false,
    val songs: List<Song> = emptyList(),
    val albums: List<Album> = emptyList(),
    val artists: List<Artist> = emptyList(),
    val playlists: List<Playlist> = emptyList(),
    val error: String? = null,
)

/**
 * 搜索页，对齐上游 Features/Pages/SearchView.swift：
 * 大标题「搜索：关键词」+ 灰色搜索框 + 建议词 + 平台分段控件 + 单曲/歌手/专辑/歌单分区。
 */
@Composable
fun SearchScreen(state: CodaState, onBack: () -> Unit) {
    val palette = Coda.colors
    val sources by state.container.plugins.sources.collectAsState()
    val platforms = remember(sources) { sources.filter { it.isPlatform } }
    var query by remember { mutableStateOf(state.searchSeed.orEmpty()) }
    var submitted by remember { mutableStateOf(state.searchSeed.orEmpty()) }
    var platformFilter by remember { mutableStateOf<String?>(null) }
    var results by remember { mutableStateOf(SearchResults()) }
    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    val scope = rememberCoroutineScope()
    var suggestions by remember { mutableStateOf<List<String>>(emptyList()) }

    suspend fun runSearch(keyword: String) {
        if (keyword.isBlank()) return
        submitted = keyword
        results = SearchResults(loading = true, searched = true)
        state.container.searchHistory.record(keyword)
        state.container.library.pushSearch(keyword)
        val aggregated = coroutineScope {
            platforms.map { source ->
                async {
                    SearchResults(
                        songs = runCatching { source.searchSongs(keyword, 30, 0).items }.getOrDefault(emptyList()),
                        albums = runCatching { source.searchAlbums(keyword, 12, 0).items }.getOrDefault(emptyList()),
                        artists = runCatching { source.searchArtists(keyword, 12, 0).items }.getOrDefault(emptyList()),
                        playlists = runCatching { source.searchPlaylists(keyword, 12, 0).items }.getOrDefault(emptyList()),
                    )
                }
            }.awaitAll()
        }
        results = SearchResults(
            loading = false,
            searched = true,
            songs = aggregated.flatMap { it.songs }.distinctBy { it.uid },
            albums = aggregated.flatMap { it.albums }.distinctBy { it.uid },
            artists = aggregated.flatMap { it.artists }.distinctBy { it.uid },
            playlists = aggregated.flatMap { it.playlists }.distinctBy { it.uid },
            error = if (platforms.isEmpty()) "还没有安装插件" else null,
        )
    }

    LaunchedEffect(state.searchSeed) {
        if (!state.searchSeed.isNullOrBlank()) {
            query = state.searchSeed.orEmpty()
            runSearch(query)
        } else {
            runCatching { focus.requestFocus() }
        }
    }

    LaunchedEffect(query) {
        if (query.isNotBlank() && platforms.isNotEmpty()) {
            kotlinx.coroutines.delay(280)
            suggestions = platforms.flatMap { source ->
                runCatching { source.suggestions(query, 6) }.getOrDefault(emptyList())
            }.distinct().take(8)
        } else {
            suggestions = emptyList()
        }
    }

    val filteredSongs = remember(results.songs, platformFilter) {
        results.songs.filter { platformFilter == null || it.sourceId == platformFilter }
    }
    val filteredAlbums = remember(results.albums, platformFilter) {
        results.albums.filter { platformFilter == null || it.sourceId == platformFilter }
    }
    val filteredArtists = remember(results.artists, platformFilter) {
        results.artists.filter { platformFilter == null || it.sourceId == platformFilter }
    }
    val filteredPlaylists = remember(results.playlists, platformFilter) {
        results.playlists.filter { platformFilter == null || it.sourceId == platformFilter }
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(Color.Transparent),
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, end = 12.dp, top = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier.size(36.dp).clip(CircleShape).clickable(onClick = onBack),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Sf.chevron_left, "返回", tint = palette.text, modifier = Modifier.size(22.dp))
            }
        }

        Text(
            text = if (submitted.isBlank()) "搜索" else "搜索：$submitted",
            fontSize = 34.sp,
            fontWeight = FontWeight.Bold,
            color = palette.text,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(start = Theme.Spacing.phonePage, end = Theme.Spacing.phonePage),
        )

        Spacer(Modifier.height(12.dp))

        // 灰色搜索框：与上游 SearchView 的 .searchable 视觉一致（无描边、圆角 12、44 高）。
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = Theme.Spacing.phonePage)
                .height(44.dp)
                .clip(RoundedCornerShape(12.dp))
                .plainCard(corner = Theme.Radius.large)
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Sf.search, null, tint = palette.tertiary, modifier = Modifier.size(19.dp))
            Spacer(Modifier.width(8.dp))
            Box(Modifier.weight(1f)) {
                if (query.isEmpty()) {
                    Text("搜索歌曲、歌手、专辑、歌单", fontSize = 17.sp, color = palette.tertiary)
                }
                BasicTextField(
                    value = query,
                    onValueChange = { query = it },
                    singleLine = true,
                    textStyle = TextStyle(fontSize = 17.sp, color = palette.text),
                    cursorBrush = SolidColor(palette.accent),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = {
                        keyboard?.hide()
                        scope.launch { runSearch(query) }
                    }),
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(focus),
                )
            }
            if (query.isNotEmpty()) {
                Box(
                    Modifier.size(28.dp).clip(CircleShape).clickable {
                        query = ""
                        submitted = ""
                        results = SearchResults()
                        state.searchSeed = null
                    },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Sf.xmark, "清空", tint = palette.tertiary, modifier = Modifier.size(17.dp))
                }
            }
        }

        if (suggestions.isNotEmpty()) {
            Spacer(Modifier.height(12.dp))
            LazyRow(
                contentPadding = PaddingValues(horizontal = Theme.Spacing.phonePage),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(suggestions) { suggestion ->
                    SuggestionChip(text = suggestion, onClick = {
                        query = suggestion
                        keyboard?.hide()
                        scope.launch { runSearch(suggestion) }
                    })
                }
            }
        }

        // 还没输入时给「最近搜索」，点一下就重搜（对齐上游搜索页的引导位）。
        val history by state.container.searchHistory.items.collectAsState()
        if (query.isBlank() && !results.searched && history.isNotEmpty()) {
            Spacer(Modifier.height(14.dp))
            Row(
                Modifier.fillMaxWidth().padding(horizontal = Theme.Spacing.phonePage),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "最近搜索",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.text,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    "清空",
                    fontSize = 12.sp,
                    color = palette.tertiary,
                    modifier = Modifier.clickable { state.container.searchHistory.clear() },
                )
            }
            Spacer(Modifier.height(8.dp))
            LazyRow(
                contentPadding = PaddingValues(horizontal = Theme.Spacing.phonePage),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(history) { keyword ->
                    SuggestionChip(text = keyword, onClick = {
                        query = keyword
                        keyboard?.hide()
                        scope.launch { runSearch(keyword) }
                    })
                }
            }
        }

        if (platforms.size > 1) {
            Spacer(Modifier.height(12.dp))
            PlatformSegments(
                platforms = platforms.map { it.id to it.name },
                selected = platformFilter,
                onSelect = { platformFilter = it },
            )
        }

        Spacer(Modifier.height(8.dp))

        when {
            results.loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = palette.accent, strokeWidth = 2.dp)
            }

            results.error != null -> EmptyState(
                icon = Sf.search,
                title = "没法搜索",
                message = results.error.orEmpty(),
            )

            !results.searched -> EmptyState(
                icon = Sf.search,
                title = "搜点什么",
                message = if (platforms.isEmpty()) "先在设置里安装插件，才能搜索在线内容。" else "试试歌名、歌手，或者一句歌词。",
            )

            else -> SearchSections(
                state = state,
                songs = filteredSongs,
                albums = filteredAlbums,
                artists = filteredArtists,
                playlists = filteredPlaylists,
            )
        }
    }
}

@Composable
private fun PlatformSegments(
    platforms: List<Pair<String, String>>,
    selected: String?,
    onSelect: (String?) -> Unit,
) {
    val palette = Coda.colors
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = Theme.Spacing.phonePage)
            .clip(RoundedCornerShape(50))
            .plainCard(corner = Theme.Radius.large)
            .padding(3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SegmentItem("综合", selected == null) { onSelect(null) }
        platforms.take(5).forEach { (id, name) ->
            SegmentItem(name, selected == id) { onSelect(id) }
        }
    }
}

@Composable
private fun androidx.compose.foundation.layout.RowScope.SegmentItem(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val palette = Coda.colors
    Box(
        Modifier
            .weight(1f)
            .clip(RoundedCornerShape(50))
            .then(if (selected) Modifier.plainCard(corner = Theme.Radius.large) else Modifier)
            .clickable(onClick = onClick)
            .padding(vertical = 7.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text,
            fontSize = 15.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            color = if (selected) palette.text else palette.secondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun SearchSections(
    state: CodaState,
    songs: List<Song>,
    albums: List<Album>,
    artists: List<Artist>,
    playlists: List<Playlist>,
) {
    val palette = Coda.colors
    if (songs.isEmpty() && albums.isEmpty() && artists.isEmpty() && playlists.isEmpty()) {
        EmptyState(icon = Sf.search, title = "没有找到结果", message = "换个关键词试试。")
        return
    }
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 40.dp + LocalChromeClearance.current),
    ) {
        if (songs.isNotEmpty()) {
            item { SectionLink("单曲") }
            items(songs.take(10), key = { "song-${it.uid}" }) { song ->
                SongRow(
                    song = song,
                    onPlay = { state.play(songs, songs.indexOf(song)) },
                    trailing = {
                        Text(
                            formatDuration(song.durationMs),
                            fontSize = 14.sp,
                            color = palette.tertiary,
                        )
                    },
                )
            }
        }

        if (artists.isNotEmpty()) {
            item { SectionLink("歌手") }
            item {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = Theme.Spacing.phonePage),
                    horizontalArrangement = Arrangement.spacedBy(20.dp),
                ) {
                    items(artists, key = { "artist-${it.uid}" }) { artist ->
                        Column(
                            Modifier.width(96.dp).clickable { state.push(Screen.ArtistDetail(artist)) },
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            CoverImage(
                                url = artist.coverUrl,
                                modifier = Modifier.size(96.dp),
                                corner = 48.dp,
                                placeholderSeed = artist.name,
                            )
                            Spacer(Modifier.height(8.dp))
                            Text(
                                artist.name,
                                fontSize = 14.sp,
                                color = palette.text,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
            item { Spacer(Modifier.height(20.dp)) }
        }

        if (albums.isNotEmpty()) {
            item { SectionLink("专辑") }
            item {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = Theme.Spacing.phonePage),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    items(albums, key = { "album-${it.uid}" }) { album ->
                        CoverCard(
                            title = album.title,
                            subtitle = album.artistText,
                            coverUrl = album.coverUrl,
                            onClick = { state.push(Screen.AlbumDetail(album)) },
                        )
                    }
                }
            }
            item { Spacer(Modifier.height(20.dp)) }
        }

        if (playlists.isNotEmpty()) {
            item { SectionLink("歌单") }
            item {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = Theme.Spacing.phonePage),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    items(playlists, key = { "playlist-${it.uid}" }) { playlist ->
                        CoverCard(
                            title = playlist.title,
                            subtitle = playlist.creatorName ?: "${playlist.trackCount} 首",
                            coverUrl = playlist.coverUrl,
                            corner = Theme.Radius.cover,
                            onClick = { state.push(Screen.PlaylistDetail(playlist)) },
                        )
                    }
                }
            }
            item { Spacer(Modifier.height(20.dp)) }
        }
    }
}

/** 带红色 chevron 的分区标题，对应上游 SectionHeader + DisclosureChevron。 */
@Composable
private fun SectionLink(title: String) {
    val palette = Coda.colors
    Row(
        Modifier
            .fillMaxWidth()
            .padding(start = Theme.Spacing.phonePage, end = Theme.Spacing.phonePage, top = 16.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, fontSize = 22.sp, fontWeight = FontWeight.SemiBold, color = palette.text)
        Spacer(Modifier.width(4.dp))
        Icon(
            Sf.chevron_right,
            null,
            tint = palette.accent,
            modifier = Modifier.size(17.dp),
        )
    }
}
