package com.coda.music.lx

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID

/** 导入失败的原因，文案与上游一致。 */
class LxImportException(message: String) : Exception(message)

/**
 * 已导入的音源脚本存储：`filesDir/lx_sources/sources.json`。
 * 启用的排前面，各自保持相对顺序（与上游一致，顺序不可手改）。
 */
class LxSourceStore(private val context: Context) {

    private val file = File(context.filesDir, "lx_sources/sources.json")
    private val _sources = MutableStateFlow<List<LxSource>>(emptyList())
    val sources: StateFlow<List<LxSource>> = _sources

    private fun enabledFirst(list: List<LxSource>): List<LxSource> =
        list.filter { it.isEnabled } + list.filterNot { it.isEnabled }

    fun load() {
        if (!file.exists()) return
        val list = runCatching {
            val array = JSONArray(file.readText())
            (0 until array.length()).mapNotNull { i -> array.optJSONObject(i)?.let { LxSource.fromJson(it) } }
        }.getOrDefault(emptyList())
        _sources.value = enabledFirst(list)
    }

    private fun save() {
        runCatching {
            file.parentFile?.mkdirs()
            val array = JSONArray()
            _sources.value.forEach { array.put(it.toJson()) }
            file.writeText(array.toString())
        }
    }

    val enabledSources: List<LxSource> get() = _sources.value.filter { it.isEnabled }

    fun find(id: String): LxSource? = _sources.value.firstOrNull { it.id == id }

    suspend fun importScript(text: String, fileName: String, sourceURL: String? = null): LxSource =
        withContext(Dispatchers.IO) {
            if (text.isBlank()) throw LxImportException("文件为空")
            if (text.toByteArray().size > MAX_SIZE) throw LxImportException("脚本超过 5 MB")
            if (!text.contains("lx")) throw LxImportException("不是有效的音源脚本")
            val header = LxSource.header(text)
            val fallback = fileName.substringBeforeLast('.').ifBlank { "未命名音源" }
            val name = header["name"]?.takeIf { it.isNotBlank() } ?: fallback
            val existing = _sources.value.firstOrNull { it.name == name.take(48) }
            val source = LxSource(
                id = existing?.id ?: UUID.randomUUID().toString(),
                name = name.take(48),
                summary = (header["description"] ?: "").take(200),
                version = (header["version"] ?: "").take(24),
                author = (header["author"] ?: "").take(48),
                homepage = (header["homepage"] ?: "").take(200),
                script = text,
                sourceURL = sourceURL,
                isEnabled = existing?.isEnabled ?: true,
                importedAt = System.currentTimeMillis(),
                capabilities = emptyMap(),
            )
            _sources.value = enabledFirst(_sources.value.filterNot { it.id == source.id } + source)
            save()
            source
        }

    suspend fun importOnline(address: String): LxSource = withContext(Dispatchers.IO) {
        val trimmed = address.trim()
        val url = runCatching { URL(trimmed) }.getOrNull()
            ?: throw LxImportException("请输入 http 或 https 链接")
        if (url.protocol.lowercase() !in listOf("http", "https")) throw LxImportException("请输入 http 或 https 链接")
        val connection = (url.openConnection() as HttpURLConnection).apply {
            connectTimeout = 20_000
            readTimeout = 20_000
            setRequestProperty("User-Agent", "Mozilla/5.0")
        }
        val bytes = try {
            val code = connection.responseCode
            if (code !in 200..299) throw LxImportException("下载失败（HTTP $code）")
            connection.inputStream.readBytes()
        } finally {
            runCatching { connection.disconnect() }
        }
        val text = runCatching { bytes.toString(Charsets.UTF_8) }.getOrElse { throw LxImportException("不是有效的音源脚本") }
        importScript(text, url.path.substringAfterLast('/').ifBlank { "online.js" }, trimmed)
    }

    fun setEnabled(id: String, enabled: Boolean) {
        _sources.value = enabledFirst(_sources.value.map { if (it.id == id) it.copy(isEnabled = enabled) else it })
        save()
    }

    fun remove(id: String) {
        _sources.value = _sources.value.filterNot { it.id == id }
        save()
    }

    fun updateCapabilities(id: String, capabilities: Map<String, List<String>>) {
        val current = find(id) ?: return
        if (current.capabilities == capabilities) return
        _sources.value = _sources.value.map { if (it.id == id) it.copy(capabilities = capabilities) else it }
        save()
    }

    companion object {
        const val MAX_SIZE = 5 * 1024 * 1024
    }
}
