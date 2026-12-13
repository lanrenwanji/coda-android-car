package com.coda.music.plugin

import android.content.Context
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.json.JSONArray
import org.json.JSONObject

/** Cookie jar persisted per plugin, mirroring the WebKit cookie store Coda keeps. */
class PluginCookieJar(context: Context, private val pluginId: String) : CookieJar {

    private val prefs = context.getSharedPreferences("coda_cookies_$pluginId", Context.MODE_PRIVATE)

    private fun load(): MutableList<Pair<String, Cookie>> {
        val raw = prefs.getString(KEY, "[]") ?: "[]"
        val array = runCatching { JSONArray(raw) }.getOrElse { JSONArray() }
        val out = mutableListOf<Pair<String, Cookie>>()
        for (i in 0 until array.length()) {
            val obj = array.optJSONObject(i) ?: continue
            val url = obj.optString("url")
            val value = obj.optString("value")
            val httpUrl = url.toHttpUrlOrNull() ?: continue
            val cookie = Cookie.parse(httpUrl, value) ?: continue
            if (cookie.expiresAt > System.currentTimeMillis()) out += url to cookie
        }
        return out
    }

    private fun save(items: List<Pair<String, Cookie>>) {
        val array = JSONArray()
        items.forEach { (url, cookie) ->
            array.put(JSONObject().put("url", url).put("value", cookie.toString()))
        }
        prefs.edit().putString(KEY, array.toString()).apply()
    }

    override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
        val items = load().toMutableList()
        cookies.forEach { cookie ->
            items.removeAll { (_, existing) ->
                existing.name == cookie.name && existing.domain == cookie.domain && existing.path == cookie.path
            }
            items += url.toString() to cookie
        }
        save(items)
    }

    override fun loadForRequest(url: HttpUrl): List<Cookie> =
        load().map { it.second }.filter { it.matches(url) }

    // ------------------------------------------------------- plugin-facing API

    /** `coda.net.cookies.list(domain?)` — Cookie[]，形如 {name, value, domain, path, expires}。 */
    fun list(domain: String?): JSONArray {
        val array = JSONArray()
        load().map { it.second }
            .filter { domain.isNullOrBlank() || matchesDomain(it.domain, domain) }
            .forEach { array.put(toJson(it)) }
        return array
    }

    /** 插件按主机名查 cookie 时，父域（.qq.com）下发的 cookie 也要能被看到，否则扫码最后一步取不到 p_skey。 */
    private fun matchesDomain(cookieDomain: String, query: String): Boolean {
        val a = cookieDomain.removePrefix(".").lowercase()
        val b = query.removePrefix(".").lowercase()
        return a == b || b.endsWith(".$a")
    }

    fun get(name: String, domain: String?): JSONObject? {
        val cookie = load().map { it.second }.firstOrNull { cookie ->
            cookie.name == name && (domain.isNullOrBlank() || cookie.domain.equals(domain, true) ||
                cookie.domain == domain?.removePrefix("."))
        } ?: return null
        return toJson(cookie)
    }

    fun set(fromPlugin: JSONObject) {
        val name = fromPlugin.optString("name")
        if (name.isBlank()) throw PluginError("invalid-argument", "cookie.name 不能为空")
        val domain = fromPlugin.optString("domain").ifBlank { throw PluginError("invalid-argument", "cookie.domain 不能为空") }
        val path = fromPlugin.optString("path").ifBlank { "/" }
        val url = "https://${domain.removePrefix(".")}$path".toHttpUrlOrNull()
            ?: throw PluginError("invalid-argument", "cookie.domain 不合法")
        val builder = StringBuilder()
            .append(name).append('=').append(fromPlugin.optString("value"))
            .append("; Path=").append(path).append("; Domain=").append(domain)
        fromPlugin.optLong("expires", 0L).takeIf { it > 0 }?.let { seconds ->
            builder.append("; Expires=").append(java.time.format.DateTimeFormatter.RFC_1123_DATE_TIME
                .format(java.time.Instant.ofEpochSecond(seconds).atZone(java.time.ZoneOffset.UTC)))
        }
        val parsed = Cookie.parse(url, builder.toString()) ?: throw PluginError("invalid-argument", "cookie 解析失败")
        saveFromResponse(url, listOf(parsed))
    }

    fun remove(name: String?, domain: String?) {
        val items = load().filterNot { (_, cookie) ->
            (name.isNullOrBlank() || cookie.name == name) &&
                (domain.isNullOrBlank() || cookie.domain.equals(domain, true) ||
                    cookie.domain == domain?.removePrefix("."))
        }
        save(items)
    }

    fun clear() {
        prefs.edit().remove(KEY).apply()
    }

    private fun toJson(cookie: Cookie): JSONObject = JSONObject()
        .put("name", cookie.name)
        .put("value", cookie.value)
        .put("domain", cookie.domain)
        .put("path", cookie.path)
        .put("expires", cookie.expiresAt / 1000)

    companion object {
        private const val KEY = "jar"
    }
}
