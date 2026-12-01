package app.tumplanner.ui.lectures

import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService

/**
 * Publishes the player's [MediaSession] to the system: media controls in the notification shade and on the lock
 * screen, headset and Bluetooth buttons. The player and session belong to [VideoSurface]; it starts this service
 * while it plays and stops it when it goes.
 */
class PlaybackService : MediaSessionService() {
    override fun onCreate() {
        super.onCreate()
        session?.let(::addSession)
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = session

    companion object {
        /** The session of the player on screen, if any. */
        internal var session: MediaSession? = null
    }
}
