package com.coda.music.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.coda.music.R

/**
 * 平台品牌图标：mac 端 `PlatformMark` 用的是各平台官方 App 图标，
 * 这里按平台 id / 中文名匹配 `res/drawable-nodpi/ic_platform_*.png`。
 * 都在 160×160、已裁成圆形，所以 UI 里只需按尺寸缩放、圆角裁剪即可。
 */
fun platformIconRes(id: String?, name: String? = null): Int? {
    val key = ((id ?: "") + (name ?: "")).lowercase()
    return when {
        key.contains("qq") -> R.drawable.ic_platform_qq
        key.contains("netease") || key.contains("网易") -> R.drawable.ic_platform_netease
        key.contains("kugou") || key.contains("酷狗") -> R.drawable.ic_platform_kugou
        key.contains("qishui") || key.contains("汽水") -> R.drawable.ic_platform_qishui
        key.contains("bodian") || key.contains("波点") || key.contains("kuwo") || key.contains("酷我") ->
            R.drawable.ic_platform_bodian
        else -> null
    }
}

/**
 * 平台小圆标：优先用官方 App 图标（圆形），识别不出平台时退回「品牌色圆底 + 首字」。
 * 尺寸沿用 mac 的 18 / 20 / 22 / 24。
 */
@Composable
fun PlatformMark(
    name: String,
    size: Int = 24,
    sourceId: String? = null,
    fallbackTint: Color? = null,
) {
    val res = platformIconRes(sourceId, name)
    if (res != null) {
        Image(
            painterResource(res),
            contentDescription = name,
            modifier = Modifier
                .size(size.dp)
                .clip(CircleShape),
            contentScale = ContentScale.Crop,
        )
        return
    }
    val tint = fallbackTint ?: Color(0xFF8E8E93)
    Box(
        Modifier
            .size(size.dp)
            .clip(CircleShape)
            .background(tint),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            name.take(1),
            fontSize = (size * 0.5f).sp,
            fontWeight = FontWeight.Bold,
            color = Color.White,
        )
    }
}
