package com.coda.music.plugin

import android.content.Context
import android.content.Intent
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import android.util.Base64
import android.webkit.JavascriptInterface
import android.webkit.WebView
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.Headers
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong
import java.net.URI
import java.net.URLEncoder
import java.math.BigInteger
import java.security.KeyFactory
import java.security.MessageDigest
import java.security.spec.RSAPublicKeySpec
import java.security.spec.X509EncodedKeySpec
import java.security.SecureRandom
import java.util.UUID
import java.util.concurrent.TimeUnit
import java.util.zip.GZIPInputStream
import java.util.zip.Inflater
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Native side of the JavaScript bridge. Every `coda.*` call from a plugin lands
 * here: synchronous calls return immediately, async calls resolve the JS Promise
 * through `__codaAsync` once the work is done off the bridge thread.
 */
class HostBridge(
    private val context: Context,
    private val manifest: PluginManifest,
    private val store: PluginStore,
    private val scope: CoroutineScope,
    private val onLog: (level: String, message: String) -> Unit,
    private val onToast: (String) -> Unit,
    private val onSourceRegistered: (sourceId: String, capabilities: JSONObject, changed: Boolean) -> Unit,
    private val onBootResult: (error: String?) -> Unit,
) {
    @Volatile
    var webView: WebView? = null


    private val storage = store.storageSnapshot(manifest.id)
    private val secrets = store.secretSnapshot(manifest.id)
    private val locales = loadLocales()
    val cookieJar = PluginCookieJar(context, manifest.id)

    private val client: OkHttpClient = OkHttpClient.Builder()
        .cookieJar(cookieJar)
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    private val languageTag: String
        get() = java.util.Locale.getDefault().toLanguageTag()

    // ------------------------------------------------------------- entrypoints

    @JavascriptInterface
    fun sync(name: String, argsJson: String): String {
        return try {
            val args = runCatching { JSONObject(argsJson.ifBlank { "{}" }) }.getOrDefault(JSONObject())
            ok(handleSync(name, args))
        } catch (t: Throwable) {
            fail(codeOf(t), t.message ?: t::class.java.simpleName)
        }
    }

    @JavascriptInterface
    fun async(name: String, requestId: String, argsJson: String) {
        val args = runCatching { JSONObject(argsJson.ifBlank { "{}" }) }.getOrDefault(JSONObject())
        android.util.Log.d("CodaPlugin/${manifest.id}", "[async] $name $requestId")
        scope.launch(Dispatchers.IO) {
            val payload = try {
                ok(handleAsync(name, args))
            } catch (t: Throwable) {
                fail(codeOf(t), t.message ?: t::class.java.simpleName)
            }
            deliver(requestId, payload)
        }
    }

    @JavascriptInterface
    fun jsDone(requestId: String, payloadJson: String) {
        android.util.Log.d("CodaPlugin/${manifest.id}", "[async] jsDone $requestId ${payloadJson.take(100)}")
        onJsDone?.invoke(requestId, payloadJson)
    }

    var onJsDone: ((String, String) -> Unit)? = null

    private fun deliver(requestId: String, payload: String) {
        val wv = webView ?: run {
            android.util.Log.d("CodaPlugin/${manifest.id}", "[async] webview gone $requestId")
            return
        }
        android.util.Log.d("CodaPlugin/${manifest.id}", "[async] done $requestId ${payload.take(120)}")
        val script = "(function(){try{__codaAsync(${JSONObject.quote(requestId)}, ${JSONObject.quote(payload)});return 'ok';}catch(e){return 'err:'+(e&&e.message);}})()"
        android.util.Log.d("CodaPlugin/${manifest.id}", "[async] post $requestId attached=${wv.isAttachedToWindow}")
        // 无窗口的隐藏 WebView 用 View.post 会把任务排进“attached 之后再跑”的队列，永远不执行；
        // 必须直接投递到主线程 Handler。
        android.os.Handler(android.os.Looper.getMainLooper()).post {
            android.util.Log.d("CodaPlugin/${manifest.id}", "[async] eval $requestId")
            runCatching {
                wv.evaluateJavascript(script) { result ->
                    android.util.Log.d("CodaPlugin/${manifest.id}", "[async] delivered $requestId -> $result")
                }
            }.onFailure {
                android.util.Log.d("CodaPlugin/${manifest.id}", "[async] deliver failed $requestId ${it.message}")
            }
        }
    }

    private fun ok(value: Any?): String =
        JSONObject().put("ok", true).put("value", value ?: JSONObject.NULL).toString()

    private fun fail(code: String, message: String): String =
        JSONObject().put("ok", false).put(
            "error",
            JSONObject().put("code", code).put("message", message),
        ).toString()

    private fun codeOf(t: Throwable): String = when (t) {
        is PluginError -> t.code
        is SecurityException -> "permission-denied"
        else -> "script"
    }

    // ------------------------------------------------------------ sync dispatch

    private fun handleSync(name: String, args: JSONObject): Any? = when (name) {
        "host.version" -> HOST_VERSION
        "device.info" -> JSONObject().apply {
            put("platform", "android")
            put("osVersion", Build.VERSION.RELEASE)
            put("appVersion", HOST_VERSION)
            put("language", languageTag)
            put("deviceId", store.pluginPrefs(manifest.id).getString("deviceId", null)
                ?: UUID.randomUUID().toString().also {
                    store.pluginPrefs(manifest.id).edit().putString("deviceId", it).apply()
                })
        }
        "storage.snapshot" -> synchronized(storage) { JSONObject(storage.toString()) }
        "storage.set" -> {
            synchronized(storage) {
                storage.put(args.optString("key"), JsonCodecCompat.toJson(args.opt("value")))
                if (storage.toString().toByteArray().size > 4 * 1024 * 1024) {
                    throw PluginError("storage-full", "插件存储已超过 4 MB")
                }
                store.saveStorage(manifest.id, storage)
            }
            null
        }
        "storage.remove" -> {
            synchronized(storage) {
                storage.remove(args.optString("key"))
                store.saveStorage(manifest.id, storage)
            }
            null
        }
        "secrets.get" -> {
            val slot = args.optString("slot")
            requireSecretSlot(slot)
            synchronized(secrets) { secrets.opt(slot) }
        }
        "secrets.set" -> {
            val slot = args.optString("slot")
            requireSecretSlot(slot)
            synchronized(secrets) {
                secrets.put(slot, args.opt("value"))
                store.saveSecrets(manifest.id, secrets)
            }
            null
        }
        "secrets.remove" -> {
            val slot = args.optString("slot")
            requireSecretSlot(slot)
            synchronized(secrets) {
                secrets.remove(slot)
                store.saveSecrets(manifest.id, secrets)
            }
            null
        }
        "crypto.hash" -> hash(args)
        "crypto.hmac" -> hmac(args)
        "crypto.aes" -> aes(args)
        "crypto.random" -> {
            val length = args.optInt("length", 16).coerceIn(1, 1024)
            val bytes = ByteArray(length)
            SecureRandom().nextBytes(bytes)
            Base64.encodeToString(bytes, Base64.NO_WRAP)
        }
        "crypto.rsa.encrypt" -> rsaEncrypt(args)
        "crypto.uuid" -> UUID.randomUUID().toString()
        "codec.base64.encode" -> {
            val bytes = readBytes(args.opt("data"))
            val flags = Base64.NO_WRAP or if (args.optBoolean("url")) Base64.URL_SAFE else 0
            Base64.encodeToString(bytes, flags)
        }
        "codec.base64.decode" -> {
            val text = args.optString("text")
            Base64.encodeToString(decodeBase64(text), Base64.NO_WRAP)
        }
        "codec.hex.encode" -> readBytes(args.opt("data")).joinToString("") { "%02x".format(it) }
        "codec.hex.decode" -> Base64.encodeToString(decodeHex(args.optString("text")), Base64.NO_WRAP)
        "codec.gzip.decompress" -> {
            val bytes = readBytes(args.opt("data"))
            val out = ByteArrayOutputStream()
            GZIPInputStream(bytes.inputStream()).use { it.copyTo(out) }
            Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
        }
        "codec.zlib.inflate" -> Base64.encodeToString(inflate(readBytes(args.opt("data")), args.optString("mode")), Base64.NO_WRAP)
        "codec.zlib.deflate" -> Base64.encodeToString(deflate(readBytes(args.opt("data")), args.optString("mode")), Base64.NO_WRAP)
        "codec.concat" -> {
            val out = ByteArrayOutputStream()
            val parts = args.optJSONArray("parts") ?: JSONArray()
            for (i in 0 until parts.length()) out.write(readBytes(parts.opt(i)))
            Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
        }
        "i18n.text" -> i18nText(args.optString("key"), args.optJSONObject("values"))
        "log.write" -> {
            onLog(args.optString("level", "info"), args.optString("message"))
            null
        }
        "ui.toast" -> {
            onToast(args.optString("text"))
            null
        }
        "ui.open" -> {
            val url = args.optString("url")
            if (url.startsWith("http")) {
                runCatching {
                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }
            }
            null
        }
        "sources.registered" -> {
            onSourceRegistered(args.optString("id"), args.optJSONObject("capabilities") ?: JSONObject(), false)
            null
        }
        "sources.changed" -> {
            onSourceRegistered(args.optString("id"), args.optJSONObject("capabilities") ?: JSONObject(), true)
            null
        }
        "boot.started" -> null
        "boot.ok" -> {
            onBootResult(null)
            null
        }
        "boot.error" -> {
            onBootResult(args.optString("message", "插件启动失败"))
            null
        }
        "net.cookies.list" -> cookieJar.list(args.textOrNull("domain"))
        "net.cookies.get" -> cookieJar.get(args.optString("name"), args.textOrNull("domain"))
        "net.cookies.set" -> {
            val cookie = args.optJSONObject("cookie") ?: throw PluginError("invalid-argument", "缺少 cookie 参数")
            cookieJar.set(cookie)
            null
        }
        "net.cookies.remove" -> {
            cookieJar.remove(args.textOrNull("name"), args.textOrNull("domain"))
            null
        }
        "net.cookies.clear" -> {
            cookieJar.clear()
            null
        }
        "decrypt.lyrics" -> throw PluginError("unsupported", "Android 版暂不支持插件歌词解密")
        else -> throw PluginError("unsupported", "未知的宿主调用 $name")
    }

    // ----------------------------------------------------------- async dispatch

    private suspend fun handleAsync(name: String, args: JSONObject): Any? = when (name) {
        "net.fetch" -> netFetch(args)
        // 需要网页验证的登录：交给界面开一个隔离 WebView，用户关掉后把 cookie 交回插件。
        "ui.openWebSession" -> openWebSession(args)
        "ui.openPage" -> openPage(args)
        "ui.pageLoad" -> { pageOf(args).load(); null }
        "ui.pageEvaluate" -> pageOf(args).evaluate(
            args.optString("script"),
            args.optJSONObject("args"),
        )
        "ui.pageRunScript" -> { pageOf(args).runScript(args.optString("path")); null }
        "ui.pageCookies" -> pageOf(args).cookies()
        "ui.pageShow" -> { pageOf(args).show(args.optString("title").takeIf { it.isNotBlank() }); null }
        "ui.pageHide" -> { pageOf(args).hide(); null }
        "ui.pageClose" -> {
            val id = args.optString("pageId")
            pages.remove(id)?.close()
            null
        }
        "files.pick" -> pickFile(args)
        "files.describe" -> describeFile(args)
        "files.read" -> readFile(args)
        else -> throw PluginError("unsupported", "未知的宿主异步调用 $name")
    }

    private val pickedFiles = ConcurrentHashMap<String, Uri>()
    private val fileHandleSeq = AtomicLong(0)

    private suspend fun pickFile(args: JSONObject): Any? {
        val types = args.optJSONArray("types")?.let { arr ->
            (0 until arr.length()).mapNotNull { arr.optString(it).takeIf { s -> s.isNotBlank() } }
        }.orEmpty()
        val request = FilePickBus.request(types)
        val uri = withTimeoutOrNull(120_000L) { request.result.await() }
        if (uri == null) {
            FilePickBus.complete(null)
            return null
        }
        runCatching {
            context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val handle = "file-${fileHandleSeq.incrementAndGet()}"
        if (pickedFiles.size > 32) pickedFiles.clear()
        pickedFiles[handle] = uri
        return handle
    }

    private fun fileUri(handle: String): Uri =
        pickedFiles[handle] ?: throw PluginError("file", "文件句柄已失效，请重新选择文件")

    private suspend fun describeFile(args: JSONObject): Any? {
        val uri = fileUri(args.optString("handle"))
        return kotlinx.coroutines.withContext(Dispatchers.IO) {
            var name = uri.lastPathSegment?.substringAfterLast('/') ?: "file"
            var size = -1L
            runCatching {
                context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        if (nameIndex >= 0) name = cursor.getString(nameIndex) ?: name
                        val sizeIndex = cursor.getColumnIndex(OpenableColumns.SIZE)
                        if (sizeIndex >= 0 && !cursor.isNull(sizeIndex)) size = cursor.getLong(sizeIndex)
                    }
                }
            }
            val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: ByteArray(0)
            if (size < 0) size = bytes.size.toLong()
            val digest = MessageDigest.getInstance("MD5").digest(bytes)
            val ext = name.substringAfterLast('.', "").lowercase()
            val audioExts = setOf("mp3", "flac", "m4a", "aac", "wav", "ogg", "opus", "ape", "wma", "alac")
            val result = JSONObject()
                .put("name", name)
                .put("extension", ext)
                .put("size", size)
                .put("md5", digest.joinToString("") { "%02x".format(it) })
                .put("isAudio", ext in audioExts)
            if (ext in audioExts) {
                runCatching {
                    val mmr = MediaMetadataRetriever()
                    try {
                        mmr.setDataSource(context, uri)
                        mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)?.takeIf { it.isNotBlank() }?.let { result.put("title", it) }
                        mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)?.takeIf { it.isNotBlank() }?.let { result.put("artist", it) }
                        mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM)?.takeIf { it.isNotBlank() }?.let { result.put("album", it) }
                        mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()?.let { result.put("durationMs", it) }
                    } finally {
                        runCatching { mmr.release() }
                    }
                }
            }
            result
        }
    }

    private suspend fun readFile(args: JSONObject): Any? {
        val uri = fileUri(args.optString("handle"))
        val offset = args.optLong("offset", 0L).coerceAtLeast(0L)
        val length = args.optLong("length", 4L * 1024 * 1024)
            .takeIf { it > 0 }?.coerceAtMost(16L * 1024 * 1024) ?: (4L * 1024 * 1024)
        return kotlinx.coroutines.withContext(Dispatchers.IO) {
            val out = ByteArrayOutputStream()
            context.contentResolver.openInputStream(uri)?.use { input ->
                var skipped = 0L
                while (skipped < offset) {
                    val s = input.skip(offset - skipped)
                    if (s <= 0) break
                    skipped += s
                }
                val buffer = ByteArray(64 * 1024)
                var remaining = length
                while (remaining > 0) {
                    val count = input.read(buffer, 0, minOf(buffer.size.toLong(), remaining).toInt())
                    if (count <= 0) break
                    out.write(buffer, 0, count)
                    remaining -= count
                }
            } ?: throw PluginError("file", "读取文件失败")
            Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
        }
    }

    private suspend fun openWebSession(args: JSONObject): Any? {
        val url = args.optString("url")
        if (!url.startsWith("http")) throw PluginError("invalid-argument", "openWebSession 需要 http(s) 地址")
        val request = WebSessionBus.create(args)
        onToast("请在窗口里完成登录")
        val result = request.result.await()
        return result.toJson()
    }

    // ------------------------------------------------------------ background web page

    private val pages = ConcurrentHashMap<String, PluginWebPage>()
    private val pageSeq = AtomicLong(0)

    private suspend fun openPage(args: JSONObject): Any? {
        val url = args.optString("url")
        if (!url.startsWith("https://")) throw PluginError("invalid-argument", "openPage 需要 https 地址")
        ensureHostAllowed(url)
        val fetchHosts = args.optJSONArray("fetchHosts")?.let { arr ->
            (0 until arr.length()).mapNotNull { i -> arr.optString(i).takeIf { it.isNotBlank() } }
        }.orEmpty()
        fetchHosts.forEach { host ->
            ensureHostAllowed("https://$host/")
        }
        val id = "page-${pageSeq.incrementAndGet()}"
        val page = PluginWebPage.open(
            context = context,
            pluginDir = store.directoryOf(manifest.id),
            client = client,
            pageId = id,
            url = url,
            userAgent = args.optString("userAgent").takeIf { it.isNotBlank() },
            fetchHosts = fetchHosts.toSet(),
            hostAllowed = { ensureHostAllowed(it) },
        )
        pages[id] = page
        return id
    }

    private fun pageOf(args: JSONObject): PluginWebPage {
        val id = args.optString("pageId")
        return pages[id] ?: throw PluginError("cancelled", "页面已关闭")
    }

    // ------------------------------------------------------------------- network

    private fun netFetch(args: JSONObject): JSONObject {
        val rawUrl = args.optString("url")
        if (rawUrl.isBlank()) throw PluginError("invalid-argument", "url 不能为空")
        var url = rawUrl
        args.optJSONObject("query")?.let { query ->
            val joiner = if (url.contains('?')) "&" else "?"
            val pairs = mutableListOf<String>()
            query.keys().forEach { key ->
                val value = query.opt(key)
                if (value == null || value == JSONObject.NULL) return@forEach
                val text = if (value is JSONArray) value.toString() else value.toString()
                pairs += "${URLEncoder.encode(key, "UTF-8")}=${URLEncoder.encode(text, "UTF-8")}"
            }
            if (pairs.isNotEmpty()) url += joiner + pairs.joinToString("&")
        }
        ensureHostAllowed(url)

        // 插件常显式传 method: null；JSONObject.optString 会得到 "null"，直接当方法名会 404。
        var method = args.opt("method")
            ?.takeIf { it != JSONObject.NULL }
            ?.toString()
            ?.trim()
            ?.uppercase()
            .orEmpty()
            .takeIf { it.isNotBlank() && !it.equals("NULL", true) }
            .orEmpty()
        // 插件显式给的 Content-Type 必须沿用到 RequestBody 上。
        // OkHttp 的 BridgeInterceptor 会用 body 的 mediaType 覆盖请求头，
        // 之前统一给 text/plain，网易 eapi/weapi 的表单被当成纯文本，服务端直接回空包。
        val explicitType: okhttp3.MediaType? = args.optJSONObject("headers")
            ?.optString("Content-Type")
            ?.takeIf { it.isNotBlank() }
            ?.toMediaTypeOrNull()

        var body: okhttp3.RequestBody? = null
        args.optJSONArray("multipart")?.let { parts ->
            if (body == null && method.isBlank()) method = "POST"
            if (parts.length() > 0) {
                val builder = MultipartBody.Builder().setType(MultipartBody.FORM)
                for (i in 0 until parts.length()) {
                    val field = parts.optJSONObject(i) ?: continue
                    val name = field.optString("name")
                    val value = readBytes(field.opt("value"))
                    val filename = field.optString("filename").takeIf { it.isNotBlank() }
                    val contentType = field.optString("contentType").takeIf { it.isNotBlank() }?.toMediaTypeOrNull()
                    if (filename != null) {
                        builder.addFormDataPart(name, filename, value.toRequestBody(contentType))
                    } else {
                        builder.addFormDataPart(name, String(value, Charsets.UTF_8))
                    }
                }
                body = builder.build()
                if (method.isBlank()) method = "POST"
            }
        }
        if (args.opt("json") != null && args.opt("json") != JSONObject.NULL) {
            body = args.opt("json").toString().toRequestBody(explicitType ?: "application/json; charset=utf-8".toMediaTypeOrNull())
            if (method.isBlank()) method = "POST"
        } else if (args.opt("form") != null && args.opt("form") != JSONObject.NULL) {
            val form = mutableListOf<String>()
            args.optJSONObject("form")?.keys()?.forEach { key ->
                form += "${URLEncoder.encode(key, "UTF-8")}=${URLEncoder.encode(args.optJSONObject("form")!!.optString(key), "UTF-8")}"
            }
            body = form.joinToString("&")
                .toRequestBody(explicitType ?: "application/x-www-form-urlencoded; charset=utf-8".toMediaTypeOrNull())
            if (method.isBlank()) method = "POST"
        } else if (args.opt("bodyBase64")?.takeIf { it != JSONObject.NULL }?.toString()?.isNotBlank() == true) {
            body = args.optString("bodyBase64").let { text ->
                Base64.decode(text, Base64.DEFAULT).toRequestBody(explicitType)
            }
            if (method.isBlank()) method = "POST"
        } else if (args.opt("body") != null && args.opt("body") != JSONObject.NULL) {
            body = args.optString("body").toRequestBody(explicitType ?: "text/plain; charset=utf-8".toMediaTypeOrNull())
            if (method.isBlank()) method = "POST"
        }
        if (method.isBlank()) method = "GET"

        val headers = Headers.Builder()
        args.optJSONObject("headers")?.keys()?.forEach { key ->
            if (!key.equals("Host", true) && !key.equals("Content-Length", true)) {
                headers.add(key, args.optJSONObject("headers")!!.optString(key))
            }
        }
        if (headers.get("User-Agent") == null) {
            val customUa = args.opt("userAgent")?.takeIf { it != JSONObject.NULL }?.toString()?.trim()
            headers.add("User-Agent", customUa?.takeIf { it.isNotBlank() && !it.equals("null", true) } ?: DEFAULT_UA)
        }

        val timeout = args.optInt("timeout", 20000).takeIf { it in 1..60000 } ?: 20000
        // 插件显式传 Cookie 头时，必须让它说了算：OkHttp 默认会用 CookieJar 覆盖显式头，
        // 而插件（如 QQ 扫码）要精确控制发送哪一条 qrsig，覆盖后会与 ptqrtoken 不匹配 → 403。
        val hasExplicitCookie = headers.get("Cookie") != null
        // QQ 扫码最后一步要靠 redirect:'manual' 读 302 的 Location 拿 code，
        // 之前 OkHttp 一直自动跟随跳转，Location 直接消失，扫码确认后就报「未返回凭证」。
        val manualRedirect = args.opt("redirect")?.takeIf { it != JSONObject.NULL }?.toString() == "manual"
        val callClient = client.newBuilder()
            .apply {
                if (hasExplicitCookie) cookieJar(okhttp3.CookieJar.NO_COOKIES)
                if (manualRedirect) {
                    followRedirects(false)
                    followSslRedirects(false)
                }
            }
            .callTimeout(timeout.toLong(), TimeUnit.MILLISECONDS)
            .build()
        val request = Request.Builder().url(url).headers(headers.build())
            .method(method, if (method == "GET" || method == "HEAD") null else body)
            .build()

        val response = try {
            callClient.newCall(request).execute()
        } catch (t: Throwable) {
            throw PluginError("network", t.message ?: "网络请求失败")
        }
        response.use { res ->
            android.util.Log.d(
                "CodaPlugin/${manifest.id}",
                "[net] $method ${res.code} ${res.request.url}" + (res.priorResponse?.let { " (redirected ${it.code})" } ?: ""),
            )
            // 登录排障：只打印 cookie 名字与长度，不落敏感值。
            run {
                val sent = res.request.header("Cookie").orEmpty()
                val sentNames = sent.split(';').mapNotNull { part ->
                    val name = part.substringBefore('=').trim()
                    if (name.isBlank()) null else "$name:${part.substringAfter('=', "").trim().length}"
                }
                val setNames = res.headers.values("Set-Cookie").map { raw ->
                    val pair = raw.substringBefore(';')
                    "${pair.substringBefore('=')}=${pair.substringAfter('=', "").length}"
                }
                android.util.Log.d(
                    "CodaPlugin/${manifest.id}",
                    "[cookie] sent=[${sentNames.joinToString(",")}] set=[${setNames.joinToString(",")}]",
                )
            }
            val body = res.body ?: throw PluginError("network", "响应为空")
            val bytes = body.bytes()
            val contentType = res.header("Content-Type").orEmpty()
            val charset = Regex("charset=([\\w-]+)", RegexOption.IGNORE_CASE)
                .find(contentType)?.groupValues?.get(1)
            val text = if (bytes.size <= MAX_TEXT_BYTES) {
                runCatching { bytes.toString(charsetOf(charset)) }.getOrNull()
            } else null
            val headersJson = JSONObject()
            res.headers.names().forEach { name ->
                headersJson.put(name, res.headers.values(name).joinToString(", "))
            }
            val setCookieJson = JSONArray()
            res.headers.values("Set-Cookie").forEach { raw -> setCookieJson.put(raw.substringBefore(';')) }
            return JSONObject().apply {
                put("status", res.code)
                put("statusText", res.message)
                put("url", res.request.url.toString())
                put("redirected", res.priorResponse != null)
                put("headers", headersJson)
                put("setCookie", setCookieJson)
                if (text != null) put("text", text)
                if (bytes.isNotEmpty()) put("base64", Base64.encodeToString(bytes, Base64.NO_WRAP))
            }
        }
    }

    private fun charsetOf(name: String?): java.nio.charset.Charset = runCatching {
        if (name.isNullOrBlank()) Charsets.UTF_8 else java.nio.charset.Charset.forName(name)
    }.getOrDefault(Charsets.UTF_8)

    private fun ensureHostAllowed(url: String) {
        if (manifest.hosts.contains("*")) return
        val host = runCatching { URI(url).host }.getOrNull()?.lowercase()
            ?: throw PluginError("invalid-argument", "地址不合法")
        val allowed = manifest.hosts.any { pattern ->
            val p = pattern.lowercase()
            when {
                p.startsWith("*.") -> host == p.removePrefix("*.") || host.endsWith(p.removePrefix("*"))
                else -> host == p || host.endsWith(".$p")
            }
        }
        if (!allowed) throw PluginError("permission-denied", "插件没有访问 $host 的权限")
    }

    // -------------------------------------------------------------------- crypto

    private fun hash(args: JSONObject): String {
        val algorithm = args.optString("algorithm", "md5")
        val digest = try {
            MessageDigest.getInstance(algorithm.uppercase().replace("SHA", "SHA-"))
        } catch (t: Throwable) {
            MessageDigest.getInstance(algorithm)
        }
        val out = digest.digest(readBytes(args.opt("data")))
        return when (args.optString("output", "hex")) {
            "base64" -> Base64.encodeToString(out, Base64.NO_WRAP)
            else -> out.joinToString("") { "%02x".format(it) }
        }
    }

    /**
     * 插件里的 `coda.crypto.rsa.encrypt`。
     * 公钥三种写法都得吃：PEM（含换行 / 字面量 \n）、裸 base64、纯 hex；
     * 内容既可能是 SPKI（`MIGf…`，PKCS#8 外壳），也可能是 PKCS#1（`MIGJ…`，QQ 插件的 QIMEI 公钥就是这种）。
     */
    private fun rsaEncrypt(args: JSONObject): String {
        val raw = args.optString("key")
        val body = raw.replace("\\n", "").replace("\\r", "")
            .replace(Regex("-----[^-]+-----"), "")
            .replace(Regex("\\s"), "")
        val keyBytes = if (body.length >= 2 && body.length % 2 == 0 && body.matches(Regex("^[0-9a-fA-F]+$"))) {
            body.chunked(2).map { it.toInt(16).toByte() }.toByteArray()
        } else {
            runCatching { Base64.decode(body, Base64.DEFAULT) }
                .getOrElse { throw PluginError("crypto", "RSA 公钥不合法") }
        }
        val publicKey = runCatching {
            KeyFactory.getInstance("RSA").generatePublic(X509EncodedKeySpec(keyBytes))
        }.recoverCatching {
            val (modulus, exponent) = parsePkcs1PublicKey(keyBytes)
            KeyFactory.getInstance("RSA").generatePublic(RSAPublicKeySpec(modulus, exponent))
        }.getOrElse { throw PluginError("crypto", "RSA 公钥解析失败") }
        val transformation = when (args.optString("padding", "pkcs1").lowercase()) {
            "none" -> "RSA/ECB/NoPadding"
            "oaep" -> "RSA/ECB/OAEPWithSHA-1AndMGF1Padding"
            else -> "RSA/ECB/PKCS1Padding"
        }
        val cipher = Cipher.getInstance(transformation)
        cipher.init(Cipher.ENCRYPT_MODE, publicKey)
        val out = cipher.doFinal(readBytes(args.opt("data")))
        return when (args.optString("output", "hex")) {
            "base64", "bytes" -> Base64.encodeToString(out, Base64.NO_WRAP)
            else -> out.joinToString("") { "%02x".format(it) }
        }
    }

    /** 解析 PKCS#1 `RSAPublicKey ::= SEQUENCE { modulus INTEGER, publicExponent INTEGER }`。 */
    private fun parsePkcs1PublicKey(der: ByteArray): Pair<BigInteger, BigInteger> {
        var pos = 0
        fun tag(): Int {
            if (pos >= der.size) throw PluginError("crypto", "RSA 公钥解析失败")
            return der[pos++].toInt() and 0xFF
        }
        fun length(): Int {
            if (pos >= der.size) throw PluginError("crypto", "RSA 公钥解析失败")
            val first = der[pos++].toInt() and 0xFF
            if (first < 0x80) return first
            val n = first and 0x7F
            var len = 0
            repeat(n) {
                if (pos >= der.size) throw PluginError("crypto", "RSA 公钥解析失败")
                len = (len shl 8) or (der[pos++].toInt() and 0xFF)
            }
            return len
        }
        fun integer(): BigInteger {
            if (tag() != 0x02) throw PluginError("crypto", "RSA 公钥解析失败")
            val len = length()
            if (pos + len > der.size) throw PluginError("crypto", "RSA 公钥解析失败")
            val bytes = der.copyOfRange(pos, pos + len)
            pos += len
            return BigInteger(bytes)
        }
        if (tag() != 0x30) throw PluginError("crypto", "RSA 公钥解析失败")
        length()
        return integer() to integer()
    }

    private fun hmac(args: JSONObject): String {        val algorithm = args.optString("algorithm", "sha256").uppercase().replace("SHA", "HmacSHA")
        val mac = Mac.getInstance(if (algorithm.startsWith("Hmac")) algorithm else "HmacSHA256")
        mac.init(SecretKeySpec(readBytes(args.opt("key")), mac.algorithm))
        val out = mac.doFinal(readBytes(args.opt("data")))
        return when (args.optString("output", "hex")) {
            "base64" -> Base64.encodeToString(out, Base64.NO_WRAP)
            else -> out.joinToString("") { "%02x".format(it) }
        }
    }

    private fun aes(args: JSONObject): Any? {
        val mode = args.optString("mode", "cbc").lowercase()
        val encrypt = args.optString("op") == "encrypt"
        val key = readBytes(args.opt("key"))
        if (key.size != 16 && key.size != 24 && key.size != 32) {
            throw PluginError("crypto", "AES 密钥长度必须是 16/24/32 字节")
        }
        val padding = args.optBoolean("padding", true)
        val transformation = when (mode) {
            "ecb" -> "AES/ECB/" + if (padding) "PKCS5Padding" else "NoPadding"
            "ctr" -> "AES/CTR/NoPadding"
            "gcm" -> "AES/GCM/NoPadding"
            else -> "AES/CBC/" + if (padding) "PKCS5Padding" else "NoPadding"
        }
        val cipher = Cipher.getInstance(transformation)
        val ivBytes = args.opt("iv")?.let { readBytes(it) }
        val spec = when {
            mode == "ecb" -> null
            mode == "gcm" -> GCMParameterSpec(128, ivBytes ?: ByteArray(12))
            else -> IvParameterSpec(ivBytes ?: ByteArray(16))
        }
        cipher.init(
            if (encrypt) Cipher.ENCRYPT_MODE else Cipher.DECRYPT_MODE,
            SecretKeySpec(key, "AES"),
            spec,
        )
        val out = cipher.doFinal(readBytes(args.opt("data")))
        return when (args.optString("output", "bytes")) {
            "hex" -> out.joinToString("") { "%02x".format(it) }
            "base64" -> Base64.encodeToString(out, Base64.NO_WRAP)
            "utf8" -> out.toString(Charsets.UTF_8)
            else -> Base64.encodeToString(out, Base64.NO_WRAP)
        }
    }

    // --------------------------------------------------------------- byte helpers

    private fun readBytes(spec: Any?): ByteArray {
        if (spec == null || spec == JSONObject.NULL) return ByteArray(0)
        if (spec is JSONObject) {
            spec.optString("base64").takeIf { it.isNotBlank() }?.let { return decodeBase64(it) }
            spec.optString("hex").takeIf { it.isNotBlank() }?.let { return decodeHex(it) }
            spec.optString("text").takeIf { spec.has("text") }?.let { return it.toByteArray(Charsets.UTF_8) }
            return ByteArray(0)
        }
        return spec.toString().toByteArray(Charsets.UTF_8)
    }

    private fun decodeBase64(text: String): ByteArray = runCatching {
        Base64.decode(text, Base64.DEFAULT)
    }.recoverCatching {
        Base64.decode(text, Base64.URL_SAFE or Base64.NO_WRAP)
    }.getOrElse { throw PluginError("crypto", "Base64 解码失败") }

    private fun decodeHex(text: String): ByteArray {
        val clean = text.removePrefix("0x")
        if (clean.length % 2 != 0) throw PluginError("crypto", "十六进制长度不合法")
        return ByteArray(clean.length / 2) { i ->
            clean.substring(i * 2, i * 2 + 2).toInt(16).toByte()
        }
    }

    private fun inflate(bytes: ByteArray, mode: String): ByteArray {
        val inflater = Inflater(mode == "raw")
        inflater.setInput(bytes)
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        while (!inflater.finished()) {
            val count = inflater.inflate(buffer)
            if (count == 0 && inflater.needsInput()) break
            out.write(buffer, 0, count)
        }
        inflater.end()
        return out.toByteArray()
    }

    private fun deflate(bytes: ByteArray, mode: String): ByteArray {
        val deflater = java.util.zip.Deflater(java.util.zip.Deflater.DEFAULT_COMPRESSION, mode == "raw")
        deflater.setInput(bytes)
        deflater.finish()
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        while (!deflater.finished()) {
            val count = deflater.deflate(buffer)
            out.write(buffer, 0, count)
        }
        deflater.end()
        return out.toByteArray()
    }

    // -------------------------------------------------------------------- i18n

    private fun loadLocales(): Map<String, JSONObject> {
        val dirName = manifest.locales ?: return emptyMap()
        val dir = java.io.File(store.directoryOf(manifest.id), dirName)
        if (!dir.isDirectory) return emptyMap()
        return dir.listFiles { file -> file.extension == "json" }.orEmpty().mapNotNull { file ->
            runCatching { file.nameWithoutExtension to JSONObject(file.readText()) }.getOrNull()
        }.toMap()
    }

    private fun i18nText(key: String, values: JSONObject?): String {
        val lang = java.util.Locale.getDefault().language
        val country = java.util.Locale.getDefault().country
        val candidates = buildList {
            if (lang == "zh") {
                add("zh-Hans-$country"); add("zh-Hans"); add("zh"); add("zh-Hant")
            } else {
                add(lang); add("en")
            }
        }
        var template: String? = null
        for (candidate in candidates) {
            val table = locales[candidate] ?: continue
            if (table.has(key)) { template = table.optString(key); break }
        }
        if (template == null) return key
        var result: String = template
        values?.keys()?.forEach { name -> result = result.replace("{$name}", values.optString(name)) }
        return result
    }

    private fun requireSecretSlot(slot: String) {
        if (manifest.secrets.isEmpty() || !manifest.secrets.contains(slot)) {
            throw PluginError("secrets", "插件未在清单 secrets 里声明槽位 $slot")
        }
    }

    companion object {
        const val HOST_VERSION = "1.0.0"
        private const val DEFAULT_UA =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0 Safari/537.36"
        private const val MAX_TEXT_BYTES = 8 * 1024 * 1024
    }
}

class PluginError(val code: String, message: String) : Exception(message)

/** JSONObject.NULL / "null" 常常来自插件里 `x || null` 的写法，这里统一当成“没有”。 */
internal fun JSONObject.textOrNull(key: String): String? {
    val value = opt(key) ?: return null
    if (value == JSONObject.NULL) return null
    val text = value.toString().trim()
    return text.takeIf { it.isNotBlank() && !it.equals("null", true) }
}

internal object JsonCodecCompat {
    fun toJson(value: Any?): Any? = when (value) {
        null, JSONObject.NULL -> JSONObject.NULL
        is JSONObject, is JSONArray -> value
        else -> value
    }
}



