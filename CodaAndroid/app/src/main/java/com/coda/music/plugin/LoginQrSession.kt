package com.coda.music.plugin

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Base64
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.io.File

/**
 * 扫码登录，语义与上游 Coda 的 `ScriptQRLogin` 一一对应：
 *
 *  - `open()` ≈ 页面出现时 `session.start()`：有未确认的码就接着等，没有就建一个新码。
 *  - `refresh()` ≈ `requestNewCode()`：丢掉手上的码重新建一个（刷新按钮、换通道都走这里）。
 *  - `cancel()` ≈ `session.end()` + `login.cancel()`：离开页面时调插件 `auth@1.cancelQr`。
 *
 * 建码与轮询都跑在进程级协程里，页面重组、被回收、切到别的页都不会打断这一轮；
 * 页面只订阅 [state] 快照。
 */
object LoginQrSession {

    data class Snapshot(
        val status: String = "",
        val qr: Bitmap? = null,
        val prompt: String? = null,
        val hint: String? = null,
        val error: String? = null,
        val running: Boolean = false,
    )

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val _state = MutableStateFlow(Snapshot())
    val state: StateFlow<Snapshot> = _state

    /** 扫码确认成功，携带插件 `checkLogin` 返回的凭证 JSON。 */
    private val _confirmed = MutableSharedFlow<Pair<PlatformSource, JSONObject>>(replay = 1, extraBufferCapacity = 1)
    val confirmed: SharedFlow<Pair<PlatformSource, JSONObject>> = _confirmed

    private var job: Job? = null
    private var round = 0
    private var key: String? = null
    private var source: PlatformSource? = null
    private var channelId: String? = null

    /** 页面打开：同一平台同一通道只起一轮；已有未确认的码就沿用，不换新码。 */
    fun open(source: PlatformSource, channel: String?, promptFallback: String?) {
        if (job?.isActive == true && this.source?.id == source.id && channelId == channel) return
        start(source, channel, promptFallback, newCode = false)
    }

    /** 刷新 / 换通道：丢掉手上的码，重新建一个。 */
    fun refresh(source: PlatformSource, channel: String?, promptFallback: String?) {
        start(source, channel, promptFallback, newCode = true)
    }

    private fun start(source: PlatformSource, channel: String?, promptFallback: String?, newCode: Boolean) {
        job?.cancel()
        if (newCode) discardPending()
        round++
        val token = round
        this.source = source
        channelId = channel
        job = scope.launch { run(source, channel, promptFallback, token) }
    }

    /** 不支持扫码、只支持网页授权的平台（如 Spotify）：走插件 `auth@1.webLogin`。 */
    fun webLogin(source: PlatformSource) {
        job?.cancel()
        discardPending()
        round++
        val token = round
        this.source = source
        channelId = null
        _state.value = Snapshot(status = "请在网页窗口里完成登录…", running = true)
        job = scope.launch {
            try {
                val json = source.webLogin()
                if (token != round) return@launch
                if (json == null || json.optJSONObject("credentials") == null) {
                    _state.value = Snapshot(status = "", error = "网页登录没有返回账号信息", running = false)
                    return@launch
                }
                _state.value = _state.value.copy(status = "正在确认账号…")
                _confirmed.tryEmit(source to json)
            } catch (cancel: kotlinx.coroutines.CancellationException) {
                throw cancel
            } catch (t: Throwable) {
                if (token != round) return@launch
                trace("webLogin 失败 ${source.id}: ${t.message}")
                _state.value = Snapshot(status = "", error = t.message ?: "网页登录失败", running = false)
            }
        }
    }

    /** 用户取消网页登录（关闭网页窗口）：结束这一轮。 */
    fun cancelWebLogin() {
        job?.cancel()
        job = null
        _state.value = Snapshot()
    }

    /** 离开登录页：取消这一轮，并让插件把服务端的二维码会话也释放掉。 */
    fun cancel() {
        runCatching { job?.cancel() }
        job = null
        val (src, code) = source to key
        discardPending()
        _state.value = Snapshot()
        _confirmed.resetReplayCache()
        if (src != null && code != null) {
            scope.launch { runCatching { src.cancelQr(code) } }
        }
    }

    private fun discardPending() {
        key = null
    }

    private suspend fun run(source: PlatformSource, channel: String?, promptFallback: String?, token: Int) {
        _state.value = Snapshot(status = "正在获取二维码…", running = true)
        val created = try {
            source.createQr(channel)
        } catch (cancel: kotlinx.coroutines.CancellationException) {
            throw cancel
        } catch (t: Throwable) {
            trace("createQr 失败 ${source.id}: ${t.message}")
            _state.value = Snapshot(status = "", error = t.message ?: "创建二维码失败")
            return
        } ?: run {
            trace("createQr 无返回 ${source.id}")
            _state.value = Snapshot(status = "", error = "${source.name} 插件没有返回二维码")
            return
        }
        if (token != round) return

        val code = created.optString("key")
        if (code.isBlank()) {
            trace("createQr 没有 key ${source.id}")
            _state.value = Snapshot(status = "", error = "$source.name 二维码生成失败")
            return
        }
        key = code
        trace("createQr ${source.id} channel=$channel key=${code.take(24)}")

        // 提示语：插件给的 prompt → 通道 prompt → 「请使用<平台名> App 扫码并确认登录」
        val prompt = created.optString("prompt").takeIf { it.isNotBlank() }
            ?: promptFallback
            ?: "请使用${source.name} App 扫码并确认登录"
        val base64 = created.optString("imageBase64").takeIf { it.isNotBlank() }
        val url = created.optString("url").takeIf { it.isNotBlank() }
        val bitmap = when {
            base64 != null -> runCatching {
                val bytes = Base64.decode(base64.substringAfter("base64,"), Base64.DEFAULT)
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
            }.getOrNull()
            url != null -> runCatching { encodeQr(url) }.getOrNull()
            else -> null
        }
        _state.value = Snapshot(status = "等待扫码", qr = bitmap, prompt = prompt, running = true)

        var failures = 0
        var lastStatus = "等待扫码"
        var retries = 0
        while (true) {
            delay(3000)
            if (token != round) return
            // 注意：这里不能写 runCatching —— 它会把协程取消也当成「网络失败」，
            // 刷新/换通道时旧的一轮被取消，就会把刚起来的这一轮的「等待扫码」覆盖成「网络波动」。
            var json: JSONObject? = null
            var failure: String? = null
            try {
                json = source.checkLogin(code)
            } catch (cancel: kotlinx.coroutines.CancellationException) {
                throw cancel
            } catch (t: Throwable) {
                failure = t.message ?: t.javaClass.simpleName
            }
            // 旧的一轮被取消了就别再写界面状态，否则会把新一轮的二维码/状态顶掉。
            if (token != round) return
            if (failure != null) {
                failures++
                trace("checkLogin 异常 ${source.id} #$failures: $failure")
                // 上游在轮询失败时只是继续等，不改状态文字；连续 15 次才判失败。
                if (failures >= 15) {
                    _state.value = _state.value.copy(status = "", error = "登录检查连续失败，请刷新二维码", running = false)
                    return
                }
                continue
            }
            failures = 0
            if (json == null) continue
            val status = json.optString("status")
            trace("checkLogin ${source.id} -> $status")
            when (status) {
                "waiting" -> if (lastStatus != "waiting") {
                    lastStatus = "waiting"
                    _state.value = _state.value.copy(status = "等待扫码")
                }

                "scanned" -> if (lastStatus != "scanned") {
                    lastStatus = "scanned"
                    val app = channelId?.takeIf { it.isNotBlank() }?.let { appNameOf(source, it) } ?: source.name
                    _state.value = _state.value.copy(status = "已扫码，请在 $app 中确认")
                }

                "expired" -> {
                    discardPending()
                    _state.value = _state.value.copy(status = "二维码已过期，请刷新", running = false)
                    return
                }

                "error" -> {
                    val message = json.optString("message").ifBlank { "登录失败" }
                    trace("checkLogin error ${source.id}: $message")
                    // 接口偶发异常时自动再试几次，不让用户手动刷新二维码。
                    if (message.contains("异常") && retries < 3) {
                        retries++
                        _state.value = _state.value.copy(status = "登录接口波动，正在重试（$retries/3）…")
                        continue
                    }
                    discardPending()
                    _state.value = _state.value.copy(status = "", error = message, running = false)
                    return
                }

                "confirmed" -> {
                    trace("checkLogin confirmed ${source.id}")
                    discardPending()
                    _state.value = _state.value.copy(status = "正在确认账号…")
                    _confirmed.tryEmit(source to json)
                    return
                }

                else -> trace("checkLogin 未知状态 ${source.id}: $status")
            }
        }
    }

    private fun appNameOf(source: PlatformSource, channel: String): String = when (channel) {
        "qq" -> "QQ"
        "wechat" -> "微信"
        else -> source.name
    }

    /** 登录链路留痕：用户扫完码没反应时，可以直接把这个文件取出来定位哪一步断的。 */
    private fun trace(line: String) {
        runCatching {
            val ctx = com.coda.music.CodaApp.instance
            val file = File(ctx.filesDir, "login-trace.log")
            if (file.length() > 256 * 1024) file.delete()
            file.appendText("${System.currentTimeMillis()} $line\n")
        }
    }

    private fun encodeQr(content: String): Bitmap {
        val hints = mapOf(
            EncodeHintType.CHARACTER_SET to "UTF-8",
            EncodeHintType.MARGIN to 1,
            EncodeHintType.ERROR_CORRECTION to com.google.zxing.qrcode.decoder.ErrorCorrectionLevel.M,
        )
        val matrix = QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, 640, 640, hints)
        val pixels = IntArray(matrix.width * matrix.height)
        for (y in 0 until matrix.height) {
            for (x in 0 until matrix.width) {
                pixels[y * matrix.width + x] =
                    if (matrix.get(x, y)) android.graphics.Color.BLACK else android.graphics.Color.WHITE
            }
        }
        return Bitmap.createBitmap(matrix.width, matrix.height, Bitmap.Config.ARGB_8888).apply {
            setPixels(pixels, 0, matrix.width, 0, 0, matrix.width, matrix.height)
        }
    }
}
