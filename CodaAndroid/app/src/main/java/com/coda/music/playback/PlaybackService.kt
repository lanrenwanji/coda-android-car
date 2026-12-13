package com.coda.music.playback

import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.coda.music.CodaApp

/**
 * Hosts the MediaSession so playback survives the app going to background and
 * shows the system media notification / lock-screen controls.
 */
class PlaybackService : MediaSessionService() {

    private var session: MediaSession? = null

    override fun onCreate() {
        super.onCreate()
        val engine = CodaApp.container.player
        session = MediaSession.Builder(this, engine.player)
            .setId("coda-android")
            .build()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = session

    override fun onTaskRemoved(rootIntent: android.content.Intent?) {
        // Keep playing when the user swipes the task away, like Coda on iOS.
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        session?.release()
        session = null
        super.onDestroy()
    }
}
