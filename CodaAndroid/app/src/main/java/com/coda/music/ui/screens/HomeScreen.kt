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
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.coda.music.data.model.HomeBlock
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
import com.coda.music.ui.IOSTab
import com.coda.music.ui.components.formatCount
import com.coda.music.ui.components.formatDuration
import com.coda.music.ui.theme.Coda
import com.coda.music.ui.theme.Theme
import kotlinx.coroutines.async
import com.coda.music.ui.components.plainCard
import com.coda.music.ui.components.glassContainer

private data class HomeData(
    val loading: Boolean = true,
    val daily: List<Song> = emptyList(),
    val collections: List<Playlist> = emptyList(),
    val blocks: List<Pair<HomeBlock, List<Any>>> = emptyList(),
    val recommended: List<Song> = emptyList(),
    val toplists: List<Playlist> = emptyList(),
    val scenes: List<com.coda.music.data.model.ListeningScene> = emptyList(),
    val error: String? = null,
    val needsLogin: Boolean = false,
)

@Composable
fun HomeScreen(
    state: CodaState,
    contentPadding: PaddingValues,
    onOpenSettings: () -> Unit,
    onOpenPlugins: () -> Unit = onOpenSettings,
    onOpenLogin: () -> Unit = onOpenSettings,
) {
    val palette = Coda.colors
    val sources by state.container.plugins.sources.collectAsState()
    val platforms = remember(sources) { sources.filter { it.isPlatform } }
    val platform = platforms.firstOrNull { it.id == state.platformId } ?: platforms.firstOrNull()
    var refreshKey by remember { mutableIntStateOf(0) }
    var data by remember(platform?.id) { mutableStateOf(HomeData()) }
    // 登录/退出后推荐流要重新拉一次，否则会一直停在「需要先登录」的空态
    val accounts by state.container.library.accounts.collectAsState()
    val accountUid = accounts[platform?.id.orEmpty()]?.userId.orEmpty()

    LaunchedEffect(platform?.id, accountUid, refreshKey) {
        val source = platform ?: run {
            data = HomeData(loading = false)
            return@LaunchedEffect
        }
        data = HomeData(loading = true)
        // 首页各区块并发拉取，整体 30s 超时（首次 TLS 握手 + 平台接口较慢），避免一直转圈。
        val errors = java.util.Collections.synchronizedList(mutableListOf<String>())
        fun record(t: Throwable) {
            val text = t.message.orEmpty()
            if (text.isNotBlank() && !errors.contains(text)) errors.add(text)
        }
        val loaded = kotlinx.coroutines.withTimeoutOrNull(30_000) {
            kotlinx.coroutines.coroutineScope {
                val dailyJob = async { runCatching { source.dailySongs() }.onFailure(::record).getOrDefault(emptyList()) }
                val collectionsJob = async { runCatching { source.recommendedCollections(12) }.onFailure(::record).getOrDefault(emptyList()) }
                val recommendedJob = async { runCatching { source.recommendedSongs() }.onFailure(::record).getOrDefault(emptyList()) }
                val toplistsJob = async { runCatching { source.toplists() }.onFailure(::record).getOrDefault(emptyList()) }
                val scenesJob = async { runCatching { source.listeningScenes() }.onFailure(::record).getOrDefault(emptyList()) }
                val feedJob = async { runCatching { source.homeFeed(refreshKey > 0) }.onFailure(::record).getOrDefault(emptyMap()) }
                val feed = feedJob.await()
                val blocks = feed.mapNotNull { (slot, items) ->
                    val block = source.blocks().firstOrNull { it.slot == slot }
                        ?: HomeBlock(slot, slot, if (items.firstOrNull() is Playlist) "playlists" else "songs")
                    block to items
                }
                val daily = dailyJob.await()
                val collections = collectionsJob.await()
                val recommended = recommendedJob.await()
                val toplists = toplistsJob.await()
                val scenes = scenesJob.await()
                val empty = daily.isEmpty() && recommended.isEmpty() && collections.isEmpty() &&
                    toplists.isEmpty() && scenes.isEmpty() && blocks.isEmpty()
                val needsLogin = empty && errors.any { it.contains("登录") || it.contains("auth", true) }
                HomeData(
                    loading = false,
                    daily = daily,
                    collections = collections.ifEmpty { source.shelvesFeedFallback() },
                    blocks = blocks,
                    recommended = recommended,
                    toplists = toplists,
                    scenes = scenes,
                    error = when {
                        needsLogin -> null
                        empty && errors.isNotEmpty() -> errors.first()
                        else -> null
                    },
                    needsLogin = needsLogin,
                )
            }
        }
        data = loaded ?: HomeData(
            loading = false,
            error = "加载超时：检查网络，或这个音乐源当前不可用",
        )
    }

    // 侧栏版式（iPad / mac / 车机）走 mac 首页；手机竖屏走 iPhone 首页。
    val wide = com.coda.music.ui.LocalWindowClass.current != com.coda.music.ui.WindowClass.Phone
    if (wide) {
        MacHome(
            state = state,
            platform = platform,
            data = data,
            contentPadding = contentPadding,
            onRefresh = { refreshKey++ },
            onOpenSettings = onOpenSettings,
            onOpenPlugins = onOpenPlugins,
            onOpenLogin = onOpenLogin,
        )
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
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        "推荐",
                        fontSize = 34.sp,
                        fontWeight = FontWeight.Bold,
                        color = palette.text,
                    )
                    Text(
                        text = platform?.let {
                            if (it.pluginName == it.name) it.name else "${it.pluginName} · ${it.name}"
                        } ?: "还没有安装插件",
                        fontSize = 12.sp,
                        color = palette.secondary,
                    )
                }
                RoundAction(Sf.arrow_clockwise, "刷新") { refreshKey++ }
                Spacer(Modifier.width(6.dp))
                RoundAction(Sf.gear, "设置", onOpenSettings)
            }
        }

        if (platforms.isNotEmpty()) {
            item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(platforms, key = { it.id }) { source ->
                        Chip(
                            text = source.name,
                            selected = source.id == platform?.id,
                            onClick = { state.platformId = source.id },
                        )
                    }
                    item {
                        Row(
                            Modifier
                                .clip(CircleShape)
                                .plainCard(corner = Theme.Radius.large)
                                .clickable(onClick = onOpenPlugins)
                                .padding(horizontal = 12.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(Sf.plus, null, tint = palette.accent, modifier = Modifier.size(14.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("装插件", fontSize = 12.sp, color = palette.accent)
                        }
                    }
                }
            }
        }

        if (platform == null) {
            item {
                EmptyState(
                    icon = Sf.headphones,
                    title = "先安装一个插件",
                    message = "Coda 本身不带任何音乐平台。插件（.codaplugin）用 plugin.json 声明插件源、用 index.js 提供音乐源，装好之后搜索、播放、歌词、歌单就都回来了。",
                    action = {
                        PrimaryButton("安装插件", onClick = onOpenPlugins)
                    },
                )
            }
            return@LazyColumn
        }

        data.error?.let { message ->
            item {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .glassContainer(
                            corner = Theme.Glass.card,
                            fill = palette.accentSoft,
                            strength = Theme.Glass.STRENGTH_THIN,
                            elevation = 4.dp,
                        )
                        .clickable { refreshKey++ }
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Sf.arrow_clockwise, null, tint = palette.accent, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(message, fontSize = 12.sp, color = palette.text, modifier = Modifier.weight(1f))
                    Text("重试", fontSize = 12.sp, fontWeight = FontWeight.Medium, color = palette.accent)
                }
            }
        }

        if (data.loading) {
            item {
                Box(Modifier.fillMaxWidth().height(220.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = palette.accent, strokeWidth = 2.dp)
                }
            }
        }

        if (data.needsLogin && !data.loading) {
            item {
                EmptyState(
                    icon = Sf.headphones,
                    title = "「${platform.name}」需要先登录",
                    message = "登录后才能看到每日推荐、榜单和你的歌单。点下面的按钮用手机扫码。",
                    action = { PrimaryButton("登录 ${platform.name}", onClick = onOpenLogin) },
                )
            }
        }

        if (!data.loading && !data.needsLogin &&
            data.daily.isEmpty() && data.recommended.isEmpty() && data.collections.isEmpty() &&
            data.toplists.isEmpty() && data.scenes.isEmpty() && data.blocks.isEmpty()
        ) {
            item {
                EmptyState(
                    icon = Sf.search,
                    title = "「${platform.name}」没有首页内容",
                    message = "这个音乐源没有提供每日推荐、榜单或首页小组件，可以直接搜索想听的歌。",
                    action = {
                        PrimaryButton("去搜索", onClick = {
                            state.tab = IOSTab.EXPLORE
                            state.push(Screen.Search)
                        })
                    },
                )
            }
        }

        data.daily.firstOrNull()?.let { song ->
            item {
                DailyHero(song = song, onPlay = { state.play(data.daily) })
            }
        }

        if (data.scenes.isNotEmpty()) {
            item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(data.scenes) { scene ->
                        Row(
                            Modifier
                                .clip(RoundedCornerShape(Theme.Radius.panel))
                                .plainCard(corner = Theme.Radius.panel)
                                .clickable {
                                    state.push(Screen.SceneFeed(scene.title, scene.mode, scene.sceneId))
                                }
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(Sf.sparkles, null, tint = palette.accent, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(scene.title, fontSize = 13.sp, color = palette.text)
                        }
                    }
                }
            }
        }

        if (data.collections.isNotEmpty()) {
            item {
                SectionHeader("为你推荐", subtitle = "根据最近在听的歌挑选")
            }
            item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(data.collections, key = { it.uid }) { playlist ->
                        CoverCard(
                            title = playlist.title,
                            subtitle = playlist.copywriter ?: playlist.creatorName
                                ?: playlist.trackCount.takeIf { it > 0 }?.let { "$it 首" },
                            coverUrl = playlist.coverUrl,
                            onClick = { state.push(Screen.PlaylistDetail(playlist)) },
                        )
                    }
                }
            }
        }

        data.blocks.forEach { (block, items) ->
            if (items.isEmpty()) return@forEach
            item(key = "block-${block.slot}") {
                SectionHeader(block.title)
            }
            item(key = "block-row-${block.slot}") {
                if (block.layout == "playlists" || items.firstOrNull() is Playlist) {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        items(items.filterIsInstance<Playlist>(), key = { it.uid }) { playlist ->
                            CoverCard(
                                title = playlist.title,
                                subtitle = playlist.copywriter ?: playlist.creatorName,
                                coverUrl = playlist.coverUrl,
                                onClick = { state.push(Screen.PlaylistDetail(playlist)) },
                            )
                        }
                    }
                } else {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        items(items.filterIsInstance<Song>(), key = { it.uid }) { song ->
                            CoverCard(
                                title = song.title,
                                subtitle = song.artistText,
                                coverUrl = song.coverUrl,
                                onClick = { state.play(items.filterIsInstance<Song>(), items.filterIsInstance<Song>().indexOf(song)) },
                            )
                        }
                    }
                }
            }
        }

        if (data.toplists.isNotEmpty()) {
            item { SectionHeader("排行榜") }
            item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(data.toplists, key = { "top-${it.uid}" }) { chart ->
                        CoverCard(
                            title = chart.title,
                            subtitle = chart.subtitle ?: "共 ${chart.trackCount} 首",
                            coverUrl = chart.coverUrl,
                            badge = "榜",
                            onClick = { state.push(Screen.PlaylistDetail(chart)) },
                        )
                    }
                }
            }
        }

        if (data.recommended.isNotEmpty()) {
            item { SectionHeader("猜你喜欢") }
            items(data.recommended.take(8), key = { "rec-${it.uid}" }) { song ->
                SongRow(
                    song = song,
                    isCurrent = state.container.player.state.value.song?.uid == song.uid,
                    isPlaying = state.container.player.state.value.isPlaying,
                    onPlay = {
                        state.play(data.recommended, data.recommended.indexOf(song))
                    },
                )
            }
        }
    }
}

@Composable
private fun RoundAction(
    icon: SfSymbol,
    label: String,
    onClick: () -> Unit,
) {
    Box(
        Modifier
            .size(36.dp)
            .clip(RoundedCornerShape(50))
            .background(Coda.colors.surface)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, label, tint = Coda.colors.secondary, modifier = Modifier.size(19.dp))
    }
}

@Composable
private fun DailyHero(song: Song, onPlay: () -> Unit) {
    val palette = Coda.colors
    Box(
        Modifier
            .fillMaxWidth()
            .height(190.dp)
            .clip(RoundedCornerShape(26.dp))
            .clickable(onClick = onPlay),
    ) {
        CoverImage(
            url = song.coverUrl,
            modifier = Modifier.fillMaxSize(),
            corner = 26.dp,
            placeholderSeed = song.title,
        )
        Box(
            Modifier
                .fillMaxSize()
                .background(
                    Brush.horizontalGradient(
                        listOf(Color.Black.copy(alpha = 0.62f), Color.Black.copy(alpha = 0.12f)),
                    ),
                ),
        )
        Column(
            Modifier
                .align(Alignment.BottomStart)
                .padding(18.dp),
        ) {
            Row(
                Modifier
                    .clip(RoundedCornerShape(50))
                    .background(Color.White.copy(alpha = 0.18f))
                    .padding(horizontal = 8.dp, vertical = 3.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Sf.square_stack, null, tint = Color.White, modifier = Modifier.size(12.dp))
                Spacer(Modifier.width(4.dp))
                Text("每日推荐", color = Color.White, fontSize = 10.sp)
            }
            Spacer(Modifier.height(8.dp))
            Text(
                song.title,
                color = Color.White,
                fontSize = 24.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                song.artistText,
                color = Color.White.copy(alpha = 0.82f),
                fontSize = 13.sp,
                maxLines = 1,
            )
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .size(34.dp)
                        .clip(RoundedCornerShape(50))
                        .background(Color.White),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Sf.play_fill, "播放", tint = Color.Black, modifier = Modifier.size(20.dp))
                }
                Spacer(Modifier.width(10.dp))
                Text(
                    "播放全部 · ${formatDuration(song.durationMs)}",
                    color = Color.White.copy(alpha = 0.9f),
                    fontSize = 12.sp,
                )
            }
        }
    }
}

private fun com.coda.music.plugin.PlatformSource.shelvesFeedFallback(): List<Playlist> = emptyList()

/** 车机内容区的固定网格列数：侧栏 332 + 左右 24 内边距 + 卡片 178 / 间距 16。 */
@Composable
private fun macColumns(): Int {
    val width = androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp
    return ((width - 332 - 48 + 16) / 194).coerceAtLeast(2)
}

/** 一行卡片：按列数补齐占位，保持左对齐、间距 16。 */
@Composable
private fun MacCardRow(
    count: Int,
    columns: Int,
    row: Int,
    modifier: Modifier = Modifier,
    cardWidth: androidx.compose.ui.unit.Dp = 178.dp,
    content: @Composable (Int) -> Unit,
) {
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        repeat(columns) { column ->
            val index = row * columns + column
            if (index < count) {
                Box(Modifier.width(cardWidth)) { content(index) }
            } else {
                Spacer(Modifier.width(cardWidth))
            }
        }
    }
}


/** macOS 版推荐页：标题 +「专属精选推荐」编辑卡 + 各平台横向封面架 + 三行歌曲面板。 */
@Composable
private fun MacHome(
    state: CodaState,
    platform: com.coda.music.plugin.PlatformSource?,
    data: HomeData,
    contentPadding: PaddingValues,
    onRefresh: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenPlugins: () -> Unit,
    onOpenLogin: () -> Unit,
) {
    val palette = Coda.colors
    val playback by state.container.player.state.collectAsState()
    val currentUid = playback.song?.uid
    val mark = platform?.name

    androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxSize()) {
    // 卡片按可用宽度自动定列数：车机 5 列，iPad 横屏/分屏 3 列，窄窗 2 列。
    val columns = (((maxWidth.value - 48f + 16f) / (168f + 16f)).toInt()).coerceIn(2, 6)
    val cardWidth = (maxWidth - 48.dp - (16.dp * (columns - 1))) / columns.toFloat()
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Transparent),
        contentPadding = PaddingValues(
            top = 8.dp,
            bottom = contentPadding.calculateBottomPadding() + 20.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(32.dp),
    ) {

        if (platform == null) {
            item {
                EmptyState(
                    icon = Sf.headphones,
                    title = "先安装一个插件",
                    message = "Coda 本身不带任何音乐平台。插件（.codaplugin）用 plugin.json 声明插件源、用 index.js 提供音乐源，装好之后搜索、播放、歌词、歌单就都回来了。",
                    action = { PrimaryButton("安装插件", onClick = onOpenPlugins) },
                )
            }
            return@LazyColumn
        }

        // 原版 mac 推荐页直接从封面雷达卡网格开始，不放大标题。
        if (false) item(key = "mac-header") {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 24.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        "推荐",
                        fontSize = 30.sp,
                        fontWeight = FontWeight.Bold,
                        color = palette.text,
                    )
                    Text(
                        text = platform.name,
                        fontSize = 12.sp,
                        color = palette.secondary,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                }
                Box(
                    Modifier
                        .size(34.dp)
                        .clip(RoundedCornerShape(50))
                        .plainCard(corner = Theme.Radius.large)
                        .clickable { onRefresh() },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Sf.arrow_clockwise, "刷新", tint = palette.accent, modifier = Modifier.size(16.dp))
                }
            }
        }

        if (data.loading) {
            item {
                Box(Modifier.fillMaxWidth().height(320.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = palette.accent, strokeWidth = 2.dp)
                }
            }
        }

        if (data.needsLogin && !data.loading) {
            item {
                EmptyState(
                    icon = Sf.headphones,
                    title = "「${platform.name}」需要先登录",
                    message = "登录后才能看到每日推荐、榜单和你的歌单。点下面的按钮用手机扫码。",
                    action = { PrimaryButton("登录 ${platform.name}", onClick = onOpenLogin) },
                )
            }
        }

        data.error?.let { message ->
            item {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp)
                        .glassContainer(
                            corner = Theme.Glass.row,
                            fill = palette.accentSoft,
                            strength = Theme.Glass.STRENGTH_THIN,
                            elevation = 4.dp,
                        )
                        .clickable { onRefresh() }
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Sf.arrow_clockwise, null, tint = palette.accent, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(message, fontSize = 12.sp, color = palette.text, modifier = Modifier.weight(1f))
                    Text("重试", fontSize = 12.sp, fontWeight = FontWeight.Medium, color = palette.accent)
                }
            }
        }

        // mac 推荐页顶部：文字压在封面上的方卡网格（无分区标题，直接开一排）
        val featuredCount = minOf(data.collections.size, 10)
        if (featuredCount > 0) {
            items((featuredCount + columns - 1) / columns) { row ->
                MacCardRow(featuredCount, columns, row, Modifier.padding(horizontal = 24.dp), cardWidth = cardWidth) { index ->
                    val playlist = data.collections[index]
                    com.coda.music.ui.components.MacOverlayCard(
                        title = playlist.title,
                        subtitle = playlist.copywriter ?: playlist.creatorName,
                        coverUrl = playlist.coverUrl,
                        onClick = { state.push(Screen.PlaylistDetail(playlist)) },
                    )
                }
            }
        }

        data.blocks.forEach { (block, items) ->
            if (items.isEmpty()) return@forEach
            item(key = "mac-block-${block.slot}") {
                com.coda.music.ui.components.MacSectionHeader(
                    block.title,
                    modifier = Modifier.padding(horizontal = 24.dp),
                    onClick = { state.tab = IOSTab.EXPLORE; state.popToRoot() },
                )
            }
            val lists = items.filterIsInstance<Playlist>()
            val songs = items.filterIsInstance<Song>()
            if (lists.isNotEmpty()) {
                val listCount = minOf(lists.size, 12)
                items(
                    count = (listCount + columns - 1) / columns,
                    key = { "mac-block-grid-${block.slot}-$it" },
                ) { row ->
                    MacCardRow(listCount, columns, row, Modifier.padding(horizontal = 24.dp), cardWidth = cardWidth) { index ->
                        val playlist = lists[index]
                        com.coda.music.ui.components.MacOverlayCard(
                            title = playlist.title,
                            subtitle = playlist.copywriter ?: playlist.creatorName,
                            coverUrl = playlist.coverUrl,
                            onClick = { state.push(Screen.PlaylistDetail(playlist)) },
                        )
                    }
                }
            } else if (songs.isNotEmpty()) {
                item(key = "mac-block-songs-${block.slot}") {
                    com.coda.music.ui.components.MacSongPanel(
                        songs = songs,
                        modifier = Modifier.padding(horizontal = 16.dp),
                        currentUid = currentUid,
                        isPlaying = playback.isPlaying,
                        onPlay = { song -> state.play(songs, songs.indexOf(song)) },
                    )
                }
            }
        }

        if (data.toplists.isNotEmpty()) {
            item {
                com.coda.music.ui.components.MacSectionHeader(
                    "排行榜",
                    modifier = Modifier.padding(horizontal = 24.dp),
                    onClick = { state.tab = IOSTab.EXPLORE; state.popToRoot() },
                )
            }
            val chartCount = minOf(data.toplists.size, 12)
            items((chartCount + columns - 1) / columns, key = { "chart-row-$it" }) { row ->
                MacCardRow(chartCount, columns, row, Modifier.padding(horizontal = 24.dp), cardWidth = cardWidth) { index ->
                    val chart = data.toplists[index]
                    com.coda.music.ui.components.MacOverlayCard(
                        title = chart.title,
                        subtitle = chart.subtitle ?: chart.trackCount.takeIf { it > 0 }?.let { "共 $it 首" },
                        coverUrl = chart.coverUrl,
                        onClick = { state.push(Screen.PlaylistDetail(chart)) },
                    )
                }
            }
        }

        if (data.daily.isNotEmpty()) {
            item {
                com.coda.music.ui.components.MacSectionHeader(
                    "每日推荐",
                    modifier = Modifier.padding(horizontal = 24.dp),
                    onClick = { state.tab = IOSTab.EXPLORE; state.popToRoot() },
                )
            }
            item {
                com.coda.music.ui.components.MacSongPanel(
                    songs = data.daily,
                    modifier = Modifier.padding(horizontal = 16.dp),
                    currentUid = currentUid,
                    isPlaying = playback.isPlaying,
                    onPlay = { song -> state.play(data.daily, data.daily.indexOf(song)) },
                )
            }
        }

        if (data.recommended.isNotEmpty()) {
            item {
                com.coda.music.ui.components.MacSectionHeader(
                    "根据你喜爱的歌曲推荐",
                    modifier = Modifier.padding(horizontal = 24.dp),
                    onClick = { state.tab = IOSTab.EXPLORE; state.popToRoot() },
                )
            }
            item {
                com.coda.music.ui.components.MacSongPanel(
                    songs = data.recommended,
                    modifier = Modifier.padding(horizontal = 16.dp),
                    currentUid = currentUid,
                    isPlaying = playback.isPlaying,
                    onPlay = { song -> state.play(data.recommended, data.recommended.indexOf(song)) },
                )
            }
        }
    }
    }
}





