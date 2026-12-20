package com.coda.music.playback

import android.content.Intent
import android.os.Build
import android.view.KeyEvent
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.coda.music.CodaApp

/**
 * Hosts the MediaSession so playback survives the app going to background and
 * shows the system media notification / lock-screen controls.
 *
 * 方控适配：队列由 PlayerController 自己维护，ExoPlayer 里只放当前一首。
 * 因此这里用 ForwardingPlayer 把上一首/下一首/快进快退等命令落到 PlayerController，
 * 并在 MediaSession 回调里接收方向盘/蓝牙/车机发来的媒体键。
 */
@UnstableApi
class PlaybackService : MediaSessionService() {

    private var session: MediaSession? = null

    override fun onCreate() {
        super.onCreate()
        val engine = CodaApp.container.player
        val sessionPlayer = CodaSessionPlayer(engine, engine.player)
        val callback = object : MediaSession.Callback {
            override fun onMediaButtonEvent(
                session: MediaSession,
                controller: MediaSession.ControllerInfo,
                intent: Intent,
            ): Boolean {
                if (!CodaApp.container.library.settings.value.steeringWheelEnabled) {
                    return super.onMediaButtonEvent(session, controller, intent)
                }
                val event = intentKeyEvent(intent)
                if (event == null) return super.onMediaButtonEvent(session, controller, intent)
                if (SteeringWheelKeys.isMediaKey(event.keyCode)) {
                    SteeringWheelKeys.handle(engine, event.keyCode, event.action, event.repeatCount)
                    return true
                }
                return super.onMediaButtonEvent(session, controller, intent)
            }
        }
        session = MediaSession.Builder(this, sessionPlayer)
            .setId("coda-android")
            .setCallback(callback)
            .build()
    }

    private fun intentKeyEvent(intent: Intent): KeyEvent? = runCatching {
        if (Build.VERSION.SDK_INT >= 33) {
            intent.getParcelableExtra(Intent.EXTRA_KEY_EVENT, KeyEvent::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent.getParcelableExtra(Intent.EXTRA_KEY_EVENT)
        }
    }.getOrNull()

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = session

    override fun onTaskRemoved(rootIntent: Intent?) {
        // Keep playing when the user swipes the task away, like Coda on iOS.
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        session?.release()
        session = null
        super.onDestroy()
    }

    private class CodaSessionPlayer(
        private val engine: PlayerController,
        player: Player,
    ) : ForwardingPlayer(player) {
        override fun seekToNext() = engine.next()
        override fun seekToNextMediaItem() = engine.next()
        override fun seekToPrevious() = engine.previous()
        override fun seekToPreviousMediaItem() = engine.previous()
        override fun seekForward() = engine.seekBy(10_000L)
        override fun seekBack() = engine.seekBy(-10_000L)
        override fun stop() = engine.stopPlayback()

        override fun getAvailableCommands(): Player.Commands =
            super.getAvailableCommands().buildUpon()
                .addAll(
                    Player.COMMAND_PLAY_PAUSE,
                    Player.COMMAND_STOP,
                    Player.COMMAND_SEEK_TO_NEXT,
                    Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM,
                    Player.COMMAND_SEEK_TO_PREVIOUS,
                    Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM,
                    Player.COMMAND_SEEK_FORWARD,
                    Player.COMMAND_SEEK_BACK,
                )
                .build()
    }
}