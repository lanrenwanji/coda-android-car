package com.coda.music.ui.screens

import android.view.ViewGroup
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.rememberCoroutineScope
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
import com.coda.music.plugin.PluginPageBus
import com.coda.music.ui.icons.Icon
import com.coda.music.ui.icons.Sf
import com.coda.music.ui.components.plainCard
import com.coda.music.ui.theme.Coda
import com.coda.music.ui.theme.Theme
import kotlinx.coroutines.launch

/** 插件 `coda.ui.openPage` 调 `show()` 时展示的验证页窗口。 */
@Composable
fun PluginPageHost() {
    val pending by PluginPageBus.visible.collectAsState()
    val page = pending ?: return
    val palette = Coda.colors
    val scope = rememberCoroutineScope()

    fun dismiss() {
        scope.launch { runCatching { page.dismissByUser() } }
    }

    Dialog(
        onDismissRequest = { dismiss() },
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
                    Text(
                        page.title,
                        modifier = Modifier.weight(1f),
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Medium,
                        color = palette.text,
                    )
                    Box(
                        Modifier.size(36.dp).clip(RoundedCornerShape(10.dp)).clickable { dismiss() },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(Sf.xmark, "关闭", tint = palette.text, modifier = Modifier.size(20.dp))
                    }
                }
                val view = page.view
                if (view != null) {
                    key(page.pageId) {
                        AndroidView(
                            modifier = Modifier.fillMaxSize().background(Color.White),
                            factory = {
                                (view.parent as? ViewGroup)?.removeView(view)
                                view
                            },
                        )
                    }
                }
            }
        }
    }
}