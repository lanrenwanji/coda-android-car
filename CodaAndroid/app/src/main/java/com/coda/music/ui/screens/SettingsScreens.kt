package com.coda.music.ui.screens
import com.coda.music.ui.components.LocalChromeClearance
import com.coda.music.ui.icons.SfSymbol
import com.coda.music.ui.icons.Sf
import com.coda.music.ui.icons.Icon

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.coda.music.CodaApp
import com.coda.music.data.library.CodaSettings
import com.coda.music.data.model.Quality
import com.coda.music.plugin.SourceState
import com.coda.music.ui.CodaState
import com.coda.music.ui.Screen
import com.coda.music.ui.components.CoverImage
import com.coda.music.ui.theme.Coda
import com.coda.music.ui.theme.Theme
import kotlinx.coroutines.launch
import kotlin.math.roundToInt
import java.io.File
import com.coda.music.ui.components.plainCard
import com.coda.music.ui.components.glassContainerColor
import com.coda.music.ui.components.glassContainer


private data class SettingsRowSpec(
    val icon: SfSymbol,
    val title: String,
    val value: String? = null,
    val danger: Boolean = false,
    /** 上游 PluginsSettingsLink：有可更新插件时标题右侧一个 8pt 红点。 */
    val dot: Boolean = false,
    val onClick: () -> Unit,
)

@Composable
fun SettingsScreen(state: CodaState, onBack: () -> Unit) {
    val palette = Coda.colors
    val library = state.container.library
    val settings by library.settings.collectAsState()
    val accounts by library.accounts.collectAsState()
    val accountList = accounts.values.toList()
    val installed by state.container.plugins.installed.collectAsState()
    val updates by state.container.pluginIndexes.updates.collectAsState()
    var editing by remember { mutableStateOf<CodaSettings?>(null) }
    var zoomDialog by remember { mutableStateOf(false) }
    // 记住滚动位置：切换任一开关都会重组，不 remember 的话整页会跳回顶部。
    val listState = rememberLazyListState()

    LazyColumn(
        Modifier.fillMaxSize().background(Color.Transparent),
        state = listState,
        contentPadding = PaddingValues(bottom = 40.dp + LocalChromeClearance.current),
    ) {
        item { DetailTopBar("设置", onBack = onBack) }

        item { SectionLabel("账号") }
        item {
            if (accountList.isEmpty()) {
                SettingsRow(
                    SettingsRowSpec(Sf.person_fill, "登录音乐平台", "扫码登录") {
                        state.openLogin()
                    },
                )
            } else {
                accountList.forEach { account ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clickable { state.openLogin() }
                            .padding(horizontal = 20.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        CoverImage(
                            url = account.avatarUrl,
                            modifier = Modifier.size(42.dp).clip(CircleShape),
                            corner = 21.dp,
                            placeholderSeed = account.nickname,
                        )
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(account.nickname, fontSize = 15.sp, color = palette.text)
                            Text(
                                "${account.sourceId} · ${account.membership}",
                                fontSize = 11.sp,
                                color = palette.tertiary,
                            )
                        }
                        Box(
                            Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .clickable {
                                    state.container.scope.launch {
                                        state.container.plugins.source(account.sourceId)?.logout()
                                        library.removeAccount(account.sourceId)
                                        state.showToast("已退出登录")
                                    }
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            // 上游没有这个按钮的图标，用一个明确的「右箭头出线」表示退出，
                            // 别用 arrow_left_to_line（小尺寸下看着像字母 K）。
                            Icon(Sf.arrow_right_to_line, "退出", tint = palette.tertiary, modifier = Modifier.size(17.dp))
                        }
                    }
                }
            }
        }

        item { SectionLabel("显示") }
        item {
            SettingsRow(
                SettingsRowSpec(
                    Sf.textformat_size,
                    "界面缩放",
                    "${settings.uiScalePercent}%（自定义）",
                ) { zoomDialog = true },
            )
        }

        item { SectionLabel("播放") }
        item {
            SettingsRow(
                SettingsRowSpec(Sf.headphones, "首选音质", Quality.titleOf(settings.preferredQuality)) {
                    editing = settings
                },
            )
        }
        item {
            ToggleRow(
                "车机方向盘方控",
                "支持方控播放/暂停、上一首、下一首、快进快退",
                settings.steeringWheelEnabled,
            ) { on -> library.updateSettings { it.copy(steeringWheelEnabled = on) } }
        }
        item {
            ToggleRow("淡入淡出", "切歌时交叉淡化 ${settings.crossfadeSeconds} 秒", settings.crossfadeEnabled) { on ->
                library.updateSettings { it.copy(crossfadeEnabled = on) }
            }
        }
        item {
            ToggleRow("无缝播放", "同专辑连续曲目之间不插入静音", settings.gapless) { on ->
                library.updateSettings { it.copy(gapless = on) }
            }
        }
        item {
            SettingsRow(
                SettingsRowSpec(
                    Sf.slider_horizontal_3,
                    "播放模式",
                    when (settings.playMode) {
                        com.coda.music.data.model.PlayMode.SEQUENCE -> "顺序播放"
                        com.coda.music.data.model.PlayMode.REPEAT_ONE -> "单曲循环"
                        com.coda.music.data.model.PlayMode.SHUFFLE -> "随机播放"
                    },
                ) { state.container.player.cycleMode() },
            )
        }

        item { SectionLabel("歌词") }
        item {
            ToggleRow("显示翻译", "有翻译时在歌词下方显示", settings.showTranslation) { on ->
                library.updateSettings { it.copy(showTranslation = on) }
            }
        }
        item {
            ToggleRow("显示罗马音", "日文歌词的发音行", settings.showRomanization) { on ->
                library.updateSettings { it.copy(showRomanization = on) }
            }
        }
        item {
            ToggleRow("播放页默认显示歌词", "打开正在播放时先看到歌词", settings.showLyricsOnPlayer) { on ->
                library.updateSettings { it.copy(showLyricsOnPlayer = on) }
            }
        }
        item {
            SettingsRow(
                SettingsRowSpec(Sf.quote_bubble, "歌词偏移", "${settings.lyricOffsetMs} ms") {
                    library.updateSettings { s -> s.copy(lyricOffsetMs = if (s.lyricOffsetMs >= 500) 0 else s.lyricOffsetMs + 100) }
                },
            )
        }

        item { SectionLabel("缓存") }
        item {
            ToggleRow("自动缓存", "播放时自动缓存音频", settings.autoCache) { on ->
                library.updateSettings { it.copy(autoCache = on) }
            }
        }
        item {
            SettingsRow(
                SettingsRowSpec(Sf.square_stack, "缓存上限", "${settings.cacheLimitMb} MB") {
                    library.updateSettings { s ->
                        s.copy(
                            cacheLimitMb = when (s.cacheLimitMb) {
                                512 -> 1024
                                1024 -> 2048
                                2048 -> 4096
                                else -> 512
                            },
                        )
                    }
                },
            )
        }
        item {
            SettingsRow(SettingsRowSpec(Sf.folder_open, "存储与下载", null) { state.push(Screen.Storage) })
        }

        item { SectionLabel("扩展") }
        item {
            SettingsRow(SettingsRowSpec(Sf.waveform, "自定义源管理", null) { state.push(Screen.CustomSources) })
        }
        item {
            SettingsRow(
                SettingsRowSpec(
                    Sf.cube,
                    "插件",
                    installed.size.toString().takeIf { installed.isNotEmpty() },
                    dot = updates.isNotEmpty(),
                ) {
                    state.push(Screen.Plugins)
                },
            )
        }
        item {
            SettingsRow(SettingsRowSpec(Sf.info_circle, "关于 Coda", "1.0.12") { state.push(Screen.About) })
        }
        item {
            SettingsRow(SettingsRowSpec(Sf.arrow_clockwise, "重看引导", null) {
                library.completeOnboarding()
                state.onboardingOverride = true
            })
        }
    }

    if (zoomDialog) {
        UiScaleDialog(
            current = settings.uiScalePercent,
            onApply = { percent ->
                library.updateSettings { it.copy(uiScalePercent = percent) }
                zoomDialog = false
                state.showToast("界面缩放：$percent%")
            },
            onDismiss = { zoomDialog = false },
        )
    }

    editing?.let { snapshot ->
        QualityDialog(
            current = snapshot.preferredQuality,
            onPick = { picked ->
                library.updateSettings { it.copy(preferredQuality = picked) }
                editing = null
            },
            onDismiss = { editing = null },
        )
    }
}

@Composable
private fun UiScaleDialog(current: Int, onApply: (Int) -> Unit, onDismiss: () -> Unit) {
    val palette = Coda.colors
    var value by remember(current) { mutableStateOf(current.toFloat()) }
    val percent = value.roundToInt()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("界面缩放") },
        text = {
            Column {
                Text(
                    "$percent%",
                    fontSize = 28.sp,
                    fontWeight = FontWeight.Bold,
                    color = palette.accent,
                    modifier = Modifier.align(Alignment.CenterHorizontally),
                )
                Spacer(Modifier.height(10.dp))
                Slider(
                    value = value,
                    onValueChange = { value = it },
                    valueRange = 60f..180f,
                    colors = SliderDefaults.colors(
                        thumbColor = palette.accent,
                        activeTrackColor = palette.accent,
                    ),
                )
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    TextButton(onClick = { value = (percent - 5).coerceAtLeast(60).toFloat() }) { Text("-5%") }
                    TextButton(onClick = { value = 100f }) { Text("恢复 100%") }
                    TextButton(onClick = { value = (percent + 5).coerceAtMost(180).toFloat() }) { Text("+5%") }
                }
                Text(
                    "100% 为新的基准大小（相当于旧版 115%），可拖动滑块自定义 60%–180%。",
                    fontSize = 12.sp,
                    color = palette.secondary,
                    lineHeight = 18.sp,
                )
            }
        },
        confirmButton = { TextButton(onClick = { onApply(percent.coerceIn(60, 180)) }) { Text("应用") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
        containerColor = glassContainerColor(),
    )
}

@Composable
private fun QualityDialog(current: String, onPick: (String) -> Unit, onDismiss: () -> Unit) {
    val palette = Coda.colors
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("首选音质") },
        text = {
            Column {
                Quality.entries.forEach { quality ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { onPick(quality.id) }
                            .padding(vertical = 10.dp, horizontal = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            quality.title,
                            fontSize = 15.sp,
                            color = palette.text,
                            modifier = Modifier.weight(1f),
                        )
                        if (quality.id == current) {
                            Icon(Sf.checkmark, null, tint = palette.accent, modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("完成") } },
        containerColor = glassContainerColor(),
    )
}

@Composable
fun SectionLabel(text: String) {
    Text(
        text,
        fontSize = 12.sp,
        fontWeight = FontWeight.SemiBold,
        color = Coda.colors.tertiary,
        modifier = Modifier.padding(start = 22.dp, top = 18.dp, bottom = 6.dp),
    )
}

@Composable
private fun SettingsRow(spec: SettingsRowSpec) {
    val palette = Coda.colors
    Row(
        Modifier
            .padding(horizontal = 16.dp, vertical = 3.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .plainCard(corner = Theme.Radius.large)
            .clickable(onClick = spec.onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            spec.icon,
            null,
            tint = if (spec.danger) palette.accent else palette.secondary,
            modifier = Modifier.size(20.dp),
        )
        Spacer(Modifier.width(14.dp))
        Text(
            spec.title,
            fontSize = 15.sp,
            color = if (spec.danger) palette.accent else palette.text,
            modifier = Modifier.weight(1f),
        )
        spec.value?.let {
            Text(it, fontSize = 13.sp, color = palette.tertiary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (spec.dot) {
            Spacer(Modifier.width(6.dp))
            Box(Modifier.size(8.dp).clip(CircleShape).background(palette.accent))
        }
        Spacer(Modifier.width(4.dp))
        Icon(Sf.chevron_right, null, tint = palette.tertiary.copy(alpha = 0.5f), modifier = Modifier.size(16.dp))
    }
}

@Composable
private fun ToggleRow(title: String, subtitle: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    val palette = Coda.colors
    Row(
        Modifier
            .padding(horizontal = 16.dp, vertical = 3.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .plainCard(corner = Theme.Radius.large)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 15.sp, color = palette.text)
            Text(subtitle, fontSize = 11.sp, color = palette.tertiary)
        }
        Switch(
            checked = checked,
            onCheckedChange = onChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.White,
                checkedTrackColor = palette.accent,
                uncheckedThumbColor = Color.White,
                uncheckedTrackColor = palette.tertiary.copy(alpha = 0.4f),
            ),
        )
    }
}

// --------------------------------------------------------------------- plugins

/** 上游「可更新」行：`名称 版本 → 新版本` + 「更新」按钮。 */
@Composable
private fun PluginUpdateRow(
    name: String,
    fromVersion: String,
    toVersion: String,
    busy: Boolean,
    onUpdate: () -> Unit,
) {
    val palette = Coda.colors
    Row(
        Modifier
            .padding(horizontal = 16.dp, vertical = 3.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .plainCard(corner = Theme.Radius.large)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(name, fontSize = 15.sp, color = palette.text)
            Text(
                "$fromVersion → $toVersion",
                fontSize = 11.sp,
                color = palette.tertiary,
            )
        }
        if (busy) {
            CircularProgressIndicator(
                modifier = Modifier.size(16.dp),
                color = palette.secondary,
                strokeWidth = 2.dp,
            )
        } else {
            Text(
                "更新",
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                color = palette.accent,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(onClick = onUpdate)
                    .padding(horizontal = 10.dp, vertical = 6.dp),
            )
        }
    }
}

@Composable
fun PluginsScreen(state: CodaState, onBack: () -> Unit) {
    val palette = Coda.colors
    val installed by state.container.plugins.installed.collectAsState()
    val updates by state.container.pluginIndexes.updates.collectAsState()
    var updatingId by remember { mutableStateOf<String?>(null) }
    var urlDialog by remember { mutableStateOf(false) }

    // 上游 PluginsView 的 .task：进页面就刷新索引并算一遍可更新。
    LaunchedEffect(Unit) {
        state.container.scope.launch {
            state.container.pluginIndexes.refreshAll()
            state.container.pluginIndexes.refreshUpdates(state.container.plugins.installed.value)
        }
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            state.container.scope.launch {
                state.container.plugins.installFromUri(uri)
                    .onSuccess { state.showToast("已安装「${it.name}」") }
                    .onFailure { state.showToast(it.message ?: "安装失败") }
            }
        }
    }

    Column(Modifier.fillMaxSize().background(Color.Transparent)) {
        // 上游插件页只有标题与返回；安装入口在下面「安装插件」三段（从文件 / 从网址 / 插件源）。
        DetailTopBar("插件", onBack = onBack)
        LazyColumn(
            state = rememberLazyListState(),
            contentPadding = PaddingValues(bottom = 40.dp + LocalChromeClearance.current),
        ) {
            item {
                Text(
                    "插件（.codaplugin）是安装包：plugin.json 声明插件源（平台），index.js 是音乐源脚本。这里只放插件；音源脚本请到「自定义源管理」。",
                    fontSize = 12.sp,
                    color = palette.secondary,
                    lineHeight = 18.sp,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
                )
            }

            if (updates.isNotEmpty()) {
                item { SectionLabel("可更新") }
                items(updates.values.toList(), key = { "u-${it.id}" }) { entry ->
                    val currentVersion = installed.firstOrNull { it.manifest.id == entry.id }?.manifest?.version
                    PluginUpdateRow(
                        name = entry.name,
                        fromVersion = currentVersion ?: "?",
                        toVersion = entry.version,
                        busy = updatingId == entry.id,
                        onUpdate = {
                            updatingId = entry.id
                            state.container.scope.launch {
                                state.container.plugins.installFromUrl(entry.url, entry.sha256)
                                    .onSuccess {
                                        state.showToast("已更新「${it.name}」${entry.version}")
                                        state.container.pluginIndexes.refreshUpdates(state.container.plugins.installed.value)
                                    }
                                    .onFailure { state.showToast(it.message ?: "更新失败") }
                                updatingId = null
                            }
                        },
                    )
                }
            }

            item { SectionLabel("已安装") }
            if (installed.isEmpty()) {
                item {
                    Column(
                        Modifier.fillMaxWidth().padding(vertical = 36.dp, horizontal = 30.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Icon(
                            Sf.cube,
                            null,
                            tint = palette.tertiary,
                            modifier = Modifier.size(34.dp),
                        )
                        Spacer(Modifier.height(12.dp))
                        Text("还没有安装插件", fontSize = 15.sp, color = palette.text)
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "装一个 .codaplugin，它声明的插件源就会出现在首页顶部。",
                            fontSize = 12.sp,
                            color = palette.tertiary,
                        )
                    }
                }
            }
            items(installed, key = { it.manifest.id }) { plugin ->
                PluginRow(
                    name = plugin.manifest.name,
                    version = plugin.manifest.version,
                    subtitle = buildString {
                        append(plugin.manifest.sources.joinToString("、") { it.name })
                        val enabled = plugin.manifest.sources.count {
                            (plugin.states[it.id] ?: SourceState.ENABLED) != SourceState.DISABLED
                        }
                        append(" · ")
                        append(if (enabled > 0) "启用" else "已停用")
                    },
                    // 只显示本次运行的真实错误（内存态）：启动成功即消失，不会把旧超时一直挂着。
                    error = state.container.plugins.runtime(plugin.manifest.id)?.lastError,
                    healthy = plugin.states.values.any { it != SourceState.DISABLED },
                ) { state.push(Screen.PluginDetail(plugin.manifest.id)) }
            }

            item { SectionLabel("安装插件") }
            item {
                PluginActionRow(Sf.folder_open, "从文件安装…") { picker.launch(arrayOf("*/*")) }
            }
            item {
                PluginActionRow(Sf.link, "从网址安装…") { urlDialog = true }
            }
            item {
                PluginActionRow(Sf.archivebox, "插件源") { state.push(Screen.PluginIndexes) }
            }
        }
    }

    if (urlDialog) {
        UrlInstallDialog(
            onDismiss = { urlDialog = false },
            onInstall = { url, sha ->
                state.container.scope.launch {
                    state.container.plugins.installFromUrl(url, sha)
                        .onSuccess { state.showToast("已安装「${it.name}」") }
                        .onFailure { state.showToast(it.message ?: "安装失败") }
                }
                urlDialog = false
            },
        )
    }
}

@Composable
private fun AddSourceCard(
    icon: SfSymbol,
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val palette = Coda.colors
    Column(
        modifier
            .clip(RoundedCornerShape(Theme.Radius.panel))
            .plainCard(corner = Theme.Radius.panel)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 16.dp),
    ) {
        Box(
            Modifier.size(38.dp).glassContainer(corner = Theme.Glass.control, fill = palette.accentSoft, strength = Theme.Glass.STRENGTH_THIN, elevation = 0.dp),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, null, tint = palette.accent, modifier = Modifier.size(20.dp))
        }
        Spacer(Modifier.height(10.dp))
        Text(title, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = palette.text)
        Spacer(Modifier.height(3.dp))
        Text(subtitle, fontSize = 11.sp, color = palette.tertiary, lineHeight = 15.sp)
    }
}

@Composable
private fun PluginRow(
    name: String,
    version: String,
    subtitle: String,
    error: String?,
    healthy: Boolean,
    onClick: () -> Unit,
) {
    val palette = Coda.colors
    Row(
        Modifier
            .padding(horizontal = 16.dp, vertical = 3.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .plainCard(corner = Theme.Radius.large)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(7.dp)
                .clip(CircleShape)
                .background(if (error != null) palette.accent else if (healthy) Color(0xFF34C759) else palette.tertiary),
        )
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    name,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium,
                    color = palette.text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.width(6.dp))
                Text(version, fontSize = 11.sp, color = palette.tertiary)
            }
            Text(
                subtitle,
                fontSize = 12.sp,
                color = palette.secondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            error?.let {
                Text(it, fontSize = 11.sp, color = palette.accent, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        Icon(Sf.chevron_right, null, tint = palette.tertiary.copy(alpha = 0.5f), modifier = Modifier.size(16.dp))
    }
}

@Composable
private fun PluginActionRow(icon: SfSymbol, title: String, onClick: () -> Unit) {
    val palette = Coda.colors
    Row(
        Modifier
            .padding(horizontal = 16.dp, vertical = 3.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .plainCard(corner = Theme.Radius.large)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = palette.accent, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(12.dp))
        Text(title, fontSize = 15.sp, color = palette.accent, modifier = Modifier.weight(1f))
    }
}

@Composable
private fun UrlInstallDialog(onDismiss: () -> Unit, onInstall: (String, String?) -> Unit) {
    val palette = Coda.colors
    var url by remember { mutableStateOf("") }
    var sha by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("从链接安装") },
        text = {
            Column {
                FieldBox(url, "https://…/plugin.codaplugin", palette.text) { url = it }
                Spacer(Modifier.height(10.dp))
                FieldBox(sha, "SHA-256（可选）", palette.text) { sha = it }
            }
        },
        confirmButton = {
            TextButton(onClick = { if (url.isNotBlank()) onInstall(url.trim(), sha.trim().takeIf { s -> s.isNotBlank() }) }) {
                Text("安装")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
        containerColor = glassContainerColor(),
    )
}

@Composable
private fun FieldBox(value: String, placeholder: String, textColor: Color, onChange: (String) -> Unit) {
    val palette = Coda.colors
    Box(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(Color.Transparent)
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        if (value.isEmpty()) Text(placeholder, fontSize = 13.sp, color = palette.tertiary)
        BasicTextField(
            value = value,
            onValueChange = onChange,
            singleLine = true,
            textStyle = TextStyle(color = textColor, fontSize = 13.sp),
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
fun PluginDetailScreen(state: CodaState, pluginId: String, onBack: () -> Unit) {
    val palette = Coda.colors
    val installed by state.container.plugins.installed.collectAsState()
    val plugin = installed.firstOrNull { it.manifest.id == pluginId }
    val runtime = state.container.plugins.runtime(pluginId)
    val logsFlow = remember(runtime) {
        runtime?.logs ?: kotlinx.coroutines.flow.MutableStateFlow<List<String>>(emptyList())
    }
    val logs by logsFlow.collectAsState()
    var confirmUninstall by remember { mutableStateOf(false) }

    if (plugin == null) {
        Column(Modifier.fillMaxSize().background(Color.Transparent)) {
            DetailTopBar("插件", onBack = onBack)
            Text("插件不存在或已卸载", color = palette.secondary, modifier = Modifier.padding(20.dp))
        }
        return
    }

    LazyColumn(
        Modifier.fillMaxSize().background(Color.Transparent),
        contentPadding = PaddingValues(bottom = 40.dp + LocalChromeClearance.current),
    ) {
        item { DetailTopBar(plugin.manifest.name, onBack = onBack) }
        item {
            Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp)) {
                Text(
                    "v${plugin.manifest.version}" + (plugin.manifest.author?.let { " · $it" } ?: ""),
                    fontSize = 12.sp,
                    color = palette.tertiary,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    "音乐源脚本：${plugin.manifest.main}",
                    fontSize = 11.sp,
                    color = palette.tertiary,
                )
                plugin.manifest.description?.let {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        it,
                        fontSize = 13.sp,
                        color = palette.secondary,
                        lineHeight = 19.sp,
                        maxLines = 6,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                plugin.lastError?.let {
                    Spacer(Modifier.height(8.dp))
                    Text("运行错误：$it", fontSize = 12.sp, color = palette.accent)
                }
            }
        }
        item { SectionLabel("插件源（plugin.json 声明）") }
        items(plugin.manifest.sources, key = { it.id }) { source ->
            val currentState = plugin.states[source.id] ?: SourceState.DISABLED
            val caps = runtime?.capabilitiesOf(source.id)
            Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(source.name, fontSize = 15.sp, color = palette.text, modifier = Modifier.weight(1f))
                    Text(source.id, fontSize = 11.sp, color = palette.tertiary)
                }
                Spacer(Modifier.height(6.dp))
                if (caps != null) {
                    val keys = caps.keys().asSequence().toList()
                    Text(
                        keys.joinToString("  ") { key ->
                            val members = caps.optJSONObject(key)?.optJSONArray("members")?.length() ?: 0
                            "${key.substringBefore('@')}($members)"
                        },
                        fontSize = 10.sp,
                        color = palette.tertiary,
                        lineHeight = 14.sp,
                    )
                    Spacer(Modifier.height(8.dp))
                }
                Row {
                    SourceState.entries.forEach { candidate ->
                        val selected = candidate == currentState
                        Box(
                            Modifier
                                .padding(end = 8.dp)
                                .glassContainer(
                                    corner = Theme.Glass.pill,
                                    fill = if (selected) palette.accentSoft else null,
                                    strength = Theme.Glass.STRENGTH_THIN,
                                    elevation = 0.dp,
                                )
                                .clickable { state.container.plugins.setState(pluginId, source.id, candidate) }
                                .padding(horizontal = 12.dp, vertical = 5.dp),
                        ) {
                            Text(
                                when (candidate) {
                                    SourceState.ENABLED -> "启用"
                                    SourceState.MATCH_ONLY -> "仅歌词匹配"
                                    SourceState.DISABLED -> "关闭"
                                },
                                fontSize = 11.sp,
                                color = if (selected) palette.accent else palette.secondary,
                            )
                        }
                    }
                }
            }
        }
        item { SectionLabel("操作") }
        item {
            SettingsRow(SettingsRowSpec(Sf.arrow_clockwise, "重启插件", null) {
                state.container.scope.launch {
                    state.container.plugins.restart(pluginId)
                    state.showToast("已重启")
                }
            })
        }
        item {
            SettingsRow(SettingsRowSpec(Sf.trash, "卸载插件", null, danger = true) {
                confirmUninstall = true
            })
        }
        if (plugin.manifest.hosts.isNotEmpty()) {
            item { SectionLabel("网络权限") }
            item {
                Text(
                    plugin.manifest.hosts.joinToString("\n"),
                    fontSize = 11.sp,
                    color = palette.tertiary,
                    lineHeight = 16.sp,
                    modifier = Modifier.padding(horizontal = 20.dp),
                )
            }
        }
        item { SectionLabel("日志") }
        item {
            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .plainCard(corner = Theme.Radius.large)
                    .padding(12.dp)
                    .heightIn(min = 60.dp, max = 220.dp),
            ) {
                if (logs.isEmpty()) {
                    Text("暂无日志", fontSize = 11.sp, color = palette.tertiary)
                } else {
                    LazyColumn {
                        items(logs.takeLast(80)) { line ->
                            Text(line, fontSize = 10.sp, color = palette.secondary, lineHeight = 14.sp)
                        }
                    }
                }
            }
        }
    }

    if (confirmUninstall) {
        AlertDialog(
            onDismissRequest = { confirmUninstall = false },
            title = { Text("卸载「${plugin.manifest.name}」？") },
            text = { Text("插件数据、密钥与缓存会被一并删除。", fontSize = 13.sp) },
            confirmButton = {
                TextButton(onClick = {
                    confirmUninstall = false
                    state.container.scope.launch {
                        state.container.plugins.uninstall(pluginId)
                        state.showToast("已卸载")
                        onBack()
                    }
                }) { Text("卸载", color = palette.accent) }
            },
            dismissButton = { TextButton(onClick = { confirmUninstall = false }) { Text("取消") } },
            containerColor = glassContainerColor(),
        )
    }
}

// ------------------------------------------------------------------------ about

@Composable
fun AboutScreen(state: CodaState, onBack: () -> Unit) {
    val palette = Coda.colors
    LazyColumn(
        Modifier.fillMaxSize().background(Color.Transparent),
        contentPadding = PaddingValues(bottom = 40.dp + LocalChromeClearance.current),
    ) {
        item { DetailTopBar("关于", onBack = onBack) }
        item {
            Column(
                Modifier.fillMaxWidth().padding(vertical = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(
                    Modifier
                        .size(76.dp)
                        .glassContainer(
                            corner = Theme.Glass.card,
                            fill = palette.accent,
                            strength = Theme.Glass.STRENGTH_THIN,
                            elevation = 8.dp,
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Sf.headphones, null, tint = Color.White, modifier = Modifier.size(40.dp))
                }
                Spacer(Modifier.height(12.dp))
                Text("Coda", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = palette.text)
                Text("Android 版 1.0.0", fontSize = 12.sp, color = palette.tertiary)
            }
        }
        item {
            Text(
                "好的音乐，没有「围墙」。Coda 本身不提供任何音源，它是一台插件宿主：装上什么插件，就听什么平台。",
                fontSize = 13.sp,
                color = palette.secondary,
                lineHeight = 20.sp,
                modifier = Modifier.padding(horizontal = 22.dp),
            )
        }
        item { Spacer(Modifier.height(16.dp)) }
        item {
            Text(
                "这是社区对 Wow-CaiCai/Coda（SwiftUI，macOS / iOS / iPadOS）的 Android 移植，界面与交互按原版复刻，以 AGPL-3.0 协议发布。原版用 AVAudioEngine + CoreML 实现的 AutoMix、iCloud 同步、加密音频解密在 Android 上未实现或做了降级，详见项目说明。",
                fontSize = 12.sp,
                color = palette.tertiary,
                lineHeight = 18.sp,
                modifier = Modifier.padding(horizontal = 22.dp),
            )
        }
        item { Spacer(Modifier.height(20.dp)) }
        item { SettingsRow(SettingsRowSpec(Sf.archivebox, "存储与下载", null) { state.push(Screen.Storage) }) }
    }
}

@Composable
fun StorageScreen(state: CodaState, onBack: () -> Unit) {
    val palette = Coda.colors
    val library = state.container.library
    val downloads by library.downloads.collectAsState()
    var cacheSize by remember { mutableStateOf(0L) }
    var downloadsSize by remember { mutableStateOf(0L) }

    androidx.compose.runtime.LaunchedEffect(Unit) {
        cacheSize = state.container.downloads.cacheSize()
        downloadsSize = library.downloads.value.values.sumOf { it.size }
    }

    Column(Modifier.fillMaxSize().background(Color.Transparent)) {
        DetailTopBar("存储与下载", onBack = onBack)
        LazyColumn(contentPadding = PaddingValues(bottom = 40.dp + LocalChromeClearance.current)) {
            item { SectionLabel("下载") }
            item {
                Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp)) {
                    Text("${downloads.size} 首", fontSize = 14.sp, color = palette.text, modifier = Modifier.weight(1f))
                    Text(formatBytes(downloadsSize), fontSize = 13.sp, color = palette.tertiary)
                }
            }
            item {
                SettingsRow(SettingsRowSpec(Sf.arrow_down_circle, "查看下载", null) { state.push(Screen.Downloads) })
            }
            item {
                SettingsRow(SettingsRowSpec(Sf.trash, "清空下载", null, danger = true) {
                    library.downloads.value.values.forEach { state.container.downloads.remove(it.song) }
                    downloadsSize = 0
                    state.showToast("下载已清空")
                })
            }
            item { SectionLabel("缓存") }
            item {
                Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp)) {
                    Text("音频与封面缓存", fontSize = 14.sp, color = palette.text, modifier = Modifier.weight(1f))
                    Text(formatBytes(cacheSize), fontSize = 13.sp, color = palette.tertiary)
                }
            }
            item {
                SettingsRow(SettingsRowSpec(Sf.trash, "清理缓存", null, danger = true) {
                    state.container.downloads.clearCache()
                    cacheSize = 0
                    state.showToast("缓存已清理")
                })
            }
            item { SectionLabel("本地文件") }
            item {
                Text(
                    "音频：${File(state.container.context.filesDir, "downloads").absolutePath}",
                    fontSize = 11.sp,
                    color = palette.tertiary,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp),
                )
            }
        }
    }
}


