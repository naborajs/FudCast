package com.apoorvdarshan.calorietracker.services.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AndroidUpdateCheckerTest {

    @Test
    fun `isNewerVersion compares semver accurately`() {
        assertTrue(AndroidUpdateChecker.isNewerVersion("1.1.0", "1.0.0"))
        assertTrue(AndroidUpdateChecker.isNewerVersion("v2.0.0", "1.9.9"))
        assertTrue(AndroidUpdateChecker.isNewerVersion("1.0.2", "1.0.1"))
        assertFalse(AndroidUpdateChecker.isNewerVersion("1.0.0", "1.0.0"))
        assertFalse(AndroidUpdateChecker.isNewerVersion("0.9.5", "1.0.0"))
    }

    @Test
    fun `parseGitHubRelease selects direct APK asset URL when newer`() {
        val json = """
            {
              "tag_name": "v1.2.0",
              "html_url": "https://github.com/naborajs/FudCast/releases/tag/v1.2.0",
              "body": "Smaller APK and faster cold start.",
              "assets": [
                {
                  "name": "FudCast-v1.2.0-arm64.apk",
                  "browser_download_url": "https://github.com/naborajs/FudCast/releases/download/v1.2.0/FudCast-v1.2.0-arm64.apk"
                }
              ]
            }
        """.trimIndent()
        val state = AndroidUpdateChecker.parseGitHubRelease(json, "1.0.0")
        assertTrue(state is AndroidUpdateState.Available)
        val avail = state as AndroidUpdateState.Available
        assertEquals("1.2.0", avail.latest)
        assertTrue(avail.downloadUrl?.endsWith(".apk") == true)
        assertEquals("Smaller APK and faster cold start.", avail.releaseNotes)
    }

    @Test
    fun `parseGitHubRelease reports UpToDate when version matches`() {
        val json = """{"tag_name":"v1.0.0","html_url":"https://github.com/naborajs/FudCast/releases/tag/v1.0.0","assets":[]}"""
        val state = AndroidUpdateChecker.parseGitHubRelease(json, "1.0.0")
        assertTrue(state is AndroidUpdateState.UpToDate)
    }

    @Test
    fun `parseGitHubRelease picks matching ABI APK when split assets are published`() {
        val json = """
            {
              "tag_name": "v1.1.0",
              "html_url": "https://github.com/naborajs/FudCast/releases/tag/v1.1.0",
              "assets": [
                {
                  "name": "FudCast-v1.1.0-armeabi-v7a.apk",
                  "browser_download_url": "https://github.com/naborajs/FudCast/releases/download/v1.1.0/FudCast-v1.1.0-armeabi-v7a.apk"
                },
                {
                  "name": "FudCast-v1.1.0-arm64-v8a.apk",
                  "browser_download_url": "https://github.com/naborajs/FudCast/releases/download/v1.1.0/FudCast-v1.1.0-arm64-v8a.apk"
                }
              ]
            }
        """.trimIndent()
        val arm64 = AndroidUpdateChecker.parseGitHubRelease(json, "1.0.2", "arm64-v8a") as AndroidUpdateState.Available
        assertTrue(arm64.downloadUrl?.endsWith("arm64-v8a.apk") == true)
        val arm32 = AndroidUpdateChecker.parseGitHubRelease(json, "1.0.2", "armeabi-v7a") as AndroidUpdateState.Available
        assertTrue(arm32.downloadUrl?.endsWith("armeabi-v7a.apk") == true)
    }
}
