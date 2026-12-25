package com.mremotedroid.app

import com.mremotedroid.app.update.AppUpdate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppUpdateTest {

    private fun release(tag: String = "v1.0.42", url: String = "https://github.com/aambp/remotalis/releases/download/v1.0.42/Remotalis.apk", name: String = "Remotalis.apk", prerelease: Boolean = false) =
        """{"tag_name":"$tag","draft":false,"prerelease":$prerelease,"assets":[
            {"name":"notes.txt","browser_download_url":"https://github.com/aambp/remotalis/releases/download/$tag/notes.txt"},
            {"name":"$name","browser_download_url":"$url"}]}"""

    @Test
    fun `reads the build number and the APK of the latest release`() {
        val r = AppUpdate.parseLatest(release())!!
        assertEquals(42L, r.versionCode)
        assertEquals("v1.0.42", r.tag)
        assertTrue(r.apkUrl.endsWith("/Remotalis.apk"))
    }

    @Test
    fun `ignores a release without the APK`() {
        assertNull(AppUpdate.parseLatest(release(name = "other.apk")))
    }

    @Test
    fun `ignores a tag that is not a build of this app`() {
        assertNull(AppUpdate.parseLatest(release(tag = "essai")))
        assertNull(AppUpdate.parseLatest(release(tag = "v2.0.3")))
    }

    @Test
    fun `ignores a prerelease, the trial builds`() {
        assertNull(AppUpdate.parseLatest(release(prerelease = true)))
    }

    @Test
    fun `refuses a download from another host or over plain http`() {
        assertNull(AppUpdate.parseLatest(release(url = "https://example.com/Remotalis.apk")))
        assertNull(AppUpdate.parseLatest(release(url = "http://github.com/aambp/remotalis/Remotalis.apk")))
    }

    @Test
    fun `accepts GitHub's own download hosts`() {
        assertTrue(AppUpdate.isTrusted("https://objects.githubusercontent.com/x/Remotalis.apk"))
        assertTrue(AppUpdate.isTrusted("https://github.com/aambp/remotalis/releases/download/v1.0.1/Remotalis.apk"))
        assertFalse(AppUpdate.isTrusted("https://evilgithub.com/Remotalis.apk"))
        assertFalse(AppUpdate.isTrusted("not a url"))
    }

    @Test
    fun `broken JSON gives no release`() {
        assertNull(AppUpdate.parseLatest("<html>rate limited</html>"))
    }
}
