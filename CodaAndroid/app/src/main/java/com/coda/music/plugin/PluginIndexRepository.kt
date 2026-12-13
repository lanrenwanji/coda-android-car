package com.coda.music.plugin

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * 上游 `PluginIndex`：用户自己添加的插件源，就是一个 https 地址上的 JSON 列表
 * （`{ "name": …, "plugins": [ { id, name, version, description, author, url, sha256 } ] }`）。
 * 与 `.codaplugin` 插件包、以及 `plugin.json` 里的 `sources[]`（插件源=平台）完全是两件事。
 */
data class PluginIndexEntry(
    val id: String,
    val name: String,
    val version: String,
    val description: String? = null,
    val author: String? = null,
    val url: String,
    val sha256: String? = null,
)

data class PluginIndex(
    val url: String,
    val name: String,
    val entries: List<PluginIndexEntry> = emptyList(),
    val fetchedAt: Long? = null,
)

/**
 * 插件源的增删刷新与「可更新」计算，落盘在 `files/plugin_indexes.json`。
 * 语义照上游 `PluginManager`：只接受 https、同一地址重复添加以新代旧、刷新失败保留旧内容。
 */
class PluginIndexRepository(private val context: Context) {

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()

    private val file = File(context.filesDir, "plugin_indexes.json")

    private val _indexes = MutableStateFlow<List<PluginIndex>>(emptyList())
    val indexes: StateFlow<List<PluginIndex>> = _indexes

    private val _updates = MutableStateFlow<Map<String, PluginIndexEntry>>(emptyMap())
    val updates: StateFlow<Map<String, PluginIndexEntry>> = _updates

    fun load() {
        _indexes.value = runCatching {
            if (!file.exists()) return@runCatching emptyList<PluginIndex>()
            val array = JSONArray(file.readText(Charsets.UTF_8))
            (0 until array.length()).mapNotNull { i -> parseIndex(array.optJSONObject(i)) }
        }.getOrDefault(emptyList())
        refreshUpdates(null)
    }

    private fun save() {
        val array = JSONArray()
        _indexes.value.forEach { index ->
            val entries = JSONArray()
            index.entries.forEach { entry ->
                entries.put(
                    JSONObject().apply {
                        put("id", entry.id)
                        put("name", entry.name)
                        put("version", entry.version)
                        entry.description?.let { put("description", it) }
                        entry.author?.let { put("author", it) }
                        put("url", entry.url)
                        entry.sha256?.let { put("sha256", it) }
                    },
                )
            }
            array.put(
                JSONObject().apply {
                    put("url", index.url)
                    put("name", index.name)
                    put("entries", entries)
                    index.fetchedAt?.let { put("fetchedAt", it) }
                },
            )
        }
        runCatching { file.writeText(array.toString(), Charsets.UTF_8) }
    }

    private fun parseIndex(json: JSONObject?): PluginIndex? {
        json ?: return null
        val url = json.optString("url").takeIf { it.isNotBlank() } ?: return null
        val name = json.optString("name").ifBlank { hostOf(url) }
        val entriesJson = json.optJSONArray("entries") ?: JSONArray()
        val entries = (0 until entriesJson.length()).mapNotNull { i ->
            val entry = entriesJson.optJSONObject(i) ?: return@mapNotNull null
            val entryUrl = entry.optString("url").takeIf { it.isNotBlank() } ?: return@mapNotNull null
            val id = entry.optString("id").takeIf { it.isNotBlank() } ?: return@mapNotNull null
            PluginIndexEntry(
                id = id,
                name = entry.optString("name").ifBlank { id },
                version = entry.optString("version").ifBlank { "0" },
                description = entry.optString("description").takeIf { it.isNotBlank() },
                author = entry.optString("author").takeIf { it.isNotBlank() },
                url = entryUrl,
                sha256 = entry.optString("sha256").takeIf { it.isNotBlank() },
            )
        }
        return PluginIndex(
            url = url,
            name = name,
            entries = entries,
            fetchedAt = json.optLong("fetchedAt").takeIf { it > 0 },
        )
    }

    /** 拉取并解析，失败抛出可读信息（给弹窗提示用）。 */
    suspend fun fetchIndex(address: String): PluginIndex = withContext(Dispatchers.IO) {
        val trimmed = address.trim()
        require(trimmed.startsWith("https://")) { "只支持 https 地址" }
        val request = Request.Builder().url(trimmed).build()
        val body = client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) error("下载失败：HTTP ${response.code}")
            response.body?.string() ?: error("下载失败：响应为空")
        }
        val document = runCatching { JSONObject(body) }.getOrElse { error("插件源不是合法的 JSON") }
        val plugins = document.optJSONArray("plugins") ?: error("插件源缺少 plugins 列表")
        val entries = (0 until plugins.length()).mapNotNull { i ->
            val entry = plugins.optJSONObject(i) ?: return@mapNotNull null
            val entryUrl = entry.optString("url").takeIf { it.isNotBlank() } ?: return@mapNotNull null
            val id = entry.optString("id").takeIf { it.isNotBlank() } ?: return@mapNotNull null
            PluginIndexEntry(
                id = id,
                name = entry.optString("name").ifBlank { id },
                version = entry.optString("version").ifBlank { "0" },
                description = entry.optString("description").takeIf { it.isNotBlank() },
                author = entry.optString("author").takeIf { it.isNotBlank() },
                url = entryUrl,
                sha256 = entry.optString("sha256").takeIf { it.isNotBlank() },
            )
        }
        PluginIndex(
            url = trimmed,
            name = document.optString("name").ifBlank { hostOf(trimmed) },
            entries = entries,
            fetchedAt = System.currentTimeMillis(),
        )
    }

    suspend fun addIndex(address: String): Result<PluginIndex> = runCatching {
        val index = fetchIndex(address)
        _indexes.value = _indexes.value.filterNot { it.url == index.url } + index
        save()
        refreshUpdates(null)
        index
    }

    fun removeIndex(url: String) {
        _indexes.value = _indexes.value.filterNot { it.url == url }
        save()
        refreshUpdates(null)
    }

    /** 逐个源刷新，返回成功刷新的数量；失败的保留旧内容（与上游一致）。 */
    suspend fun refreshAll(): Int = withContext(Dispatchers.IO) {
        var success = 0
        val snapshot = _indexes.value
        val refreshed = snapshot.map { index ->
            val fresh = runCatching { fetchIndex(index.url) }.getOrNull()
            if (fresh != null) success++ else null
            fresh ?: index
        }
        if (success > 0) {
            _indexes.value = refreshed
            save()
        }
        refreshUpdates(null)
        success
    }

    /** 已安装插件 vs 各插件源提供的新版本，只留更高版本。 */
    fun refreshUpdates(installed: List<InstalledPlugin>?) {
        val installedList = installed ?: runCatching {
            PluginStore(context).listInstalled()
        }.getOrDefault(emptyList())
        val found = mutableMapOf<String, PluginIndexEntry>()
        installedList.forEach { plugin ->
            val installedVersion = plugin.manifest.version
            _indexes.value.forEach { index ->
                val entry = index.entries.firstOrNull { it.id == plugin.manifest.id } ?: return@forEach
                if (compareVersions(entry.version, installedVersion) <= 0) return@forEach
                val current = found[plugin.manifest.id]
                if (current == null || compareVersions(entry.version, current.version) > 0) {
                    found[plugin.manifest.id] = entry
                }
            }
        }
        _updates.value = found
    }

    companion object {
        fun hostOf(url: String): String = runCatching { java.net.URI(url).host }.getOrNull() ?: url

        /** `1.2.3` 这类点分版本比较，非数字段按字典序兜底。 */
        fun compareVersions(a: String, b: String): Int {
            val left = a.trim().removePrefix("v").split('.', '-', '_')
            val right = b.trim().removePrefix("v").split('.', '-', '_')
            for (i in 0 until maxOf(left.size, right.size)) {
                val l = left.getOrNull(i).orEmpty()
                val r = right.getOrNull(i).orEmpty()
                val ln = l.toIntOrNull()
                val rn = r.toIntOrNull()
                val result = if (ln != null && rn != null) ln.compareTo(rn) else l.compareTo(r)
                if (result != 0) return result
            }
            return 0
        }
    }
}
