package com.AntiAD

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.media.browse.MediaBrowser
import android.media.session.MediaController
import android.media.session.PlaybackState
import android.os.Handler
import android.util.Log

object SpotifyController {
    private val TAG = "SpotifyController"
    private const val SPOTIFY_PACKAGE = "com.spotify.music"
    private var mediaBrowser: MediaBrowser? = null
    private var mediaBrowserController: MediaController? = null
    private var mediaControllerRetryHandler: Handler? = null
    private var mediaControllerRetryRunnable: Runnable? = null

    enum class State {
        UNKNOWN,
        PLAYING_MUSIC,
        PLAYING_AD,
        PAUSED,
        STOPPED,
        NOT_RUNNING
    }

    interface MediaControllerCallback {
        fun onControllerReady()
        fun onTimeout()
    }

    internal data class SessionCandidate<T>(
        val packageName: String,
        val playbackState: Int?,
        val controller: T
    )

    internal fun <T> selectCurrentSpotifyController(
        activeSessions: List<SessionCandidate<T>>,
        browserFallback: SessionCandidate<T>?
    ): T? {
        fun SessionCandidate<T>.isCurrentSpotifySession() =
            packageName == SPOTIFY_PACKAGE &&
                playbackState != null &&
                playbackState != PlaybackState.STATE_NONE

        return activeSessions.firstOrNull { it.isCurrentSpotifySession() }?.controller
            ?: browserFallback?.takeIf { it.isCurrentSpotifySession() }?.controller
    }

    fun waitForMediaController(context: Context, handler: Handler, callback: MediaControllerCallback, maxAttempts: Int = 15, delayMs: Long = 400) {
        disconnectMediaBrowser()
        val connectionId = mediaBrowserConnectionId
        val serviceInfo = context.packageManager.resolveService(
            Intent("android.media.browse.MediaBrowserService").setPackage(SPOTIFY_PACKAGE),
            0
        )?.serviceInfo

        if (serviceInfo == null) {
            Log.w(TAG, "Spotify media browser service not found")
        } else {
            lateinit var browser: MediaBrowser
            browser = MediaBrowser(
                context,
                ComponentName(serviceInfo.packageName, serviceInfo.name),
                object : MediaBrowser.ConnectionCallback() {
                    override fun onConnected() {
                        if (connectionId == mediaBrowserConnectionId && mediaBrowser === browser && browser.isConnected) {
                            mediaBrowserController = MediaController(context, browser.sessionToken)
                            Log.d(TAG, "Connected to Spotify media browser")
                        }
                    }

                    override fun onConnectionFailed() {
                        if (connectionId == mediaBrowserConnectionId && mediaBrowser === browser) {
                            Log.w(TAG, "Failed to connect to Spotify media browser")
                        }
                    }
                },
                null
            )
            mediaBrowser = browser
            browser.connect()
        }

        var attempts = 0
        lateinit var retryRunnable: Runnable
        retryRunnable = object : Runnable {
            override fun run() {
                if (connectionId != mediaBrowserConnectionId) {
                    clearMediaControllerRetry(handler, this)
                    return
                }
                attempts++
                val controller = getSpotifyMediaController(context)
                if (controller != null) {
                    clearMediaControllerRetry(handler, this)
                    callback.onControllerReady()
                } else if (attempts < maxAttempts) {
                    handler.postDelayed(this, delayMs)
                } else {
                    clearMediaControllerRetry(handler, this)
                    callback.onTimeout()
                }
            }
        }
        mediaControllerRetryHandler = handler
        mediaControllerRetryRunnable = retryRunnable
        handler.post(retryRunnable)
    }

    fun disconnectMediaBrowser() {
        mediaBrowserConnectionId++
        cancelMediaControllerRetry()
        val browser = mediaBrowser
        mediaBrowser = null
        mediaBrowserController = null
        browser?.disconnect()
    }

    private fun cancelMediaControllerRetry() {
        val runnable = mediaControllerRetryRunnable
        if (runnable != null) mediaControllerRetryHandler?.removeCallbacks(runnable)
        mediaControllerRetryHandler = null
        mediaControllerRetryRunnable = null
    }

    private fun clearMediaControllerRetry(handler: Handler, runnable: Runnable) {
        if (mediaControllerRetryRunnable === runnable) {
            handler.removeCallbacks(runnable)
            mediaControllerRetryHandler = null
            mediaControllerRetryRunnable = null
        }
    }

    fun openSpotify(context: Context): Boolean {
        return try {
            val intent = context.packageManager.getLaunchIntentForPackage(SPOTIFY_PACKAGE)
            if (intent != null) {
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
                context.startActivity(intent)
                if (Preference(context).isDebugLogEnabled()) {
                    LogManager.addLifecycleLog(LogEntry(
                        appName = "Anti-Ad",
                        timestamp = System.currentTimeMillis(),
                        isAd = false,
                        title = "Spotify Launch Requested",
                        text = "Requested Spotify launch Activity via package launch intent",
                        subText = "Action"
                    ))
                }
                true
            } else {
                Log.w(TAG, "Spotify not installed or no launch intent")
                false
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error launching Spotify", e)
            false
        }
    }

    fun resumePlayback(context: Context): Boolean {
        return try {
            val mediaController = getSpotifyMediaController(context)
            if (mediaController != null) {
                mediaController.transportControls.play()
                if (Preference(context).isDebugLogEnabled()) {
                    LogManager.addLifecycleLog(LogEntry(
                        appName = "Anti-Ad",
                        timestamp = System.currentTimeMillis(),
                        isAd = false,
                        title = "Playback Resume",
                        text = "Sent play command via MediaController",
                        subText = "Action"
                    ))
                }
                true
            } else {
                Log.w(TAG, "No MediaController available for Spotify")
                false
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error resuming playback", e)
            false
        }
    }

    fun pausePlayback(context: Context): Boolean {
        return try {
            val mediaController = getSpotifyMediaController(context)
            if (mediaController != null) {
                mediaController.transportControls.pause()
                true
            } else {
                Log.w(TAG, "No MediaController available for Spotify")
                false
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error pausing playback", e)
            false
        }
    }

    fun getPlaybackState(context: Context): State {
        return try {
            val mediaController = getSpotifyMediaController(context)
            if (mediaController != null) {
                val playbackState = mediaController.playbackState
                val metadata = mediaController.metadata
                if (playbackState != null) {
                    val title = metadata?.getString(android.media.MediaMetadata.METADATA_KEY_TITLE) ?: ""
                    classifyPlaybackState(playbackState.state, title)
                } else {
                    State.UNKNOWN
                }
            } else {
                State.NOT_RUNNING
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error getting playback state", e)
            State.UNKNOWN
        }
    }

    internal fun classifyPlaybackState(state: Int, title: String): State {
        return when (state) {
            PlaybackState.STATE_PLAYING -> {
                if (findAdMatch(title, "", "") != null) State.PLAYING_AD else State.PLAYING_MUSIC
            }
            PlaybackState.STATE_PAUSED -> State.PAUSED
            PlaybackState.STATE_STOPPED -> State.STOPPED
            else -> State.UNKNOWN
        }
    }

    fun getSpotifyMediaController(context: Context): MediaController? {
        return try {
            val sessionManager = context.getSystemService(Context.MEDIA_SESSION_SERVICE) as android.media.session.MediaSessionManager
            val activeSessions = sessionManager.getActiveSessions(null).map(::toSessionCandidate)
            val browserFallback = getConnectedBrowserController()?.let(::toSessionCandidate)
            selectCurrentSpotifyController(activeSessions, browserFallback)
        } catch (e: Exception) {
            Log.e(TAG, "Error getting MediaController", e)
            val browserFallback = getConnectedBrowserController()?.let(::toSessionCandidate)
            selectCurrentSpotifyController(emptyList(), browserFallback)
        }
    }

    private fun toSessionCandidate(controller: MediaController) =
        SessionCandidate(
            packageName = controller.packageName,
            playbackState = try {
                controller.playbackState?.state
            } catch (e: Exception) {
                Log.w(TAG, "Unable to read MediaController playback state", e)
                null
            },
            controller = controller
        )

    private fun getConnectedBrowserController(): MediaController? =
        mediaBrowserController?.takeIf {
            mediaBrowser?.isConnected == true && it.packageName == SPOTIFY_PACKAGE
        }

    fun isSpotifyInstalled(context: Context): Boolean {
        return try {
            context.packageManager.getPackageInfo(SPOTIFY_PACKAGE, 0)
            true
        } catch (e: android.content.pm.PackageManager.NameNotFoundException) {
            false
        }
    }

    @Volatile
    private var mediaBrowserConnectionId = 0

}