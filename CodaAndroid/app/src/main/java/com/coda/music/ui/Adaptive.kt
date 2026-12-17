package com.coda.music.ui
import androidx.compose.ui.unit.dp

import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.unit.Dp

/**
 * 三套版式，对应上游 Coda 的三个平台版本：
 * - [Phone]   iPhone 版：底部玻璃 TabBar + 悬浮迷你播放条，内容单列居中（最大 560dp）；
 * - [Tablet]  iPad 版：左侧导航栏 264dp + 停靠播放条，内容区自适应；
 * - [Desktop] mac 版（也是车机版）：左侧导航栏 332dp + 停靠播放条，内容区最大 1500dp。
 *
 * 判定只看可用宽高（dp），所以竖屏手机、横屏手机、平板、车机、分屏窗口都会落到合适的一档。
 */
enum class WindowClass { Phone, Tablet, Desktop }

val LocalWindowClass = staticCompositionLocalOf { WindowClass.Phone }

fun resolveWindowClass(width: Dp, height: Dp): WindowClass {
    val w = width.value
    val h = height.value
    return when {
        // 车机横屏（1280×720 / 1920×720）、mac 窗口、平板横屏（1024×768 以上）
        // 高度也要够：手机横屏（1280×456dp）不能被当成车机。
        w >= 1000f && h >= 540f -> WindowClass.Desktop
        // 平板竖屏（768×1024、800×1280、折叠屏展开）
        w >= 600f && h >= 600f -> WindowClass.Tablet
        // 手机竖屏、手机横屏、窄分屏：都走 iPhone 版
        else -> WindowClass.Phone
    }
}

/** 侧栏宽度：mac/车机 332，iPad 264，手机没有侧栏。 */
val WindowClass.sidebarWidth: Dp
    get() = when (this) {
        WindowClass.Desktop -> 332.dp
        WindowClass.Tablet -> 264.dp
        WindowClass.Phone -> 0.dp
    }

val WindowClass.sidebar: Boolean get() = this != WindowClass.Phone

/** 内容区最大宽度，避免超宽车机把列表拉成一条线。 */
val WindowClass.contentMaxWidth: Dp
    get() = when (this) {
        WindowClass.Desktop -> 1500.dp
        WindowClass.Tablet -> 900.dp
        WindowClass.Phone -> 560.dp
    }
