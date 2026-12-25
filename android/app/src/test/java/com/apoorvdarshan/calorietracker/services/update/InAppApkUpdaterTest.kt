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

    @Test
    fun `ApkArchiveValidator accepts matching cert upgrades and rejects corrupt, wrong-package, downgrade, or mismatched certs`() {
        val validCert = "9f46e78ac2c1ae0610474c17dc713c77626b401a9aa15eeac493af49075ea0fd"
        val otherCert = "91025a8d12590382a20ebb7756086449fb5e4cccd3301d9dd461e07a0dc6dfa6"

        assertEquals(
            ApkValidationResult.Valid,
            ApkArchiveValidator.validate(
                installedPackage = "com.naborajs.fudcast",
                installedVersionCode = 60L,
                installedCertDigests = setOf(validCert.uppercase()),
                archivePackage = "com.naborajs.fudcast",
                archiveVersionCode = 61L,
                archiveCertDigests = setOf(validCert),
                targetVersion = "1.4.0"
            )
        )

        val corrupt = ApkArchiveValidator.validate(
            installedPackage = "com.naborajs.fudcast",
            installedVersionCode = 60L,
            installedCertDigests = setOf(validCert),
            archivePackage = null,
            archiveVersionCode = null,
            archiveCertDigests = emptySet(),
            targetVersion = "1.4.0"
        )
        assertTrue(corrupt is ApkValidationResult.Invalid)

        val wrongPkg = ApkArchiveValidator.validate(
            installedPackage = "com.naborajs.fudcast",
            installedVersionCode = 60L,
            installedCertDigests = setOf(validCert),
            archivePackage = "com.other.app",
            archiveVersionCode = 61L,
            archiveCertDigests = setOf(validCert),
            targetVersion = "1.4.0"
        )
        assertTrue(wrongPkg is ApkValidationResult.Invalid)

        val downgrade = ApkArchiveValidator.validate(
            installedPackage = "com.naborajs.fudcast",
            installedVersionCode = 61L,
            installedCertDigests = setOf(validCert),
            archivePackage = "com.naborajs.fudcast",
            archiveVersionCode = 60L,
            archiveCertDigests = setOf(validCert),
            targetVersion = "1.3.0"
        )
        assertTrue(downgrade is ApkValidationResult.Invalid)

        val mismatch = ApkArchiveValidator.validate(
            installedPackage = "com.naborajs.fudcast",
            installedVersionCode = 60L,
            installedCertDigests = setOf(otherCert),
            archivePackage = "com.naborajs.fudcast",
            archiveVersionCode = 61L,
            archiveCertDigests = setOf(validCert),
            targetVersion = "1.4.0"
        )
        assertTrue(mismatch is ApkValidationResult.SignatureMismatch)
        assertTrue((mismatch as ApkValidationResult.SignatureMismatch).reason.contains("Back up"))
    }
}
