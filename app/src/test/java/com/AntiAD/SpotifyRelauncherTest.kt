package com.AntiAD

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SpotifyRelauncherTest {
    @Test
    fun requestsLaunchAfterSuccessfulForceStop() {
        val actions = FakeActions().apply { shizukuRunning = true }
        val relauncher = SpotifyRelauncher(actions)

        val result = relauncher.relaunch()

        assertTrue(result.forceStopSucceeded)
        assertTrue(result.launchRequested)
        assertEquals(1, actions.forceStops)
        assertEquals(1, actions.launches)
    }

    @Test
    fun relaunchReusesExistingSessionWhenShizukuIsUnavailable() {
        val actions = FakeActions()
        val relauncher = SpotifyRelauncher(actions)

        val result = relauncher.relaunch()

        assertFalse(result.forceStopSucceeded)
        assertFalse(result.launchRequested)
        assertEquals(1, actions.initializations)
        assertEquals(0, actions.forceStops)
        assertEquals(0, actions.launches)
        assertTrue(actions.logs.any { it.contains("Shizuku unavailable") })
    }

    @Test
    fun relaunchAvoidsDuplicateLaunchWhenForceStopFails() {
        val actions = FakeActions().apply {
            shizukuRunning = true
            forceStopSucceeds = false
        }
        val relauncher = SpotifyRelauncher(actions)

        val result = relauncher.relaunch()

        assertFalse(result.forceStopSucceeded)
        assertFalse(result.launchRequested)
        assertEquals(1, actions.forceStops)
        assertEquals(0, actions.launches)
        assertTrue(actions.logs.any { it.contains("force-stop failed") })
    }

    @Test
    fun reportsLaunchFailureAfterSuccessfulForceStop() {
        val actions = FakeActions().apply {
            shizukuRunning = true
            launchSucceeds = false
        }
        val relauncher = SpotifyRelauncher(actions)

        val result = relauncher.relaunch()

        assertTrue(result.forceStopSucceeded)
        assertFalse(result.launchRequested)
        assertEquals(1, actions.forceStops)
        assertEquals(1, actions.launches)
    }

    private class FakeActions : SpotifyRelauncher.Actions {
        var shizukuRunning = false
        var forceStopSucceeds = true
        var launchSucceeds = true
        var initializations = 0
        var forceStops = 0
        var launches = 0
        val logs = mutableListOf<String>()

        override fun isShizukuRunning() = shizukuRunning

        override fun initializeShizuku() {
            initializations++
        }

        override fun forceStopSpotify(): Boolean {
            forceStops++
            return forceStopSucceeds
        }

        override fun launchSpotify(): Boolean {
            launches++
            return launchSucceeds
        }

        override fun log(message: String) {
            logs.add(message)
        }
    }
}
