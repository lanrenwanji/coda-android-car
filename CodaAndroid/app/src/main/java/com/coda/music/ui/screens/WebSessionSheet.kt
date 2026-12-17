package com.coda.music.ui.screens

import android.annotation.SuppressLint
import android.graphics.Color as AndroidColor
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import com.coda.music.ui.icons.Icon
import com.coda.music.ui.icons.Sf
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.coda.music.plugin.WebCookie
import com.coda.music.plugin.WebSessionBus
import com.coda.music.plugin.WebSessionRequest
import com.coda.music.plugin.WebSessionResult
import com.coda.music.ui.theme.Coda
import com.coda.music.ui.theme.Theme
import kotlinx.coroutines.launch
import com.coda.music.ui.components.plainCard

/**
 * 插件的 `ui.openWebSession`：一个隔离的 WebView 登录窗口。
 * 当 URL 命中 `finish.urlPrefix` 或出现 `finish.cookie` 指定的 cookie 时自动关闭，
 * 关闭时把当前 cookie 交回插件（用户手动关也一样交，插件自己判断）。
 */
@Composable
fun WebSessionHost(scope: kotlinx.coroutines.CoroutineScope) {
    val pending by WebSessionBus.pending.collectAsState()
    val request = pending ?: return
    WebSessionWindow(request = request, scope = scope)
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun WebSessionWindow(request: WebSessionRequest, scope: kotlinx.coroutines.CoroutineScope) {
    val palette = Coda.colors
    var webView by remember { mutableStateOf<WebView?>(null) }
    var loading by remember { mutableStateOf(true) }
    var currentUrl by remember { mutableStateOf(request.url) }
    var finished by remember { mutableStateOf(false) }

    fun harvest(): WebSessionResult {
        val url = webView?.url ?: currentUrl
        val cookies = CookieManager.getInstance().getCookie(url)
        return WebSessionResult(url, WebCookie.parseHeader(cookies, url))
    }

    fun close() {
        if (finished) return
        finished = true
        val result = harvest()
        scope.launch { WebSessionBus.finish(request, result) }
    }

    Dialog(
        onDismissRequest = { close() },
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.45f))
                .padding(horizontal = 24.dp, vertical = 20.dp),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                Modifier
                    .fillMaxSize()
                    .clip(RoundedCornerShape(18.dp))
                    .plainCard(corner = Theme.Radius.panel),
            ) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Sf.lock_fill, null, tint = palette.secondary, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(8.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            request.title ?: "登录",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Medium,
                            color = palette.text,
                        )
                        Text(
                            currentUrl.substringAfter("://").take(72),
                            fontSize = 11.sp,
                            color = palette.tertiary,
                            maxLines = 1,
                        )
                    }
                    Box(
                        Modifier.size(36.dp).clip(RoundedCornerShape(10.dp)).clickable { webView?.reload() },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(Sf.arrow_clockwise, "刷新", tint = palette.secondary, modifier = Modifier.size(19.dp))
                    }
                    Spacer(Modifier.width(4.dp))
                    Box(
                        Modifier.size(36.dp).clip(RoundedCornerShape(10.dp)).clickable { close() },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(Sf.xmark, "关闭", tint = palette.text, modifier = Modifier.size(20.dp))
                    }
                }
                if (loading) {
                    LinearProgressIndicator(
                        modifier = Modifier.fillMaxWidth().height(2.dp),
                        color = palette.accent,
                        trackColor = palette.background,
                    )
                }
                AndroidView(
                    modifier = Modifier.fillMaxSize().background(Color.White),
                    factory = { context ->
                        WebView(context).apply {
                            layoutParams = ViewGroup.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.MATCH_PARENT,
                            )
                            setBackgroundColor(AndroidColor.WHITE)
                            CookieManager.getInstance().setAcceptCookie(true)
                            CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                            request.initialCookies.forEach { cookie ->
                                runCatching { CookieManager.getInstance().setCookie(request.url, cookie.toSetCookie()) }
                            }
                            settings.apply {
                                javaScriptEnabled = true
                                domStorageEnabled = true
                                databaseEnabled = true
                                javaScriptCanOpenWindowsAutomatically = false
                                setSupportMultipleWindows(false)
                                cacheMode = WebSettings.LOAD_DEFAULT
                                userAgentString = request.userAgent ?: userAgentString
                                mediaPlaybackRequiresUserGesture = false
                            }
                            webViewClient = object : WebViewClient() {
                                override fun onPageStarted(view: WebView?, url: String?, favicon: android.graphics.Bitmap?) {
                                    loading = true
                                    url?.let { currentUrl = it }
                                }

                                override fun onPageFinished(view: WebView?, url: String?) {
                                    loading = false
                                    url?.let { currentUrl = it }
                                    val cookies = CookieManager.getInstance().getCookie(url ?: currentUrl)
                                    if (request.matchesUrl(url) || request.matchesCookies(cookies)) close()
                                }
                            }
                            loadUrl(request.url)
                            webView = this
                        }
                    },
                )
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        "登录完成后会自动关闭；也可以直接点右上角关闭",
                        fontSize = 11.sp,
                        color = palette.tertiary,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = { close() }) { Text("完成", color = palette.accent) }
                }
            }
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            webView?.let { view ->
                runCatching {
                    (view.parent as? ViewGroup)?.removeView(view)
                    view.stopLoading()
                    view.destroy()
                }
            }
            webView = null
        }
    }
}
