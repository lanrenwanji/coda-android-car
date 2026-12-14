package com.coda.music.ui.screens
import com.coda.music.ui.icons.SfSymbol
import com.coda.music.ui.icons.Sf
import com.coda.music.ui.icons.Icon

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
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
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.coda.music.data.library.LocalPlaylist
import com.coda.music.data.model.Album
import com.coda.music.data.model.Artist
import com.coda.music.data.model.Song
import com.coda.music.data.model.SongComment
import com.coda.music.playback.PlaybackUiState
import com.coda.music.ui.CodaState
import com.coda.music.ui.Screen
import com.coda.music.ui.components.CoverImage
import com.coda.music.ui.components.formatCount
import com.coda.music.ui.theme.Coda
import kotlinx.coroutines.launch
import com.coda.music.ui.components.glassContainerColor

private val sheetShape = RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SongMenuSheet(state: CodaState, song: Song, onDismiss: () -> Unit) {
    val palette = Coda.colors
    val library = state.container.library
    val liked = library.isLiked(song)
    val downloaded = library.downloadOf(song) != null
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = glassContainerColor(),
        shape = sheetShape,
        dragHandle = { SheetHandle() },
    ) {
        Column(Modifier.navigationBarsPadding()) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CoverImage(
                    url = song.coverUrl,
                    modifier = Modifier.size(52.dp).clip(RoundedCornerShape(10.dp)),
                    corner = 10.dp,
                    placeholderSeed = song.title,
                )
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        song.title,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = palette.text,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        song.artistText.ifBlank { song.sourceId },
                        fontSize = 12.sp,
                        color = palette.secondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Spacer(Modifier.height(4.dp))
            MenuAction(
                icon = if (liked) Sf.heart_fill else Sf.heart,
                title = if (liked) "取消收藏" else "收藏到我喜欢",
                tint = if (liked) palette.accent else palette.text,
            ) {
                library.toggleLike(song)
                state.showToast(if (liked) "已取消收藏" else "已加入我喜欢")
                onDismiss()
            }
            MenuAction(Sf.music_note_list, "下一首播放") {
                state.container.player.enqueueNext(song)
                state.showToast("已添加到下一首")
                onDismiss()
            }
            MenuAction(Sf.list_bullet, "加入播放队列") {
                state.container.player.addToQueue(listOf(song))
                state.showToast("已加入播放队列")
                onDismiss()
            }
            MenuAction(Sf.text_badge_plus, "加入歌单") {
                state.playlistPickerFor = song
                onDismiss()
            }
            MenuAction(
                icon = Sf.arrow_down_circle,
                title = if (downloaded) "删除下载" else "下载到本地",
                tint = if (downloaded) palette.accent else palette.text,
            ) {
                if (downloaded) {
                    state.container.downloads.remove(song)
                    state.showToast("已删除下载")
                } else {
                    state.container.downloads.download(song)
                    state.showToast("已开始下载")
                }
                onDismiss()
            }
            song.album?.let { album ->
                MenuAction(Sf.music_note_list, "查看专辑") {
                    state.push(
                        Screen.AlbumDetail(
                            Album(
                                id = album.id,
                                sourceId = song.sourceId,
                                title = album.name,
                                artists = song.artists,
                                coverUrl = song.coverUrl,
                            ),
                        ),
                    )
                    onDismiss()
                }
            }
            song.artists.firstOrNull()?.let { artist ->
                MenuAction(Sf.person_fill, "查看歌手") {
                    state.push(
                        Screen.ArtistDetail(
                            Artist(
                                id = artist.id,
                                sourceId = song.sourceId,
                                name = artist.name,
                            ),
                        ),
                    )
                    onDismiss()
                }
            }
            Spacer(Modifier.height(18.dp))
        }
    }
}

@Composable
private fun SheetHandle() {
    Box(Modifier.fillMaxWidth().padding(vertical = 10.dp), contentAlignment = Alignment.Center) {
        Box(
            Modifier
                .width(36.dp)
                .height(4.dp)
                .clip(CircleShape)
                .background(Coda.colors.tertiary.copy(alpha = 0.5f)),
        )
    }
}

@Composable
private fun MenuAction(
    icon: SfSymbol,
    title: String,
    tint: Color = Coda.colors.text,
    onClick: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 22.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = tint, modifier = Modifier.size(21.dp))
        Spacer(Modifier.width(14.dp))
        Text(title, fontSize = 15.sp, color = tint)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlaylistPickerSheet(state: CodaState, song: Song, onDismiss: () -> Unit) {
    val palette = Coda.colors
    val library = state.container.library
    val playlists by library.playlists.collectAsState()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var creating by remember { mutableStateOf(false) }
    var newName by remember { mutableStateOf("") }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = glassContainerColor(),
        shape = sheetShape,
        dragHandle = { SheetHandle() },
    ) {
        Column(Modifier.navigationBarsPadding().padding(bottom = 12.dp)) {
            Text(
                "加入歌单",
                fontSize = 18.sp,
                fontWeight = FontWeight.SemiBold,
                color = palette.text,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp),
            )
            Row(
                Modifier
                    .fillMaxWidth()
                    .clickable { creating = true }
                    .padding(horizontal = 22.dp, vertical = 13.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    Modifier
                        .size(46.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(palette.accentSoft),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Sf.plus, null, tint = palette.accent, modifier = Modifier.size(22.dp))
                }
                Spacer(Modifier.width(12.dp))
                Text("新建歌单并添加", fontSize = 15.sp, color = palette.text)
            }
            LazyColumn(Modifier.heightIn(max = 380.dp)) {
                items(playlists, key = { it.id }) { playlist ->
                    val contains = playlist.songUids.contains(song.uid)
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clickable {
                                if (contains) {
                                    state.showToast("已经在这个歌单里了")
                                } else {
                                    library.addToPlaylist(playlist.id, song)
                                    state.showToast("已加入「${playlist.name}」")
                                    onDismiss()
                                }
                            }
                            .padding(horizontal = 22.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        CoverImage(
                            url = playlist.coverUrl ?: song.coverUrl,
                            modifier = Modifier.size(46.dp).clip(RoundedCornerShape(10.dp)),
                            corner = 10.dp,
                            placeholderSeed = playlist.name,
                        )
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(playlist.name, fontSize = 15.sp, color = palette.text)
                            Text(
                                "${playlist.songUids.size} 首",
                                fontSize = 11.sp,
                                color = palette.tertiary,
                            )
                        }
                        if (contains) {
                            Icon(Sf.checkmark, null, tint = palette.accent, modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }
        }
    }

    if (creating) {
        AlertDialog(
            onDismissRequest = { creating = false },
            title = { Text("新建歌单") },
            text = {
                BasicTextField(
                    value = newName,
                    onValueChange = { newName = it },
                    singleLine = true,
                    textStyle = androidx.compose.ui.text.TextStyle(color = palette.text, fontSize = 15.sp),
                    decorationBox = { inner ->
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(palette.background)
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                        ) {
                            if (newName.isEmpty()) {
                                Text("歌单名称", color = palette.tertiary, fontSize = 15.sp)
                            }
                            inner()
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    if (newName.isNotBlank()) {
                        val created = library.createPlaylist(newName.trim(), listOf(song))
                        state.showToast("已创建「${created.name}」")
                        creating = false
                        onDismiss()
                    }
                }) { Text("创建") }
            },
            dismissButton = {
                TextButton(onClick = { creating = false }) { Text("取消") }
            },
            containerColor = glassContainerColor(),
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QueueSheet(state: CodaState, playback: PlaybackUiState, onDismiss: () -> Unit) {
    val palette = Coda.colors
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = glassContainerColor(),
        shape = sheetShape,
        dragHandle = { SheetHandle() },
    ) {
        Column(Modifier.navigationBarsPadding()) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "播放队列",
                    fontSize = 18.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.text,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    "${playback.queue.size} 首",
                    fontSize = 12.sp,
                    color = palette.tertiary,
                )
                Spacer(Modifier.width(10.dp))
                Box(
                    Modifier
                        .clip(RoundedCornerShape(50))
                        .background(palette.background)
                        .clickable { state.container.player.cycleMode() }
                        .padding(horizontal = 10.dp, vertical = 5.dp),
                ) {
                    Text(
                        when (playback.mode) {
                            com.coda.music.data.model.PlayMode.SHUFFLE -> "随机"
                            com.coda.music.data.model.PlayMode.REPEAT_ONE -> "单曲循环"
                            else -> "顺序"
                        },
                        fontSize = 11.sp,
                        color = palette.secondary,
                    )
                }
                Spacer(Modifier.width(8.dp))
                Box(
                    Modifier
                        .clip(RoundedCornerShape(50))
                        .background(palette.background)
                        .clickable(enabled = playback.queue.isNotEmpty()) {
                            state.container.player.clearQueue()
                            state.showQueue = false
                            state.showToast("已清空播放队列")
                        }
                        .padding(horizontal = 10.dp, vertical = 5.dp),
                ) {
                    Text(
                        "清空",
                        fontSize = 11.sp,
                        color = if (playback.queue.isEmpty()) palette.tertiary else palette.accent,
                    )
                }
            }
            LazyColumn(Modifier.heightIn(max = 460.dp)) {
                itemsIndexed(playback.queue, key = { index, s -> "$index-${s.uid}" }) { index, song ->
                    val current = index == playback.index
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clickable { state.container.player.playAt(index) }
                            .padding(horizontal = 20.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            if (current) "♪" else "${index + 1}",
                            fontSize = 12.sp,
                            color = if (current) palette.accent else palette.tertiary,
                            modifier = Modifier.width(26.dp),
                        )
                        CoverImage(
                            url = song.coverUrl,
                            modifier = Modifier.size(40.dp).clip(RoundedCornerShape(8.dp)),
                            corner = 8.dp,
                            placeholderSeed = song.title,
                        )
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                song.title,
                                fontSize = 14.sp,
                                color = if (current) palette.accent else palette.text,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                song.artistText,
                                fontSize = 11.sp,
                                color = palette.tertiary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Box(
                            Modifier
                                .size(36.dp)
                                .clip(CircleShape)
                                .clickable { state.container.player.removeQueueItem(index) },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                Sf.xmark,
                                "移出队列",
                                tint = palette.tertiary,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }
                }
            }
            Spacer(Modifier.height(14.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CommentsSheet(state: CodaState, song: Song, onDismiss: () -> Unit) {
    val palette = Coda.colors
    val source = state.container.plugins.source(song.sourceId) ?: state.platform()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var comments by remember { mutableStateOf<List<SongComment>>(emptyList()) }
    var total by remember { mutableStateOf(0) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var sort by remember { mutableStateOf("hot") }
    var draft by remember { mutableStateOf("") }
    var sending by remember { mutableStateOf(false) }
    var reloads by remember { mutableStateOf(0) }

    LaunchedEffect(song.uid, sort, reloads) {
        loading = true
        error = null
        runCatching { source?.comments(song, sort) }
            .onSuccess {
                comments = it?.comments.orEmpty()
                total = it?.total ?: comments.size
            }
            .onFailure { error = it.message }
        loading = false
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = glassContainerColor(),
        shape = sheetShape,
        dragHandle = { SheetHandle() },
    ) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().imePadding()) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "评论 ${if (total > 0) formatCount(total.toLong()) else ""}",
                    fontSize = 17.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.text,
                    modifier = Modifier.weight(1f),
                )
                SortChip("热门", sort == "hot") {
                    sort = "hot"
                }
                Spacer(Modifier.width(8.dp))
                SortChip("最新", sort == "new") {
                    sort = "new"
                }
            }
            Spacer(Modifier.height(6.dp))
            Box(Modifier.fillMaxWidth().heightIn(min = 180.dp, max = 420.dp)) {
                when {
                    loading -> Box(Modifier.fillMaxWidth().height(160.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = palette.accent, strokeWidth = 2.dp)
                    }

                    comments.isEmpty() -> Column(
                        Modifier.fillMaxWidth().height(160.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Text(
                            error ?: "还没有评论",
                            fontSize = 13.sp,
                            color = palette.tertiary,
                        )
                    }

                    else -> LazyColumn {
                        items(comments, key = { it.id }) { comment ->
                            CommentRow(
                                comment = comment,
                                onLike = {
                                    state.container.scope.launch {
                                        runCatching { source?.likeComment(song, comment.id, !comment.liked) }
                                            .onSuccess { reloads++ }
                                    }
                                },
                            )
                        }
                    }
                }
            }
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(50))
                        .background(palette.background)
                        .padding(horizontal = 14.dp, vertical = 9.dp),
                ) {
                    if (draft.isEmpty()) {
                        Text("说点什么…", fontSize = 13.sp, color = palette.tertiary)
                    }
                    BasicTextField(
                        value = draft,
                        onValueChange = { draft = it },
                        textStyle = androidx.compose.ui.text.TextStyle(color = palette.text, fontSize = 13.sp),
                        maxLines = 3,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                        keyboardActions = KeyboardActions(onSend = {
                            if (draft.isNotBlank() && !sending) {
                                sending = true
                                state.container.scope.launch {
                                    runCatching { source?.postComment(song, draft.trim(), null) }
                                        .onSuccess {
                                            draft = ""
                                            reloads++
                                            state.showToast("评论已发送")
                                        }
                                        .onFailure { state.showToast(it.message ?: "发送失败") }
                                    sending = false
                                }
                            }
                        }),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                Spacer(Modifier.width(10.dp))
                Box(
                    Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(palette.accent)
                        .clickable {
                            if (draft.isNotBlank() && !sending) {
                                sending = true
                                state.container.scope.launch {
                                    runCatching { source?.postComment(song, draft.trim(), null) }
                                        .onSuccess {
                                            draft = ""
                                            reloads++
                                            state.showToast("评论已发送")
                                        }
                                        .onFailure { state.showToast(it.message ?: "发送失败") }
                                    sending = false
                                }
                            }
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Sf.paperplane_fill, "发送", tint = Color.White, modifier = Modifier.size(18.dp))
                }
            }
        }
    }
}

@Composable
private fun SortChip(label: String, selected: Boolean, onClick: () -> Unit) {
    val palette = Coda.colors
    Box(
        Modifier
            .clip(RoundedCornerShape(50))
            .background(if (selected) palette.accentSoft else palette.background)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 5.dp),
    ) {
        Text(
            label,
            fontSize = 12.sp,
            color = if (selected) palette.accent else palette.secondary,
        )
    }
}

@Composable
private fun CommentRow(comment: SongComment, onLike: () -> Unit) {
    val palette = Coda.colors
    Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 9.dp)) {
        CoverImage(
            url = comment.avatarUrl,
            modifier = Modifier.size(34.dp).clip(CircleShape),
            corner = 17.dp,
            placeholderSeed = comment.nickname,
        )
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(comment.nickname.ifBlank { "匿名" }, fontSize = 12.sp, color = palette.secondary)
            Spacer(Modifier.height(3.dp))
            Text(comment.content, fontSize = 14.sp, color = palette.text, lineHeight = 20.sp)
            comment.replyToNickname?.let { reply ->
                Spacer(Modifier.height(3.dp))
                Text(
                    "回复 @$reply：${comment.replyToContent.orEmpty().take(60)}",
                    fontSize = 11.sp,
                    color = palette.tertiary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Spacer(Modifier.width(8.dp))
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(
                if (comment.liked) Sf.heart_fill else Sf.heart,
                "赞",
                tint = if (comment.liked) palette.accent else palette.tertiary,
                modifier = Modifier.size(16.dp).clickable(onClick = onLike),
            )
            Spacer(Modifier.height(2.dp))
            Text(
                if (comment.likedCount > 0) formatCount(comment.likedCount.toLong()) else "",
                fontSize = 10.sp,
                color = palette.tertiary,
            )
        }
    }
}
