package com.coda.music.plugin

import android.net.Uri
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONObject

/** 一次「网页登录」请求：插件调 `ui.openWebSession` 时创建，界面上显示成隔离 WebView。 */
data class WebSessionRequest(
    val id: Long,
    val url: String,
    val title: String?,
    val userAgent: String?,
    val initialCookies: List<WebCookie>,
    val finishCookieNames: List<String>,
    val finishUrlPrefixes: List<String>,
    val result: CompletableDeferred<WebSessionResult>,
) {
    fun matchesUrl(url: String?): Boolean {
        if (url.isNullOrBlank() || finishUrlPrefixes.isEmpty()) return false
        return finishUrlPrefixes.any { prefix -> url.startsWith(prefix, ignoreCase = true) }
    }

    fun matchesCookies(rawCookieHeader: String?): Boolean {
        if (rawCookieHeader.isNullOrBlank() || finishCookieNames.isEmpty()) return false
        val names = rawCookieHeader.split(';').mapNotNull { part ->
            part.substringBefore('=').trim().takeIf { it.isNotBlank() }
        }
        return finishCookieNames.any { wanted -> names.any { it.equals(wanted, ignoreCase = true) } }
    }

    companion object {
        fun fromArgs(args: JSONObject, id: Long): WebSessionRequest {
            val finish = args.optJSONObject("finish")
            return WebSessionRequest(
                id = id,
                url = args.optString("url"),
                title = args.optString("title").takeIf { it.isNotBlank() },
                userAgent = args.optString("userAgent").takeIf { it.isNotBlank() },
                initialCookies = parseCookies(args.optJSONArray("cookies")),
                finishCookieNames = stringList(finish?.opt("cookie")),
                finishUrlPrefixes = stringList(finish?.opt("urlPrefix")),
                result = CompletableDeferred(),
            )
        }

        private fun stringList(value: Any?): List<String> = when (value) {
            null, JSONObject.NULL -> emptyList()
            is String -> listOf(value).filter { it.isNotBlank() }
            is JSONArray -> (0 until value.length()).mapNotNull { value.optString(it).takeIf { s -> s.isNotBlank() } }
            else -> emptyList()
        }

        private fun parseCookies(array: JSONArray?): List<WebCookie> {
            if (array == null) return emptyList()
            return (0 until array.length()).mapNotNull { index ->
                val item = array.optJSONObject(index) ?: return@mapNotNull null
                val name = item.optString("name")
                if (name.isBlank()) return@mapNotNull null
                WebCookie(
                    name = name,
                    value = item.optString("value"),
                    domain = item.optString("domain").takeIf { it.isNotBlank() },
                    path = item.optString("path", "/"),
                    expires = item.optLong("expires", 0L).takeIf { it > 0 },
                )
            }
        }
    }
}

/** 与 SDK 的 `Cookie` 对齐。 */
data class WebCookie(
    val name: String,
    val value: String,
    val domain: String?,
    val path: String,
    val expires: Long?,
) {
    /** `android.webkit.CookieManager` 只吃 `name=value; domain=…; path=…` 这种 Set-Cookie 形式。 */
    fun toSetCookie(): String = buildString {
        append(name).append('=').append(value)
        domain?.let { append("; domain=").append(it) }
        append("; path=").append(path.ifBlank { "/" })
    }

    fun toJson(): JSONObject = JSONObject().apply {
        put("name", name)
        put("value", value)
        if (domain != null) put("domain", domain)
        put("path", path)
        expires?.let { put("expires", it) }
    }

    companion object {
        /** 把 WebView 的 `a=1; b=2` 解析成结构化 cookie。 */
        fun parseHeader(header: String?, url: String?): List<WebCookie> {
            if (header.isNullOrBlank()) return emptyList()
            val host = url?.let { runCatching { Uri.parse(it).host }.getOrNull() }
            return header.split(';').mapNotNull { part ->
                val trimmed = part.trim()
                if (trimmed.isEmpty()) return@mapNotNull null
                val name = trimmed.substringBefore('=')
                val value = trimmed.substringAfter('=', "")
                if (name.isBlank()) return@mapNotNull null
                WebCookie(name = name, value = value, domain = host, path = "/", expires = null)
            }
        }
    }
}

data class WebSessionResult(
    val url: String?,
    val cookies: List<WebCookie>,
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("url", url ?: "")
        put("cookies", JSONArray().apply { cookies.forEach { put(it.toJson()) } })
    }
}

/** 插件与界面之间的桥：插件线程发起，Compose 层展示，关闭后回传。 */
object WebSessionBus {
    private val _pending = MutableStateFlow<WebSessionRequest?>(null)
    val pending: StateFlow<WebSessionRequest?> = _pending

    private var counter = 0L

    fun create(args: JSONObject): WebSessionRequest {
        val request = WebSessionRequest.fromArgs(args, ++counter)
        _pending.value = request
        return request
    }

    fun finish(request: WebSessionRequest, result: WebSessionResult) {
        if (_pending.value?.id == request.id) _pending.value = null
        if (!request.result.isCompleted) request.result.complete(result)
    }

    /** 用户直接关掉窗口，也把当前拿到的 cookie 交回去，插件自己判断有没有登录成功。 */
    fun cancel(request: WebSessionRequest, result: WebSessionResult) {
        finish(request, result)
    }
}
