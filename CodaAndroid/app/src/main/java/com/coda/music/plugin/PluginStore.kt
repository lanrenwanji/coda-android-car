package com.coda.music.plugin

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipInputStream

/**
 * Installs plugins from a folder (assets / dev), a `.codaplugin` zip or an https URL.
 * Directory layout: files/plugins/<pluginId>/{plugin.json,index.js,locales/}
 * Enabled states live in SharedPreferences as JSON.
 */
class PluginStore(private val context: Context) {

    private val root: File = File(context.filesDir, "plugins").apply { mkdirs() }
    private val prefs = context.getSharedPreferences("coda_plugins", Context.MODE_PRIVATE)

    fun directoryOf(pluginId: String): File = File(root, pluginId)

    fun listInstalled(): List<InstalledPlugin> {
        val statesJson = JSONObject(prefs.getString(KEY_STATES, "{}") ?: "{}")
        val dirs = root.listFiles()?.filter { it.isDirectory }.orEmpty()
        val result = dirs.mapNotNull { dir ->
            val manifest = readManifest(dir) ?: return@mapNotNull null
            val stateObj = statesJson.optJSONObject(manifest.id)
            val states = manifest.sources.associate { source ->
                // 未显式写入的状态视为启用：刚安装的插件默认就能用（与 iOS 一致）。
                val raw = stateObj?.optString(source.id)?.takeIf { it.isNotBlank() }
                source.id to (raw?.let { SourceState.of(it) } ?: SourceState.ENABLED)
            }
            InstalledPlugin(
                manifest = manifest,
                directory = dir.absolutePath,
                installedAt = stateObj?.optLong("installedAt", 0L) ?: 0L,
                states = states,
                lastError = stateObj?.optString("lastError")?.takeIf { it.isNotBlank() },
            )
        }.sortedBy { it.manifest.name }
        return result
    }

    fun findPlugin(pluginId: String): InstalledPlugin? = listInstalled().firstOrNull { it.manifest.id == pluginId }

    fun readManifest(dir: File): PluginManifest? = try {
        val json = File(dir, "plugin.json")
        if (!json.exists()) null else PluginManifest.parse(JSONObject(json.readText()))
    } catch (t: Throwable) {
        null
    }

    fun setState(pluginId: String, sourceId: String, state: SourceState) {
        val statesJson = JSONObject(prefs.getString(KEY_STATES, "{}") ?: "{}")
        val obj = statesJson.optJSONObject(pluginId) ?: JSONObject()
        obj.put(sourceId, state.raw)
        statesJson.put(pluginId, obj)
        prefs.edit().putString(KEY_STATES, statesJson.toString()).apply()
    }

    fun markInstalled(pluginId: String) {
        val statesJson = JSONObject(prefs.getString(KEY_STATES, "{}") ?: "{}")
        val obj = statesJson.optJSONObject(pluginId) ?: JSONObject()
        obj.put("installedAt", System.currentTimeMillis())
        obj.remove("lastError")
        statesJson.put(pluginId, obj)
        prefs.edit().putString(KEY_STATES, statesJson.toString()).apply()
    }

    fun noteError(pluginId: String, message: String?) {
        val statesJson = JSONObject(prefs.getString(KEY_STATES, "{}") ?: "{}")
        val obj = statesJson.optJSONObject(pluginId) ?: JSONObject()
        if (message == null) obj.remove("lastError") else obj.put("lastError", message)
        statesJson.put(pluginId, obj)
        prefs.edit().putString(KEY_STATES, statesJson.toString()).apply()
    }

    fun uninstall(pluginId: String) {
        directoryOf(pluginId).deleteRecursively()
        val statesJson = JSONObject(prefs.getString(KEY_STATES, "{}") ?: "{}")
        statesJson.remove(pluginId)
        prefs.edit().putString(KEY_STATES, statesJson.toString()).apply()
        pluginPrefs(pluginId).edit().clear().apply()
        prefs.edit().remove("storage_$pluginId").remove("secrets_$pluginId").apply()
    }

    /** Installs the bundled demo plugin (iTunes search, 30s previews) on first run. */
    suspend fun installSampleIfNeeded(): Boolean = withContext(Dispatchers.IO) {
        if (findPlugin(SAMPLE_ID) != null) return@withContext false
        runCatching { installFromAssets("sample/itunes") }.isSuccess
    }

    suspend fun installFromAssets(assetDir: String): PluginManifest = withContext(Dispatchers.IO) {
        val temp = File(root, ".tmp-${System.currentTimeMillis()}").apply { mkdirs() }
        try {
            copyAssetDir(assetDir, temp)
            installFromDirectory(temp)
        } finally {
            temp.deleteRecursively()
        }
    }

    private fun copyAssetDir(assetPath: String, target: File) {
        val children = context.assets.list(assetPath).orEmpty()
        if (children.isEmpty()) {
            target.parentFile?.mkdirs()
            context.assets.open(assetPath).use { input ->
                FileOutputStream(target).use { output -> input.copyTo(output) }
            }
        } else {
            target.mkdirs()
            children.forEach { child -> copyAssetDir("$assetPath/$child", File(target, child)) }
        }
    }

    suspend fun installFromUri(uri: Uri): PluginManifest = withContext(Dispatchers.IO) {
        val temp = File(root, ".tmp-${System.currentTimeMillis()}").apply { mkdirs() }
        try {
            val name = uri.lastPathSegment.orEmpty()
            if (name.endsWith(".json")) {
                context.contentResolver.openInputStream(uri)?.use { input ->
                    val text = input.readBytes().toString(Charsets.UTF_8)
                    installFromManifestJson(JSONObject(text).toString())
                } ?: error("无法读取文件")
            } else {
                unzipTo(context.contentResolver.openInputStream(uri) ?: error("无法读取文件"), temp)
                installFromDirectory(pickPluginRoot(temp))
            }
        } finally {
            temp.deleteRecursively()
        }
    }

    suspend fun installFromUrl(url: String, sha256: String? = null): PluginManifest = withContext(Dispatchers.IO) {
        val okhttp = okhttp3.OkHttpClient.Builder().followRedirects(true).build()
        val request = okhttp3.Request.Builder().url(url).build()
        val response = okhttp.newCall(request).execute()
        if (!response.isSuccessful) error("下载失败：HTTP ${response.code}")
        val bytes = response.use { it.body?.bytes() ?: error("下载失败：响应为空") }
        if (sha256 != null && !sha256.isBlank()) {
            val digest = java.security.MessageDigest.getInstance("SHA-256").digest(bytes)
            val actual = digest.joinToString("") { "%02x".format(it) }
            require(actual.equals(sha256, ignoreCase = true)) { "校验失败：文件与插件源不一致" }
        }
        val temp = File(root, ".tmp-${System.currentTimeMillis()}").apply { mkdirs() }
        try {
            if (url.endsWith(".json")) {
                installFromManifestJson(bytes.toString(Charsets.UTF_8))
            } else {
                unzipTo(bytes.inputStream(), temp)
                installFromDirectory(pickPluginRoot(temp))
            }
        } finally {
            temp.deleteRecursively()
        }
    }

    /** A single plugin.json URL that only points at a script hosted elsewhere. */
    private fun installFromManifestJson(text: String): PluginManifest {
        val manifest = PluginManifest.parse(JSONObject(text))
        error("暂不支持仅安装清单：请安装 .codaplugin 包或插件目录")
    }

    private fun pickPluginRoot(dir: File): File {
        if (File(dir, "plugin.json").exists()) return dir
        val children = dir.listFiles { file -> file.isDirectory }.orEmpty()
        val direct = children.firstOrNull { File(it, "plugin.json").exists() }
        if (direct != null) return direct
        // nested one more level (e.g. zip contains folder/folder/)
        children.forEach { child ->
            child.listFiles { file -> file.isDirectory }.orEmpty().forEach { grand ->
                if (File(grand, "plugin.json").exists()) return grand
            }
        }
        error("插件包里没有 plugin.json")
    }

    private fun unzipTo(input: java.io.InputStream, target: File) {
        ZipInputStream(input.buffered()).use { zip ->
            var entry = zip.nextEntry
            while (entry != null) {
                val name = entry.name.replace('\\', '/')
                if (name.contains("..")) { entry = zip.nextEntry; continue }
                val outFile = File(target, name)
                if (entry.isDirectory) {
                    outFile.mkdirs()
                } else {
                    outFile.parentFile?.mkdirs()
                    FileOutputStream(outFile).use { out -> zip.copyTo(out) }
                }
                zip.closeEntry()
                entry = zip.nextEntry
            }
        }
    }

    private fun installFromDirectory(source: File): PluginManifest {
        val manifest = readManifest(source) ?: error("plugin.json 不合法")
        val mainFile = File(source, manifest.main)
        require(mainFile.exists()) { "找不到入口脚本 ${manifest.main}" }
        val target = directoryOf(manifest.id)
        val staging = File(root, ".staging-${manifest.id}")
        staging.deleteRecursively()
        source.copyRecursively(staging, overwrite = true)
        target.deleteRecursively()
        require(staging.renameTo(target)) { "安装失败：无法写入插件目录" }
        markInstalled(manifest.id)
        // 首次安装默认启用（与 iOS 安装确认页的默认行为一致）
        val existing = findPlugin(manifest.id)
        manifest.sources.forEach { source ->
            if (existing?.states?.get(source.id) == null) {
                setState(manifest.id, source.id, SourceState.ENABLED)
            }
        }
        return manifest
    }

    // ---- per plugin key/value data -----------------------------------------

    fun pluginPrefs(pluginId: String) = context.getSharedPreferences("coda_plugin_$pluginId", Context.MODE_PRIVATE)

    fun storageSnapshot(pluginId: String): JSONObject =
        runCatching { JSONObject(pluginPrefs(pluginId).getString("storage", "{}") ?: "{}") }
            .getOrDefault(JSONObject())

    fun saveStorage(pluginId: String, json: JSONObject) {
        pluginPrefs(pluginId).edit().putString("storage", json.toString()).apply()
    }

    fun secretSnapshot(pluginId: String): JSONObject =
        runCatching { JSONObject(pluginPrefs(pluginId).getString("secrets", "{}") ?: "{}") }
            .getOrDefault(JSONObject())

    fun saveSecrets(pluginId: String, json: JSONObject) {
        pluginPrefs(pluginId).edit().putString("secrets", json.toString()).apply()
    }

    fun clearPluginData(pluginId: String) {
        pluginPrefs(pluginId).edit().clear().apply()
    }

    companion object {
        const val SAMPLE_ID = "hello-music"
        private const val KEY_STATES = "source_states"
    }
}
