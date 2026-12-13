package com.coda.music.lx

import org.json.JSONArray
import org.json.JSONObject

/**
 * 一条导入的 LX Music 自定义音源（音源脚本）。
 *
 * 与「插件」是两套东西：
 *  - 插件（.codaplugin）= plugin.json + index.js，声明「插件源」（平台）；
 *  - 自定义音源 = 用户导入的单个 .js 脚本，脚本头部注释声明名称/版本/作者，
 *    加载后自己声明支持哪些平台与音质，播放时用来换源拿直链。
 */
data class LxSource(
    val id: String,
    val name: String,
    val summary: String = "",
    val version: String = "",
    val author: String = "",
    val homepage: String = "",
    val script: String,
    val sourceURL: String? = null,
    val isEnabled: Boolean = true,
    val importedAt: Long = 0L,
    /** 上次加载成功时脚本声明的平台 → 音质 token 列表。 */
    val capabilities: Map<String, List<String>> = emptyMap(),
) {
    val versionText: String
        get() {
            val value = version.trim()
            if (value.isEmpty()) return ""
            return if (value.first() == 'v' || value.first() == 'V') value else "v$value"
        }

    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("name", name)
        put("summary", summary)
        put("version", version)
        put("author", author)
        put("homepage", homepage)
        put("script", script)
        if (sourceURL != null) put("sourceURL", sourceURL)
        put("isEnabled", isEnabled)
        put("importedAt", importedAt)
        put("capabilities", JSONObject().apply {
            capabilities.forEach { (platform, qualities) -> put(platform, JSONArray(qualities)) }
        })
    }

    companion object {
        /** 平台代码 → 后台展示名，与上游一致。 */
        val platformNames = mapOf(
            "wy" to "网易云",
            "tx" to "QQ 音乐",
            "kg" to "酷狗",
            "kw" to "酷我",
            "mg" to "咪咕",
            "qs" to "汽水",
        )

        val searchablePlatforms = listOf("wy", "tx", "kg", "kw", "mg", "qs")

        /** 从低到高的音质 token，用于挑「最高 xxx」。 */
        val tokenOrder = listOf(
            "128k", "320k", "flac", "flac24bit", "hires", "192k", "256k", "999k", "master", "atmos", "dolby",
        )

        val tokenTitles = mapOf(
            "128k" to "标准", "192k" to "标准", "256k" to "较高", "320k" to "较高", "999k" to "极高",
            "flac" to "无损", "flac24bit" to "无损", "hires" to "Hi-Res", "master" to "母带",
            "atmos" to "全景声", "dolby" to "杜比",
        )

        fun fromJson(json: JSONObject): LxSource = LxSource(
            id = json.optString("id"),
            name = json.optString("name"),
            summary = json.optString("summary"),
            version = json.optString("version"),
            author = json.optString("author"),
            homepage = json.optString("homepage"),
            script = json.optString("script"),
            sourceURL = json.optString("sourceURL").takeIf { it.isNotBlank() },
            isEnabled = json.optBoolean("isEnabled", true),
            importedAt = json.optLong("importedAt", 0L),
            capabilities = json.optJSONObject("capabilities")?.let { caps ->
                val result = linkedMapOf<String, List<String>>()
                caps.keys().forEach { key ->
                    val arr = caps.optJSONArray(key)
                    result[key] = if (arr == null) emptyList()
                    else (0 until arr.length()).map { index -> arr.optString(index) }
                }
                result
            } ?: emptyMap(),
        )

        /**
         * 读取脚本开头注释块里的 `@name`、`@version`、`@author` 等标记。
         * 与上游同规则：注释必须出现在脚本最前面（前面只允许空白）。
         */
        fun header(script: String): Map<String, String> {
            val start = script.indexOf("/*")
            if (start < 0 || script.substring(0, start).isNotBlank()) return emptyMap()
            val end = script.indexOf("*/", start + 2)
            if (end < 0) return emptyMap()
            val fields = LinkedHashMap<String, String>()
            script.substring(start + 2, end).lines().forEach { raw ->
                val line = raw.trim().trim('*', ' ', '\t', '!')
                if (!line.startsWith("@")) return@forEach
                val body = line.drop(1)
                val key = body.substringBefore(' ').substringBefore('\t')
                if (key.isBlank() || fields.containsKey(key)) return@forEach
                fields[key] = body.removePrefix(key).trim()
            }
            return fields
        }

        /** 「网易云、QQ 音乐 · 最高 母带」：能力摘要，跟上游同一句话。 */
        fun capabilitySummary(capabilities: Map<String, List<String>>): String? {
            if (capabilities.isEmpty()) return null
            val names = searchablePlatforms.filter { capabilities.containsKey(it) }.mapNotNull { platformNames[it] }
            if (names.isEmpty()) return null
            val listed = capabilities.values.flatten().map { it.lowercase() }
            val best = tokenOrder.lastOrNull { token -> listed.any { it.contains(token) } }
            return names.joinToString("、") + (best?.let { " · 最高 ${tokenTitles[it] ?: it}" } ?: "")
        }
    }
}
