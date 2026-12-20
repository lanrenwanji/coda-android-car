package com.coda.music.playback

import android.os.SystemClock
import android.view.KeyEvent

/**
 * 车机方向盘方控（媒体键）统一处理：
 * - Activity 在前台时由 dispatchKeyEvent 截获；
 * - 应用在后台/锁屏时由 PlaybackService 的 MediaSession 回调截获。
 * 两路可能同时收到同一个媒体键，这里做 150ms 去重，避免一跳两首。
 */
object SteeringWheelKeys {
    private var lastKeyCode = -1
    private var lastDownAt = 0L
    fun isMediaKey(keyCode: Int): Boolean = when (keyCode) {
        KeyEvent.KEYCODE_MEDIA_PLAY,
        KeyEvent.KEYCODE_MEDIA_PAUSE,
        KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE,
        KeyEvent.KEYCODE_MEDIA_NEXT,
        KeyEvent.KEYCODE_MEDIA_PREVIOUS,
        KeyEvent.KEYCODE_MEDIA_STOP,
        KeyEvent.KEYCODE_MEDIA_FAST_FORWARD,
        KeyEvent.KEYCODE_MEDIA_REWIND,
        KeyEvent.KEYCODE_HEADSETHOOK -> true
        else -> false
    }

    /** 返回 true 表示该按键已被方控消费（包括抬起事件）。 */
    fun handle(controller: PlayerController, keyCode: Int, action: Int, repeatCount: Int = 0): Boolean {
        if (!isMediaKey(keyCode)) return false
        if (action != KeyEvent.ACTION_DOWN || repeatCount > 0) return true
        if (action == KeyEvent.ACTION_DOWN) {
            val now = SystemClock.uptimeMillis()
            if (keyCode == lastKeyCode && now - lastDownAt < 150L) return true
            lastKeyCode = keyCode
            lastDownAt = now
        }
        when (keyCode) {
            KeyEvent.KEYCODE_MEDIA_PLAY -> controller.play()
            KeyEvent.KEYCODE_MEDIA_PAUSE -> controller.pause()
            KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE,
            KeyEvent.KEYCODE_HEADSETHOOK -> controller.togglePlayPause()
            KeyEvent.KEYCODE_MEDIA_NEXT -> controller.next()
            KeyEvent.KEYCODE_MEDIA_PREVIOUS -> controller.previous()
            KeyEvent.KEYCODE_MEDIA_STOP -> controller.stopPlayback()
            KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> controller.seekBy(10_000L)
            KeyEvent.KEYCODE_MEDIA_REWIND -> controller.seekBy(-10_000L)
        }
        return true
    }
}