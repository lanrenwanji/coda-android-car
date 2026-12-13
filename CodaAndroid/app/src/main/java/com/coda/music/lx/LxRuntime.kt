package com.coda.music.lx

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.os.Handler
import android.os.Looper
import android.util.Base64
import android.util.Log
import android.webkit.JavascriptInterface
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.Headers
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * 一条自定义音源脚本的运行时：一个隐藏 WebView 跑 LX Music 用户 API。
 *
 * 脚本只看到 `globalThis.lx`（由 assets/lx/prelude.js 注入），网络与
 * md5/AES/RSA 通过 `__lxHost` 回到这里；宿主调用脚本用 `__lxNative`。
 */
class LxRuntime(
    private val context: Context,
    private val source: LxSource,
) {
    private val main = Handler(Looper.getMainLooper())
    private val pendingCalls = ConcurrentHashMap<String, CompletableDeferred<String>>()
    private val requests = ConcurrentHashMap<String, okhttp3.Call>()
    private var webView: WebView? = null
    private var initSignal: CompletableDeferred<Map<String, List<String>>>? = null
    private var pageSignal: CompletableDeferred<Unit>? = null
    private var callSeq = 0

    @Volatile
    private var ready = false

    @Volatile
    var lastUpdateNotice: String? = null
        private set

    private val tag get() = "CodaLx/${source.name}"

    /** 加载脚本，等它发出 `inited`，返回平台 → 音质。 */
    suspend fun load(timeoutMs: Long = INIT_TIMEOUT_MS): Map<String, List<String>> {
        val web = withContext { createWebView() }
        // 必须等 host.html 加载完（prelude.js 提供 globalThis.lx）再执行脚本，
        // 否则脚本在 about:blank 上跑，拿不到 lx 会直接崩在首行解构。
        val page = pageSignal
        if (page != null) withTimeoutOrNull(PAGE_TIMEOUT_MS) { page.await() }
        val signal = CompletableDeferred<Map<String, List<String>>>()
        initSignal = signal
        withContext { inject(web) }
        val capabilities = withTimeoutOrNull(timeoutMs) { signal.await() }
            ?: run {
                close()
                throw IllegalStateException("脚本未在限定时间内完成初始化")
            }
        return capabilities
    }

    /** 让脚本解析一首歌的播放地址。 */
    suspend fun musicUrl(platform: String, quality: String, musicInfo: JSONObject): String {
        val web = webView ?: throw IllegalStateException("音源脚本未加载")
        val id = "c${++callSeq}"
        val deferred = CompletableDeferred<String>()
        pendingCalls[id] = deferred
        val payload = JSONObject().apply {
            put("id", id)
            put("source", platform)
            put("action", "musicUrl")
            put("info", JSONObject().put("type", quality).put("musicInfo", musicInfo))
        }
        val script = "(function(){try{__lxNative('call', ${JSONObject.quote(payload.toString())});return 1}catch(e){return 'err:'+(e&&e.message)}})()"
        post { web.evaluateJavascript(script, null) }
        val result = try {
            withTimeoutOrNull(CALL_TIMEOUT_MS) { deferred.await() }
        } finally {
            pendingCalls.remove(id)
        }
        return result ?: throw IllegalStateException("音源请求超时")
    }

    fun close() {
        ready = false
        requests.values.forEach { runCatching { it.cancel() } }
        requests.clear()
        pendingCalls.values.forEach { it.cancel() }
        pendingCalls.clear()
        val web = webView
        webView = null
        main.post {
            runCatching {
                web?.removeJavascriptInterface("__lxHost")
                web?.destroy()
            }
        }
    }

    // ------------------------------------------------------------------ webview

    @SuppressLint("SetJavaScriptEnabled")
    private fun createWebView(): WebView {
        val web = WebView(context)
        web.setBackgroundColor(Color.TRANSPARENT)
        web.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            allowFileAccess = true
            allowContentAccess = false
            // 脚本自己的网络请求都走原生 OkHttp，WebView 只跑逻辑。
            blockNetworkLoads = true
            cacheMode = WebSettings.LOAD_NO_CACHE
            mediaPlaybackRequiresUserGesture = false
            javaScriptCanOpenWindowsAutomatically = false
            setSupportZoom(false)
        }
        web.addJavascriptInterface(Bridge(), "__lxHost")
        val page = CompletableDeferred<Unit>()
        pageSignal = page
        web.webChromeClient = object : android.webkit.WebChromeClient() {
            override fun onConsoleMessage(message: android.webkit.ConsoleMessage): Boolean {
                Log.d(tag, "[js] ${message.message()} @${message.lineNumber()}")
                return true
            }
        }
        web.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean = true

            override fun onPageFinished(view: WebView, url: String) {
                if (!page.isCompleted) page.complete(Unit)
            }

            override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
                if (request.isForMainFrame) {
                    Log.e(tag, "[runtime] 无法加载音源运行环境：${error.description}")
                }
            }
        }
        webView = web
        web.loadUrl(
            "file:///android_asset/lx/host.html",
        )
        Log.d(tag, "[runtime] create webview")
        return web
    }

    private fun inject(web: WebView) {
        val info = JSONObject().apply {
            put("name", source.name)
            put("description", source.summary)
            put("version", source.version)
            put("author", source.author)
            put("homepage", source.homepage)
            put("rawScript", source.script)
        }
        val prelude = "(function(){window.__lxKey=${JSONObject.quote(KEY)};" +
            "window.__lxInfo=${info};})()"
        web.evaluateJavascript(prelude, null)
        // 脚本可能很大，分片拼装后再执行。
        val code = source.script
        if (code.length <= CHUNK) {
            web.evaluateJavascript(code, null)
        } else {
            web.evaluateJavascript("window.__parts=[]", null)
            code.chunked(CHUNK).forEach { chunk ->
                web.evaluateJavascript("window.__parts.push(${JSONObject.quote(chunk)})", null)
            }
            web.evaluateJavascript("(function(){var s=document.createElement('script');s.textContent=window.__parts.join('');document.head.appendChild(s);window.__parts=[];})()", null)
        }
    }

    private fun post(block: () -> Unit) = main.post { runCatching { block() }.onFailure { Log.e(tag, "[runtime] ${it.message}") } }

    private fun deliver(action: String, payload: JSONObject) {
        val web = webView ?: return
        val script = "(function(){try{__lxNative(${JSONObject.quote(action)}, ${JSONObject.quote(payload.toString())});return 1}catch(e){return 'err:'+(e&&e.message)}})()"
        post { web.evaluateJavascript(script, null) }
    }

    private suspend fun <T> withContext(block: () -> T): T = suspendCancellableCoroutine { cont ->
        main.post {
            runCatching { block() }
                .onSuccess { cont.resume(it) }
                .onFailure { cont.resumeWithException(it) }
        }
    }

    // ------------------------------------------------------------------- bridge

    inner class Bridge {

        @JavascriptInterface
        fun send(key: String, action: String, payloadJson: String) {
            if (key != KEY) return
            val data = runCatching { JSONObject(payloadJson) }.getOrElse { JSONObject() }
            when (action) {
                "inited" -> {
                    val capabilities = linkedMapOf<String, List<String>>()
                    val sources = data.optJSONObject("sources") ?: JSONObject()
                    sources.keys().forEach { platform ->
                        val entry = sources.optJSONObject(platform) ?: return@forEach
                        capabilities[platform] = entry.optJSONArray("qualitys")?.let { arr ->
                            (0 until arr.length()).map { arr.optString(it) }
                        } ?: emptyList()
                    }
                    ready = true
                    initSignal?.complete(capabilities)
                    Log.d(tag, "[runtime] inited ${capabilities.keys}")
                }
                "reply" -> {
                    val id = data.optString("id")
                    val deferred = pendingCalls.remove(id) ?: return
                    if (data.optBoolean("ok", false)) {
                        deferred.complete(data.optString("url"))
                    } else {
                        deferred.completeExceptionally(IllegalStateException(data.optString("error", "音源没有返回有效地址")))
                    }
                }
                "request" -> perform(data)
                "cancel" -> requests.remove(data.optString("id"))?.cancel()
                "updateAlert" -> lastUpdateNotice = data.optString("log").takeIf { it.isNotBlank() }
            }
        }

        @JavascriptInterface
        fun setTimeout(key: String, id: Int, delay: Int): Boolean {
            if (key != KEY) return false
            main.postDelayed({
                deliver("timer", JSONObject().put("id", id))
            }, delay.toLong().coerceIn(0, 600_000))
            return true
        }

        @JavascriptInterface
        fun md5(text: String): String = md5Hex(text)

        @JavascriptInterface
        fun aesEncrypt(dataBase64: String, keyBase64: String, ivBase64: String, mode: String): String =
            runCatching { aes(dataBase64, keyBase64, ivBase64, mode) }.getOrNull().orEmpty()

        @JavascriptInterface
        fun rsaEncrypt(dataBase64: String, publicKey: String): String =
            runCatching { rsa(dataBase64, publicKey) }.getOrNull().orEmpty()
    }

    // ------------------------------------------------------------------ network

    private fun perform(data: JSONObject) {
        val id = data.optString("id")
        val rawUrl = data.optString("url")
        val url = runCatching { rawUrl.toHttpUrlOrNull() }.getOrNull()
        if (url == null) {
            deliver("response", JSONObject().put("id", id).put("error", "Invalid URL"))
            return
        }
        val method = data.optString("method", "GET").uppercase()
        val headers = Headers.Builder()
        data.optJSONObject("headers")?.let { h ->
            h.keys().forEach { key ->
                val value = h.opt(key)
                if (value != null && value != JSONObject.NULL) headers.add(key, value.toString())
            }
        }
        if (headers["User-Agent"] == null) headers.add("User-Agent", USER_AGENT)

        var body: okhttp3.RequestBody? = null
        when {
            data.opt("body") != null && data.opt("body") != JSONObject.NULL -> {
                val raw = data.opt("body")
                val text = if (raw is String) raw else raw.toString()
                body = text.toRequestBody(headers["Content-Type"]?.toMediaTypeOrNull())
                if (headers["Content-Type"] == null) headers.add("Content-Type", "application/json; charset=utf-8")
            }
            data.optJSONObject("form") != null -> {
                val form = data.optJSONObject("form")!!
                val pairs = form.keys().asSequence().map { key ->
                    URLEncoder.encode(key, "UTF-8") + "=" + URLEncoder.encode(form.optString(key), "UTF-8")
                }.toList()
                body = pairs.joinToString("&").toRequestBody("application/x-www-form-urlencoded; charset=utf-8".toMediaTypeOrNull())
            }
            data.opt("formData") != null && data.opt("formData") != JSONObject.NULL -> {
                val text = data.opt("formData").toString()
                body = text.toRequestBody("application/x-www-form-urlencoded; charset=utf-8".toMediaTypeOrNull())
            }
        }

        val timeout = data.optInt("timeout", 0).let { if (it in 1..60_000) it.toLong() else 20_000L }
        val client = httpClient.newBuilder()
            .callTimeout(timeout, TimeUnit.MILLISECONDS)
            .build()
        val request = Request.Builder().url(url).headers(headers.build())
            .method(method, if (method == "GET" || method == "HEAD") null else (body ?: "".toRequestBody(null)))
            .build()

        val call = client.newCall(request)
        requests[id] = call
        val binary = data.optBoolean("binary", false)
        call.enqueue(object : okhttp3.Callback {
            override fun onFailure(c: okhttp3.Call, e: java.io.IOException) {
                if (requests.remove(id) == null) return
                deliver("response", JSONObject().put("id", id).put("error", e.message ?: "网络请求失败"))
            }

            override fun onResponse(c: okhttp3.Call, response: okhttp3.Response) {
                response.use { res ->
                    val bytes = runCatching { res.body?.bytes() ?: ByteArray(0) }.getOrDefault(ByteArray(0))
                    if (requests.remove(id) == null) return
                    val headersJson = JSONObject()
                    res.headers.names().forEach { name ->
                        headersJson.put(name.lowercase(), res.headers.values(name).joinToString(", "))
                    }
                    val payload = JSONObject().apply {
                        put("statusCode", res.code)
                        put("statusMessage", res.message)
                        put("headers", headersJson)
                        if (binary) {
                            put("bodyBase64", Base64.encodeToString(bytes, Base64.NO_WRAP))
                        } else {
                            put("body", bytes.toString(Charsets.UTF_8))
                        }
                    }
                    Log.d(tag, "[net] $method ${res.code} ${res.request.url}")
                    deliver("response", JSONObject().put("id", id).put("response", payload))
                }
            }
        })
    }

    // -------------------------------------------------------------- crypto/等

    private fun md5Hex(text: String): String {
        val digest = java.security.MessageDigest.getInstance("MD5")
        return digest.digest(text.toByteArray()).joinToString("") { "%02x".format(it) }
    }

    /** LX 的 aesEncrypt：CBC 用 PKCS#7，ECB 不补位。 */
    private fun aes(dataBase64: String, keyBase64: String, ivBase64: String, mode: String): String {
        val data = Base64.decode(dataBase64, Base64.DEFAULT)
        val key = Base64.decode(keyBase64, Base64.DEFAULT)
        val cbc = mode.lowercase().contains("cbc")
        val cipher = Cipher.getInstance(if (cbc) "AES/CBC/PKCS5Padding" else "AES/ECB/NoPadding")
        val keySpec = SecretKeySpec(key, "AES")
        if (cbc) {
            val iv = if (ivBase64.isBlank()) ByteArray(16) else Base64.decode(ivBase64, Base64.DEFAULT)
            cipher.init(Cipher.ENCRYPT_MODE, keySpec, IvParameterSpec(iv))
        } else {
            cipher.init(Cipher.ENCRYPT_MODE, keySpec)
        }
        return Base64.encodeToString(cipher.doFinal(data), Base64.NO_WRAP)
    }

    /** LX 的 rsaEncrypt：裸 RSA（无 PKCS#1 padding），左侧补零到模长。 */
    private fun rsa(dataBase64: String, publicKey: String): String {
        val body = publicKey
            .replace("-----BEGIN PUBLIC KEY-----", "")
            .replace("-----END PUBLIC KEY-----", "")
            .filterNot { it.isWhitespace() }
        val der = Base64.decode(body, Base64.DEFAULT)
        val spec = java.security.spec.X509EncodedKeySpec(der)
        val key = java.security.KeyFactory.getInstance("RSA").generatePublic(spec)
        val cipher = Cipher.getInstance("RSA/ECB/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key)
        val input = Base64.decode(dataBase64, Base64.DEFAULT)
        val blockSize = (key as java.security.interfaces.RSAPublicKey).modulus.bitLength() / 8
        val padded = ByteArray(blockSize)
        val offset = blockSize - input.size
        if (offset >= 0) input.copyInto(padded, offset) else input.copyInto(padded, 0, -offset)
        return Base64.encodeToString(cipher.doFinal(padded), Base64.NO_WRAP)
    }

    companion object {
        private const val KEY = "lx-runtime"
        private const val CHUNK = 200_000
        private const val INIT_TIMEOUT_MS = 12_000L
        private const val PAGE_TIMEOUT_MS = 5_000L
        private const val CALL_TIMEOUT_MS = 20_000L
        private const val USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36"

        private val httpClient: OkHttpClient by lazy {
            OkHttpClient.Builder()
                .connectTimeout(15, TimeUnit.SECONDS)
                .readTimeout(30, TimeUnit.SECONDS)
                .writeTimeout(30, TimeUnit.SECONDS)
                .followRedirects(true)
                .build()
        }
    }
}
