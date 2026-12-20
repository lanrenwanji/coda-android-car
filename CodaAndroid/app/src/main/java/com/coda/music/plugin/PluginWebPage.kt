package com.coda.music.plugin

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.ValueCallback
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import okhttp3.Headers.Companion.toHeaders
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * `coda.ui.openPage` 的 Android 实现：一个不显示在界面上的隔离 WebView。
 * 汽水音乐等平台需要真实浏览器页面里的安全组件给请求签名，这里提供 evaluate / runScript /
 * cookies / show / hide / close，并在页面里注入 `webkit.messageHandlers.codaFetch` 兼容层，
 * 让页面发往 fetchHosts 的跨域请求经宿主 OkHttp 转发。
 */
@SuppressLint("SetJavaScriptEnabled", "JavascriptInterface")
class PluginWebPage private constructor(
    private val appContext: Context,
    private val pluginDir: File,
    private val client: OkHttpClient,
    val pageId: String,
    private val initialUrl: String,
    private val userAgent: String?,
    private val fetchHosts: Set<String>,
    private val hostAllowed: (String) -> Unit,
) {
    private val main = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val evalSeq = AtomicLong(0)
    private val pendingEvals = ConcurrentHashMap<String, CompletableDeferred<String>>()
    private var loadWaiter: CompletableDeferred<Unit>? = null

    @Volatile
    private var closed = false

    private var webView: WebView? = null
    private var root: FrameLayout? = null
    private var pageTitle: String? = null

    val view: FrameLayout? get() = root

    private val nativeBridge = object : Any() {
        @JavascriptInterface
        fun evalDone(id: String, payloadJson: String) {
            pendingEvals.remove(id)?.complete(payloadJson)
        }

        @JavascriptInterface
        fun postFetch(requestId: String, requestJson: String) {
            scope.launch { handleFetch(requestId, requestJson) }
        }
    }

    private fun handleFetch(requestId: String, requestJson: String) {
        val result = JSONObject()
        try {
            val req = JSONObject(requestJson)
            val url = req.optString("url")
            val uri = Uri.parse(url)
            val host = uri.host?.lowercase() ?: throw PluginError("invalid-argument", "地址不合法")
            if (uri.scheme != "https") throw PluginError("permission-denied", "只允许访问 https 地址")
            hostAllowed(url)
            val allowedByPage = fetchHosts.isEmpty() || fetchHosts.any { pattern ->
                val p = pattern.lowercase()
                host == p || host.endsWith(".$p")
            }
            if (!allowedByPage) throw PluginError("permission-denied", "页面没有访问 $host 的权限")

            val method = req.optString("method", "GET").ifBlank { "GET" }.uppercase()
            val headers = req.optJSONObject("headers") ?: JSONObject()
            val bodyText = req.opt("body")?.takeIf { it != JSONObject.NULL }?.toString()
            val builder = Request.Builder().url(url)
            var contentType: String? = null
            headers.keys().forEach { name ->
                val value = headers.opt(name)?.toString() ?: return@forEach
                if (name.equals("content-type", true)) contentType = value
                runCatching { builder.header(name, value) }
            }
            val requiresBody = method != "GET" && method != "HEAD"
            val body = if (requiresBody) {
                (bodyText ?: "").toRequestBody((contentType ?: "application/json; charset=utf-8").toMediaTypeOrNull())
            } else null
            builder.method(method, body)
            val response = client.newCall(builder.build()).execute()
            response.use { resp ->
                val text = resp.body?.string().orEmpty()
                val headerObj = JSONObject()
                resp.headers.names().forEach { name ->
                    resp.headers.values(name).firstOrNull()?.let { headerObj.put(name, it) }
                }
                result.put("ok", true)
                    .put("status", resp.code)
                    .put("url", resp.request.url.toString())
                    .put("headers", headerObj)
                    .put("body", text)
            }
        } catch (t: Throwable) {
            result.put("ok", false)
                .put("message", t.message ?: t::class.java.simpleName)
        }
        val payload = result.toString()
        main.post {
            val wv = webView ?: return@post
            if (closed) return@post
            wv.evaluateJavascript(
                "(function(){try{window.__codaPageFetchResolve&&window.__codaPageFetchResolve(" +
                    JSONObject.quote(requestId) + "," + JSONObject.quote(payload) +
                    ");}catch(e){}})()",
                null,
            )
        }
    }

    private val clientWrapper = object : WebViewClient() {
        override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
            super.onPageStarted(view, url, favicon)
        }

        override fun onPageFinished(view: WebView?, url: String?) {
            super.onPageFinished(view, url)
            val wv = view ?: return
            wv.evaluateJavascript(SHIM_JS, null)
            runCatching { CookieManager.getInstance().flush() }
            loadWaiter?.let { waiter ->
                loadWaiter = null
                if (!waiter.isCompleted) waiter.complete(Unit)
            }
        }

        override fun onReceivedError(view: WebView?, request: WebResourceRequest?, error: WebResourceError?) {
            super.onReceivedError(view, request, error)
            if (request?.isForMainFrame == true) {
                loadWaiter?.let { waiter ->
                    loadWaiter = null
                    if (!waiter.isCompleted) waiter.complete(Unit)
                }
            }
        }
    }

    private suspend fun initialize(): PluginWebPage = withContext(Dispatchers.Main) {
        val wv = WebView(appContext)
        wv.setBackgroundColor(android.graphics.Color.WHITE)
        wv.addJavascriptInterface(nativeBridge, "CodaPageNative")
        CookieManager.getInstance().setAcceptCookie(true)
        CookieManager.getInstance().setAcceptThirdPartyCookies(wv, true)
        wv.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            databaseEnabled = true
            javaScriptCanOpenWindowsAutomatically = false
            setSupportMultipleWindows(false)
            cacheMode = WebSettings.LOAD_DEFAULT
            mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
            mediaPlaybackRequiresUserGesture = false
            this.userAgentString = userAgent ?: this.userAgentString
        }
        wv.webViewClient = clientWrapper
        val container = FrameLayout(appContext)
        container.addView(wv, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        webView = wv
        root = container
        this@PluginWebPage
    }

    suspend fun load() {
        if (closed) throw PluginError("cancelled", "页面已关闭")
        val waiter = CompletableDeferred<Unit>()
        withContext(Dispatchers.Main) {
            loadWaiter = waiter
            val wv = webView ?: throw PluginError("page-lost", "页面不可用")
            wv.loadUrl(initialUrl, mapOf("Accept-Language" to "zh-CN,zh;q=0.9,en;q=0.8"))
        }
        waiter.await()
    }

    suspend fun evaluate(script: String, args: JSONObject?): Any? {
        if (closed) throw PluginError("cancelled", "页面已关闭")
        val wv = webView ?: throw PluginError("page-lost", "页面不可用")
        val id = "e" + evalSeq.incrementAndGet()
        val deferred = CompletableDeferred<String>()
        pendingEvals[id] = deferred
        val names = mutableListOf<String>()
        val values = JSONArray()
        val argNames = Regex("^[A-Za-z_$][A-Za-z0-9_$]*$")
        if (args != null) {
            val keys = args.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                if (!argNames.matches(key)) continue
                names += key
                values.put(args.opt(key) ?: JSONObject.NULL)
            }
        }
        val fn = "async function(" + names.joinToString(",") + ") {\n" + script + "\n}"
        val wrapped = buildString {
            append("(function(){var __args=").append(values.toString()).append(";")
            append("var __fn=").append(fn).append(";")
            append("Promise.resolve().then(function(){return __fn.apply(null,__args);}).then(")
            append("function(v){CodaPageNative.evalDone(").append(JSONObject.quote(id))
                .append(",JSON.stringify({ok:true,value:v===undefined?null:v}));},")
            append("function(e){CodaPageNative.evalDone(").append(JSONObject.quote(id))
                .append(",JSON.stringify({ok:false,error:{code:(e&&e.code)||'script',message:(e&&e.message)||String(e)}}));}")
            append(");})()")
        }
        withContext(Dispatchers.Main) {
            wv.evaluateJavascript(wrapped, null)
        }
        val payload = try {
            deferred.await()
        } finally {
            pendingEvals.remove(id)
        }
        val obj = runCatching { JSONObject(payload) }.getOrNull()
            ?: throw PluginError("script", "页面脚本没有返回结果")
        if (!obj.optBoolean("ok", false)) {
            val err = obj.optJSONObject("error")
            throw PluginError(err?.optString("code")?.takeIf { it.isNotBlank() } ?: "script", err?.optString("message") ?: "页面脚本执行失败")
        }
        return when (val value = obj.opt("value")) {
            null, JSONObject.NULL -> null
            else -> value
        }
    }

    suspend fun runScript(path: String) {
        if (closed) throw PluginError("cancelled", "页面已关闭")
        if (path.contains("..") || path.startsWith("/")) throw PluginError("invalid-argument", "脚本路径不合法")
        val file = File(pluginDir, path)
        if (!file.canonicalPath.startsWith(pluginDir.canonicalPath)) throw PluginError("invalid-argument", "脚本路径不合法")
        if (!file.isFile) throw PluginError("file", "找不到脚本文件 $path")
        val code = file.readText(Charsets.UTF_8)
        val wv = webView ?: throw PluginError("page-lost", "页面不可用")
        suspendCancellableCoroutine<Unit> { cont ->
            main.post {
                wv.evaluateJavascript(code, ValueCallback { if (cont.isActive) cont.resume(Unit) })
            }
        }
    }

    suspend fun cookies(): JSONArray = withContext(Dispatchers.Main) {
        runCatching { CookieManager.getInstance().flush() }
        val url = webView?.url?.takeIf { it.startsWith("http") } ?: initialUrl
        val header = CookieManager.getInstance().getCookie(url).orEmpty()
        val host = runCatching { Uri.parse(url).host }.getOrNull() ?: "qishui.com"
        val arr = JSONArray()
        header.split(';').forEach { part ->
            val trimmed = part.trim()
            if (trimmed.isEmpty()) return@forEach
            val name = trimmed.substringBefore('=')
            if (name.isBlank()) return@forEach
            val value = trimmed.substringAfter('=', "")
            val labels = host.split('.').filter { it.isNotBlank() }
            val cookieDomain = when {
                labels.size >= 2 -> "." + labels.takeLast(2).joinToString(".")
                else -> "." + host
            }
            arr.put(
                JSONObject()
                    .put("name", name)
                    .put("value", value)
                    .put("domain", cookieDomain)
                    .put("path", "/")
                    .put("secure", true)
                    .put("httpOnly", false),
            )
        }
        arr
    }

    suspend fun show(title: String?) = withContext(Dispatchers.Main) {
        if (closed) throw PluginError("cancelled", "页面已关闭")
        pageTitle = title?.takeIf { it.isNotBlank() } ?: "验证"
        PluginPageBus.show(this@PluginWebPage)
    }

    suspend fun hide() = withContext(Dispatchers.Main) {
        PluginPageBus.hide(this@PluginWebPage)
    }

    val title: String get() = pageTitle ?: "验证"

    /** 用户点关闭：页面监听 window 的 coda:dismiss，然后隐藏。 */
    suspend fun dismissByUser() = withContext(Dispatchers.Main) {
        webView?.let { wv ->
            wv.evaluateJavascript("window.dispatchEvent(new Event('coda:dismiss'))", null)
        }
        PluginPageBus.hide(this@PluginWebPage)
    }

    suspend fun close() {
        closed = true
        pendingEvals.values.forEach { it.completeExceptionally(PluginError("cancelled", "页面已关闭")) }
        pendingEvals.clear()
        withContext(Dispatchers.Main) {
            PluginPageBus.hide(this@PluginWebPage)
            val wv = webView
            webView = null
            runCatching {
                (wv?.parent as? ViewGroup)?.removeView(wv)
                wv?.stopLoading()
                wv?.destroy()
            }
        }
    }

    companion object {
        suspend fun open(
            context: Context,
            pluginDir: File,
            client: OkHttpClient,
            pageId: String,
            url: String,
            userAgent: String?,
            fetchHosts: Set<String>,
            hostAllowed: (String) -> Unit,
        ): PluginWebPage {
            val page = PluginWebPage(
                appContext = context.applicationContext,
                pluginDir = pluginDir,
                client = client,
                pageId = pageId,
                initialUrl = url,
                userAgent = userAgent,
                fetchHosts = fetchHosts,
                hostAllowed = hostAllowed,
            )
            page.initialize()
            page.load()
            return page
        }

        private val SHIM_JS = """
            (function(){
              if (window.__codaPageFetchInstalled) return;
              window.__codaPageFetchInstalled = true;
              var seq = 0;
              var pending = {};
              window.__codaPageFetchResolve = function(id, json){
                var p = pending[id];
                if (!p) return;
                delete pending[id];
                try {
                  var d = JSON.parse(json);
                  if (d.ok) p.resolve({status:d.status, headers:d.headers || {}, body:d.body || '', url:d.url || ''});
                  else p.reject(new Error(d.message || 'network'));
                } catch (e) { p.reject(e); }
              };
              var handler = { postMessage: function(request){
                var id = 'f' + (++seq);
                return new Promise(function(resolve, reject){
                  pending[id] = {resolve: resolve, reject: reject};
                  try { CodaPageNative.postFetch(id, JSON.stringify(request || {})); }
                  catch (e) { delete pending[id]; reject(e); }
                });
              }};
              window.webkit = window.webkit || {};
              window.webkit.messageHandlers = window.webkit.messageHandlers || {};
              window.webkit.messageHandlers.codaFetch = handler;
            })();
        """.trimIndent()
    }
}

/** 插件后台页面与界面之间的桥：页面调用 show() 后悬浮在登录页之上。 */
object PluginPageBus {
    private val _visible = kotlinx.coroutines.flow.MutableStateFlow<PluginWebPage?>(null)
    val visible: kotlinx.coroutines.flow.StateFlow<PluginWebPage?> = _visible

    fun show(page: PluginWebPage) { _visible.value = page }
    fun hide(page: PluginWebPage) { if (_visible.value === page) _visible.value = null }
}