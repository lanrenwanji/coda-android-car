package com.coda.music.ui.screens
import com.coda.music.ui.components.LocalChromeClearance
import com.coda.music.ui.icons.SfSymbol
import com.coda.music.ui.icons.Sf
import com.coda.music.ui.icons.Icon

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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
import com.coda.music.lx.LxSource
import com.coda.music.lx.LxSourceManager
import com.coda.music.ui.CodaState
import com.coda.music.ui.theme.Coda
import com.coda.music.ui.theme.Theme
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import com.coda.music.ui.components.plainCard
import com.coda.music.ui.components.glassContainerColor

/**
 * 设置 → 自定义源管理。
 *
 * 这一页管的是「音乐源」（LX Music 格式的音源脚本，.js），和「插件」是两套东西：
 * 插件用 plugin.json 声明插件源（平台），自定义音源脚本则在加载时自己声明
 * 支持哪些平台、每个平台最高能到什么音质，播放拿不到地址时用它们换源。
 */
@Composable
fun CustomSourcesScreen(state: CodaState, onBack: () -> Unit) {
    val palette = Coda.colors
    val manager = state.container.customSources
    val sources by manager.store.sources.collectAsState()
    val statuses by manager.statuses.collectAsState()
    val latencies by manager.latencies.collectAsState()

    var showLinkPrompt by remember { mutableStateOf(false) }
    var link by remember { mutableStateOf("") }
    var importError by remember { mutableStateOf<String?>(null) }
    var menuFor by remember { mutableStateOf<LxSource?>(null) }
    var pendingDelete by remember { mutableStateOf<LxSource?>(null) }
    var importing by remember { mutableStateOf(false) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) {
            importing = false
            return@rememberLauncherForActivityResult
        }
        importing = true
        state.container.scope.launch {
            val result = runCatching {
                val text = state.container.context.contentResolver.openInputStream(uri)?.use { input ->
                    input.readBytes().toString(Charsets.UTF_8)
                } ?: throw IllegalStateException("读取文件失败")
                val name = uri.lastPathSegment?.substringAfterLast('/') ?: "source.js"
                manager.importScript(text, name)
            }
            importing = false
            result.onSuccess { state.showToast("已导入「${it.name}」") }
                .onFailure { importError = it.message ?: "导入失败" }
        }
    }

    Column(Modifier.fillMaxSize().background(Color.Transparent)) {
        DetailTopBar("自定义源管理", onBack = onBack) {
            Box(
                Modifier.size(40.dp).clip(CircleShape).clickable {
                    link = ""
                    showLinkPrompt = true
                },
                contentAlignment = Alignment.Center,
            ) {
                Icon(Sf.plus, "在线导入", tint = palette.text, modifier = Modifier.size(22.dp))
            }
        }

        LazyColumn(contentPadding = PaddingValues(bottom = 40.dp + LocalChromeClearance.current)) {
            item {
                Text(
                    "音源脚本（.js）由你导入，不随 App 提供。脚本加载后会声明自己支持哪些平台与最高音质；播放拿不到地址时，会按这里的顺序换源。",
                    fontSize = 12.sp,
                    color = palette.secondary,
                    lineHeight = 18.sp,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp),
                )
            }

            if (sources.isEmpty()) {
                item {
                    Column(
                        Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 36.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Icon(
                            Sf.waveform,
                            null,
                            tint = palette.tertiary,
                            modifier = Modifier.size(34.dp),
                        )
                        Spacer(Modifier.height(12.dp))
                        Text("还没有导入音乐源", fontSize = 15.sp, color = palette.text)
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "点下面的「本地导入」选一个音源脚本，或「在线导入」填下载地址。",
                            fontSize = 12.sp,
                            color = palette.tertiary,
                        )
                    }
                }
            }

            items(sources, key = { it.id }) { source ->
                SourceRow(
                    source = source,
                    status = statuses[source.id] ?: LxSourceManager.Status.Idle,
                    latency = latencies[source.id],
                    onToggle = { manager.setEnabled(source.id, it) },
                    onClick = { menuFor = source },
                )
            }

            if (sources.isNotEmpty()) {
                item {
                    ActionRow(
                        icon = Sf.speedometer,
                        title = if (latencies.values.any { it.measuring }) "正在检测延迟…" else "检测延迟",
                        enabled = latencies.values.none { it.measuring },
                    ) { manager.measureLatencies() }
                }
            }
            item {
                ActionRow(
                    icon = Sf.doc_text,
                    title = if (importing) "正在导入音源…" else "本地导入",
                    enabled = !importing,
                ) { picker.launch(arrayOf("*/*")) }
            }
            item {
                ActionRow(icon = Sf.link, title = "在线导入", enabled = !importing) {
                    link = ""
                    showLinkPrompt = true
                }
            }
        }
    }

    if (showLinkPrompt) {
        AlertDialog(
            onDismissRequest = { showLinkPrompt = false },
            title = { Text("在线导入") },
            text = {
                Column {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color.Transparent)
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                    ) {
                        if (link.isEmpty()) {
                            Text("https://", color = palette.tertiary, fontSize = 14.sp)
                        }
                        BasicTextField(
                            value = link,
                            onValueChange = { link = it },
                            singleLine = true,
                            textStyle = androidx.compose.ui.text.TextStyle(
                                fontSize = 14.sp,
                                color = palette.text,
                            ),
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "支持 http / https 直链，下载后按脚本头部注释识别名称与版本。",
                        fontSize = 11.sp,
                        color = palette.tertiary,
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    showLinkPrompt = false
                    importing = true
                    state.container.scope.launch {
                        val result = runCatching { manager.importOnline(link) }
                        importing = false
                        result.onSuccess { state.showToast("已导入「${it.name}」") }
                            .onFailure { importError = it.message ?: "导入失败" }
                    }
                }) { Text("导入") }
            },
            dismissButton = { TextButton(onClick = { showLinkPrompt = false }) { Text("取消") } },
            containerColor = glassContainerColor(),
        )
    }

    importError?.let { message ->
        AlertDialog(
            onDismissRequest = { importError = null },
            title = { Text("导入失败") },
            text = { Text(message, fontSize = 13.sp) },
            confirmButton = { TextButton(onClick = { importError = null }) { Text("好") } },
            containerColor = glassContainerColor(),
        )
    }

    menuFor?.let { source ->
        AlertDialog(
            onDismissRequest = { menuFor = null },
            title = { Text(source.name, fontSize = 16.sp) },
            text = {
                Column {
                    MenuLine("重新加载") {
                        menuFor = null
                        manager.reload(source.id)
                    }
                    MenuLine("检测延迟") {
                        menuFor = null
                        manager.measureLatency(source.id)
                    }
                    if (source.sourceURL != null) {
                        MenuLine("重新下载") {
                            menuFor = null
                            importing = true
                            state.container.scope.launch {
                                val result = runCatching { manager.importOnline(source.sourceURL) }
                                importing = false
                                result.onFailure { importError = it.message ?: "下载失败" }
                            }
                        }
                    }
                    MenuLine("删除", danger = true) {
                        menuFor = null
                        pendingDelete = source
                    }
                }
            },
            confirmButton = { TextButton(onClick = { menuFor = null }) { Text("关闭") } },
            containerColor = glassContainerColor(),
        )
    }

    pendingDelete?.let { source ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text("删除音源？") },
            text = { Text("将删除「${source.name}」，之后需要重新导入才能使用。", fontSize = 13.sp) },
            confirmButton = {
                TextButton(onClick = {
                    manager.remove(source.id)
                    pendingDelete = null
                }) { Text("删除", color = palette.accent) }
            },
            dismissButton = { TextButton(onClick = { pendingDelete = null }) { Text("取消") } },
            containerColor = glassContainerColor(),
        )
    }
}

@Composable
private fun SourceRow(
    source: LxSource,
    status: LxSourceManager.Status,
    latency: LxSourceManager.Latency?,
    onToggle: (Boolean) -> Unit,
    onClick: () -> Unit,
) {
    val palette = Coda.colors
    val dotColor = when {
        !source.isEnabled -> palette.tertiary
        status is LxSourceManager.Status.Ready -> Color(0xFF34C759)
        status is LxSourceManager.Status.Failed -> palette.accent
        else -> palette.tertiary
    }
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
        Box(Modifier.size(7.dp).clip(CircleShape).background(dotColor))
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    source.name,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium,
                    color = palette.text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                latency?.let { value ->
                    Spacer(Modifier.width(8.dp))
                    when {
                        value.measuring -> CircularProgressIndicator(
                            color = palette.tertiary,
                            strokeWidth = 1.5.dp,
                            modifier = Modifier.size(11.dp),
                        )
                        value.milliseconds != null -> Text(
                            "${value.milliseconds} ms",
                            fontSize = 11.sp,
                            color = latencyColor(value.milliseconds),
                        )
                        else -> Text("检测失败", fontSize = 11.sp, color = palette.accent)
                    }
                }
            }
            detailLine(source)?.let {
                Text(it, fontSize = 11.sp, color = palette.tertiary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            val summary = LxSource.capabilitySummary(source.capabilities)
            if (summary != null) {
                Text(
                    summary,
                    fontSize = 11.sp,
                    color = palette.secondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (status is LxSourceManager.Status.Failed) {
                Text(
                    status.message,
                    fontSize = 11.sp,
                    color = palette.accent,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Spacer(Modifier.width(10.dp))
        Switch(
            checked = source.isEnabled,
            onCheckedChange = onToggle,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.White,
                checkedTrackColor = palette.accent,
                uncheckedThumbColor = Color.White,
                uncheckedTrackColor = palette.tertiary.copy(alpha = 0.4f),
            ),
        )
    }
}

/** 「v1.1.2 · 作者 · 导入于 11-19」，版本已带 v 就不再补。 */
private fun detailLine(source: LxSource): String? {
    val parts = mutableListOf<String>()
    source.versionText.takeIf { it.isNotBlank() }?.let { parts += it }
    source.author.takeIf { it.isNotBlank() }?.let { parts += it }
    if (source.importedAt > 0) {
        val text = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).format(Date(source.importedAt))
        parts += "导入于 $text"
    }
    return parts.takeIf { it.isNotEmpty() }?.joinToString(" · ")
}

private fun latencyColor(milliseconds: Int): Color = when {
    milliseconds < 1000 -> Color(0xFF34C759)
    milliseconds < 3000 -> Color(0xFFFF9F0A)
    else -> Color(0xFFFF3B30)
}

@Composable
private fun ActionRow(
    icon: SfSymbol,
    title: String,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val palette = Coda.colors
    Row(
        Modifier
            .padding(horizontal = 16.dp, vertical = 3.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .plainCard(corner = Theme.Radius.large)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = palette.accent, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(12.dp))
        Text(title, fontSize = 15.sp, color = palette.accent)
    }
}

@Composable
private fun MenuLine(title: String, danger: Boolean = false, onClick: () -> Unit) {
    val palette = Coda.colors
    Text(
        title,
        fontSize = 15.sp,
        color = if (danger) palette.accent else palette.text,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp, horizontal = 4.dp),
    )
}
