package com.coda.music.plugin

import org.json.JSONArray
import org.json.JSONObject

data class PluginSource(
    val id: String,
    val name: String,
    val shortName: String? = null,
    val requires: List<String> = emptyList(),
    val markGlyph: String? = null,
    val markPalette: List<String> = emptyList(),
    val enableNotice: String? = null,
)

data class PluginManifest(
    val coda: Int,
    val id: String,
    val name: String,
    val version: String,
    val main: String,
    val sources: List<PluginSource>,
    val permissions: Set<String>,
    val hosts: List<String>,
    val secrets: List<String>,
    val host: String? = null,
    val locales: String? = null,
    val author: String? = null,
    val description: String? = null,
    val repository: String? = null,
    val bugs: String? = null,
    val updateURL: String? = null,
    val legacy: JSONObject? = null,
) {
    fun supportsHost(hostVersion: String): Boolean {
        val range = host ?: return true
        return range.split(" ").filter { it.isNotBlank() }.all { checkConstraint(it, hostVersion) }
    }

    private fun checkConstraint(constraint: String, version: String): Boolean {
        val op = listOf(">=", "<=", ">", "<", "=").firstOrNull { constraint.startsWith(it) } ?: "="
        val target = constraint.removePrefix(op).trim()
        val cmp = compareVersions(version, target)
        return when (op) {
            ">=" -> cmp >= 0
            "<=" -> cmp <= 0
            ">" -> cmp > 0
            "<" -> cmp < 0
            else -> cmp == 0
        }
    }

    companion object {
        private val idPattern = Regex("^[a-z0-9][a-z0-9.-]{0,63}$")
        private val sourceIdPattern = Regex("^[a-z0-9][a-z0-9._-]{0,63}$")
        private val versionPattern = Regex("^\\d+\\.\\d+\\.\\d+([.-].+)?$")

        /** 插件清单里的名称/提示可以是字符串，也可以是 { "zh-Hans": "...", "en": "..." } 形式。 */
        fun localizedText(value: Any?, fallback: String = ""): String = when (value) {
            is JSONObject -> value.optString("zh-Hans")
                .ifBlank { value.optString("zh-Hant") }
                .ifBlank { value.optString("zh") }
                .ifBlank { value.optString("en") }
                .ifBlank { fallback }
            is String -> value.ifBlank { fallback }
            else -> fallback
        }

        fun compareVersions(a: String, b: String): Int {
            val pa = a.substringBefore('-').split('.').map { it.toIntOrNull() ?: 0 }
            val pb = b.substringBefore('-').split('.').map { it.toIntOrNull() ?: 0 }
            for (i in 0 until maxOf(pa.size, pb.size)) {
                val x = pa.getOrElse(i) { 0 }
                val y = pb.getOrElse(i) { 0 }
                if (x != y) return x.compareTo(y)
            }
            return 0
        }

        fun parse(json: JSONObject): PluginManifest {
            require(json.optInt("coda", 0) == 1) { "不支持的插件格式版本" }
            val id = json.optString("id")
            require(idPattern.matches(id)) { "插件 id 不合法" }
            val version = json.optString("version")
            require(versionPattern.matches(version)) { "版本号不合法，应为 主.次.修订" }
            val main = json.optString("main")
            require(main.endsWith(".js") && !main.contains("..")) { "入口脚本不合法" }
            val nameJson = json.opt("name")
            val name = localizedText(nameJson, id)
            val sourcesJson = json.optJSONArray("sources")
            require(sourcesJson != null && sourcesJson.length() > 0) { "至少要声明一个 source" }
            val sources = (0 until sourcesJson.length()).mapNotNull { i ->
                val obj = sourcesJson.optJSONObject(i) ?: return@mapNotNull null
                val sid = obj.optString("id")
                if (!sourceIdPattern.matches(sid)) return@mapNotNull null
                val requiresJson = obj.optJSONArray("requires") ?: JSONArray()
                val mark = obj.optJSONObject("mark")
                val palette = mark?.optJSONArray("palette")?.let { arr ->
                    (0 until arr.length()).mapNotNull { arr.optString(it).takeIf { s -> s.isNotBlank() } }
                } ?: emptyList()
                PluginSource(
                    id = sid,
                    name = localizedText(obj.opt("name"), sid),
                    shortName = localizedText(obj.opt("shortName"), "").takeIf { it.isNotBlank() },
                    requires = (0 until requiresJson.length()).mapNotNull {
                        requiresJson.optString(it).takeIf { s -> s.isNotBlank() }
                    },
                    markGlyph = mark?.let { localizedText(it.opt("glyph"), "") }?.takeIf { s -> s.isNotBlank() },
                    markPalette = palette,
                    enableNotice = localizedText(obj.opt("enableNotice"), "").takeIf { it.isNotBlank() },
                )
            }
            require(sources.isNotEmpty()) { "source 配置不完整" }
            val permissionsJson = json.optJSONArray("permissions") ?: JSONArray()
            val hostsJson = json.optJSONArray("hosts") ?: JSONArray()
            val secretsJson = json.optJSONArray("secrets") ?: JSONArray()
            return PluginManifest(
                coda = 1,
                id = id,
                name = name,
                version = version,
                main = main,
                sources = sources,
                permissions = (0 until permissionsJson.length())
                    .mapNotNull { permissionsJson.optString(it).takeIf { s -> s.isNotBlank() } }
                    .toSet(),
                hosts = (0 until hostsJson.length())
                    .mapNotNull { hostsJson.optString(it).takeIf { s -> s.isNotBlank() } },
                secrets = (0 until secretsJson.length())
                    .mapNotNull { secretsJson.optString(it).takeIf { s -> s.isNotBlank() } },
                host = json.optString("host").takeIf { it.isNotBlank() },
                locales = json.optString("locales").takeIf { it.isNotBlank() },
                author = json.optString("author").takeIf { it.isNotBlank() },
                description = localizedText(json.opt("description"), "").takeIf { it.isNotBlank() },
                repository = json.optString("repository").takeIf { it.isNotBlank() },
                bugs = json.optString("bugs").takeIf { it.isNotBlank() },
                updateURL = json.optString("updateURL").takeIf { it.isNotBlank() },
                legacy = json.optJSONObject("legacy"),
            )
        }
    }
}

enum class SourceState(val raw: String) {
    ENABLED("enabled"),
    MATCH_ONLY("match"),
    DISABLED("disabled");

    companion object {
        fun of(raw: String?): SourceState = entries.firstOrNull { it.raw == raw } ?: DISABLED
    }
}

data class InstalledPlugin(
    val manifest: PluginManifest,
    val directory: String,
    val installedAt: Long,
    val states: Map<String, SourceState>,
    val lastError: String? = null,
)
