package com.apoorvdarshan.calorietracker.services.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class InAppApkUpdaterTest {

    @Test
    fun `isTrustedReleaseUrl allows only HTTPS APK assets under this repo releases`() {
        assertTrue(
            InAppApkUpdater.isTrustedReleaseUrl(
                "https://github.com/naborajs/FudCast/releases/download/v1.2.0/FudCast-v1.2.0-arm64-v8a.apk"
            )
        )
        assertFalse(
            InAppApkUpdater.isTrustedReleaseUrl(
                "http://github.com/naborajs/FudCast/releases/download/v1.2.0/FudCast-v1.2.0-arm64-v8a.apk"
            )
        )
        assertFalse(
            InAppApkUpdater.isTrustedReleaseUrl(
                "https://evil.example.com/FudCast-v1.2.0-arm64-v8a.apk"
            )
        )
        assertFalse(
            InAppApkUpdater.isTrustedReleaseUrl(
                "https://github.com/naborajs/FudCast/releases/tag/v1.2.0"
            )
        )
    }

    @Test
    fun `daily update banner hides only for today and returns tomorrow or on newer version`() {
        assertTrue(DailyUpdateBannerPolicy.shouldShowToday("1.2.0", null, null, "2026-12-24"))
        assertFalse(DailyUpdateBannerPolicy.shouldShowToday("1.2.0", "1.2.0", "2026-12-24", "2026-12-24"))
        assertTrue(DailyUpdateBannerPolicy.shouldShowToday("1.2.0", "1.2.0", "2026-12-24", "2026-12-25"))
        assertTrue(DailyUpdateBannerPolicy.shouldShowToday("1.3.0", "1.2.0", "2026-12-24", "2026-12-24"))
        assertFalse(DailyUpdateBannerPolicy.shouldShowToday(null, null, null, "2026-12-24"))
    }

    @Test
    fun `progressPercent and formatBytesMb compute clean display values`() {
        assertEquals(50, InAppApkUpdater.progressPercent(50L, 100L))
        assertEquals(-1, InAppApkUpdater.progressPercent(50L, -1L))
        assertEquals(100, InAppApkUpdater.progressPercent(120L, 100L))
        assertEquals("72.9 MB", InAppApkUpdater.formatBytesMb((72.9 * 1024 * 1024).toLong()))
    }
}
