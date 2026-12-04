package dev.anilbeesetti.nextplayer.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AppVersionTest {

    @Test
    fun parsesStandardTagsAndNames() {
        val v1 = AppVersion.parse(raw = "v1.0.0")
        assertNotNull(v1)
        assertEquals(
            1,
            v1!!.major,
        )
        assertEquals(
            0,
            v1.minor,
        )
        assertEquals(
            0,
            v1.patch,
        )
        assertFalse(v1.isPreRelease)

        val v2 = AppVersion.parse(raw = "NextPlayer v1.2.9")
        assertNotNull(v2)
        assertEquals(
            "1.2.9",
            v2!!.formatted,
        )

        val beta = AppVersion.parse(raw = "v1.3.0-beta.2+85")
        assertNotNull(beta)
        assertTrue(beta!!.isPreRelease)
        assertEquals(
            "beta.2",
            beta.preRelease,
        )
        assertEquals(
            85L,
            beta.buildNumber,
        )

        assertNull(AppVersion.parse(raw = "invalid-tag"))
    }

    @Test
    fun comparesNumericVersionsAndPreReleasesProperly() {
        val v109 = AppVersion.parse(raw = "v1.0.9")!!
        val v1010 = AppVersion.parse(raw = "v1.0.10")!!
        val v110Beta2 = AppVersion.parse(raw = "v1.1.0-beta.2")!!
        val v110Beta10 = AppVersion.parse(raw = "v1.1.0-beta.10")!!
        val v110Rc1 = AppVersion.parse(raw = "v1.1.0-rc1")!!
        val v110 = AppVersion.parse(raw = "v1.1.0")!!

        assertTrue(v1010 > v109)
        assertTrue(v110Beta10 > v110Beta2)
        assertTrue(v110Rc1 > v110Beta10)
        assertTrue(v110 > v110Rc1)
    }

    @Test
    fun installedVersionDoesNotMismatchWithMatchingRemoteTag() {
        val installed = InstalledAppVersion(
            versionName = "1.0.0",
            versionCode = 78L,
        )
        val sameTag = AppVersion.parse(raw = "v1.0.0")!!
        val olderTag = AppVersion.parse(raw = "v0.9.9")!!
        val betaSameCore = AppVersion.parse(raw = "v1.0.0-beta.1")!!
        val newerBuildSameCore = AppVersion.parse(raw = "v1.0.0+79")!!
        val sameBuildSameCore = AppVersion.parse(raw = "v1.0.0+78")!!
        val newerPatch = AppVersion.parse(raw = "v1.0.1")!!

        assertFalse(installed.isOlderThan(remoteVersion = sameTag))
        assertFalse(installed.isOlderThan(remoteVersion = olderTag))
        assertFalse(installed.isOlderThan(remoteVersion = betaSameCore))
        assertFalse(installed.isOlderThan(remoteVersion = sameBuildSameCore))
        assertTrue(installed.isOlderThan(remoteVersion = newerBuildSameCore))
        assertTrue(installed.isOlderThan(remoteVersion = newerPatch))
        assertEquals(
            "1.0.0 (build 78)",
            installed.displayLabel,
        )
    }
}
