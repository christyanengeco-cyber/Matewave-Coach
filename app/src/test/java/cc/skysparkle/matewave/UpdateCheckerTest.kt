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

    @Test
    fun parsesNewestPublishedReleaseWithItsApkAsset() {
        val body = """[
            {"draft": true, "tag_name": "v9.9.9", "html_url": "https://x/draft",
             "assets": [{"name": "draft.apk", "browser_download_url": "https://x/draft.apk"}]},
            {"draft": false, "tag_name": "v2.2.0-coach", "html_url": "https://x/release",
             "assets": [
                {"name": "notes.txt", "browser_download_url": "https://x/notes.txt"},
                {"name": "Matewave-Coach-2.2.0-debug.apk", "browser_download_url": "https://x/app.apk"}
             ]}
        ]"""
        val release = UpdateChecker.parseReleases(body)!!
        org.junit.Assert.assertEquals("v2.2.0-coach", release.tag)
        org.junit.Assert.assertEquals("https://x/release", release.url)
        org.junit.Assert.assertEquals("https://x/app.apk", release.apkUrl)
    }

    @Test
    fun releaseWithoutApkLeavesApkUrlNull() {
        val body = """[{"draft": false, "tag_name": "v2.2.0-coach", "html_url": "https://x/release"}]"""
        val release = UpdateChecker.parseReleases(body)!!
        org.junit.Assert.assertEquals(null, release.apkUrl)
    }
}
