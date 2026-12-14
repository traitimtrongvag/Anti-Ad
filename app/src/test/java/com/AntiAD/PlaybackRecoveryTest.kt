package com.AntiAD

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackRecoveryTest {
    @Test
    fun confirmsPlaybackAfterFirstMediaControllerAttempt() {
        val actions = FakeActions().apply { playbackOnAttempt = 1 }
        val recovery = PlaybackRecovery(actions)

        recovery.start()
        actions.controllerReady()
        actions.runNextCheck()

        assertEquals(1, actions.playCommands)
        assertEquals(listOf(true), actions.completions)
    }

    @Test
    fun retriesMediaControllerWhenFirstAttemptDoesNotStartPlayback() {
        val actions = FakeActions().apply { playbackOnAttempt = 2 }
        val recovery = PlaybackRecovery(actions)

        recovery.start()
        actions.controllerReady()
        actions.runNextCheck()
        actions.runNextCheck()

        assertEquals(2, actions.playCommands)
        assertEquals(listOf(true), actions.completions)
    }

    @Test
    fun retriesWhenMediaControllerRejectsPlayCommand() {
        val actions = FakeActions().apply {
            playbackOnAttempt = 2
            failedPlayAttempts = 1
        }
        val recovery = PlaybackRecovery(actions)

        recovery.start()
        actions.controllerReady()
        actions.runNextCheck()
        actions.runNextCheck()

        assertEquals(2, actions.playCommands)
        assertTrue(actions.logs.any { it.contains("rejected play command") })
        assertEquals(listOf(true), actions.completions)
    }

    @Test
    fun usesMediaKeyAfterMediaControllerTimeout() {
        val actions = FakeActions().apply { playbackOnMediaKey = 1 }
        val recovery = PlaybackRecovery(actions)

        recovery.start()
        actions.controllerTimeout()
        actions.runNextCheck()

        assertEquals(0, actions.playCommands)
        assertEquals(1, actions.mediaKeyCommands)
        assertEquals(listOf(true), actions.completions)
    }

    @Test
    fun relaunchesSpotifyAndRetriesPlaybackAfterMediaKeyFails() {
        val actions = FakeActions().apply { playbackOnAttempt = 4 }
        val recovery = PlaybackRecovery(actions)

        recovery.start()
        actions.controllerReady()
        repeat(3) { actions.runNextCheck() }
        actions.runNextCheck()

        assertEquals(1, actions.mediaKeyCommands)
        assertEquals(1, actions.relaunches)
        assertEquals(2, actions.controllerWaits)

        actions.controllerReady()
        actions.runNextCheck()

        assertEquals(4, actions.playCommands)
        assertEquals(listOf(true), actions.completions)
    }

    @Test
    fun fallsBackToMediaKeyAndFailsAfterControllerTimeoutFollowingRelaunch() {
        val actions = FakeActions()
        val recovery = PlaybackRecovery(actions)

        recovery.start()
        actions.controllerReady()
        repeat(3) { actions.runNextCheck() }
        actions.runNextCheck()
        actions.controllerTimeout()
        actions.runNextCheck()

        assertEquals(3, actions.playCommands)
        assertEquals(2, actions.mediaKeyCommands)
        assertEquals(1, actions.relaunches)
        assertEquals(2, actions.controllerWaits)
        assertEquals(listOf(false), actions.completions)
    }

    @Test
    fun reportsFailureWhenSpotifyRelaunchFails() {
        val actions = FakeActions().apply { relaunchSucceeds = false }
        val recovery = PlaybackRecovery(actions)

        recovery.start()
        actions.controllerReady()
        repeat(3) { actions.runNextCheck() }
        actions.runNextCheck()

        assertEquals(1, actions.relaunches)
        assertEquals(1, actions.controllerWaits)
        assertEquals(listOf(false), actions.completions)
    }

    @Test
    fun reusesExistingSessionWhenRecoveryForceStopFails() {
        val actions = FakeActions().apply { forceStopSucceeds = false }
        val recovery = PlaybackRecovery(actions)

        recovery.start()
        actions.controllerReady()
        repeat(3) { actions.runNextCheck() }
        actions.runNextCheck()

        assertEquals(2, actions.controllerWaits)
        assertEquals(1, actions.relaunches)

        actions.playbackStatus = SpotifyController.State.PLAYING_MUSIC
        actions.controllerReady()

        assertEquals(3, actions.playCommands)
        assertEquals(listOf(true), actions.completions)
    }

    @Test
    fun doesNotSendPlayCommandsWhenMusicIsAlreadyPlaying() {
        val actions = FakeActions().apply { playbackStatus = SpotifyController.State.PLAYING_MUSIC }
        val recovery = PlaybackRecovery(actions)

        recovery.start()
        recovery.start()
        actions.controllerReady()

        assertEquals(1, actions.controllerWaits)
        assertEquals(0, actions.playCommands)
        assertEquals(0, actions.mediaKeyCommands)
        assertEquals(listOf(true), actions.completions)
    }

    @Test
    fun failsAfterBoundedFinalRecoveryAndIgnoresCallbacksAfterCancellation() {
        val actions = FakeActions()
        val recovery = PlaybackRecovery(actions)

        recovery.start()
        actions.controllerReady()
        repeat(3) { actions.runNextCheck() }
        actions.runNextCheck()
        actions.controllerReady()
        repeat(3) { actions.runNextCheck() }
        actions.runNextCheck()

        assertEquals(6, actions.playCommands)
        assertEquals(2, actions.mediaKeyCommands)
        assertEquals(1, actions.relaunches)
        assertEquals(listOf(false), actions.completions)
        actions.controllerReady()
        assertEquals(6, actions.playCommands)
        assertEquals(listOf(false), actions.completions)
    }

    @Test
    fun cancellationRemovesPendingVerificationAndIgnoresControllerCallbacks() {
        val actions = FakeActions()
        val recovery = PlaybackRecovery(actions)

        recovery.start()
        actions.controllerReady()
        assertEquals(1, actions.pendingChecks)

        recovery.cancel()
        actions.controllerReady()

        assertEquals(0, actions.pendingChecks)
        assertEquals(1, actions.playCommands)
        assertTrue(actions.completions.isEmpty())
    }

    @Test
    fun cancellationBeforeControllerReadyIgnoresDelayedReadyCallback() {
        val actions = FakeActions()
        val recovery = PlaybackRecovery(actions)

        recovery.start()
        recovery.cancel()
        actions.controllerReady()

        assertEquals(0, actions.playCommands)
        assertEquals(0, actions.pendingChecks)
        assertTrue(actions.completions.isEmpty())
    }

    @Test
    fun completionIgnoresLateControllerReadyCallback() {
        val actions = FakeActions()
        val recovery = PlaybackRecovery(actions)

        recovery.start()
        actions.controllerTimeout()
        actions.playbackStatus = SpotifyController.State.PLAYING_MUSIC
        actions.runNextCheck()
        actions.controllerReady()

        assertEquals(0, actions.playCommands)
        assertEquals(1, actions.mediaKeyCommands)
        assertEquals(0, actions.pendingChecks)
        assertEquals(listOf(true), actions.completions)
    }

    private class FakeActions : PlaybackRecovery.Actions {
        var playbackStatus = SpotifyController.State.PAUSED
        var playbackOnAttempt = Int.MAX_VALUE
        var playbackOnMediaKey = Int.MAX_VALUE
        var failedPlayAttempts = 0
        var relaunchSucceeds = true
        var forceStopSucceeds = true
        var playCommands = 0
        var mediaKeyCommands = 0
        var relaunches = 0
        var controllerWaits = 0
        val completions = mutableListOf<Boolean>()
        val logs = mutableListOf<String>()
        private val delayedChecks = ArrayDeque<PendingCheck>()
        private var onReady: (() -> Unit)? = null
        private var onTimeout: (() -> Unit)? = null

        override fun getPlaybackState() = playbackStatus

        override fun resumePlayback(): Boolean {
            playCommands++
            if (playCommands <= failedPlayAttempts) return false
            if (playCommands == playbackOnAttempt) playbackStatus = SpotifyController.State.PLAYING_MUSIC
            return true
        }

        override fun sendMediaKey() {
            mediaKeyCommands++
            if (mediaKeyCommands == playbackOnMediaKey) playbackStatus = SpotifyController.State.PLAYING_MUSIC
        }

        override fun relaunchSpotify(): SpotifyRelauncher.Result {
            relaunches++
            return SpotifyRelauncher.Result(
                forceStopSucceeded = forceStopSucceeds,
                launchRequested = forceStopSucceeds && relaunchSucceeds
            )
        }

        override fun waitForMediaController(onReady: () -> Unit, onTimeout: () -> Unit) {
            controllerWaits++
            this.onReady = onReady
            this.onTimeout = onTimeout
        }

        override fun postDelayed(delayMs: Long, action: () -> Unit): PlaybackRecovery.Cancellation {
            val check = PendingCheck(action)
            delayedChecks.addLast(check)
            return object : PlaybackRecovery.Cancellation {
                override fun cancel() {
                    delayedChecks.remove(check)
                }
            }
        }

        override fun log(message: String) {
            logs.add(message)
        }

        override fun onComplete(success: Boolean, reason: String) {
            completions.add(success)
        }

        fun controllerReady() {
            onReady?.invoke()
        }

        fun controllerTimeout() {
            onTimeout?.invoke()
        }

        fun runNextCheck() {
            assertTrue("Expected a scheduled playback verification", delayedChecks.isNotEmpty())
            delayedChecks.removeFirst().action()
        }

        val pendingChecks: Int get() = delayedChecks.size

        private class PendingCheck(val action: () -> Unit)
    }
}
