package com.coda.music

import android.content.Context
import com.coda.music.data.library.DownloadManager
import com.coda.music.data.library.LibraryStore
import com.coda.music.data.library.LocalMusicScanner
import com.coda.music.data.lyrics.LyricsRepository
import com.coda.music.data.playback.AudioResolver
import com.coda.music.playback.PlayerController
import com.coda.music.plugin.PluginManager
import com.coda.music.plugin.PluginStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class AppContainer(val context: Context) {

    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    val library = LibraryStore(context).apply { load() }
    val searchHistory = com.coda.music.data.library.SearchHistoryStore(context)
    val pluginStore = PluginStore(context)
    val plugins = PluginManager(context, pluginStore, scope)
    val pluginIndexes = com.coda.music.plugin.PluginIndexRepository(context).apply { load() }
    val lxStore = com.coda.music.lx.LxSourceStore(context)
    val customSources = com.coda.music.lx.LxSourceManager(context, lxStore, scope)
    val resolver = AudioResolver(context, plugins, library, customSources)
    val lyrics = LyricsRepository(plugins)
    val player = PlayerController(context, library, resolver, lyrics, scope, plugins)
    val downloads = DownloadManager(context, library, resolver, scope)
    val localMusic = LocalMusicScanner(context)

    suspend fun bootstrap() = withContext(Dispatchers.IO) {
        library.ensureDirectories()
        plugins.initialize()
        // 自定义音源脚本：加载后才知道每条支持哪些平台与音质
        runCatching { customSources.initialize() }
        // 恢复已登录账号的插件会话
        library.accounts.value.values.forEach { account ->
            plugins.source(account.sourceId)?.let { source ->
                runCatching { source.restoreSession(account.credentials) }
            }
        }
        // 插件源的「可更新」判定：拿已安装列表比版本，只留更高的那一份。
        runCatching { pluginIndexes.refreshUpdates(plugins.installed.value) }
    }

    fun warmUp() {
        scope.launch { bootstrap() }
    }
}
