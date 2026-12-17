package com.coda.music.ui.screens
import com.coda.music.ui.icons.Sf
import com.coda.music.ui.icons.Icon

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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.foundation.border
import com.coda.music.data.model.Album
import com.coda.music.data.model.Artist
import com.coda.music.data.model.Playlist
import com.coda.music.data.model.Song
import com.coda.music.ui.CodaState
import com.coda.music.ui.Screen
import com.coda.music.ui.components.Chip
import com.coda.music.ui.components.CoverCard
import com.coda.music.ui.components.CoverImage
import com.coda.music.ui.components.EmptyState
import com.coda.music.ui.components.PrimaryButton
import com.coda.music.ui.components.SectionHeader
import com.coda.music.ui.components.SongRow
import com.coda.music.ui.theme.Coda
import com.coda.music.ui.theme.Theme
import com.coda.music.ui.components.plainCard
import com.coda.music.ui.components.glassContainer

private data class ExploreData(
    val loading: Boolean = true,
    val charts: List<Playlist> = emptyList(),
    val chartPreview: Map<String, List<Song>> = emptyMap(),
    val newAlbums: List<Album> = emptyList(),
    val artists: List<Artist> = emptyList(),
    val shelves: List<Pair<String, List<Playlist>>> = emptyList(),
)

@Composable
fun ExploreScreen(state: CodaState, contentPadding: PaddingValues, onOpenSettings: () -> Unit) {
    val palette = Coda.colors
    val sources by state.container.plugins.sources.collectAsState()
    val platforms = remember(sources) { sources.filter { it.isPlatform } }
    val platform = platforms.firstOrNull { it.id == state.platformId } ?: platforms.firstOrNull()
    var data by remember(platform?.id) { mutableStateOf(ExploreData()) }
    val history = state.container.library.searchHistory.value

    LaunchedEffect(platform?.id) {
        val source = platform ?: run {
            data = ExploreData(loading = false)
            return@LaunchedEffect
        }
        data = ExploreData(loading = true)
        val charts = runCatching { source.toplists() }.getOrDefault(emptyList())
        val previews = mutableMapOf<String, List<Song>>()
        charts.take(3).forEach { chart ->
            runCatching { source.toplistPreview(chart) }.getOrNull()?.let { previews[chart.uid] = it }
        }
        val exploreShelves = runCatching { source.dynamicShelves() }.getOrDefault(source.shelves())
        val sections = exploreShelves.take(4).mapNotNull { shelf ->
            val page = runCatching { source.sectionItems(shelf.id, 0, 12) }.getOrNull() ?: return@mapNotNull null
            if (page.items.isEmpty()) null else shelf.title to page.items
        }
        data = ExploreData(
            loading = false,
            charts = charts,
            chartPreview = previews,
            newAlbums = runCatching { source.newAlbums(10) }.getOrDefault(emptyList()),
            artists = runCatching { source.topArtists(10) }.getOrDefault(emptyList()),
            shelves = sections,
        )
    }

    // 侧栏版式（iPad / mac / 车机）按 mac 探索页布局；手机竖屏走 iPhone 布局。
    if (com.coda.music.ui.LocalWindowClass.current != com.coda.music.ui.WindowClass.Phone) {
        MacExplore(state = state, platform = platform, data = data, history = history, contentPadding = contentPadding)
        return
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Transparent),
        contentPadding = PaddingValues(
            start = Theme.Spacing.phonePage,
            end = Theme.Spacing.phonePage,
            top = contentPadding.calculateTopPadding() + 12.dp,
            bottom = contentPadding.calculateBottomPadding() + 24.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "探索",
                    fontSize = 34.sp,
                    fontWeight = FontWeight.Bold,
                    color = palette.text,
                    modifier = Modifier.weight(1f),
                )
                AvatarButton(onOpenSettings)
            }
        }
        item {
            SearchEntry(text = "搜索歌曲、歌手、专辑、歌单") {
                state.searchSeed = null
                state.push(Screen.Search)
            }
        }
        if (platforms.size > 1) {
            item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(platforms, key = { it.id }) { source ->
                        Chip(
                            text = source.name,
                            selected = source.id == platform?.id,
                            onClick = { state.platformId = source.id },
                        )
                    }
                }
            }
        }
        if (history.isNotEmpty()) {
            item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(history.take(8)) { keyword ->
                        Box(
                            Modifier
                                .glassContainer(
                                    corner = Theme.Glass.pill,
                                    fill = palette.accentSoft,
                                    strength = Theme.Glass.STRENGTH_THIN,
                                    elevation = 0.dp,
                                )
                                .clickable {
                                    state.searchSeed = keyword
                                    state.push(Screen.Search)
                                }
                                .padding(horizontal = 16.dp, vertical = 8.dp),
                        ) {
                            Text(keyword, fontSize = 13.sp, color = palette.accent)
                        }
                    }
                }
            }
        }

        if (platform == null) {
            item {
                EmptyState(
                    icon = Sf.compass,
                    title = "探索需要插件",
                    message = "安装插件后，排行榜、分类歌单、新碟和热门歌手都会出现在这里。",
                )
            }
            return@LazyColumn
        }

        if (data.charts.isNotEmpty()) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "排行榜",
                        fontSize = 22.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = palette.text,
                    )
                    Icon(
                        Sf.chevron_right,
                        null,
                        tint = palette.accent,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
            data.charts.take(2).forEach { chart ->
                item(key = "chart-${chart.uid}") {
                    ChartCard(
                        chart = chart,
                        preview = data.chartPreview[chart.uid].orEmpty(),
                        onClick = { state.push(Screen.PlaylistDetail(chart)) },
                        onPlay = { songIndex ->
                            val songs = data.chartPreview[chart.uid].orEmpty()
                            if (songs.isNotEmpty()) state.play(songs, songIndex)
                        },
                    )
                }
            }
        }

        if (data.newAlbums.isNotEmpty()) {
            item { SectionHeader("新碟上架") }
            item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(data.newAlbums, key = { "album-${it.uid}" }) { album ->
                        CoverCard(
                            title = album.title,
                            subtitle = album.artistText,
                            coverUrl = album.coverUrl,
                            onClick = { state.push(Screen.AlbumDetail(album)) },
                        )
                    }
                }
            }
        }

        if (data.artists.isNotEmpty()) {
            item { SectionHeader("热门歌手") }
            item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    items(data.artists, key = { "artist-${it.uid}" }) { artist ->
                        Column(
                            Modifier
                                .width(88.dp)
                                .clickable { state.push(Screen.ArtistDetail(artist)) },
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            CoverImage(
                                url = artist.coverUrl,
                                modifier = Modifier.size(76.dp),
                                corner = Theme.Radius.cover,
                                placeholderSeed = artist.name,
                            )
                            Spacer(Modifier.height(6.dp))
                            Text(
                                artist.name,
                                fontSize = 12.sp,
                                color = palette.text,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                textAlign = TextAlign.Center,
                            )
                        }
                    }
                }
            }
        }

        data.shelves.forEach { (title, playlists) ->
            item(key = "shelf-$title") { SectionHeader(title) }
            item(key = "shelf-grid-$title") {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(playlists, key = { "shelf-${title}-${it.uid}" }) { playlist ->
                        CoverCard(
                            title = playlist.title,
                            subtitle = playlist.copywriter ?: playlist.creatorName,
                            coverUrl = playlist.coverUrl,
                            onClick = { state.push(Screen.PlaylistDetail(playlist)) },
                        )
                    }
                }
            }
        }

        if (!data.loading &&
            data.charts.isEmpty() && data.newAlbums.isEmpty() &&
            data.artists.isEmpty() && data.shelves.isEmpty()
        ) {
            item {
                EmptyState(
                    icon = Sf.search,
                    title = "这个插件没有榜单和推荐",
                    message = "「${platform?.name ?: "插件"}」只提供搜索能力，直接搜你想听的歌、专辑或歌手。",
                    action = {
                        PrimaryButton("去搜索", onClick = { state.push(Screen.Search) })
                    },
                )
            }
        }
    }
}

@Composable
private fun AvatarButton(onClick: () -> Unit) {
    val account = Coda.colors
    Box(
        Modifier
            .size(36.dp)
            .clip(RoundedCornerShape(50))
            .background(account.surface)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(Sf.search, "设置", tint = account.secondary, modifier = Modifier.size(18.dp))
    }
}

@Composable
fun SearchEntry(text: String, onClick: () -> Unit) {
    val palette = Coda.colors
    Row(
        Modifier
            .fillMaxWidth()
            .height(44.dp)
            .clip(RoundedCornerShape(12.dp))
            .plainCard(corner = Theme.Radius.large)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Sf.search, null, tint = palette.tertiary, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(8.dp))
        Text(text, fontSize = 15.sp, color = palette.tertiary)
    }
}

@Composable
private fun ChartCard(
    chart: Playlist,
    preview: List<Song>,
    onClick: () -> Unit,
    onPlay: (Int) -> Unit,
) {
    val palette = Coda.colors
    Column {
        Row(
            Modifier
                .fillMaxWidth()
                .clickable(onClick = onClick)
                .padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CoverImage(
                url = chart.coverUrl,
                modifier = Modifier.size(52.dp),
                corner = 12.dp,
                placeholderSeed = chart.title,
            )
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(chart.title, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = palette.text)
                Text(
                    chart.copywriter ?: chart.subtitle ?: "${chart.trackCount} 首",
                    fontSize = 12.sp,
                    color = palette.secondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Icon(Sf.chevron_right, null, tint = palette.accent, modifier = Modifier.size(20.dp))
        }
        preview.take(6).forEachIndexed { index, song ->
            Row(
                Modifier
                    .fillMaxWidth()
                    .clickable { onPlay(index) }
                    .padding(vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CoverImage(
                    url = song.coverUrl,
                    modifier = Modifier.size(44.dp),
                    corner = 10.dp,
                    placeholderSeed = song.title,
                )
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        song.title,
                        fontSize = 14.sp,
                        color = palette.text,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        song.artistText,
                        fontSize = 11.sp,
                        color = palette.secondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Text(
                    "${index + 1}",
                    fontSize = 13.sp,
                    color = palette.tertiary,
                    fontWeight = FontWeight.Medium,
                )
                Spacer(Modifier.width(14.dp))
            }
        }
    }
}

/** mac 探索页（宽屏）：灰色搜索框 →「全部 ›」卡片网格 → 各分区（推荐歌单 › …）→ 新碟 / 歌手。 */
@Composable
private fun MacExplore(
    state: CodaState,
    platform: com.coda.music.plugin.PlatformSource?,
    data: ExploreData,
    history: List<String>,
    contentPadding: PaddingValues,
) {
    val palette = Coda.colors
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Transparent),
        contentPadding = PaddingValues(
            top = 8.dp,
            bottom = contentPadding.calculateBottomPadding() + 20.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(28.dp),
    ) {
        item {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp)
                    .height(44.dp)
                    .glassContainer(
                        corner = Theme.Glass.row,
                        strength = Theme.Glass.STRENGTH_THIN,
                        elevation = 2.dp,
                    )
                    .clickable {
                        state.searchSeed = null
                        state.push(Screen.Search)
                    }
                    .padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    Sf.search,
                    null,
                    tint = palette.tertiary,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(8.dp))
                Text("搜索歌曲、歌手、专辑、歌单", fontSize = 13.sp, color = palette.tertiary)
            }
        }

        if (history.isNotEmpty()) {
            item {
                Row(
                    Modifier.padding(horizontal = 24.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    history.take(5).forEach { keyword ->
                        Box(
                            Modifier
                                .glassContainer(
                                    corner = Theme.Glass.pill,
                                    fill = palette.accentSoft,
                                    strength = Theme.Glass.STRENGTH_THIN,
                                    elevation = 0.dp,
                                )
                                .clickable {
                                    state.searchSeed = keyword
                                    state.push(Screen.Search)
                                }
                                .padding(horizontal = 12.dp, vertical = 5.dp),
                        ) {
                            Text(keyword, fontSize = 12.sp, color = palette.accent)
                        }
                    }
                }
            }
        }

        if (platform == null) {
            item {
                EmptyState(
                    icon = Sf.compass,
                    title = "探索需要插件",
                    message = "安装插件后，排行榜、分类歌单、新碟和热门歌手都会出现在这里。",
                )
            }
            return@LazyColumn
        }

        if (data.charts.isNotEmpty()) {
            item {
                com.coda.music.ui.components.MacSectionHeader(
                    "全部",
                    modifier = Modifier.padding(horizontal = 24.dp),
                    onClick = {},
                )
            }
            item {
                com.coda.music.ui.components.MacCardGrid(
                    count = minOf(data.charts.size, 12),
                    modifier = Modifier.padding(horizontal = 24.dp),
                ) { index ->
                    val chart = data.charts[index]
                    com.coda.music.ui.components.MacCoverCard(
                        title = chart.title,
                        subtitle = chart.subtitle ?: chart.trackCount.takeIf { it > 0 }?.let { "共 $it 首" },
                        coverUrl = chart.coverUrl,
                        playCount = chart.playCount,
                        onClick = { state.push(Screen.PlaylistDetail(chart)) },
                    )
                }
            }
        }

        data.shelves.forEach { (title, items) ->
            item(key = "x-shelf-$title") {
                com.coda.music.ui.components.MacSectionHeader(
                    title,
                    modifier = Modifier.padding(horizontal = 24.dp),
                    onClick = {},
                )
            }
            item(key = "x-shelf-grid-$title") {
                com.coda.music.ui.components.MacCardGrid(
                    count = minOf(items.size, 12),
                    modifier = Modifier.padding(horizontal = 24.dp),
                ) { index ->
                    val playlist = items[index]
                    com.coda.music.ui.components.MacCoverCard(
                        title = playlist.title,
                        subtitle = playlist.creatorName,
                        coverUrl = playlist.coverUrl,
                        playCount = playlist.playCount,
                        onClick = { state.push(Screen.PlaylistDetail(playlist)) },
                    )
                }
            }
        }

        if (data.newAlbums.isNotEmpty()) {
            item {
                com.coda.music.ui.components.MacSectionHeader(
                    "新碟上架",
                    modifier = Modifier.padding(horizontal = 24.dp),
                    onClick = {},
                )
            }
            item {
                com.coda.music.ui.components.MacCardGrid(
                    count = minOf(data.newAlbums.size, 12),
                    modifier = Modifier.padding(horizontal = 24.dp),
                ) { index ->
                    val album = data.newAlbums[index]
                    com.coda.music.ui.components.MacCoverCard(
                        title = album.title,
                        subtitle = album.artists.joinToString(" / ") { it.name },
                        coverUrl = album.coverUrl,
                        onClick = { state.push(Screen.AlbumDetail(album)) },
                    )
                }
            }
        }

        if (data.artists.isNotEmpty()) {
            item {
                com.coda.music.ui.components.MacSectionHeader(
                    "热门歌手",
                    modifier = Modifier.padding(horizontal = 24.dp),
                    onClick = {},
                )
            }
            item {
                com.coda.music.ui.components.MacCardGrid(
                    count = minOf(data.artists.size, 12),
                    modifier = Modifier.padding(horizontal = 24.dp),
                ) { index ->
                    val artist = data.artists[index]
                    Column(
                        Modifier.width(178.dp).clickable { state.push(Screen.ArtistDetail(artist)) },
                    ) {
                        CoverImage(
                            url = artist.coverUrl,
                            modifier = Modifier.size(178.dp),
                            corner = 89.dp,
                            placeholderSeed = artist.name,
                        )
                        Spacer(Modifier.height(8.dp))
                        Text(artist.name, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = palette.text, maxLines = 2)
                    }
                }
            }
        }
    }
}

@Suppress("unused")
private fun unusedGridPlaceholder() {
    // Reserved for the wide-screen 分类歌单 grid.
}

