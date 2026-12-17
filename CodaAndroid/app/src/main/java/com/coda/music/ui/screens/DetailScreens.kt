package com.coda.music.ui.screens
import com.coda.music.ui.components.LocalChromeClearance
import com.coda.music.ui.icons.SfSymbol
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.coda.music.data.model.Album
import com.coda.music.data.model.AlbumDetail
import com.coda.music.data.model.Artist
import com.coda.music.data.model.ArtistDetail
import com.coda.music.data.model.Playlist
import com.coda.music.data.model.PlaylistDetail
import com.coda.music.data.model.Song
import com.coda.music.ui.CodaState
import com.coda.music.ui.Screen
import com.coda.music.ui.components.CoverCard
import com.coda.music.ui.components.CoverImage
import com.coda.music.ui.components.EmptyState
import com.coda.music.ui.components.PrimaryButton
import com.coda.music.ui.components.SongRow
import com.coda.music.ui.components.formatCount
import com.coda.music.ui.components.formatDuration
import com.coda.music.ui.theme.Coda
import com.coda.music.ui.theme.Theme
import kotlinx.coroutines.launch
import com.coda.music.ui.components.plainCard
import com.coda.music.ui.components.glassContainer

@Composable
fun DetailTopBar(title: String, onBack: () -> Unit, trailing: (@Composable () -> Unit)? = null) {
    Row(
        Modifier
            .fillMaxWidth()
            .height(48.dp)
            .padding(horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(40.dp)
                .clip(CircleShape)
                .clickable(onClick = onBack),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Sf.chevron_left, "返回", tint = Coda.colors.text, modifier = Modifier.size(22.dp))
        }
        Text(
            title,
            fontSize = 16.sp,
            fontWeight = FontWeight.SemiBold,
            color = Coda.colors.text,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        trailing?.invoke()
    }
}

/** mac 详情页顶栏：圆形返回键 +（可选）「在专辑中搜索」灰药丸。 */
@Composable
private fun MacBackBar(
    onBack: () -> Unit,
    searchHint: String? = null,
    onSearch: (() -> Unit)? = null,
) {
    val palette = Coda.colors
    Row(
        Modifier
            .fillMaxWidth()
            .height(54.dp)
            .padding(horizontal = 18.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(34.dp)
                .clip(CircleShape)
                .plainCard(corner = Theme.Radius.large)
                .clickable(onClick = onBack),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Sf.chevron_left, "返回", tint = palette.text, modifier = Modifier.size(18.dp))
        }
        if (searchHint != null) {
            Spacer(Modifier.width(12.dp))
            Row(
                Modifier
                    .weight(1f)
                    .height(34.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .plainCard(corner = Theme.Radius.large)
                    .clickable { onSearch?.invoke() }
                    .padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    Sf.search,
                    null,
                    tint = palette.tertiary,
                    modifier = Modifier.size(14.dp),
                )
                Spacer(Modifier.width(6.dp))
                Text(searchHint, fontSize = 12.sp, color = palette.tertiary)
            }
        }
    }
}

/** mac 的黑色播放胶囊。 */
@Composable
private fun MacPlayPill(label: String, onClick: () -> Unit) {
    Row(
        Modifier
            .glassContainer(
                corner = Theme.Glass.pill,
                fill = Color(0xFF1F1F22),
                strength = Theme.Glass.STRENGTH_THIN,
                elevation = 4.dp,
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Sf.play_fill, null, tint = Color.White, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(4.dp))
        Text(label, fontSize = 13.sp, fontWeight = FontWeight.Medium, color = Color.White)
    }
}

/** mac 的圆形次要按钮（44）。 */
@Composable
private fun MacRoundButton(
    icon: SfSymbol,
    label: String,
    onClick: () -> Unit,
) {
    val palette = Coda.colors
    Box(
        Modifier
            .size(38.dp)
            .clip(CircleShape)
            .plainCard(corner = Theme.Radius.large)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, label, tint = palette.text.copy(alpha = 0.8f), modifier = Modifier.size(17.dp))
    }
}

@Composable
private fun CoverBackdrop(coverUrl: String?) {
    val palette = Coda.colors
    Box(Modifier.fillMaxWidth().height(340.dp)) {
        if (!coverUrl.isNullOrBlank()) {
            CoverImage(
                url = coverUrl,
                modifier = Modifier
                    .fillMaxSize()
                    .blur(70.dp),
                corner = 0.dp,
                contentScale = androidx.compose.ui.layout.ContentScale.Crop,
            )
        }
        Box(
            Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        listOf(
                            palette.background.copy(alpha = 0.35f),
                            palette.background.copy(alpha = 0.82f),
                            palette.background,
                        ),
                    ),
                ),
        )
    }
}

@Composable
private fun DetailHero(
    coverUrl: String?,
    title: String,
    subtitle: String,
    meta: String,
    isLiked: Boolean,
    onPlay: () -> Unit,
    onShuffle: () -> Unit,
    onLike: () -> Unit,
) {
    val palette = Coda.colors
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        CoverImage(
            url = coverUrl,
            modifier = Modifier
                .size(212.dp)
                .shadow(24.dp, RoundedCornerShape(Theme.Radius.cover)),
            corner = Theme.Radius.cover,
            placeholderSeed = title,
        )
        Spacer(Modifier.height(18.dp))
        Text(
            title,
            fontSize = 23.sp,
            fontWeight = FontWeight.Bold,
            color = palette.text,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            modifier = Modifier.padding(horizontal = 24.dp),
        )
        Spacer(Modifier.height(6.dp))
        Text(
            subtitle,
            fontSize = 13.sp,
            color = palette.secondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(4.dp))
        Text(meta, fontSize = 11.sp, color = palette.tertiary)
        Spacer(Modifier.height(16.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Row(
                Modifier
                    .glassContainer(
                        corner = Theme.Glass.pill,
                        fill = palette.accent,
                        strength = Theme.Glass.STRENGTH_THIN,
                        elevation = 6.dp,
                    )
                    .clickable(onClick = onPlay)
                    .padding(horizontal = 22.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Sf.play_fill, null, tint = Color.White, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(4.dp))
                Text("播放全部", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            }
            Spacer(Modifier.width(10.dp))
            Box(
                Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .plainCard(corner = Theme.Radius.large)
                    .clickable(onClick = onShuffle),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Sf.shuffle, "随机播放", tint = palette.text, modifier = Modifier.size(19.dp))
            }
            Spacer(Modifier.width(10.dp))
            Box(
                Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .plainCard(corner = Theme.Radius.large)
                    .clickable(onClick = onLike),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    if (isLiked) Sf.heart_fill else Sf.heart,
                    "收藏",
                    tint = if (isLiked) palette.accent else palette.text,
                    modifier = Modifier.size(19.dp),
                )
            }
        }
    }
}

@Composable
fun AlbumDetailScreen(state: CodaState, album: Album, onBack: () -> Unit) {
    val palette = Coda.colors
    val library = state.container.library
    var detail by remember(album.uid) { mutableStateOf<AlbumDetail?>(null) }
    var loading by remember(album.uid) { mutableStateOf(true) }
    var error by remember(album.uid) { mutableStateOf<String?>(null) }
    var refresh by remember { mutableStateOf(0) }

    LaunchedEffect(album.uid, refresh) {
        loading = true
        error = null
        val source = state.container.plugins.source(album.sourceId)
        detail = source?.let { runCatching { it.albumDetail(album) }.getOrElse { e -> error = e.message; null } }
        if (detail == null) detail = AlbumDetail(album, emptyList())
        loading = false
    }

    val songs = detail?.songs.orEmpty()
    val current by state.container.player.state.collectAsState()
    val shown = detail?.album ?: album
    Box(Modifier.fillMaxSize().background(Color.Transparent)) {
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 40.dp + LocalChromeClearance.current),
        ) {
            item {
                MacBackBar(
                    onBack = onBack,
                    searchHint = "在专辑中搜索",
                    onSearch = { state.push(Screen.Search) },
                )
            }
            item {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(start = 24.dp, end = 24.dp, top = 4.dp, bottom = 18.dp),
                    verticalAlignment = Alignment.Top,
                ) {
                    CoverImage(
                        url = shown.coverUrl,
                        modifier = Modifier
                            .size(184.dp)
                            .shadow(18.dp, RoundedCornerShape(12.dp)),
                        corner = 12.dp,
                        placeholderSeed = shown.title,
                    )
                    Spacer(Modifier.width(22.dp))
                    Column {
                        Text(
                            shown.title,
                            fontSize = 28.sp,
                            fontWeight = FontWeight.Bold,
                            color = palette.text,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Spacer(Modifier.height(8.dp))
                        Text(
                            shown.artistText.ifBlank { "未知歌手" },
                            fontSize = 14.sp,
                            color = palette.secondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            listOfNotNull(
                                shown.trackCount.takeIf { it > 0 }?.let { "$it 首" },
                                shown.releaseDate.takeIf { it > 0 }?.let { formatDate(it) },
                                shown.company,
                            ).joinToString(" · "),
                            fontSize = 12.sp,
                            color = palette.tertiary,
                        )
                        Spacer(Modifier.height(18.dp))
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            MacPlayPill("播放全部") { state.play(songs) }
                            MacRoundButton(Sf.shuffle, "随机播放") { state.play(songs.shuffled()) }
                            MacRoundButton(Sf.ellipsis, "更多") { state.showToast("专辑操作需要插件支持") }
                        }
                    }
                }
            }
            if (loading) {
                item {
                    Box(Modifier.fillMaxWidth().height(120.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = palette.accent, strokeWidth = 2.dp)
                    }
                }
            }
            items(songs, key = { it.uid }) { song ->
                Box(Modifier.padding(horizontal = 18.dp)) {
                    com.coda.music.ui.components.MacSongRow(
                        song = song,
                        onClick = { state.play(songs, songs.indexOf(song)) },
                        isCurrent = current.song?.uid == song.uid,
                        isPlaying = current.isPlaying,
                        trailing = formatDuration(song.durationMs),
                    )
                }
            }
            if (!loading && songs.isEmpty()) {
                item {
                    EmptyState(
                        icon = Sf.folder,
                        title = "没有拿到曲目",
                        message = error ?: "插件没有返回这张专辑的歌曲。",
                    )
                }
            }
        }
    }
}

@Composable
fun ArtistDetailScreen(state: CodaState, artist: Artist, onBack: () -> Unit) {
    val palette = Coda.colors
    var detail by remember(artist.uid) { mutableStateOf<ArtistDetail?>(null) }
    var albums by remember(artist.uid) { mutableStateOf<List<Album>>(emptyList()) }
    var loading by remember(artist.uid) { mutableStateOf(true) }
    var error by remember(artist.uid) { mutableStateOf<String?>(null) }

    LaunchedEffect(artist.uid) {
        loading = true
        val source = state.container.plugins.source(artist.sourceId)
        detail = source?.let { runCatching { it.artistDetail(artist) }.getOrElse { e -> error = e.message; null } }
        if (detail == null) detail = ArtistDetail(artist, emptyList())
        albums = source?.let { runCatching { it.artistAlbums(artist).items }.getOrDefault(emptyList()) }.orEmpty()
        loading = false
    }

    val songs = detail?.songs.orEmpty()
    val current by state.container.player.state.collectAsState()
    val shown = detail?.artist ?: artist
    Box(Modifier.fillMaxSize().background(Color.Transparent)) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 40.dp + LocalChromeClearance.current)) {
            item { MacBackBar(onBack = onBack) }
            item {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(start = 24.dp, top = 4.dp, bottom = 20.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CoverImage(
                        url = shown.coverUrl,
                        modifier = Modifier.size(112.dp),
                        corner = 56.dp,
                        placeholderSeed = shown.name,
                    )
                    Spacer(Modifier.width(22.dp))
                    Column {
                        Text(
                            shown.name,
                            fontSize = 28.sp,
                            fontWeight = FontWeight.Bold,
                            color = palette.text,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Spacer(Modifier.height(8.dp))
                        Text(
                            listOfNotNull(
                                shown.songCount.takeIf { it > 0 }?.let { "$it 首歌曲" },
                                shown.albumCount.takeIf { it > 0 }?.let { "$it 张专辑" },
                                shown.aliases.firstOrNull(),
                            ).joinToString(" · "),
                            fontSize = 13.sp,
                            color = palette.secondary,
                        )
                        Spacer(Modifier.height(16.dp))
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            MacRoundButton(Sf.heart_fill, "关注") {
                                state.showToast("关注歌手需要插件支持")
                            }
                            MacPlayPill("播放全部") { state.play(songs) }
                            MacRoundButton(Sf.ellipsis, "更多") {
                                state.showToast("歌手更多操作需要插件支持")
                            }
                        }
                    }
                }
            }
            if (songs.isNotEmpty()) {
                item {
                    Text(
                        "热门单曲",
                        fontSize = 21.sp,
                        fontWeight = FontWeight.Bold,
                        color = palette.text,
                        modifier = Modifier.padding(start = 24.dp, top = 6.dp, bottom = 8.dp),
                    )
                }
                item {
                    com.coda.music.ui.components.MacSongGrid(
                        songs = songs.take(10),
                        columns = 2,
                        modifier = Modifier.padding(horizontal = 18.dp),
                        currentUid = current.song?.uid,
                        isPlaying = current.isPlaying,
                        onPlay = { song -> state.play(songs, songs.indexOf(song)) },
                    )
                }
            }
            if (albums.isNotEmpty()) {
                item {
                    Column(Modifier.padding(top = 18.dp)) {
                        Text(
                            "专辑",
                            fontSize = 20.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = palette.text,
                            modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp),
                        )
                        androidx.compose.foundation.lazy.LazyRow(
                            contentPadding = PaddingValues(horizontal = 20.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            items(albums, key = { "al-${it.uid}" }) { album ->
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
            }
            if (!loading && songs.isEmpty()) {
                item {
                    EmptyState(
                        icon = Sf.folder,
                        title = "没有拿到热门单曲",
                        message = error ?: "插件没有返回这位歌手的歌曲。",
                    )
                }
            }
        }
    }
}

@Composable
fun PlaylistDetailScreen(state: CodaState, playlist: Playlist, onBack: () -> Unit) {
    val palette = Coda.colors
    var detail by remember(playlist.uid) { mutableStateOf<PlaylistDetail?>(null) }
    var loading by remember(playlist.uid) { mutableStateOf(true) }
    var error by remember(playlist.uid) { mutableStateOf<String?>(null) }
    var retry by remember(playlist.uid) { mutableIntStateOf(0) }
    val library = state.container.library

    LaunchedEffect(playlist.uid, retry) {
        loading = true
        val source = state.container.plugins.source(playlist.sourceId)
        detail = source?.let { runCatching { it.playlistDetail(playlist) }.getOrElse { e -> error = e.message; null } }
        if (detail == null) detail = PlaylistDetail(playlist, emptyList())
        loading = false
    }

    val songs = detail?.songs.orEmpty()
    val info = detail?.playlist ?: playlist
    val current by state.container.player.state.collectAsState()
    Box(Modifier.fillMaxSize().background(Color.Transparent)) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 40.dp + LocalChromeClearance.current)) {
            item {
                MacBackBar(
                    onBack = onBack,
                    searchHint = if (info.type == "chart") "在榜单中搜索" else "在歌单中搜索",
                    onSearch = { state.push(Screen.Search) },
                )
            }
            item {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(start = 24.dp, end = 24.dp, top = 4.dp, bottom = 14.dp),
                    verticalAlignment = Alignment.Top,
                ) {
                    CoverImage(
                        url = info.coverUrl,
                        modifier = Modifier
                            .size(184.dp)
                            .shadow(18.dp, RoundedCornerShape(12.dp)),
                        corner = 12.dp,
                        placeholderSeed = info.title,
                    )
                    Spacer(Modifier.width(22.dp))
                    Column {
                        Text(
                            info.title,
                            fontSize = 28.sp,
                            fontWeight = FontWeight.Bold,
                            color = palette.text,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Spacer(Modifier.height(8.dp))
                        Text(
                            info.creatorName ?: info.copywriter ?: "Coda",
                            fontSize = 14.sp,
                            color = palette.secondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            buildString {
                                append("${info.trackCount.takeIf { it > 0 } ?: songs.size} 首")
                                if (info.playCount > 0) append(" · ${formatCount(info.playCount)} 次播放")
                            },
                            fontSize = 12.sp,
                            color = palette.tertiary,
                        )
                        Spacer(Modifier.height(18.dp))
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            MacPlayPill("播放全部") { state.play(songs) }
                            MacRoundButton(
                                if (info.isLiked || info.isSubscribed) Sf.heart_fill else Sf.heart,
                                "收藏",
                            ) {
                                val source = state.container.plugins.source(info.sourceId)
                                if (source != null) {
                                    state.container.scope.launch {
                                        runCatching { source.subscribePlaylist(info, !info.isSubscribed) }
                                            .onSuccess { state.showToast(if (info.isSubscribed) "已取消收藏" else "已收藏") }
                                            .onFailure { state.showToast(it.message ?: "收藏失败") }
                                    }
                                }
                            }
                            MacRoundButton(Sf.ellipsis, "更多") { state.showToast("歌单更多操作需要插件支持") }
                        }
                    }
                }
            }
            if (!info.description.isNullOrBlank()) {
                item {
                    Text(
                        info.description.orEmpty().take(160),
                        fontSize = 12.sp,
                        color = palette.secondary,
                        modifier = Modifier.padding(horizontal = 28.dp, vertical = 10.dp),
                        maxLines = 4,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            } else {
                item { Spacer(Modifier.height(10.dp)) }
            }
            if (loading) {
                item {
                    Box(Modifier.fillMaxWidth().height(120.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = palette.accent, strokeWidth = 2.dp)
                    }
                }
            }
            items(songs, key = { it.uid }) { song ->
                Box(Modifier.padding(horizontal = 18.dp)) {
                    com.coda.music.ui.components.MacSongRow(
                        song = song,
                        onClick = { state.play(songs, songs.indexOf(song)) },
                        isCurrent = current.song?.uid == song.uid,
                        isPlaying = current.isPlaying,
                        trailing = formatDuration(song.durationMs),
                    )
                }
            }
            if (!loading && songs.isEmpty()) {
                item {
                    EmptyState(
                        icon = Sf.folder,
                        title = "这个歌单没有取到歌曲",
                        message = error ?: "插件返回了空列表。登录对应平台后再试通常就能看到。",
                        action = {
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                PrimaryButton("重试", onClick = { retry++ })
                                PrimaryButton("登录账号", onClick = { state.openLogin() })
                            }
                        },
                    )
                }
            }
        }
    }
}

@Composable
fun LocalPlaylistDetailScreen(state: CodaState, playlistId: String, onBack: () -> Unit) {
    val palette = Coda.colors
    val library = state.container.library
    val playlists = library.playlists.value
    val playlist = playlists.firstOrNull { it.id == playlistId }
    val allSongs = (library.liked.value + library.history.value.map { it.song } + library.downloads.value.values.map { it.song })
        .distinctBy { it.uid }
    val songs = playlist?.songUids?.mapNotNull { uid -> allSongs.firstOrNull { it.uid == uid } }.orEmpty()
    val current by state.container.player.state.collectAsState()

    Box(Modifier.fillMaxSize().background(Color.Transparent)) {
        CoverBackdrop(songs.firstOrNull()?.coverUrl)
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 40.dp + LocalChromeClearance.current)) {
            item { DetailTopBar("歌单", onBack = onBack) }
            item {
                DetailHero(
                    coverUrl = songs.firstOrNull()?.coverUrl ?: playlist?.coverUrl,
                    title = playlist?.name ?: "歌单",
                    subtitle = "我的歌单",
                    meta = "${songs.size} 首",
                    isLiked = false,
                    onPlay = { state.play(songs) },
                    onShuffle = { state.play(songs.shuffled()) },
                    onLike = {},
                )
            }
            item { Spacer(Modifier.height(16.dp)) }
            items(songs, key = { it.uid }) { song ->
                SongRow(
                    song = song,
                    isCurrent = current.song?.uid == song.uid,
                    isPlaying = current.isPlaying,
                    onPlay = { state.play(songs, songs.indexOf(song)) },
                    onMore = { state.songMenu = song },
                )
            }
            if (songs.isEmpty()) {
                item {
                    EmptyState(
                        icon = Sf.folder,
                        title = "歌单里还没有歌",
                        message = "在歌曲的更多菜单里把它加进这个歌单。",
                    )
                }
            }
        }
    }
}

@Composable
fun LikedSongsScreen(state: CodaState, onBack: () -> Unit) {
    val library = state.container.library
    val songs = library.liked.value
    CollectionScreen(
        state = state,
        title = "我喜欢",
        subtitle = "收藏的歌都在这里",
        icon = Sf.heart_fill,
        coverUrl = songs.firstOrNull()?.coverUrl,
        songs = songs,
        onBack = onBack,
    )
}

@Composable
fun RecentPlaysScreen(state: CodaState, onBack: () -> Unit) {
    val library = state.container.library
    val songs = library.history.value.map { it.song }
    CollectionScreen(
        state = state,
        title = "最近播放",
        subtitle = "按时间倒序",
        icon = Sf.clock,
        coverUrl = songs.firstOrNull()?.coverUrl,
        songs = songs,
        onBack = onBack,
    )
}

@Composable
fun DownloadsScreen(state: CodaState, onBack: () -> Unit) {
    val library = state.container.library
    val downloads = library.downloads.value.values.sortedByDescending { it.savedAt }
    CollectionScreen(
        state = state,
        title = "下载",
        subtitle = "${downloads.size} 首 · ${formatBytes(downloads.sumOf { it.size })}",
        icon = Sf.cloud_download,
        coverUrl = downloads.firstOrNull()?.song?.coverUrl,
        songs = downloads.map { it.song },
        onBack = onBack,
    )
}

@Composable
fun LocalSongsScreen(state: CodaState, onBack: () -> Unit) {
    var songs by remember { mutableStateOf<List<Song>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var reloads by remember { mutableStateOf(0) }
    val context = androidx.compose.ui.platform.LocalContext.current
    val permission = if (android.os.Build.VERSION.SDK_INT >= 33) {
        android.Manifest.permission.READ_MEDIA_AUDIO
    } else {
        android.Manifest.permission.READ_EXTERNAL_STORAGE
    }
    val permissionLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) {
            reloads++
        } else {
            state.showToast("没有读取本地音乐的权限")
            loading = false
        }
    }

    LaunchedEffect(reloads) {
        val granted = androidx.core.content.ContextCompat.checkSelfPermission(context, permission) ==
            android.content.pm.PackageManager.PERMISSION_GRANTED
        if (!granted) {
            permissionLauncher.launch(permission)
            return@LaunchedEffect
        }
        loading = true
        songs = runCatching { state.container.localMusic.scan() }.getOrDefault(emptyList())
        loading = false
    }
    if (loading) {
        Box(Modifier.fillMaxSize().background(Coda.colors.background), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(color = Coda.colors.accent, strokeWidth = 2.dp)
        }
        return
    }
    CollectionScreen(
        state = state,
        title = "本地音乐",
        subtitle = "",
        icon = Sf.folder,
        coverUrl = songs.firstOrNull()?.coverUrl,
        songs = songs,
        onBack = onBack,
    )
}

@Composable
fun CollectionScreen(
    state: CodaState,
    title: String,
    subtitle: String,
    icon: SfSymbol,
    coverUrl: String?,
    songs: List<Song>,
    onBack: () -> Unit,
) {
    val palette = Coda.colors
    val current by state.container.player.state.collectAsState()
    Box(Modifier.fillMaxSize().background(Color.Transparent)) {
        CoverBackdrop(coverUrl)
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 40.dp + LocalChromeClearance.current)) {
            item { DetailTopBar(title, onBack = onBack) }
            item {
                DetailHero(
                    coverUrl = coverUrl,
                    title = title,
                    subtitle = subtitle,
                    meta = "${songs.size} 首 · ${formatDuration(songs.sumOf { it.durationMs })}",
                    isLiked = title == "我喜欢",
                    onPlay = { state.play(songs) },
                    onShuffle = { state.play(songs.shuffled()) },
                    onLike = {},
                )
            }
            item { Spacer(Modifier.height(16.dp)) }
            items(songs, key = { it.uid }) { song ->
                SongRow(
                    song = song,
                    isCurrent = current.song?.uid == song.uid,
                    isPlaying = current.isPlaying,
                    onPlay = { state.play(songs, songs.indexOf(song)) },
                    onMore = { state.songMenu = song },
                )
            }
            if (songs.isEmpty()) {
                item {
                    EmptyState(
                        icon = icon,
                        title = "还没有内容",
                        message = "播放或收藏歌曲后，这里会自动积累。",
                    )
                }
            }
        }
    }
}

@Composable
fun SceneFeedScreen(state: CodaState, title: String, mode: String, sceneId: String, onBack: () -> Unit) {
    val palette = Coda.colors
    var songs by remember { mutableStateOf<List<Song>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    LaunchedEffect(mode, sceneId) {
        val source = state.platform()
        songs = source?.let { runCatching { it.sceneFeed(mode, sceneId, null)?.first }.getOrNull() }.orEmpty()
        loading = false
    }
    val current by state.container.player.state.collectAsState()
    Column(Modifier.fillMaxSize().background(Color.Transparent)) {
        DetailTopBar(title, onBack = onBack)
        if (loading) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = palette.accent, strokeWidth = 2.dp)
            }
        } else {
            LazyColumn(contentPadding = PaddingValues(bottom = 30.dp + LocalChromeClearance.current)) {
                items(songs, key = { it.uid }) { song ->
                    SongRow(
                        song = song,
                        isCurrent = current.song?.uid == song.uid,
                        isPlaying = current.isPlaying,
                        onPlay = { state.play(songs, songs.indexOf(song)) },
                        onMore = { state.songMenu = song },
                    )
                }
            }
        }
    }
}

private fun formatDate(millis: Long): String {
    val date = java.util.Date(millis)
    val format = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.getDefault())
    return format.format(date)
}

fun formatBytes(bytes: Long): String = when {
    bytes >= 1024L * 1024 * 1024 -> "%.1f GB".format(bytes / (1024.0 * 1024 * 1024))
    bytes >= 1024L * 1024 -> "%.0f MB".format(bytes / (1024.0 * 1024))
    bytes >= 1024 -> "%.0f KB".format(bytes / 1024.0)
    else -> "$bytes B"
}




