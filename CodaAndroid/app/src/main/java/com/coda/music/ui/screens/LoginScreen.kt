package com.coda.music.ui.screens
import androidx.compose.ui.unit.dp

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.sp
import com.coda.music.data.model.AuthChannel
import com.coda.music.plugin.LoginQrSession
import com.coda.music.plugin.PlatformSource
import com.coda.music.ui.CodaState
import com.coda.music.ui.components.CoverImage
import com.coda.music.ui.components.liquidGlass
import com.coda.music.ui.components.glassContainer
import com.coda.music.ui.icons.Icon
import com.coda.music.ui.icons.Sf
import com.coda.music.ui.theme.Coda
import com.coda.music.ui.theme.Theme
import kotlinx.coroutines.launch

/**
 * 登录音乐平台 —— 与上游 Coda `MusicAccountsSection` 的登录 sheet 一一对应：
 * 平台切换器、通道分段选择、提示语、二维码框、状态、刷新、取消。
 *
 * 这一版把「登录态」也搬进来了：已登录的平台不再显示二维码，而是显示头像、昵称与会员状态，
 * 并给出「切换账号 / 退出登录」两个动作；扫码过程中状态用彩色圆点 + 文案表达，
 * 过期与失败时二维码上盖一层可点击的刷新蒙层。
 */
@Composable
fun LoginSheet(
    state: CodaState,
    sourceId: String,
    onClose: () -> Unit,
) {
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
    val scope = rememberCoroutineScope()

    var selected by remember { mutableStateOf<PlatformSource?>(null) }
    var channels by remember { mutableStateOf<List<AuthChannel>>(emptyList()) }
    var channel by remember { mutableStateOf<String?>(null) }
    /** 已登录平台上再扫一次码：不删旧账号，等新账号回来覆盖。 */
    var switching by remember { mutableStateOf(false) }
    /** 退出登录后强制重开一轮二维码。 */
    var reopen by remember { mutableStateOf(0) }
    var loggingOut by remember { mutableStateOf(false) }
    /** 用户手动点过平台胶囊：之后就不再自动纠正选中项。 */
    var picked by remember { mutableStateOf(false) }

    LaunchedEffect(platforms, accounts.size) {
        if (selected == null && !picked) {
            // 优先：明确指定的平台 → 当前在用的平台 → 已登录过的平台 → 支持扫码且未登录的平台 → 第一个。
            // 「已登录过的平台」排在前面，是因为从这里进来多半是想看/换那个账号；
            // 「支不支持扫码」也排在前面，避免一进来就落在只能网页登录的平台上，直接看到一串报错。
            val active = state.activePlatformId()
            selected = platforms.firstOrNull { it.id == sourceId }
                ?: platforms.firstOrNull { it.id == active }
                ?: platforms.firstOrNull { accounts[it.id] != null }
                ?: platforms.firstOrNull { accounts[it.id] == null && qrCapable(it) }
                ?: platforms.firstOrNull { accounts[it.id] == null }
                ?: platforms.firstOrNull()
        }
    }

    LaunchedEffect(selected?.id) {
        channels = selected?.let { runCatching { it.authChannels() }.getOrDefault(emptyList()) }.orEmpty()
        channel = channels.firstOrNull()?.id
    }

    // 插件是异步连上的：刚打开 sheet 时能力表还是空的，容易先落到 Spotify 这种不能扫码的平台上。
    // 等能力到位后，只要用户没手动选过、也没指定平台，就自动挪到能扫码的平台。
    LaunchedEffect(platforms, picked, switching) {
        if (picked || sourceId.isNotBlank()) return@LaunchedEffect
        val cur = selected ?: return@LaunchedEffect
        if (accounts[cur.id] != null && !switching) return@LaunchedEffect
        if (qrCapable(cur)) return@LaunchedEffect
        val better = platforms.firstOrNull { accounts[it.id] == null && qrCapable(it) }
        if (better != null && better.id != cur.id) selected = better
    }

    // 上游 session.start()：还没登录这个平台就建码；已登录就不用再扫。
    LaunchedEffect(selected?.id, channel, reopen, switching) {
        val source = selected ?: return@LaunchedEffect
        if (accounts[source.id] != null && !switching) return@LaunchedEffect
        // 插件没有 createQr 就建不出码，别让它在后台报一串错。
        if (!qrCapable(source)) {
            LoginQrSession.cancel()
            return@LaunchedEffect
        }
        LoginQrSession.open(source, channel, channels.firstOrNull { it.id == channel }?.prompt)
    }

    // 关掉 sheet 时把服务端那枚码也释放掉（上游 session.end() → login.cancel()）。
    DisposableEffect(Unit) {
        onDispose { LoginQrSession.cancel() }
    }

    LaunchedEffect(snap.error) {
        snap.error?.takeIf { it.isNotBlank() }?.let { state.showToast(it) }
    }

    val account = accounts[selected?.id]
    val signedIn = account != null && !switching
    // 上游 isFinished：账号一落库就关掉 sheet。这里只能比「打开时就已登录的集合」，
    // 不能用 remember(selected) 的快照——selected 由 LaunchedEffect 异步补上时，
    // 快照会读到 null，导致打开一个已登录平台立刻自己关掉（登录第二个账号打不开的真因）。
    val knownAccounts = remember { accounts.keys.toSet() }
    LaunchedEffect(accounts.size, selected?.id) {
        val chosen = selected?.id ?: return@LaunchedEffect
        if (chosen !in knownAccounts && accounts[chosen] != null) onClose()
    }

    fun refreshCode() {
        val current = selected ?: return
        LoginQrSession.refresh(current, channel, channels.firstOrNull { it.id == channel }?.prompt)
    }

    fun logout() {
        val current = selected ?: return
        val acc = accounts[current.id] ?: return
        if (loggingOut) return
        loggingOut = true
        scope.launch {
            runCatching { current.logout() }
            library.removeAccount(current.id)
            LoginQrSession.cancel()
            switching = false
            reopen++
            loggingOut = false
            state.showToast("已退出 ${acc.nickname}")
        }
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.42f))
            .clickable(enabled = false) {},
        contentAlignment = Alignment.Center,
    ) {
        BoxWithConstraints {
            // 二维码按剩余高度收放：标题、平台胶囊、分段、提示、状态、按钮加起来约
            // 470dp（紧凑档 336dp），「切换账号」时多一行说明再扣 20dp，保证底部的取消始终露出来。
            val compact = maxHeight < 640.dp
            // 720 高的车机屏也偏矮，间距再收一档，免得底部「取消」贴到屏幕边缘。
            val tight = maxHeight < 800.dp
            val gap: Dp = when {
                compact -> 9.dp
                tight -> 11.dp
                else -> 14.dp
            }
            val noteCost: Dp = if (switching && !compact) 20.dp else 0.dp
            // 平板（>=600dp 宽）走 iPad 的尺码：sheet 更宽、二维码更大，别在宽屏上缩成一小条。
            val wide = maxWidth >= 600.dp
            val qrSize = (maxHeight - (if (compact) 336.dp else if (tight) 430.dp else 470.dp) - noteCost)
                .coerceIn(
                    if (compact) 108.dp else 120.dp,
                    when {
                        compact -> 172.dp
                        wide -> 248.dp
                        else -> 208.dp
                    },
                )
            val sheetWidth = (maxWidth - 24.dp)
                .coerceAtMost(if (compact) 340.dp else if (wide) 430.dp else 372.dp)

            Column(
                Modifier
                    .width(sheetWidth)
                    .heightIn(max = maxHeight)
                    .glassContainer(
                        corner = Theme.Glass.panel,
                        strength = Theme.Glass.STRENGTH_THICK,
                        elevation = 28.dp,
                    )
                    .verticalScroll(rememberScrollState())
                    .padding(top = if (compact) 8.dp else 10.dp, bottom = if (compact) 10.dp else 14.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(gap),
            ) {
                // ---- 拖拽条：一眼认出这是张 sheet
                Box(
                    Modifier
                        .width(36.dp)
                        .height(5.dp)
                        .clip(RoundedCornerShape(3.dp))
                        .background(palette.text.copy(alpha = 0.16f)),
                )

                // ---- 标题
                Column(
                    Modifier.padding(horizontal = 24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    Text(
                        if (signedIn) "已登录" else "登录音乐平台",
                        fontSize = if (compact) 18.sp else 20.sp,
                        fontWeight = FontWeight.Bold,
                        color = palette.text,
                    )
                    if (!compact) {
                        Text(
                            if (signedIn) "账号已就绪，可直接使用该平台资源" else "用对应 App 扫码并确认即可完成登录",
                            fontSize = 11.sp,
                            color = palette.secondary,
                            textAlign = TextAlign.Center,
                        )
                    }
                }

                if (platforms.isEmpty()) {
                    Text(
                        "尚未安装平台插件\n请先在「设置 → 插件」中安装音乐平台插件后再登录账号",
                        fontSize = 12.sp,
                        color = palette.tertiary,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(horizontal = 24.dp),
                    )
                } else {
                    PlatformSwitcher(
                        platforms = platforms,
                        selectedId = selected?.id,
                        signedIds = accounts.keys,
                        compact = compact,
                    ) { tapped ->
                        if (tapped.id != selected?.id) {
                            switching = false
                            picked = true
                            selected = tapped
                        }
                    }

                    val current = selected
                    if (current != null) {
                        if (account != null && !switching) {
                            SignedInCard(
                                nickname = account.nickname,
                                membership = account.membership,
                                avatarUrl = account.avatarUrl,
                                compact = compact,
                                busy = loggingOut,
                                onSwitch = { switching = true },
                                onLogout = { logout() },
                            )
                        } else if (!qrCapable(current)) {
                            val webCapable = runCatching { current.hasWebLogin }.getOrDefault(false)
                            Column(
                                Modifier.padding(horizontal = 26.dp, vertical = if (compact) 18.dp else 28.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Icon(
                                    if (webCapable) Sf.lock_fill else Sf.person_crop_circle,
                                    null,
                                    tint = palette.tertiary,
                                    modifier = Modifier.size(30.dp),
                                )
                                if (webCapable) {
                                    Text(
                                        "${current.name} 通过网页授权登录",
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = palette.text,
                                        textAlign = TextAlign.Center,
                                    )
                                    Text(
                                        "点击下方按钮打开 ${current.name} 官方登录页完成授权",
                                        fontSize = 11.sp,
                                        color = palette.secondary,
                                        textAlign = TextAlign.Center,
                                    )
                                    if (snap.running || snap.status.isNotBlank()) {
                                        StatusRow(status = snap.status, error = snap.error, accent = palette.accent)
                                    }
                                    PillAction(
                                        text = if (snap.running) "正在等待网页登录…" else "打开网页登录",
                                        compact = compact,
                                        onClick = { LoginQrSession.webLogin(current) },
                                    )
                                } else {
                                    Text(
                                        "${current.name} 暂不支持扫码登录",
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = palette.text,
                                        textAlign = TextAlign.Center,
                                    )
                                    Text(
                                        "换一个平台试试，其余平台扫码即登录",
                                        fontSize = 11.sp,
                                        color = palette.secondary,
                                        textAlign = TextAlign.Center,
                                    )
                                }
                            }
                        } else {
                            if (switching && !compact) {
                                Text(
                                    "重新扫码后会替换该平台当前账号",
                                    fontSize = 11.sp,
                                    color = palette.tertiary,
                                    textAlign = TextAlign.Center,
                                )
                            }

                            if (channels.size > 1) {
                                SegmentedChannels(channels, channel) { id ->
                                    if (id != channel) {
                                        channel = id
                                        LoginQrSession.refresh(
                                            current,
                                            id,
                                            channels.firstOrNull { it.id == id }?.prompt,
                                        )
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

                            QrFrame(
                                bitmap = snap.qr,
                                error = snap.error,
                                status = snap.status,
                                size = qrSize,
                                onRetry = { refreshCode() },
                            )

                            StatusRow(
                                status = snap.status,
                                error = snap.error,
                                accent = palette.accent,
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

                            PillAction(
                                text = if (snap.error != null) "重新获取二维码" else "刷新二维码",
                                compact = compact,
                                onClick = { refreshCode() },
                            )
                        }
                    }
                }

                Text(
                    if (signedIn) "完成" else "取消",
                    fontSize = 12.sp,
                    color = palette.secondary,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { onClose() }
                        .padding(horizontal = 14.dp, vertical = 3.dp),
                )
            }
        }
    }
}

/** 平台切换器：玻璃胶囊自动换行（平台多时不横向裁切），已登录的平台右上角带一个绿点。 */
@Composable
private fun PlatformSwitcher(
    platforms: List<PlatformSource>,
    selectedId: String?,
    signedIds: Set<String>,
    compact: Boolean,
    onPick: (PlatformSource) -> Unit,
) {
    val palette = Coda.colors
    FlowRow(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(7.dp, Alignment.CenterHorizontally),
        verticalArrangement = Arrangement.spacedBy(6.dp),
        maxItemsInEachRow = 4,
    ) {
        platforms.forEach { platform ->
            val chosen = platform.id == selectedId
            val shape = RoundedCornerShape(50)
            Row(
                Modifier
                    .glassContainer(
                    corner = Theme.Glass.pill,
                    fill = when {
                        chosen -> palette.accentSoft
                        palette.isDark -> Color(0x1FFFFFFF)
                        else -> null
                    },
                    strength = Theme.Glass.STRENGTH_THIN,
                    elevation = if (chosen) 2.dp else 0.dp,
                )
                    .clickable { onPick(platform) }
                    .padding(
                        horizontal = if (compact) 10.dp else 12.dp,
                        vertical = if (compact) 5.dp else 6.dp,
                    ),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Box {
                    PlatformMark(platform, if (compact) 16 else 18)
                    if (platform.id in signedIds) {
                        Box(
                            Modifier
                                .align(Alignment.TopEnd)
                                .offset(x = 3.dp, y = (-3).dp)
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(Color.White)
                                .padding(1.5.dp)
                                .clip(CircleShape)
                                .background(Color(0xFF34C759)),
                        )
                    }
                }
                Text(
                    shortPlatformName(platform.name),
                    fontSize = if (compact) 11.sp else 12.sp,
                    fontWeight = if (chosen) FontWeight.SemiBold else FontWeight.Medium,
                    color = if (chosen) palette.accent else palette.secondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/** 已登录：头像 + 昵称 + 会员状态，下面两个动作。 */
@Composable
private fun SignedInCard(
    nickname: String,
    membership: String,
    avatarUrl: String?,
    compact: Boolean,
    busy: Boolean,
    onSwitch: () -> Unit,
    onLogout: () -> Unit,
) {
    val palette = Coda.colors
    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = if (compact) 18.dp else 24.dp, vertical = if (compact) 4.dp else 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(if (compact) 10.dp else 14.dp),
    ) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            CoverImage(
                url = avatarUrl,
                modifier = Modifier
                    .size(if (compact) 40.dp else 48.dp)
                    .clip(CircleShape),
                corner = 0.dp,
                placeholderSeed = nickname,
            )
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    nickname,
                    fontSize = if (compact) 14.sp else 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    membership,
                    fontSize = 11.sp,
                    color = palette.secondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            SmallAction(text = "切换账号", primary = true, enabled = !busy, onClick = onSwitch, modifier = Modifier.weight(1f))
            SmallAction(
                text = if (busy) "退出中…" else "退出登录",
                primary = false,
                enabled = !busy,
                onClick = onLogout,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun SmallAction(
    text: String,
    primary: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = Coda.colors
    val shape = RoundedCornerShape(50)
    Box(
        modifier
            .alpha(if (enabled) 1f else 0.5f)
            .then(
                if (primary) Modifier.glassContainer(
                    corner = Theme.Glass.pill,
                    fill = palette.accent,
                    strength = Theme.Glass.STRENGTH_THIN,
                    elevation = 6.dp,
                ) else Modifier.glassContainer(
                    corner = Theme.Glass.pill,
                    strength = Theme.Glass.STRENGTH_THIN,
                    elevation = 4.dp,
                ),
            )
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            color = if (primary) Color.White else palette.text,
        )
    }
}

/** 上游 segmented control：整条铺满，选中项玻璃底。 */
@Composable
private fun SegmentedChannels(channels: List<AuthChannel>, chosen: String?, onSelect: (String) -> Unit) {
    val palette = Coda.colors
    Row(
        Modifier
            .padding(horizontal = 18.dp)
            .glassContainer(
                corner = Theme.Glass.control,
                strength = Theme.Glass.STRENGTH_THIN,
                elevation = 4.dp,
            )
            .padding(2.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        channels.forEach { item ->
            val active = item.id == chosen
            Box(
                Modifier
                    .weight(1f)
                    .then(
                        if (active) Modifier.glassContainer(
                            corner = Theme.Glass.row,
                            fill = if (palette.isDark) Color(0xFF2B2B33) else Color.White,
                            strength = Theme.Glass.STRENGTH_THIN,
                            elevation = 0.dp,
                        ) else Modifier,
                    )
                    .clickable { onSelect(item.id) }
                    .padding(vertical = 6.dp),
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

/**
 * 上游 `LoginQRCodeFrame`：白底圆角、投影，码内缩到框内 86%。
 * 过期 / 失败时整块盖一层半透明白蒙层，点一下直接换新码。
 */
@Composable
private fun QrFrame(
    bitmap: android.graphics.Bitmap?,
    error: String?,
    status: String,
    size: Dp,
    onRetry: () -> Unit,
) {
    val palette = Coda.colors
    val shape = RoundedCornerShape(16.dp)
    val dead = error != null || status.contains("过期")
    Box(
        Modifier
            .size(size)
            .shadow(16.dp, shape, clip = false, ambientColor = Color.Black.copy(alpha = 0.16f))
            .clip(shape)
            .background(Color.White)
            .border(1.dp, Color.White.copy(alpha = 0.9f), shape),
        contentAlignment = Alignment.Center,
    ) {
        when {
            bitmap != null -> Image(
                bitmap = bitmap.asImageBitmap(),
                contentDescription = "登录二维码",
                modifier = Modifier.size(size * 0.9f),
                contentScale = ContentScale.Fit,
            )

            error != null -> Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.padding(16.dp),
            ) {
                Icon(Sf.arrow_clockwise, null, tint = palette.accent, modifier = Modifier.size(20.dp))
                Text(
                    "二维码不可用",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Color(0xFFB3261E),
                )
            }

            else -> CircularProgressIndicator(color = palette.accent, strokeWidth = 2.dp)
        }

        if (dead && bitmap != null) {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(Color.White.copy(alpha = 0.92f))
                    .clickable { onRetry() },
                contentAlignment = Alignment.Center,
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(Sf.arrow_clockwise, null, tint = palette.accent, modifier = Modifier.size(22.dp))
                    Text(
                        if (error != null) "二维码不可用" else "二维码已过期",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = palette.text,
                    )
                    Text(
                        "点击重新获取",
                        fontSize = 11.sp,
                        color = palette.secondary,
                    )
                }
            }
        }
    }
}

/** 状态行：圆点 + 文案；等待与已扫码时圆点轻微呼吸，失败/过期直接换色。 */
@Composable
private fun StatusRow(status: String, error: String?, accent: Color) {
    val palette = Coda.colors
    val expired = status.contains("过期")
    val scanned = status.contains("已扫码") || status.contains("确认")
    val text = error ?: status.ifBlank { "正在获取二维码…" }
    val dotColor = when {
        error != null -> Color(0xFFD93025)
        expired -> Color(0xFFFF9F0A)
        scanned -> accent
        else -> palette.tertiary
    }
    val pulsing = error == null && !expired
    val transition = rememberInfiniteTransition(label = "loginDot")
    val dotAlpha by transition.animateFloat(
        initialValue = if (pulsing) 0.35f else 1f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(900),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "loginDotAlpha",
    )

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp),
        modifier = Modifier.padding(horizontal = 20.dp),
    ) {
        Box(
            Modifier
                .size(7.dp)
                .alpha(dotAlpha)
                .clip(CircleShape)
                .background(dotColor),
        )
        Text(
            text,
            fontSize = 12.sp,
            fontWeight = if (scanned && error == null) FontWeight.Medium else FontWeight.Normal,
            color = if (error != null) Color(0xFFD93025) else palette.secondary,
            textAlign = TextAlign.Center,
        )
    }
}

/** 主操作：玻璃胶囊按钮，图标 + 文案。 */
@Composable
private fun PillAction(text: String, compact: Boolean, onClick: () -> Unit) {
    val palette = Coda.colors
    val shape = RoundedCornerShape(50)
    Row(
        Modifier
            .glassContainer(
                corner = Theme.Glass.pill,
                fill = palette.accentSoft,
                strength = Theme.Glass.STRENGTH_THIN,
                elevation = 4.dp,
            )
            .clickable(onClick = onClick)
            .padding(horizontal = if (compact) 16.dp else 20.dp, vertical = if (compact) 7.dp else 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        Icon(Sf.arrow_clockwise, null, tint = palette.accent, modifier = Modifier.size(13.dp))
        Text(
            text,
            fontSize = if (compact) 12.sp else 13.sp,
            fontWeight = FontWeight.SemiBold,
            color = palette.accent,
        )
    }
}

/** 平台是否具备扫码登录能力（插件里有没有 auth@1.createQr）。 */
private fun qrCapable(source: PlatformSource): Boolean =
    runCatching { source.has("auth@1", "createQr") }.getOrDefault(false)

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
