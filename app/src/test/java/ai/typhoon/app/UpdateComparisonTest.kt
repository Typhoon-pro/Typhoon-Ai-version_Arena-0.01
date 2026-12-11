package ai.typhoon.app

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Version ordering for the weekly update check.
 *
 * Uses [Version.compare] rather than the worker itself because the worker needs
 * WorkManager and a Context; the comparison is the only part with logic worth
 * pinning down.
 */
class UpdateComparisonTest {

    @Test
    fun `later patch wins`() {
        assertEquals(1, Version.compare("1.0.1", "1.0.0"))
        assertEquals(1, Version.compare("1.0.10", "1.0.9"))
    }

    @Test
    fun `later minor and major win`() {
        assertEquals(1, Version.compare("1.1.0", "1.0.9"))
        assertEquals(1, Version.compare("2.0.0", "1.99.99"))
    }

    @Test
    fun `earlier versions lose`() {
        assertEquals(-1, Version.compare("1.0.0", "1.0.1"))
        assertEquals(-1, Version.compare("0.9.9", "1.0.0"))
    }

    @Test
    fun `equal versions compare equal`() {
        assertEquals(0, Version.compare("1.0.0", "1.0.0"))
        assertEquals(0, Version.compare("1.0", "1.0.0"))
        assertEquals(0, Version.compare("v1.0.0", "1.0.0"))
    }

    @Test
    fun `prerelease suffix sorts below its release`() {
        assertEquals(-1, Version.compare("1.0.0-rc1", "1.0.0"))
        assertEquals(1, Version.compare("1.0.0-rc2", "1.0.0-rc1"))
    }

    @Test
    fun `handles tags with a leading v and stray words`() {
        assertEquals(1, Version.compare("v1.2.0", "v1.1.4"))
        assertEquals(0, Version.compare("release-2.1.0", "2.1.0"))
    }
}
