package com.AntiAD

import android.media.session.PlaybackState
import org.junit.Assert.assertEquals
import org.junit.Test

class SpotifyControllerTest {
    @Test
    fun bufferingIsNotReportedAsConfirmedPlayback() {
        assertEquals(
            SpotifyController.State.UNKNOWN,
            SpotifyController.classifyPlaybackState(PlaybackState.STATE_BUFFERING, "Track title")
        )
    }

    @Test
    fun playingStateUsesTitleToDistinguishAds() {
        assertEquals(
            SpotifyController.State.PLAYING_MUSIC,
            SpotifyController.classifyPlaybackState(PlaybackState.STATE_PLAYING, "Track title")
        )
        assertEquals(
            SpotifyController.State.PLAYING_AD,
            SpotifyController.classifyPlaybackState(PlaybackState.STATE_PLAYING, "Advertisement")
        )
    }

    @Test
    fun playbackOnlyKeywordDoesNotClassifyTrackAsAd() {
        assertEquals(
            SpotifyController.State.PLAYING_MUSIC,
            SpotifyController.classifyPlaybackState(PlaybackState.STATE_PLAYING, "باز یابی")
        )
    }

    @Test
    fun activeSpotifySessionIsPreferredOverConnectedBrowserFallback() {
        val active = SpotifyController.SessionCandidate(
            packageName = "com.spotify.music",
            playbackState = PlaybackState.STATE_PAUSED,
            controller = "active"
        )
        val browser = SpotifyController.SessionCandidate(
            packageName = "com.spotify.music",
            playbackState = PlaybackState.STATE_PLAYING,
            controller = "browser"
        )

        assertEquals(
            "active",
            SpotifyController.selectCurrentSpotifyController(listOf(active), browser)
        )
    }

    @Test
    fun disconnectedOrStaleSpotifySessionUsesValidBrowserFallback() {
        val stale = SpotifyController.SessionCandidate(
            packageName = "com.spotify.music",
            playbackState = PlaybackState.STATE_NONE,
            controller = "stale"
        )
        val wrongPackage = SpotifyController.SessionCandidate(
            packageName = "com.example.other",
            playbackState = PlaybackState.STATE_PLAYING,
            controller = "other"
        )
        val browser = SpotifyController.SessionCandidate(
            packageName = "com.spotify.music",
            playbackState = PlaybackState.STATE_PAUSED,
            controller = "browser"
        )

        assertEquals(
            "browser",
            SpotifyController.selectCurrentSpotifyController(listOf(stale, wrongPackage), browser)
        )
        assertEquals(
            null,
            SpotifyController.selectCurrentSpotifyController(listOf(stale), null)
        )
    }
}
