package com.coda.music.ui.screens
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
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.coda.music.data.model.Playlist
import com.coda.music.ui.CodaState
import com.coda.music.ui.Screen
import com.coda.music.ui.components.CoverCard
import com.coda.music.ui.components.CoverImage
import com.coda.music.ui.components.SectionHeader
import com.coda.music.ui.components.SongRow
import com.coda.music.ui.theme.Coda
import com.coda.music.ui.theme.Theme
import com.coda.music.ui.components.plainCard

@Composable
fun LibraryScreen(state: CodaState, contentPadding: PaddingValues, onOpenSettings: () -> Unit) {
    val palette = Coda.colors
    val library = state.container.library
    val liked by library.liked.collectAsState()
    val playlists by library.playlists.collectAsState()
    val history by library.history.collectAsState()
    val downloads by library.downloads.collectAsState()
    val accounts by library.accounts.collectAsState()

    var platformPlaylists by remember { mutableStateOf<List<Playlist>>(emptyList()) }
    var platformAlbums by remember { mutableStateOf<List<com.coda.music.data.model.Album>>(emptyList()) }
    var platformArtists by remember { mutableStateOf<List<com.coda.music.data.model.Artist>>(emptyList()) }
    var localCount by remember { mutableStateOf(0) }
    var showCreate by remember { mutableStateOf(false) }
    var newName by remember { mutableStateOf("") }

    val sources by state.container.plugins.sources.collectAsState()
    val platforms = remember(sources) { sources.filter { it.isPlatform } }

    LaunchedEffect(platforms.map { it.id }) {
        platformPlaylists = platforms.flatMap { source ->
            runCatching { source.userPlaylists() }.getOrDefault(emptyList())
        }
        platformAlbums = platforms.flatMap { source ->
            runCatching { source.userAlbums() }.getOrDefault(emptyList())
        }
        platformArtists = platforms.flatMap { source ->
            runCatching { source.followedArtists() }.getOrDefault(emptyList())
        }
        localCount = runCatching { state.container.localMusic.scan().size }.getOrDefault(0)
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
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "音乐库",
                    fontSize = 34.sp,
                    fontWeight = FontWeight.Bold,
                    color = palette.text,
                    modifier = Modifier.weight(1f),
                )
                Box(
                    Modifier
                        .size(36.dp)
                        .clip(RoundedCornerShape(50))
                        .plainCard(corner = Theme.Radius.large)
                        .clickable(onClick = onOpenSettings),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Sf.gear, "设置", tint = palette.secondary, modifier = Modifier.size(19.dp))
                }
            }
        }

        item {
            AccountCard(
                accounts = accounts.values.toList(),
                platforms = platforms.map { it.id to it.name },
                onLogin = { sourceId -> state.openLogin(sourceId) },
                onOpenSettings = onOpenSettings,
            )
        }

        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                QuickTile(
                    title = "我喜欢",
                    count = liked.size,
                    icon = Sf.heart_fill,
                    tint = Color(0xFFFF5C7A),
                    modifier = Modifier.weight(1f),
                ) { state.push(Screen.LikedSongs) }
                QuickTile(
                    title = "最近播放",
                    count = history.size,
                    icon = Sf.clock,
                    tint = Color(0xFF4C8DFF),
                    modifier = Modifier.weight(1f),
                ) { state.push(Screen.RecentPlays) }
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                QuickTile(
                    title = "下载",
                    count = downloads.size,
                    icon = Sf.cloud_download,
                    tint = Color(0xFF34C759),
                    modifier = Modifier.weight(1f),
                ) { state.push(Screen.Downloads) }
                QuickTile(
                    title = "本地音乐",
                    count = localCount,
                    icon = Sf.folder,
                    tint = Color(0xFFFF9F0A),
                    modifier = Modifier.weight(1f),
                ) { state.push(Screen.LocalSongs) }
            }
        }

        item {
            SectionHeader(
                "我的歌单",
                trailing = {
                    Row(
                        Modifier
                            .clip(RoundedCornerShape(50))
                            .clickable { showCreate = true }
                            .padding(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Sf.plus, "新建歌单", tint = palette.accent, modifier = Modifier.size(20.dp))
                        Text("新建", fontSize = 13.sp, color = palette.accent)
                    }
                },
            )
        }
        item {
            if (playlists.isEmpty()) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(Theme.Radius.panel))
                        .plainCard(corner = Theme.Radius.panel)
                        .clickable { showCreate = true }
                        .padding(18.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Sf.plus, null, tint = palette.secondary)
                    Spacer(Modifier.width(10.dp))
                    Column {
                        Text("新建一个歌单", fontSize = 14.sp, color = palette.text)
                        Text("把喜欢的歌收进来，离线也能听", fontSize = 12.sp, color = palette.secondary)
                    }
                }
            } else {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(playlists, key = { it.id }) { playlist ->
                        CoverCard(
                            title = playlist.name,
                            subtitle = "${playlist.songUids.size} 首",
                            coverUrl = playlist.coverUrl,
                            onClick = { state.push(Screen.LocalPlaylistDetail(playlist.id)) },
                        )
                    }
                }
            }
        }

        if (platformPlaylists.isNotEmpty()) {
            item { SectionHeader("平台歌单", subtitle = "来自已登录的平台账号") }
            item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(platformPlaylists, key = { "p-${it.uid}" }) { playlist ->
                        CoverCard(
                            title = playlist.title,
                            subtitle = "${playlist.trackCount} 首",
                            coverUrl = playlist.coverUrl,
                            badge = if (playlist.isLiked) "喜欢" else null,
                            onClick = { state.push(Screen.PlaylistDetail(playlist)) },
                        )
                    }
                }
            }
        }

        if (platformAlbums.isNotEmpty()) {
            item { SectionHeader("收藏专辑") }
            item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(platformAlbums, key = { "a-${it.uid}" }) { album ->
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

        if (platformArtists.isNotEmpty()) {
            item { SectionHeader("关注歌手") }
            item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(platformArtists, key = { "ar-${it.uid}" }) { artist ->
                        Column(
                            Modifier
                                .width(80.dp)
                                .clickable { state.push(Screen.ArtistDetail(artist)) },
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            CoverImage(
                                url = artist.coverUrl,
                                modifier = Modifier.size(72.dp),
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
                            )
                        }
                    }
                }
            }
        }

        if (history.isNotEmpty()) {
            item {
                SectionHeader(
                    "最近播放",
                    trailing = {
                        Text(
                            "全部",
                            fontSize = 13.sp,
                            color = palette.accent,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable { state.push(Screen.RecentPlays) }
                                .padding(6.dp),
                        )
                    },
                )
            }
            items(history.take(5), key = { "h-${it.song.uid}" }) { entry ->
                SongRow(
                    song = entry.song,
                    isCurrent = state.container.player.state.value.song?.uid == entry.song.uid,
                    onPlay = { state.play(history.map { it.song }, history.indexOf(entry)) },
                )
            }
        }

        item {
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(Theme.Radius.panel))
                    .plainCard(corner = Theme.Radius.panel)
                    .clickable { state.push(Screen.ListeningReport) }
                    .padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Sf.clock, null, tint = palette.accent)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text("听歌报告", fontSize = 15.sp, fontWeight = FontWeight.Medium, color = palette.text)
                    Text("看看这段时间都在听什么", fontSize = 12.sp, color = palette.secondary)
                }
                Icon(Sf.ellipsis, null, tint = palette.tertiary)
            }
        }
    }

    if (showCreate) {
        AlertDialog(
            onDismissRequest = { showCreate = false },
            title = { Text("新建歌单") },
            text = {
                OutlinedTextField(
                    value = newName,
                    onValueChange = { newName = it },
                    singleLine = true,
                    label = { Text("歌单名称") },
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        if (newName.isNotBlank()) {
                            library.createPlaylist(newName.trim())
                            newName = ""
                            showCreate = false
                        }
                    },
                ) { Text("创建") }
            },
            dismissButton = {
                TextButton(onClick = { showCreate = false }) { Text("取消") }
            },
        )
    }
}

@Composable
private fun QuickTile(
    title: String,
    count: Int,
    icon: SfSymbol,
    tint: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val palette = Coda.colors
    Row(
        modifier
            .clip(RoundedCornerShape(Theme.Radius.panel))
            .plainCard(corner = Theme.Radius.panel)
            .clickable(onClick = onClick)
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(38.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(tint.copy(alpha = 0.14f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, null, tint = tint, modifier = Modifier.size(20.dp))
        }
        Spacer(Modifier.width(10.dp))
        Column {
            Text(title, fontSize = 14.sp, fontWeight = FontWeight.Medium, color = palette.text)
            Text("$count 首", fontSize = 11.sp, color = palette.secondary)
        }
    }
}

@Composable
private fun AccountCard(
    accounts: List<com.coda.music.data.library.AccountState>,
    platforms: List<Pair<String, String>>,
    onLogin: (String) -> Unit,
    onOpenSettings: () -> Unit,
) {
    val palette = Coda.colors
    val account = accounts.firstOrNull()
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(Theme.Radius.panel))
            .plainCard(corner = Theme.Radius.panel)
            .clickable {
                if (account == null) {
                    platforms.firstOrNull()?.let { onLogin(it.first) } ?: onOpenSettings()
                } else {
                    onOpenSettings()
                }
            }
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CoverImage(
            url = account?.avatarUrl,
            modifier = Modifier.size(46.dp),
            corner = 23.dp,
            placeholderSeed = account?.nickname ?: "Coda",
        )
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                account?.nickname ?: "未登录",
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
                color = palette.text,
            )
            Text(
                account?.let { "${it.membership} · ${it.nickname}" }
                    ?: if (platforms.isEmpty()) "安装插件后可登录音乐平台" else "点这里扫码登录",
                fontSize = 12.sp,
                color = palette.secondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Icon(
            if (account == null) Sf.arrow_right_to_line else Sf.ellipsis,
            null,
            tint = palette.tertiary,
        )
    }
}


