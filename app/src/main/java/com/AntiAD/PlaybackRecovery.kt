package com.AntiAD

internal class PlaybackRecovery(private val actions: Actions) {
    interface Cancellation {
        fun cancel()
    }

    interface Actions {
        fun getPlaybackState(): SpotifyController.State
        fun resumePlayback(): Boolean
        fun sendMediaKey()
        fun relaunchSpotify(): SpotifyRelauncher.Result
        fun waitForMediaController(onReady: () -> Unit, onTimeout: () -> Unit)
        fun postDelayed(delayMs: Long, action: () -> Unit): Cancellation
        fun log(message: String)
        fun onComplete(success: Boolean, reason: String)
    }

    private var active = true
    private var started = false
    private var controllerWaitId = 0
    private var scheduledCheckId = 0
    private var controllerAttempt = 0
    private var relaunchAttempted = false
    private var scheduledCheck: Cancellation? = null

    fun start() {
        if (!active || started) return
        started = true
        log("Waiting for Spotify MediaController")
        waitForMediaController()
    }

    fun cancel() {
        active = false
        controllerWaitId++
        scheduledCheckId++
        scheduledCheck?.cancel()
        scheduledCheck = null
    }

    private fun waitForMediaController() {
        if (!active) return

        val waitId = ++controllerWaitId
        var completed = false
        actions.waitForMediaController(
            onReady = {
                if (active && !completed && controllerWaitId == waitId) {
                    completed = true
                    controllerAttempt = 0
                    log("MediaController ready")
                    tryMediaControllerPlayback()
                }
            },
            onTimeout = {
                if (active && !completed && controllerWaitId == waitId) {
                    completed = true
                    log("MediaController timed out")
                    tryMediaKey("MediaController timeout")
                }
            }
        )
    }

    private fun tryMediaControllerPlayback() {
        if (!active) return
        if (isPlaying()) {
            complete(true, "Playback already active")
            return
        }
        if (controllerAttempt >= MAX_CONTROLLER_ATTEMPTS) {
            log("MediaController playback failed after $MAX_CONTROLLER_ATTEMPTS attempts")
            tryMediaKey("MediaController attempts exhausted")
            return
        }

        controllerAttempt++
        log("MediaController play attempt $controllerAttempt/$MAX_CONTROLLER_ATTEMPTS")
        if (!actions.resumePlayback()) {
            log("MediaController rejected play command on attempt $controllerAttempt")
        }
        scheduleCheck(PLAYBACK_VERIFY_DELAY_MS) {
            if (isPlaying()) {
                complete(true, "MediaSession reports music playing after MediaController attempt $controllerAttempt")
            } else {
                log("Playback not confirmed after MediaController attempt $controllerAttempt")
                tryMediaControllerPlayback()
            }
        }
    }

    private fun tryMediaKey(reason: String) {
        if (!active) return
        if (isPlaying()) {
            complete(true, "Playback already active before Media Key fallback")
            return
        }

        log("Trying Media Key fallback: $reason")
        actions.sendMediaKey()
        scheduleCheck(MEDIA_KEY_VERIFY_DELAY_MS) {
            if (isPlaying()) {
                complete(true, "MediaSession reports music playing after Media Key fallback")
            } else if (!relaunchAttempted) {
                relaunchAttempted = true
                log("Playback not confirmed after Media Key; relaunching Spotify once")
                val relaunch = actions.relaunchSpotify()
                if (relaunch.launchRequested) {
                    waitForMediaController()
                } else if (!relaunch.forceStopSucceeded) {
                    log("Spotify could not be restarted; checking the existing MediaSession")
                    waitForMediaController()
                } else {
                    complete(false, "Spotify was force-stopped but its launch request failed")
                }
            } else {
                complete(false, "Playback not confirmed after final Media Key fallback")
            }
        }
    }

    private fun isPlaying(): Boolean =
        actions.getPlaybackState() == SpotifyController.State.PLAYING_MUSIC

    private fun scheduleCheck(delayMs: Long, action: () -> Unit) {
        scheduledCheck?.cancel()
        val checkId = ++scheduledCheckId
        var completed = false
        scheduledCheck = actions.postDelayed(delayMs) {
            if (active && !completed && scheduledCheckId == checkId) {
                completed = true
                scheduledCheck = null
                action()
            }
        }
    }

    private fun complete(success: Boolean, reason: String) {
        if (!active) return
        active = false
        controllerWaitId++
        scheduledCheckId++
        scheduledCheck?.cancel()
        scheduledCheck = null
        log(if (success) "Spotify MediaSession reports music playing: $reason" else "Playback recovery failed: $reason")
        actions.onComplete(success, reason)
    }

    private fun log(message: String) = actions.log(message)

    private companion object {
        const val MAX_CONTROLLER_ATTEMPTS = 3
        const val PLAYBACK_VERIFY_DELAY_MS = 500L
        const val MEDIA_KEY_VERIFY_DELAY_MS = 1_000L
    }
}
