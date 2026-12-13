package com.coda.music.plugin

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

/**
 * One plugin = one headless WebView running the plugin script. Chromium gives us
 * async/await, Promises, Intl and TextDecoder (incl. GBK) — the same runtime
 * surface Coda gets from JavaScriptCore.
 */
class PluginRuntime(
    private val context: Context,
    val manifest: PluginManifest,
    private val store: PluginStore,
    private val scope: CoroutineScope,
) {
    private val main = Handler(Looper.getMainLooper())
    private val bootResult = CompletableDeferred<String?>()
    private val pending = ConcurrentHashMap<String, CompletableDeferred<JSONObject>>()
    private val requestCounter = AtomicInteger(0)
    private val capabilities = ConcurrentHashMap<String, JSONObject>()

    private var webView: WebView? = null
    private var bridge: HostBridge? = null

    private val _logs = MutableStateFlow<List<String>>(emptyList())
    val logs: StateFlow<List<String>> = _logs

    @Volatile
    var started: Boolean = false
        private set

    @Volatile
    var lastError: String? = null
        private set

    fun capabilitiesOf(sourceId: String): JSONObject? = capabilities[sourceId]

    /** 宿主侧兜底登录（网页登录）需要写入插件的 cookie 罐。 */
    fun cookieJar(): PluginCookieJar? = bridge?.cookieJar

    fun supports(sourceId: String, capability: String, member: String): Boolean {
        val caps = capabilities[sourceId] ?: return false
        val impl = caps.optJSONObject(capability) ?: return false
        val members = impl.optJSONArray("members") ?: return false
        for (i in 0 until members.length()) {
            if (members.optString(i) == member) return true
        }
        return false
    }

    fun supportsAny(sourceId: String, capability: String): Boolean {
        val caps = capabilities[sourceId] ?: return false
        val impl = caps.optJSONObject(capability) ?: return false
        return (impl.optJSONArray("members")?.length() ?: 0) > 0
    }

    fun constant(sourceId: String, capability: String, key: String): Any? {
        val caps = capabilities[sourceId] ?: return null
        val values = caps.optJSONObject(capability)?.optJSONObject("values") ?: return null
        return if (values.has(key)) values.opt(key) else null
    }

    suspend fun start(): Result<Unit> {
        if (started) return Result.success(Unit)
        val created = withContext(Dispatchers.Main) {
            runCatching { createWebView() }
        }
        created.exceptionOrNull()?.let { return Result.failure(it) }
        val error = withTimeoutOrNull(START_TIMEOUT_MS) { bootResult.await() }
        return when {
            error == null && started -> Result.success(Unit)
            error == null -> {
                lastError = "插件启动超时"
                Result.failure(IllegalStateException(lastError))
            }
            else -> {
                lastError = error
                Result.failure(IllegalStateException(error))
            }
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun createWebView() {
        val wv = WebView(context)
        wv.setBackgroundColor(Color.TRANSPARENT)
        wv.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            allowFileAccess = true
            allowContentAccess = false
            blockNetworkLoads = true
            cacheMode = WebSettings.LOAD_NO_CACHE
            mediaPlaybackRequiresUserGesture = false
            javaScriptCanOpenWindowsAutomatically = false
            setSupportZoom(false)
        }
        val host = HostBridge(
            context = context,
            manifest = manifest,
            store = store,
            scope = scope,
            onLog = { level, message -> appendLog(level, message) },
            onToast = { message -> appendLog("toast", message) },
            onSourceRegistered = { sourceId, caps, changed ->
                capabilities[sourceId] = caps
                if (changed) appendLog("info", "能力已更新：$sourceId")
            },
            onBootResult = { error -> completeBoot(error) },
        )
        host.onJsDone = { id, payload ->
            val deferred = pending.remove(id)
            if (deferred != null) {
                val parsed = runCatching { JSONObject(payload) }.getOrElse {
                    JSONObject().put("ok", false).put(
                        "error",
                        JSONObject().put("code", "script").put("message", "插件返回了无法解析的数据"),
                    )
                }
                deferred.complete(parsed)
            }
        }
        host.webView = wv
        wv.addJavascriptInterface(host, "__codaHost")
        wv.webChromeClient = object : android.webkit.WebChromeClient() {
            override fun onConsoleMessage(message: android.webkit.ConsoleMessage): Boolean {
                appendLog("js", "${message.message()} @${message.lineNumber()}")
                return true
            }
        }
        wv.webViewClient = object : WebViewClient() {
            override fun onPageFinished(view: WebView, url: String?) {
                injectPlugin(view)
            }

            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean = true

            override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
                if (request.isForMainFrame) {
                    lastError = "无法加载插件运行环境：${error.description}"
                    completeBoot(lastError)
                }
            }
        }
        webView = wv
        bridge = host
        Log.d("CodaPlugin/${manifest.id}", "[runtime] create webview")
        wv.loadUrl("file:///android_asset/plugin/host.html")
    }

    private fun injectPlugin(wv: WebView) {
        val dir = store.directoryOf(manifest.id)
        val mainFile = File(dir, manifest.main)
        val code = runCatching { mainFile.readText() }.getOrElse {
            lastError = "读取入口脚本失败：${it.message}"
            completeBoot(lastError)
            return
        }
        val preludeScripts = if (code.length <= CHUNK_SIZE) {
            listOf("(function(){ window.module = { exports: {} }; window.exports = window.module.exports; })()")
        } else {
            listOf(
                "(function(){ window.module = { exports: {} }; window.exports = window.module.exports; window.__parts = []; })()",
            )
        }
        preludeScripts.forEach { wv.evaluateJavascript(it, null) }
        if (code.length <= CHUNK_SIZE) {
            wv.evaluateJavascript(code, null)
            wv.evaluateJavascript("window.__boot()", null)
        } else {
            code.chunked(CHUNK_SIZE).forEach { chunk ->
                wv.evaluateJavascript("window.__parts.push(${JSONObject.quote(chunk)})", null)
            }
            wv.evaluateJavascript(
                "(function(){var s=document.createElement('script');" +
                    "s.textContent=window.__parts.join('');document.head.appendChild(s);" +
                    "window.__parts=[];window.__boot();})()",
                null,
            )
        }
    }

    private fun completeBoot(error: String?) {
        if (!bootResult.isCompleted) bootResult.complete(error)
        if (error == null) {
            started = true
            lastError = null
        } else {
            lastError = error
            appendLog("error", error)
        }
    }

    private fun appendLog(level: String, message: String) {
        Log.d("CodaPlugin/${manifest.id}", "[$level] $message")
        if (level == "warn" || level == "error") {
            lastError = message
        }
        val line = "[$level] $message"
        _logs.value = (_logs.value + line).takeLast(200)
    }

    /**
     * Calls `capability.member(args...)` inside the plugin. Returns the raw JSON
     * value (JSONObject / JSONArray / primitive) or null for JS `undefined`.
     */
    suspend fun call(
        sourceId: String,
        capability: String,
        member: String,
        args: List<Any?> = emptyList(),
        timeoutMs: Long = CALL_TIMEOUT_MS,
    ): Any? {
        if (!started) {
            val result = start()
            result.exceptionOrNull()?.let { throw PluginError("script", it.message ?: "插件未启动") }
        }
        val wv = webView ?: throw PluginError("script", "插件运行时不可用")
        val requestId = "q${requestCounter.incrementAndGet()}"
        val deferred = CompletableDeferred<JSONObject>()
        pending[requestId] = deferred
        val argsJson = org.json.JSONArray().apply { args.forEach { put(jsonValue(it)) } }.toString()
        val script = buildString {
            append("window.__invoke(")
            append(JSONObject.quote(requestId)).append(',')
            append(JSONObject.quote(sourceId)).append(',')
            append(JSONObject.quote(capability)).append(',')
            append(JSONObject.quote(member)).append(',')
            append(JSONObject.quote(argsJson))
            append(")")
        }
        main.post { runCatching { wv.evaluateJavascript(script, null) } }
        val payload = withTimeoutOrNull(timeoutMs) { deferred.await() }
        pending.remove(requestId)
        if (payload == null) {
            appendLog("error", "$capability.$member 超时")
            throw PluginError("timeout", "插件调用超时（$capability.$member）")
        }
        if (!payload.optBoolean("ok", false)) {
            val error = payload.optJSONObject("error")
            val code = error?.optString("code").orEmpty().ifBlank { "script" }
            val message = error?.optString("message").orEmpty().ifBlank { "插件调用失败" }
            throw PluginError(code, message)
        }
        return if (payload.isNull("value")) null else payload.opt("value")
    }

    private fun jsonValue(value: Any?): Any? = when (value) {
        null -> JSONObject.NULL
        is JSONObject, is org.json.JSONArray -> value
        is Map<*, *> -> JSONObject().apply {
            value.forEach { (k, v) -> if (k is String) put(k, jsonValue(v)) }
        }
        is List<*> -> org.json.JSONArray().apply { value.forEach { put(jsonValue(it)) } }
        else -> value
    }

    fun stop() {
        if (!started && webView == null) return
        started = false
        main.post {
            runCatching { webView?.evaluateJavascript("window.__stop && window.__stop()", null) }
            runCatching {
                webView?.removeJavascriptInterface("__codaHost")
                webView?.destroy()
            }
            webView = null
            bridge = null
        }
        pending.values.forEach { it.cancel() }
        pending.clear()
    }

    companion object {
        private const val START_TIMEOUT_MS = 60_000L
        private const val CALL_TIMEOUT_MS = 20_000L
        private const val CHUNK_SIZE = 200_000
    }
}
