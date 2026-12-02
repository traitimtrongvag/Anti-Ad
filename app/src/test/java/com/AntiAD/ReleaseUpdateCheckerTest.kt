package com.AntiAD

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReleaseUpdateCheckerTest {
    @Test
    fun detectsNewerStableAndPrereleaseVersions() {
        assertTrue(ReleaseUpdateChecker.isNewerVersion("v0.1.2", "v0.1.1"))
        assertTrue(ReleaseUpdateChecker.isNewerVersion("v0.1.2-beta.2", "v0.1.2-beta.1"))
        assertTrue(ReleaseUpdateChecker.isNewerVersion("v0.1.2", "v0.1.2-rc.1"))
    }

    @Test
    fun ignoresCurrentOlderAndMalformedVersions() {
        assertFalse(ReleaseUpdateChecker.isNewerVersion("v0.1.1", "0.1.1"))
        assertFalse(ReleaseUpdateChecker.isNewerVersion("v0.1.0", "v0.1.1"))
        assertFalse(ReleaseUpdateChecker.isNewerVersion("preview", "v0.1.1"))
    }
}
