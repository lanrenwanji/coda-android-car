package com.coda.music.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import com.coda.music.ui.icons.Icon
import com.coda.music.ui.icons.Sf
import androidx.compose.material3.Text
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
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.coda.music.AppContainer
import com.coda.music.ui.components.ChromeBackdrop
import com.coda.music.ui.components.LocalChromeBackdrop
import com.coda.music.ui.components.LocalChromeClearance
import com.coda.music.ui.components.captureBlurredBackdrop
import com.coda.music.ui.components.FloatingChrome
import com.coda.music.ui.components.GlassTabBar
import com.coda.music.ui.components.LiquidWallpaperState
import com.coda.music.ui.components.LocalLiquidWallpaper
import com.coda.music.ui.components.pageBackdrop
import com.coda.music.ui.components.chromeClearance
import com.coda.music.ui.screens.AboutScreen
import com.coda.music.ui.screens.AlbumDetailScreen
import com.coda.music.ui.screens.ArtistDetailScreen
import com.coda.music.ui.screens.CollectionScreen
import com.coda.music.ui.screens.CommentsSheet
import com.coda.music.ui.screens.CustomSourcesScreen
import com.coda.music.ui.screens.DownloadsScreen
import com.coda.music.ui.screens.ExploreScreen
import com.coda.music.ui.screens.HomeScreen
import com.coda.music.ui.screens.LikedSongsScreen
import com.coda.music.ui.screens.PluginPageHost
import com.coda.music.ui.screens.LibraryScreen
import com.coda.music.ui.screens.ListeningReportScreen
import com.coda.music.ui.screens.LocalPlaylistDetailScreen
import com.coda.music.ui.screens.LocalSongsScreen
import com.coda.music.ui.screens.LoginSheet
import com.coda.music.ui.screens.NowPlayingScreen
import com.coda.music.ui.screens.PlaylistDetailScreen
import com.coda.music.ui.screens.PlaylistPickerSheet
import com.coda.music.ui.screens.PluginDetailScreen
import com.coda.music.ui.screens.PluginIndexesScreen
import com.coda.music.ui.screens.PluginsScreen
import com.coda.music.ui.screens.QueueSheet
import com.coda.music.ui.screens.RecentPlaysScreen
import com.coda.music.ui.screens.SceneFeedScreen
import com.coda.music.ui.screens.SearchScreen
import com.coda.music.ui.screens.SettingsScreen
import com.coda.music.ui.screens.SongMenuSheet
import com.coda.music.ui.screens.StorageScreen
import com.coda.music.ui.screens.WebSessionHost
import com.coda.music.ui.theme.Coda
import com.coda.music.ui.theme.CodaTheme
import com.coda.music.ui.theme.Theme
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.math.roundToInt

private tailrec fun android.content.Context.findHostActivity(): android.app.Activity? = when (this) {
    is android.app.Activity -> this
    is android.content.ContextWrapper -> baseContext.findHostActivity()
    else -> null
}

private suspend fun captureWindowRect(
    window: android.view.Window,
    rect: android.graphics.Rect,
): android.graphics.Bitmap? = suspendCancellableCoroutine { cont ->
    val bitmap = runCatching {
        android.graphics.Bitmap.createBitmap(rect.width(), rect.height(), android.graphics.Bitmap.Config.ARGB_8888)
    }.getOrNull() ?: return@suspendCancellableCoroutine cont.resume(null)
    runCatching {
        android.view.PixelCopy.request(
            window,
            rect,
            bitmap,
            { result ->
                if (!cont.isActive) {
                    bitmap.recycle()
                } else if (result == android.view.PixelCopy.SUCCESS) {
                    cont.resume(bitmap)
                } else {
                    bitmap.recycle()
                    cont.resume(null)
                }
            },
            android.os.Handler(android.os.Looper.getMainLooper()),
        )
    }.onFailure {
        bitmap.recycle()
        if (cont.isActive) cont.resume(null)
    }
}

@androidx.compose.material3.ExperimentalMaterial3Api
@Composable
fun CodaRoot(container: AppContainer) {
    val state = rememberCodaState(container)

    // 扫码确认后在这里统一落库：不管用户此刻停在哪个页面（甚至已经退回首页），
    // 都能立刻拿到登录态，不会出现「手机提示登录成功、App 里没反应」。
    androidx.compose.runtime.LaunchedEffect(Unit) {
        com.coda.music.plugin.LoginQrSession.confirmed.collect { (source, json) ->
            val credJson = json.optJSONObject("credentials") ?: return@collect
            val creds = buildMap {
                credJson.keys().forEach { key ->
                    credJson.optString(key).takeIf { it.isNotBlank() }?.let { put(key, it) }
                }
            }
            if (creds.isEmpty()) return@collect
            val uid = creds["uin"] ?: creds["wxuin"] ?: source.id
            val nickname = json.optString("nickname").ifBlank { "已登录账号" }
            container.library.saveAccount(
                com.coda.music.data.library.AccountState(
                    sourceId = source.id,
                    userId = uid,
                    nickname = nickname,
                    credentials = creds,
                ),
            )
            runCatching { source.restoreSession(creds) }
            state.showToast("已登录 $nickname")
            // 昵称/头像/会员在后台补齐，失败也不影响已生效的登录态
            container.scope.launch {
                val profile = runCatching { source.profile(creds) }.getOrNull() ?: return@launch
                val membership = runCatching { source.membership(creds) }.getOrNull()
                container.library.saveAccount(
                    com.coda.music.data.library.AccountState(
                        sourceId = source.id,
                        userId = profile.userId.ifBlank { uid },
                        nickname = profile.nickname.ifBlank { nickname },
                        avatarUrl = profile.avatarUrl,
                        membership = membership?.name ?: "会员状态未知",
                        credentials = creds,
                    ),
                )
            }
        }
    }

    CodaTheme {
        // 界面缩放：dp 与 sp 一起放大，车机远距离观看时整体变大。
        val uiSettings by container.library.settings.collectAsState()
        // 界面缩放：新的 100% 对应旧版 115%，可在设置里 60%–180% 自由调节。
        val uiScale = uiSettings.uiScalePercent.coerceIn(60, 180) / 100f * 1.15f
        val baseDensity = androidx.compose.ui.platform.LocalDensity.current
        androidx.compose.runtime.CompositionLocalProvider(
            androidx.compose.ui.platform.LocalDensity provides androidx.compose.ui.unit.Density(
                density = baseDensity.density * uiScale,
                fontScale = baseDensity.fontScale * uiScale,
            ),
        ) {
        // 缩放变化时整棵界面重建，避免 LazyColumn 沿用旧密度的测量结果导致列表被截断。
        androidx.compose.runtime.key(uiScale) {
        val palette = Coda.colors
        val playback by container.player.state.collectAsState()
        val onboardingDone by container.library.onboardingDone.collectAsState()
        val showOnboarding = state.onboardingOverride || !onboardingDone
        val clearance = chromeClearance(playback.song != null)
        // 壁纸坐标：每张玻璃卡片都按窗口坐标把壁纸重画一遍再放大，做出真正的背景折射。
        val wallpaperState = remember { LiquidWallpaperState() }
        // 底栏液态玻璃的真实背景采样：软件渲染当前页面（临时隐藏玻璃面板）→ 高斯模糊 → 作为着色器背景。
        val chromeBackdrop = remember { ChromeBackdrop() }
        chromeBackdrop.dark = palette.isDark
        val localView = androidx.compose.ui.platform.LocalView.current
        LaunchedEffect(localView) {
            // 每次真正上屏绘制（滚动、切页、换封面）都把底图标记为待更新；忽略自身更新引起的重绘。
            var ignoreFrames = 2
            val vto = localView.viewTreeObserver
            val preDraw = android.view.ViewTreeObserver.OnPreDrawListener {
                if (!chromeBackdrop.suppress) {
                    if (ignoreFrames > 0) ignoreFrames-- else chromeBackdrop.dirty = true
                }
                true
            }
            vto.addOnPreDrawListener(preDraw)
            try {
                while (true) {
                    delay(90)
                    if (!chromeBackdrop.dirty) continue
                    // 滚动/动画期间不抓图：等画面静止约 210ms 后再做一次，避免每帧软件渲染整页导致滑动卡顿。
                    var quiet = 0
                    while (quiet < 3) {
                        delay(70)
                        if (chromeBackdrop.dirty) {
                            chromeBackdrop.dirty = false
                            quiet = 0
                        } else {
                            quiet++
                        }
                    }
                    chromeBackdrop.dirty = false
                    val dark = chromeBackdrop.dark
                    chromeBackdrop.suppress = true
                    val img = try {
                        captureBlurredBackdrop(localView, dark)
                    } catch (_: Throwable) {
                        null
                    } finally {
                        chromeBackdrop.suppress = false
                    }
                    if (img != null) {
                        ignoreFrames = 3
                        chromeBackdrop.image = img
                    }
                }
            } finally {
                runCatching { vto.removeOnPreDrawListener(preDraw) }
            }
        }

        BackHandler(enabled = state.loginSourceId != null || state.nowPlayingOpen || state.stack.isNotEmpty() || state.tab != IOSTab.HOME) {
            when {
                state.loginSourceId != null -> state.closeLogin()
                state.nowPlayingOpen -> state.nowPlayingOpen = false
                state.stack.isNotEmpty() -> state.pop()
                else -> state.tab = IOSTab.HOME
            }
        }

        BoxWithConstraints(
            Modifier
                .fillMaxSize()
                .onGloballyPositioned { coords ->
                    wallpaperState.origin = coords.positionInWindow()
                    wallpaperState.size = Size(coords.size.width.toFloat(), coords.size.height.toFloat())
                }
                .systemBarsPadding(),
            contentAlignment = Alignment.Center,
        ) {
            // 三套版式用未缩放前的原始 dp 判定，避免用户调大界面缩放后版式档位跟着跳变。
            val rawWidth = maxWidth * uiScale
            val rawHeight = maxHeight * uiScale
            val windowClass = resolveWindowClass(rawWidth, rawHeight)
            val carMode = windowClass.sidebar
            val sidebarWidth = when {
                windowClass != WindowClass.Desktop -> windowClass.sidebarWidth
                rawWidth < 1400.dp -> 260.dp
                rawWidth < 1700.dp -> 292.dp
                else -> windowClass.sidebarWidth
            }
            val dockAvailable = maxWidth - sidebarWidth - 24.dp
            val denseDock = dockAvailable < 920.dp
            val chromeInset = if (carMode) {
                if (windowClass == WindowClass.Desktop) 86.dp else 76.dp
            } else clearance
            androidx.compose.runtime.CompositionLocalProvider(
                LocalWindowClass provides windowClass,
                LocalLiquidWallpaper provides wallpaperState,
                LocalChromeBackdrop provides chromeBackdrop,
                LocalChromeClearance provides chromeInset,
            ) {
            // 壁纸底：由缓存的壁纸位图铺满窗口（和玻璃采样同一份像素），必须放在 provider 里面才能拿到图像
            Box(Modifier.matchParentSize().pageBackdrop())
            Box(
                Modifier
                    .then(
                        if (carMode) {
                            Modifier
                                .fillMaxSize()
                                .padding(
                                    start = sidebarWidth + 24.dp,
                                    top = 8.dp,
                                    end = 24.dp,
                                )
                        } else {
                            // 手机竖屏居中 560；手机横屏放宽到 680，避免两边空太多。
                            Modifier
                                .widthIn(max = if (maxWidth > maxHeight) 680.dp else 560.dp)
                                .fillMaxWidth()
                                .fillMaxHeight()
                        },
                    )
                    ,
            ) {
                // 内容区限制最大宽度，避免 1920px 上把列表拉成一条线。
                val contentWidth = if (carMode) Modifier.widthIn(max = windowClass.contentMaxWidth) else Modifier
            if (showOnboarding) {
                OnboardingScreen(
                    onDone = {
                        container.library.completeOnboarding()
                        state.onboardingOverride = false
                    },
                )
            } else {
                val screen = state.currentScreen
                Box(
                    Modifier
                        .then(contentWidth)
                        .fillMaxHeight()
                        .drawWithContent {
                            if (chromeBackdrop.suppress != true) chromeBackdrop.dirty = true
                            drawContent()
                        },
                ) {
                    when (screen) {
                        null -> when (state.tab) {
                            IOSTab.HOME -> HomeScreen(
                                state = state,
                                contentPadding = PaddingValues(bottom = clearance),
                                onOpenSettings = { state.push(Screen.Settings) },
                                onOpenPlugins = { state.push(Screen.Plugins) },
                                onOpenLogin = { state.openLogin() },
                            )

                            IOSTab.EXPLORE -> ExploreScreen(
                                state = state,
                                contentPadding = PaddingValues(bottom = clearance),
                                onOpenSettings = { state.push(Screen.Settings) },
                            )

                            IOSTab.LIBRARY -> LibraryScreen(
                                state = state,
                                contentPadding = PaddingValues(bottom = clearance),
                                onOpenSettings = { state.push(Screen.Settings) },
                            )
                        }

                        is Screen.Search -> SearchScreen(state, onBack = { state.pop() })
                        is Screen.AlbumDetail -> AlbumDetailScreen(state, screen.album, onBack = { state.pop() })
                        is Screen.ArtistDetail -> ArtistDetailScreen(state, screen.artist, onBack = { state.pop() })
                        is Screen.PlaylistDetail -> PlaylistDetailScreen(state, screen.playlist, onBack = { state.pop() })
                        is Screen.LocalPlaylistDetail -> LocalPlaylistDetailScreen(state, screen.playlistId, onBack = { state.pop() })
                        is Screen.LikedSongs -> LikedSongsScreen(state, onBack = { state.pop() })
                        is Screen.RecentPlays -> RecentPlaysScreen(state, onBack = { state.pop() })
                        is Screen.Downloads -> DownloadsScreen(state, onBack = { state.pop() })
                        is Screen.LocalSongs -> LocalSongsScreen(state, onBack = { state.pop() })
                        is Screen.ListeningReport -> ListeningReportScreen(state, onBack = { state.pop() })
                        is Screen.Settings -> SettingsScreen(state, onBack = { state.pop() })
                        is Screen.Plugins -> PluginsScreen(state, onBack = { state.pop() })
                        is Screen.CustomSources -> CustomSourcesScreen(state, onBack = { state.pop() })
                is Screen.PluginIndexes -> PluginIndexesScreen(state, onBack = { state.pop() })
                        is Screen.PluginDetail -> PluginDetailScreen(state, screen.pluginId, onBack = { state.pop() })
                        is Screen.About -> AboutScreen(state, onBack = { state.pop() })
                        is Screen.Storage -> StorageScreen(state, onBack = { state.pop() })
                        is Screen.Login -> Box(Modifier.fillMaxSize())
                        is Screen.SceneFeed -> SceneFeedScreen(
                            state = state,
                            title = screen.title,
                            mode = screen.mode,
                            sceneId = screen.sceneId,
                            onBack = { state.pop() },
                        )
                    }
                }

                if (!carMode) {
                    FloatingChrome(
                        tab = state.tab,
                        playback = playback,
                        onSelectTab = {
                            state.tab = it
                            state.popToRoot()
                        },
                        onOpenPlayer = { state.nowPlayingOpen = true },
                        onPrevious = { container.player.previous() },
                        onToggle = { container.player.togglePlayPause() },
                        onNext = { container.player.next() },
                        modifier = Modifier.align(Alignment.BottomCenter),
                    )
                }

                state.songMenu?.let { song ->
                    SongMenuSheet(state = state, song = song, onDismiss = { state.songMenu = null })
                }
                state.playlistPickerFor?.let { song ->
                    PlaylistPickerSheet(state = state, song = song, onDismiss = { state.playlistPickerFor = null })
                }
                if (state.showQueue) {
                    QueueSheet(state = state, playback = playback, onDismiss = { state.showQueue = false })
                }
                if (state.showComments) {
                    playback.song?.let { song ->
                        CommentsSheet(state = state, song = song, onDismiss = { state.showComments = false })
                    }
                }

                ToastHost(state = state, modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = clearance + 8.dp))
                // 插件的网页登录窗口（ui.openWebSession），盖在所有页面之上
                WebSessionHost(scope = container.scope)
                PluginPageHost()
                com.coda.music.plugin.PluginFilePickerHost()
                }
            }

            if (carMode && !showOnboarding && !state.nowPlayingOpen) {
                Box(Modifier.align(Alignment.CenterStart).fillMaxHeight()) {
                    CarSidebar(state, width = sidebarWidth)
                }
                if (windowClass == WindowClass.Desktop) {
                    // 车机底栏：占满宽度（侧栏右侧到屏幕右缘）的三段式悬浮玻璃胶囊，
                    // 参照截图布局 —— 左：推荐/探索/音乐库导航；中：播放控制；右：收藏/歌词/队列/更多。
                    Row(
                        Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .padding(start = sidebarWidth + 12.dp, end = 12.dp, bottom = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (denseDock) {
                            GlassTabBar(
                                selection = state.tab,
                                modifier = Modifier.weight(1.02f),
                                onSelect = {
                                    state.tab = it
                                    state.popToRoot()
                                },
                            )
                            CarPlayerBar(
                                state = state,
                                playback = playback,
                                compact = true,
                                splitActions = true,
                                modifier = Modifier.weight(1.42f),
                            )
                            CarUtilityBar(
                                state = state,
                                playback = playback,
                                dense = true,
                                modifier = Modifier.weight(1.0f),
                            )
                        } else {
                            Box(Modifier.width(380.dp)) {
                                GlassTabBar(
                                    selection = state.tab,
                                    onSelect = {
                                        state.tab = it
                                        state.popToRoot()
                                    },
                                )
                            }
                            CarPlayerBar(
                                state = state,
                                playback = playback,
                                compact = true,
                                splitActions = true,
                                modifier = Modifier.weight(1f),
                            )
                            CarUtilityBar(
                                state = state,
                                playback = playback,
                                modifier = Modifier.width(500.dp),
                            )
                        }
                    }
                } else {
                    CarPlayerBar(
                        state = state,
                        playback = playback,
                        compact = true,
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .padding(start = 16.dp, end = 16.dp, bottom = 10.dp),
                    )
                }
            }

            // 播放页整窗覆盖（车机模式下也盖住侧栏与播放条），对齐 macOS 版的全窗口 play view。
            AnimatedVisibility(
                visible = state.nowPlayingOpen && playback.song != null,
                enter = slideInVertically(
                    initialOffsetY = { it },
                    animationSpec = tween(380, easing = androidx.compose.animation.core.CubicBezierEasing(0.32f, 0.72f, 0f, 1f)),
                ) + fadeIn(tween(220)),
                exit = slideOutVertically(
                    targetOffsetY = { it },
                    animationSpec = tween(320, easing = androidx.compose.animation.core.CubicBezierEasing(0.32f, 0.72f, 0f, 1f)),
                ) + fadeOut(tween(200)),
                modifier = Modifier.fillMaxSize(),
            ) {
                // 播放页自己画深色封面模糊底，不再采样整页壁纸
                androidx.compose.runtime.CompositionLocalProvider(LocalLiquidWallpaper provides null) {
                NowPlayingScreen(
                    state = state,
                    onDismiss = { state.nowPlayingOpen = false },
                    onOpenComments = { state.showComments = true },
                    onOpenQueue = { state.showQueue = true },
                )
                }
            }

            // 登录音乐平台：上游是弹在窗口上的 sheet（连侧栏一起压暗），取消即关闭。
            state.loginSourceId?.let { sourceId ->
                LoginSheet(
                    state = state,
                    sourceId = sourceId,
                    onClose = { state.closeLogin() },
                )
            }
            }
        }
        }
        }
    }
}

@Composable
private fun ToastHost(state: CodaState, modifier: Modifier = Modifier) {
    val palette = Coda.colors
    val message = state.toast
    LaunchedEffect(message) {
        if (message != null) {
            delay(2000)
            if (state.toast == message) state.toast = null
        }
    }
    AnimatedVisibility(
        visible = message != null,
        enter = fadeIn(tween(160)),
        exit = fadeOut(tween(220)),
        modifier = modifier,
    ) {
        Box(
            Modifier
                .padding(horizontal = Theme.Layout.horizontalMargin)
                .clip(RoundedCornerShape(50))
                .background(palette.text.copy(alpha = 0.92f))
                .padding(horizontal = 16.dp, vertical = 9.dp),
        ) {
            Text(
                message.orEmpty(),
                fontSize = 12.sp,
                color = palette.background,
                textAlign = TextAlign.Center,
            )
        }
    }
}

private data class OnboardingPage(val title: String, val body: String)

private val onboardingPages = listOf(
    OnboardingPage(
        "好的音乐，没有「围墙」",
        "Coda 不绑定任何音乐平台。它只是一台插件宿主：装上什么插件，就能听什么平台的歌，你的歌单也不必被某一个 App 锁住。",
    ),
    OnboardingPage(
        "先装一个插件",
        "在「设置 → 插件」里安装平台插件，或从文件、链接导入。装好之后，「推荐」「探索」「音乐库」会立刻长出内容。",
    ),
    OnboardingPage(
        "保持原版的样子",
        "这是 Coda 的 Android 移植版：玻璃质感的底栏、取色模糊的播放页、逐字高亮的歌词，都按原版 iOS 的尺寸与配色调过。",
    ),
)

@Composable
private fun OnboardingScreen(onDone: () -> Unit) {
    val palette = Coda.colors
    var index by remember { mutableStateOf(0) }
    val page = onboardingPages[index]

    // 车机/mac 上千像素宽：引导页收在 520 的竖条里，别让文字横着铺满整块屏。
    Box(
        Modifier.fillMaxSize().pageBackdrop(),
        contentAlignment = Alignment.Center,
    ) {
    Column(
        Modifier
            .widthIn(max = 520.dp)
            .fillMaxHeight()
            .padding(horizontal = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Spacer(Modifier.height(36.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            Text(
                "跳过",
                fontSize = 13.sp,
                color = palette.tertiary,
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .clickable(onClick = onDone)
                    .padding(horizontal = 12.dp, vertical = 6.dp),
            )
        }
        Spacer(Modifier.weight(0.7f))
        Box(
            Modifier
                .size(112.dp)
                .clip(RoundedCornerShape(28.dp))
                .background(
                    Brush.linearGradient(
                        listOf(palette.accent, Theme.accentDeep),
                    ),
                ),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Sf.headphones, null, tint = Color.White, modifier = Modifier.size(56.dp))
        }
        Spacer(Modifier.height(30.dp))
        Text(
            page.title,
            fontSize = 26.sp,
            fontWeight = FontWeight.Bold,
            color = palette.text,
            textAlign = TextAlign.Center,
            lineHeight = 34.sp,
        )
        Spacer(Modifier.height(14.dp))
        Text(
            page.body,
            fontSize = 14.sp,
            color = palette.secondary,
            textAlign = TextAlign.Center,
            lineHeight = 22.sp,
        )
        Spacer(Modifier.weight(1f))
        Row {
            onboardingPages.indices.forEach { i ->
                Box(
                    Modifier
                        .padding(horizontal = 3.dp)
                        .size(width = if (i == index) 18.dp else 6.dp, height = 6.dp)
                        .clip(CircleShape)
                        .background(if (i == index) palette.accent else palette.tertiary.copy(alpha = 0.4f)),
                )
            }
        }
        Spacer(Modifier.height(20.dp))
        Box(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(palette.accent)
                .clickable {
                    if (index == onboardingPages.lastIndex) onDone() else index++
                }
                .padding(vertical = 14.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                if (index == onboardingPages.lastIndex) "开始使用" else "下一步",
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                color = Color.White,
            )
        }
        Spacer(Modifier.height(28.dp))
    }
    }
}
