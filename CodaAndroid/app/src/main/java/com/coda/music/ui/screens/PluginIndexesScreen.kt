package com.coda.music.ui.screens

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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.coda.music.plugin.PluginIndex
import com.coda.music.plugin.PluginIndexEntry
import com.coda.music.plugin.PluginIndexRepository
import com.coda.music.ui.CodaState
import com.coda.music.ui.icons.Icon
import com.coda.music.ui.icons.Sf
import com.coda.music.ui.theme.Coda
import com.coda.music.ui.theme.Theme
import kotlinx.coroutines.launch
import com.coda.music.ui.components.plainCard
import com.coda.music.ui.components.glassContainerColor

/**
 * 上游 `PluginIndexesView`（PluginsView.swift 660–751）：
 * 空态「尚未添加插件源」；每个源一个 Section（头部名称 + 移除，行内「名称 版本」+ 描述 + 安装/更新/已安装，
 * 底部是源地址）；最下面一行「添加插件源…」（plus），输入 https JSON 地址。
 */
@Composable
fun PluginIndexesScreen(state: CodaState, onBack: () -> Unit) {
    val palette = Coda.colors
    val repository = state.container.pluginIndexes
    val indexes by repository.indexes.collectAsState()
    val installed by state.container.plugins.installed.collectAsState()
    var addDialog by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var installing by remember { mutableStateOf<String?>(null) }

    Column(Modifier.fillMaxSize().background(Color.Transparent)) {
        DetailTopBar(
            "插件源",
            onBack = onBack,
            trailing = {
                Box(
                    Modifier.size(40.dp).clip(RoundedCornerShape(50)).clickable(enabled = !busy) {
                        busy = true
                        state.container.scope.launch {
                            val count = repository.refreshAll()
                            busy = false
                            state.showToast(if (count > 0) "已刷新 $count 个插件源" else "刷新失败，沿用本地缓存")
                        }
                    },
                    contentAlignment = Alignment.Center,
                ) {
                    if (busy) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            color = palette.secondary,
                            strokeWidth = 2.dp,
                        )
                    } else {
                        Icon(Sf.arrow_clockwise, "刷新", tint = palette.text, modifier = Modifier.size(18.dp))
                    }
                }
            },
        )

        LazyColumn(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 40.dp)) {
            if (indexes.isEmpty()) {
                item {
                    Column(
                        Modifier.fillMaxWidth().padding(vertical = 60.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(Sf.cube, null, tint = palette.tertiary, modifier = Modifier.size(34.dp))
                        Text("尚未添加插件源", fontSize = 15.sp, color = palette.text)
                        Text(
                            "插件源是一个 https 地址上的 JSON 列表，用它可以浏览并安装插件。",
                            fontSize = 12.sp,
                            color = palette.tertiary,
                        )
                    }
                }
            }

            indexes.forEach { index ->
                item(key = "h-${index.url}") { IndexHeader(index) { repository.removeIndex(index.url) } }
                items(index.entries) { entry ->
                    val current = installed.firstOrNull { it.manifest.id == entry.id }
                    val installedVersion = current?.manifest?.version
                    val action = when {
                        installedVersion == null -> "安装"
                        PluginIndexRepository.compareVersions(entry.version, installedVersion) > 0 -> "更新"
                        else -> "已安装"
                    }
                    IndexEntryRow(
                        entry = entry,
                        installedVersion = installedVersion,
                        action = action,
                        busy = installing == entry.id,
                    ) {
                        if (action == "已安装") return@IndexEntryRow
                        installing = entry.id
                        state.container.scope.launch {
                            state.container.plugins.installFromUrl(entry.url, entry.sha256)
                                .onSuccess {
                                    state.showToast("已安装「${it.name}」${entry.version}")
                                    repository.refreshUpdates(state.container.plugins.installed.value)
                                }
                                .onFailure { state.showToast(it.message ?: "安装失败") }
                            installing = null
                        }
                    }
                }
                item(key = "f-${index.url}") {
                    Text(
                        index.url,
                        fontSize = 11.sp,
                        color = palette.tertiary,
                        modifier = Modifier.padding(start = 6.dp, top = 2.dp, bottom = 14.dp),
                    )
                }
            }

            item {
                AddIndexRow {
                    addDialog = true
                }
            }
        }
    }

    if (addDialog) {
        AddIndexDialog(
            onDismiss = { addDialog = false },
            onAdd = { address, onError ->
                state.container.scope.launch {
                    repository.addIndex(address)
                        .onSuccess {
                            addDialog = false
                            state.showToast("已添加「${it.name}」")
                        }
                        .onFailure { onError(it.message ?: "无法添加插件源") }
                }
            },
        )
    }
}

@Composable
private fun IndexHeader(index: PluginIndex, onRemove: () -> Unit) {
    val palette = Coda.colors
    Row(
        Modifier.fillMaxWidth().padding(top = 16.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            index.name,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            color = palette.secondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Text(
            "移除",
            fontSize = 13.sp,
            color = palette.accent,
            modifier = Modifier
                .clip(RoundedCornerShape(8.dp))
                .clickable(onClick = onRemove)
                .padding(horizontal = 8.dp, vertical = 4.dp),
        )
    }
}

@Composable
private fun IndexEntryRow(
    entry: PluginIndexEntry,
    installedVersion: String?,
    action: String,
    busy: Boolean,
    onAction: () -> Unit,
) {
    val palette = Coda.colors
    Row(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp)
            .clip(RoundedCornerShape(14.dp))
            .plainCard(corner = Theme.Radius.large)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(entry.name, fontSize = 15.sp, color = palette.text)
                Spacer(Modifier.width(8.dp))
                Text(entry.version, fontSize = 12.sp, color = palette.tertiary)
            }
            entry.description?.takeIf { it.isNotBlank() }?.let {
                Text(it, fontSize = 11.sp, color = palette.tertiary, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            if (installedVersion != null && action == "更新") {
                Text("已安装 $installedVersion", fontSize = 11.sp, color = palette.tertiary)
            }
        }
        if (busy) {
            CircularProgressIndicator(
                modifier = Modifier.size(16.dp),
                color = palette.secondary,
                strokeWidth = 2.dp,
            )
        } else {
            Text(
                action,
                fontSize = 13.sp,
                fontWeight = if (action == "已安装") FontWeight.Normal else FontWeight.SemiBold,
                color = if (action == "已安装") palette.tertiary else palette.accent,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(onClick = onAction)
                    .padding(horizontal = 10.dp, vertical = 6.dp),
            )
        }
    }
}

@Composable
private fun AddIndexRow(onClick: () -> Unit) {
    val palette = Coda.colors
    Row(
        Modifier
            .fillMaxWidth()
            .padding(top = 6.dp)
            .clip(RoundedCornerShape(14.dp))
            .plainCard(corner = Theme.Radius.large)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Sf.plus, null, tint = palette.accent, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(10.dp))
        Text("添加插件源…", fontSize = 15.sp, color = palette.accent)
    }
}

@Composable
private fun AddIndexDialog(onDismiss: () -> Unit, onAdd: (String, (String) -> Unit) -> Unit) {
    val palette = Coda.colors
    var address by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("添加插件源") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color.Transparent)
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                ) {
                    if (address.isEmpty()) {
                        Text("https://…/index.json", fontSize = 13.sp, color = palette.tertiary)
                    }
                    BasicTextField(
                        value = address,
                        onValueChange = {
                            address = it
                            error = null
                        },
                        singleLine = true,
                        textStyle = TextStyle(color = palette.text, fontSize = 13.sp),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                error?.let { Text(it, fontSize = 12.sp, color = palette.accent) }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                if (address.isNotBlank()) onAdd(address.trim()) { error = it }
            }) { Text("添加") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
        containerColor = glassContainerColor(),
    )
}
