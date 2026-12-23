package cc.skysparkle.matewave

import cc.skysparkle.matewave.data.UpdateChecker
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateCheckerTest {

    @Test
    fun newerTagsAreDetected() {
        assertTrue(UpdateChecker.isNewer("v2.1.1-coach", "2.1.0-coach"))
        assertTrue(UpdateChecker.isNewer("v2.2.0", "2.1.9-coach"))
        assertTrue(UpdateChecker.isNewer("v3.0.0-coach", "2.9.9"))
        assertTrue(UpdateChecker.isNewer("v2.1.0", "2.0.9"))
    }

    @Test
    fun sameOrOlderTagsAreNotNewer() {
        assertFalse(UpdateChecker.isNewer("v2.1.0-coach", "2.1.0-coach"))
        assertFalse(UpdateChecker.isNewer("v2.0.0-coach", "2.1.0-coach"))
        assertFalse(UpdateChecker.isNewer("v1.9.9", "2.0.0"))
        assertFalse(UpdateChecker.isNewer("", "2.1.0"))
    }

    @Test
    fun missingPartsCountAsZero() {
        assertFalse(UpdateChecker.isNewer("v2.1", "2.1.0"))
        assertTrue(UpdateChecker.isNewer("v2.1.1", "2.1"))
    }
}
