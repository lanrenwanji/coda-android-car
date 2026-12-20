package com.coda.music.plugin

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** 插件 `coda.files.pick` 的桥：后台插件线程发起，Compose 层拉起系统文件选择器。 */
data class FilePickRequest(
    val id: Long,
    val types: List<String>,
    val result: CompletableDeferred<Uri?>,
)

object FilePickBus {
    private val _pending = MutableStateFlow<FilePickRequest?>(null)
    val pending: StateFlow<FilePickRequest?> = _pending
    private var counter = 0L

    fun request(types: List<String>): FilePickRequest {
        val request = FilePickRequest(++counter, types, CompletableDeferred())
        _pending.value = request
        return request
    }

    fun complete(uri: Uri?) {
        val request = _pending.value ?: return
        _pending.value = null
        if (!request.result.isCompleted) request.result.complete(uri)
    }
}

@Composable
fun PluginFilePickerHost() {
    val pending by FilePickBus.pending.collectAsState()
    val request = pending ?: return
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        FilePickBus.complete(uri)
    }
    LaunchedEffect(request.id) {
        launcher.launch(arrayOf("*/*"))
    }
}