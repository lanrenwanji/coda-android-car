package com.coda.music.plugin

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap

/**
 * Owns plugin installation state and the live runtimes. Sources are rebuilt
 * whenever a plugin is installed, enabled, disabled or reports new capabilities.
 */
class PluginManager(
    private val context: Context,
    val store: PluginStore,
    private val scope: CoroutineScope,
) {
    private val runtimes = ConcurrentHashMap<String, PluginRuntime>()

    private val _sources = MutableStateFlow<List<PlatformSource>>(emptyList())
    val sources: StateFlow<List<PlatformSource>> = _sources

    private val _installed = MutableStateFlow<List<InstalledPlugin>>(emptyList())
    val installed: StateFlow<List<InstalledPlugin>> = _installed

    private val prefs = context.getSharedPreferences("coda_app", Context.MODE_PRIVATE)

    val platforms: List<PlatformSource> get() = _sources.value.filter { it.isPlatform }

    val matchSources: List<PlatformSource> get() = _sources.value.filter { it.isAvailable }

    fun source(id: String): PlatformSource? = _sources.value.firstOrNull { it.id == id }

    fun runtime(pluginId: String): PluginRuntime? = runtimes[pluginId]

    suspend fun initialize() {
        if (!prefs.getBoolean(KEY_BOOTSTRAPPED, false)) {
            runCatching { store.installSampleIfNeeded() }
            prefs.edit().putBoolean(KEY_BOOTSTRAPPED, true).apply()
        }
        refresh()
    }

    suspend fun refresh() {
        val installedPlugins = withContext(Dispatchers.IO) { store.listInstalled() }
        _installed.value = installedPlugins
        val active = installedPlugins.filter { plugin ->
            plugin.states.values.any { it != SourceState.DISABLED }
        }
        // 每个插件一个隐藏 WebView：一次性全开会把模拟器/低配车机拖到超时，
        // 限两个并发，慢一点但每个都能起来。
        val permits = Semaphore(1)
        supervisorScope {
            active.map { plugin ->
                async(Dispatchers.IO) {
                    permits.withPermit {
                        val runtime = runtimes.getOrPut(plugin.manifest.id) {
                            PluginRuntime(context, plugin.manifest, store, scope)
                        }
                        if (!runtime.started) {
                            // 成功启动要把上次的超时/报错清掉，否则插件页一直挂着旧错误。
                            val failure = runtime.start().exceptionOrNull()
                            store.noteError(plugin.manifest.id, failure?.message)
                        }
                    }
                }
            }.awaitAll()
        }
        val refreshed = withContext(Dispatchers.IO) { store.listInstalled() }
        _installed.value = refreshed
        _sources.value = refreshed.flatMap { plugin ->
            plugin.manifest.sources.mapNotNull { source ->
                val state = plugin.states[source.id] ?: SourceState.DISABLED
                if (state == SourceState.DISABLED) null
                else PlatformSource(plugin, source, state) { id -> runtimes[id] }
            }
        }
    }

    suspend fun installFromUri(uri: android.net.Uri): Result<PluginManifest> = withContext(Dispatchers.IO) {
        runCatching {
            val manifest = store.installFromUri(uri)
            refresh()
            manifest
        }
    }

    suspend fun installFromUrl(url: String, sha256: String? = null): Result<PluginManifest> = withContext(Dispatchers.IO) {
        runCatching {
            val manifest = store.installFromUrl(url, sha256)
            refresh()
            manifest
        }
    }

    fun setState(pluginId: String, sourceId: String, state: SourceState) {
        store.setState(pluginId, sourceId, state)
        scheduleRefresh()
    }

    suspend fun uninstall(pluginId: String) {
        runtimes.remove(pluginId)?.stop()
        withContext(Dispatchers.IO) { store.uninstall(pluginId) }
        refresh()
    }

    suspend fun restart(pluginId: String) {
        runtimes.remove(pluginId)?.stop()
        refresh()
    }

    fun logs(pluginId: String): List<String> = runtimes[pluginId]?.logs?.value.orEmpty()

    fun runtimeError(pluginId: String): String? = runtimes[pluginId]?.lastError

    private fun scheduleRefresh() {
        scope.launch(Dispatchers.IO) { refresh() }
    }

    companion object {
        private const val KEY_BOOTSTRAPPED = "bootstrapped_v1"
    }
}
