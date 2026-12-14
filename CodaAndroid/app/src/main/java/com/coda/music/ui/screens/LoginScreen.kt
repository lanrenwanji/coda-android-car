package com.coda.music.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.coda.music.data.model.AuthChannel
import com.coda.music.plugin.LoginQrSession
import com.coda.music.plugin.PlatformSource
import com.coda.music.ui.CodaState
import com.coda.music.ui.theme.Coda
import com.coda.music.ui.components.liquidGlass

/**
 * 登录音乐平台 —— 与上游 Coda `MusicAccountsSection` 的登录 sheet 一一对应：
 * 标题、平台切换器（图标 22 + 短名，选中项底色 + 强调色）、通道分段选择、
 * 提示语、208 白色二维码框、状态、单设备提示、刷新二维码、取消。
 * 没有任何自创入口（旧的「选择平台」胶囊、网页登录兜底都已删掉）。
 */
@Composable
fun LoginSheet(state: CodaState, sourceId: String, onClose: () -> Unit) {
    val palette = Coda.colors
    val library = state.container.library
    val allSources by state.container.plugins.sources.collectAsState()
    val platforms = remember(allSources) {
        allSources.filter { source ->
            source.isAvailable && runCatching { source.hasAuth }.getOrDefault(false)
        }
    }
    val accounts by library.accounts.collectAsState()
    val snap by LoginQrSession.state.collectAsState()

    var selected by remember { mutableStateOf<PlatformSource?>(null) }
    var channels by remember { mutableStateOf<List<AuthChannel>>(emptyList()) }
    var channel by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(platforms, accounts.size) {
        if (selected == null) {
            // 默认：明确指定的平台 → 当前平台（未登录时）→ 任一未登录平台 → 当前平台 → 第一个。
            selected = platforms.firstOrNull { it.id == sourceId }
                ?: platforms.firstOrNull { it.id == state.platformId && accounts[it.id] == null }
                ?: platforms.firstOrNull { accounts[it.id] == null }
                ?: platforms.firstOrNull { it.id == state.platformId }
                ?: platforms.firstOrNull()
        }
    }

    LaunchedEffect(selected?.id) {
        channels = selected?.let { runCatching { it.authChannels() }.getOrDefault(emptyList()) }.orEmpty()
        channel = channels.firstOrNull()?.id
    }

    // 上游 session.start()：还没登录这个平台就建码；已登录就不用再扫。
    LaunchedEffect(selected?.id, channel) {
        val source = selected ?: return@LaunchedEffect
        if (accounts[source.id] != null) return@LaunchedEffect
        LoginQrSession.open(source, channel, channels.firstOrNull { it.id == channel }?.prompt)
    }

    // 关掉 sheet 时把服务端那枚码也释放掉（上游 session.end() → login.cancel()）。
    DisposableEffect(Unit) {
        onDispose { LoginQrSession.cancel() }
    }

    LaunchedEffect(snap.error) {
        snap.error?.takeIf { it.isNotBlank() }?.let { state.showToast(it) }
    }

    val hasAccount = accounts[selected?.id] != null
    val account = accounts[selected?.id]
    // 上游 isFinished：账号一落库就关掉 sheet。这里只能比「打开时就已登录的集合」，
    // 不能用 remember(selected) 的快照——selected 由 LaunchedEffect 异步补上时，
    // 快照会读到 null，导致打开一个已登录平台立刻自己关掉（登录第二个账号打不开的真因）。
    val knownAccounts = remember { accounts.keys.toSet() }
    LaunchedEffect(accounts.size, selected?.id) {
        val chosen = selected?.id ?: return@LaunchedEffect
        if (chosen !in knownAccounts && accounts[chosen] != null) onClose()
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.32f))
            .clickable(enabled = false) {},
        contentAlignment = Alignment.Center,
    ) {
        BoxWithConstraints {
            // 车机 720 高的屏只有 ~558dp 可用，二维码按剩余高度收放，保证取消按钮始终点得到。
            val compact = maxHeight < 640.dp
            val gap: Dp = if (compact) 10.dp else 18.dp
            val qrSize = (maxHeight - (if (compact) 360.dp else 400.dp)).coerceIn(120.dp, 208.dp)

            val sheetWidth = (maxWidth - 24.dp).coerceAtMost(340.dp)
            Column(
                Modifier
                    .width(sheetWidth)
                    .shadow(24.dp, RoundedCornerShape(18.dp))
                    .clip(RoundedCornerShape(18.dp))
                    .liquidGlass()
                    .padding(vertical = if (compact) 14.dp else 18.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(gap),
            ) {
                Text(
                    if (hasAccount) "已登录" else "登录音乐平台",
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold,
                    color = palette.text,
                )

                if (platforms.isEmpty()) {
                    Text(
                        "尚未安装平台插件\n请先在「设置 → 插件」中安装音乐平台插件后再登录账号",
                        fontSize = 12.sp,
                        color = palette.tertiary,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(horizontal = 24.dp),
                    )
                } else {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        platforms.forEach { platform ->
                            val chosen = platform.id == selected?.id
                            Column(
                                Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (chosen) palette.accent.copy(alpha = 0.12f) else Color.Transparent)
                                    .clickable { if (!chosen) selected = platform }
                                    .padding(vertical = 6.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                PlatformMark(platform, 22)
                                Text(
                                    shortPlatformName(platform.name),
                                    fontSize = if (platforms.size > 4) 10.sp else 11.sp,
                                    fontWeight = if (chosen) FontWeight.SemiBold else FontWeight.Normal,
                                    color = if (chosen) palette.accent else palette.secondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }

                    val current = selected
                    if (current != null) {
                        if (account != null) {
                            Text(
                                "${account.nickname} · ${account.membership}",
                                fontSize = 13.sp,
                                color = palette.secondary,
                                textAlign = TextAlign.Center,
                            )
                        } else {
                            if (channels.size > 1) {
                                SegmentedChannels(channels, channel) { id ->
                                    if (id != channel) {
                                        channel = id
                                        LoginQrSession.refresh(current, id, channels.firstOrNull { it.id == id }?.prompt)
                                    }
                                }
                            }

                            snap.prompt?.takeIf { it.isNotBlank() }?.let {
                                Text(
                                    it,
                                    fontSize = 12.sp,
                                    color = palette.secondary,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.padding(horizontal = 22.dp),
                                )
                            }

                            QrFrame(snap.qr, snap.error, qrSize)

                            Text(
                                snap.status.ifBlank { "正在获取二维码…" },
                                fontSize = 12.sp,
                                color = palette.secondary,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.padding(horizontal = 22.dp),
                            )

                            val hint = channels.firstOrNull { it.id == channel }?.hint
                            if (!compact && hint != null) {
                                Text(
                                    hint,
                                    fontSize = 11.sp,
                                    color = palette.tertiary,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.padding(horizontal = 18.dp),
                                )
                            }

                            Text(
                                "刷新二维码",
                                fontSize = 12.sp,
                                color = palette.accent,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable {
                                        LoginQrSession.refresh(
                                            current,
                                            channel,
                                            channels.firstOrNull { it.id == channel }?.prompt,
                                        )
                                    }
                                    .padding(horizontal = 10.dp, vertical = 2.dp),
                            )
                        }
                    }
                }

                Text(
                    "取消",
                    fontSize = 12.sp,
                    color = palette.secondary,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { onClose() }
                        .padding(horizontal = 12.dp, vertical = 2.dp),
                )
            }
        }
    }
}

/** 上游 segmented control：整条铺满，选中项白底。 */
@Composable
private fun SegmentedChannels(channels: List<AuthChannel>, chosen: String?, onSelect: (String) -> Unit) {
    val palette = Coda.colors
    Row(
        Modifier
            .padding(horizontal = 14.dp)
            .clip(RoundedCornerShape(9.dp))
            .background(palette.groupedBackground)
            .padding(2.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        channels.forEach { item ->
            val active = item.id == chosen
            Box(
                Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(7.dp))
                    .then(if (active) Modifier.liquidGlass() else Modifier)
                    .clickable { onSelect(item.id) }
                    .padding(vertical = 5.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    item.name,
                    fontSize = 12.sp,
                    fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                    color = if (active) palette.text else palette.secondary,
                )
            }
        }
    }
}

/** 上游 `LoginQRCodeFrame`：白底圆角 14、投影，码内缩到框内 86%。 */
@Composable
private fun QrFrame(bitmap: android.graphics.Bitmap?, error: String?, size: Dp) {
    val palette = Coda.colors
    Box(
        Modifier
            .size(size)
            .shadow(12.dp, RoundedCornerShape(14.dp))
            .clip(RoundedCornerShape(14.dp))
            .background(Color.White),
        contentAlignment = Alignment.Center,
    ) {
        when {
            bitmap != null -> Image(
                bitmap = bitmap.asImageBitmap(),
                contentDescription = "登录二维码",
                modifier = Modifier.size(size * 0.86f),
                contentScale = ContentScale.Fit,
            )

            error != null -> Text(
                error,
                fontSize = 11.sp,
                color = Color(0xFFB3261E),
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(14.dp),
            )

            else -> CircularProgressIndicator(color = palette.accent, strokeWidth = 2.dp)
        }
    }
}

/** 上游 `PlatformMark` 的极简版：优先官方图标，识别不到平台时用品牌色圆底 + 首字。 */
@Composable
private fun PlatformMark(platform: PlatformSource, size: Int) {
    com.coda.music.ui.components.PlatformMark(
        name = platform.name,
        size = size,
        sourceId = platform.id,
        fallbackTint = platformTint(platform.id + platform.name),
    )
}

private fun platformTint(key: String): Color {
    val k = key.lowercase()
    return when {
        k.contains("qq") -> Color(0xFF31C27C)
        k.contains("netease") || k.contains("网易") -> Color(0xFFD33A31)
        k.contains("kugou") || k.contains("酷狗") -> Color(0xFF2B7DE9)
        k.contains("bodian") || k.contains("波点") || k.contains("kuwo") -> Color(0xFFFF9500)
        k.contains("qishui") || k.contains("汽水") -> Color(0xFF00C4B4)
        else -> Color(0xFF8E8E93)
    }
}

/** 上游 `shortName`：登录页的切换器只放短名。 */
private fun shortPlatformName(name: String): String {
    val trimmed = name.removeSuffix("音乐")
    return when {
        trimmed.startsWith("网易") -> "网易"
        trimmed.isBlank() -> name
        else -> trimmed
    }
}
