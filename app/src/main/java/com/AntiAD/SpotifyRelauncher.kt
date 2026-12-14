package com.AntiAD

internal class SpotifyRelauncher(private val actions: Actions) {
    data class Result(
        val forceStopSucceeded: Boolean,
        val launchRequested: Boolean
    )

    interface Actions {
        fun isShizukuRunning(): Boolean
        fun initializeShizuku()
        fun forceStopSpotify(): Boolean
        fun launchSpotify(): Boolean
        fun log(message: String)
    }

    fun forceStop(): Boolean {
        if (!actions.isShizukuRunning()) {
            actions.initializeShizuku()
        }
        if (!actions.isShizukuRunning()) {
            actions.log("Shizuku unavailable; Spotify was not force-stopped")
            return false
        }
        if (!actions.forceStopSpotify()) {
            actions.log("Spotify force-stop failed")
            return false
        }
        return true
    }

    fun relaunch(): Result {
        val forceStopSucceeded = forceStop()
        val launchRequested = forceStopSucceeded && actions.launchSpotify()
        val message = when {
            forceStopSucceeded && launchRequested ->
                "Spotify force-stop succeeded and launch was requested; verifying MediaSession"
            forceStopSucceeded ->
                "Spotify was force-stopped but the launch request failed"
            else ->
                "Spotify restart was not possible; recovery will reuse the existing Spotify session"
        }
        actions.log(message)
        return Result(forceStopSucceeded, launchRequested)
    }
}
