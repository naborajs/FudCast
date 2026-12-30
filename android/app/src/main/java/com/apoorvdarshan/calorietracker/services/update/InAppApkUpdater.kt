package com.apoorvdarshan.calorietracker.services.update

import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import com.apoorvdarshan.calorietracker.services.SecureHttpClient
import com.apoorvdarshan.calorietracker.services.ai.await
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import java.time.LocalDate
import java.util.Locale
import java.util.concurrent.TimeUnit

sealed class InAppUpdateState {
    data object Idle : InAppUpdateState()
    data class Downloading(
        val version: String,
        val percent: Int,
        val downloadedBytes: Long,
        val totalBytes: Long
    ) : InAppUpdateState()
    data class ReadyToInstall(val version: String, val apkFile: File) : InAppUpdateState()
    data class NeedsPermission(val version: String, val apkFile: File, val githubUrl: String) : InAppUpdateState()
    data class SignatureMismatch(val version: String, val message: String, val githubUrl: String) : InAppUpdateState()
    data class Failed(val version: String, val message: String, val githubUrl: String) : InAppUpdateState()
}

/** Result of inspecting a downloaded APK before handing it to Android's package installer. */
sealed class ApkValidationResult {
    data object Valid : ApkValidationResult()
    data class Invalid(val reason: String) : ApkValidationResult()
    data class SignatureMismatch(val reason: String) : ApkValidationResult()
}

/**
 * Pure JVM policy deciding whether the Home update banner should appear today.
 * Dismissing only hides the banner until the next calendar day (or a newer release).
 */
object DailyUpdateBannerPolicy {
    fun shouldShowToday(
        latestVersion: String?,
        dismissedVersion: String?,
        dismissedDateIso: String?,
        todayIso: String
    ): Boolean {
        if (latestVersion.isNullOrBlank()) return false
        if (dismissedVersion != latestVersion) return true
        return dismissedDateIso != todayIso
    }
}

/** Pure JVM validator for APK package identity, version ordering, and signing-certificate continuity. */
object ApkArchiveValidator {
    fun validate(
        installedPackage: String,
        installedVersionCode: Long,
        installedCertDigests: Set<String>,
        archivePackage: String?,
        archiveVersionCode: Long?,
        archiveCertDigests: Set<String>,
        targetVersion: String
    ): ApkValidationResult {
        if (archivePackage.isNullOrBlank() || archiveVersionCode == null) {
            return ApkValidationResult.Invalid("Downloaded APK is corrupted or incomplete. Please retry or download from GitHub.")
        }
        if (archivePackage != installedPackage) {
            return ApkValidationResult.Invalid("Downloaded APK belongs to a different app ($archivePackage).")
        }
        if (archiveVersionCode < installedVersionCode) {
            return ApkValidationResult.Invalid("Downloaded APK (build $archiveVersionCode) is older than the installed app (build $installedVersionCode).")
        }
        val installedNorm = installedCertDigests.map { it.lowercase(Locale.ROOT) }.filter { it.isNotBlank() }.toSet()
        val archiveNorm = archiveCertDigests.map { it.lowercase(Locale.ROOT) }.filter { it.isNotBlank() }.toSet()
        if (archiveNorm.isEmpty()) {
            return ApkValidationResult.Invalid(
                "Downloaded APK is missing a valid signing certificate. Please retry or download v$targetVersion from GitHub."
            )
        }
        if (installedNorm.isNotEmpty() && installedNorm.intersect(archiveNorm).isEmpty()) {
            return ApkValidationResult.SignatureMismatch(
                "This update uses a different signing key than your installed build. Back up your diary first, uninstall this older build once, then install v$targetVersion from GitHub — future updates will install smoothly in-place."
            )
        }
        return ApkValidationResult.Valid
    }
}

/**
 * Downloads the device-matching GitHub Release APK directly inside FudCast, verifies archive
 * integrity and signing certificate continuity, checks Android's install-unknown-apps permission,
 * and hands the verified file to the system package installer.
 */
object InAppApkUpdater {
    private const val ALLOWED_PREFIX = "https://github.com/${AndroidUpdateChecker.GITHUB_REPO}/releases/"
    private const val BANNER_PREFS = "fudcast_update_banner"
    private const val KEY_DISMISSED_VERSION = "dismissed_version"
    private const val KEY_DISMISSED_DATE = "dismissed_date"
    private const val UPDATES_DIR = "updates"

    private val _state = MutableStateFlow<InAppUpdateState>(InAppUpdateState.Idle)
    val state: StateFlow<InAppUpdateState> = _state.asStateFlow()

    private val _available = MutableStateFlow<AndroidUpdateState.Available?>(null)
    val available: StateFlow<AndroidUpdateState.Available?> = _available.asStateFlow()

    private val _bannerDismissRevision = MutableStateFlow(0)
    val bannerDismissRevision: StateFlow<Int> = _bannerDismissRevision.asStateFlow()

    private val activeJobLock = Any()

    @Volatile
    private var downloadJob: Job? = null

    private val httpClient: OkHttpClient by lazy {
        SecureHttpClient.builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(120, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(false)
            .build()
    }

    /** Restricts in-app APK downloads strictly to HTTPS releases on this repository. */
    internal fun isTrustedReleaseUrl(url: String?): Boolean {
        if (url.isNullOrBlank()) return false
        val trimmed = url.trim()
        return trimmed.startsWith(ALLOWED_PREFIX) && trimmed.substringBefore('?').lowercase(Locale.ROOT).endsWith(".apk")
    }

    internal fun progressPercent(downloaded: Long, total: Long): Int {
        if (total <= 0L) return -1
        return ((downloaded * 100L) / total).toInt().coerceIn(0, 100)
    }

    internal fun formatBytesMb(bytes: Long): String =
        String.format(Locale.US, "%.1f MB", bytes.coerceAtLeast(0L) / (1024.0 * 1024.0))

    fun setAvailable(context: Context, info: AndroidUpdateState.Available?) {
        _available.value = info
        if (info == null) {
            cancelDownload()
            _state.value = InAppUpdateState.Idle
            cleanupOldApks(context)
        }
    }

    fun shouldShowBannerToday(context: Context, info: AndroidUpdateState.Available): Boolean {
        val prefs = context.getSharedPreferences(BANNER_PREFS, Context.MODE_PRIVATE)
        return DailyUpdateBannerPolicy.shouldShowToday(
            latestVersion = info.latest,
            dismissedVersion = prefs.getString(KEY_DISMISSED_VERSION, null),
            dismissedDateIso = prefs.getString(KEY_DISMISSED_DATE, null),
            todayIso = LocalDate.now().toString()
        )
    }

    /** Hides the Home update banner for today only — it reappears tomorrow until updated. */
    fun dismissBannerForToday(context: Context, version: String) {
        context.getSharedPreferences(BANNER_PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_DISMISSED_VERSION, version)
            .putString(KEY_DISMISSED_DATE, LocalDate.now().toString())
            .apply()
        _bannerDismissRevision.value += 1
    }

    fun canRequestPackageInstalls(context: Context): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.packageManager.canRequestPackageInstalls()
        } else {
            true
        }

    fun openInstallPermissionSettings(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val intent = Intent(
            Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
            Uri.parse("package:${context.packageName}")
        ).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(intent) }
    }

    /** Re-checks permission after returning from Android Settings so installation can resume smoothly. */
    fun refreshPermissionState(context: Context) {
        val current = _state.value
        if (current is InAppUpdateState.NeedsPermission && current.apkFile.exists() && canRequestPackageInstalls(context)) {
            _state.value = InAppUpdateState.ReadyToInstall(current.version, current.apkFile)
        }
    }

    private fun isCurrentJob(job: Job?): Boolean = synchronized(activeJobLock) {
        job != null && downloadJob === job && job.isActive
    }

    fun cancelDownload() {
        val job = synchronized(activeJobLock) {
            val current = downloadJob
            downloadJob = null
            current
        }
        job?.cancel()
        if (_state.value is InAppUpdateState.Downloading) {
            _state.value = InAppUpdateState.Idle
        }
    }

    fun startOrResumeUpdate(
        context: Context,
        info: AndroidUpdateState.Available,
        scope: CoroutineScope
    ) {
        val appCtx = context.applicationContext
        val apkUrl = info.downloadUrl
        val githubUrl = info.releasePageUrl.takeIf { it.startsWith("https://") }
            ?: AndroidUpdateChecker.GITHUB_RELEASES_PAGE_URL

        val newJob = synchronized(activeJobLock) {
            if (downloadJob?.isActive == true || _state.value is InAppUpdateState.Downloading) return

            val job = scope.launch(start = CoroutineStart.LAZY) {
                val thisJob = coroutineContext[Job]
                try {
                    // If already downloaded cleanly for this version, validate again off the main thread.
                    val existing = _state.value
                    if (existing is InAppUpdateState.ReadyToInstall && existing.version == info.latest && existing.apkFile.exists()) {
                        validateAndTriggerInstall(appCtx, info.latest, existing.apkFile, githubUrl, thisJob)
                        return@launch
                    }
                    if (existing is InAppUpdateState.NeedsPermission && existing.version == info.latest && existing.apkFile.exists()) {
                        validateAndTriggerInstall(appCtx, info.latest, existing.apkFile, githubUrl, thisJob)
                        return@launch
                    }

                    if (!isTrustedReleaseUrl(apkUrl)) {
                        if (isCurrentJob(thisJob)) {
                            _state.value = InAppUpdateState.Failed(
                                version = info.latest,
                                message = "No direct APK asset found for this device.",
                                githubUrl = githubUrl
                            )
                        }
                        return@launch
                    }

                    val targetFile = apkFileForVersion(appCtx, info.latest)
                    if (targetFile.exists() && targetFile.length() > 1024L * 1024L) {
                        val cachedValidation = validateDownloadedApk(appCtx, info.latest, targetFile)
                        if (!isCurrentJob(thisJob)) return@launch
                        when (cachedValidation) {
                            is ApkValidationResult.Valid -> {
                                triggerInstallOrRequestPermission(appCtx, info.latest, targetFile, githubUrl)
                                return@launch
                            }
                            is ApkValidationResult.SignatureMismatch -> {
                                _state.value = InAppUpdateState.SignatureMismatch(info.latest, cachedValidation.reason, githubUrl)
                                return@launch
                            }
                            is ApkValidationResult.Invalid -> {
                                // Delete corrupt or stale cached APK and fall through to a clean re-download.
                                runCatching { targetFile.delete() }
                            }
                        }
                    }

                    if (isCurrentJob(thisJob)) {
                        _state.value = InAppUpdateState.Downloading(info.latest, 0, 0L, -1L)
                    }
                    val downloaded = downloadApk(appCtx, info.latest, apkUrl!!, targetFile, thisJob)
                    validateAndTriggerInstall(appCtx, info.latest, downloaded, githubUrl, thisJob)
                } catch (cancelled: CancellationException) {
                    synchronized(activeJobLock) {
                        if (downloadJob === thisJob && _state.value is InAppUpdateState.Downloading) {
                            _state.value = InAppUpdateState.Idle
                        }
                    }
                    throw cancelled
                } catch (e: Exception) {
                    synchronized(activeJobLock) {
                        if (downloadJob === thisJob) {
                            if (thisJob?.isActive == true) {
                                _state.value = InAppUpdateState.Failed(
                                    version = info.latest,
                                    message = e.message?.take(120) ?: "Download failed. Try again or use GitHub.",
                                    githubUrl = githubUrl
                                )
                            } else if (_state.value is InAppUpdateState.Downloading) {
                                _state.value = InAppUpdateState.Idle
                            }
                        }
                    }
                } finally {
                    synchronized(activeJobLock) {
                        if (downloadJob === thisJob) {
                            downloadJob = null
                        }
                    }
                }
            }
            downloadJob = job
            job
        }
        newJob.start()
    }

    private suspend fun downloadApk(
        context: Context,
        version: String,
        url: String,
        targetFile: File,
        ownerJob: Job?
    ): File = withContext(Dispatchers.IO) {
        val dir = targetFile.parentFile ?: File(context.cacheDir, UPDATES_DIR)
        if (!dir.exists()) dir.mkdirs()
        val partFile = File(dir, "${targetFile.name}.part")
        if (partFile.exists()) partFile.delete()

        val request = Request.Builder()
            .url(url)
            .header("User-Agent", "FudCast-Android-Updater/$version (+https://github.com/${AndroidUpdateChecker.GITHUB_REPO})")
            .get()
            .build()

        try {
            httpClient.newCall(request).await().use { response ->
                if (!response.isSuccessful) {
                    throw IllegalStateException("Server returned HTTP ${response.code}")
                }
                val body = response.body
                val total = body.contentLength()
                var downloaded = 0L
                var lastEmitMs = 0L
                val buffer = ByteArray(64 * 1024)

                body.byteStream().use { input ->
                    FileOutputStream(partFile).use { output ->
                        while (true) {
                            ensureActive()
                            val read = input.read(buffer)
                            if (read == -1) break
                            output.write(buffer, 0, read)
                            downloaded += read
                            val now = System.currentTimeMillis()
                            if (now - lastEmitMs >= 100L || (total > 0L && downloaded >= total)) {
                                lastEmitMs = now
                                if (isCurrentJob(ownerJob)) {
                                    _state.value = InAppUpdateState.Downloading(
                                        version = version,
                                        percent = progressPercent(downloaded, total),
                                        downloadedBytes = downloaded,
                                        totalBytes = total
                                    )
                                }
                            }
                        }
                        output.flush()
                    }
                }
            }
        } catch (t: Throwable) {
            runCatching { partFile.delete() }
            throw t
        }

        ensureActive()
        if (partFile.length() < 1024L * 1024L) {
            partFile.delete()
            throw IllegalStateException("Downloaded APK file looked incomplete.")
        }
        if (targetFile.exists()) targetFile.delete()
        if (!partFile.renameTo(targetFile)) {
            partFile.copyTo(targetFile, overwrite = true)
            partFile.delete()
        }
        targetFile
    }

    private suspend fun validateAndTriggerInstall(
        context: Context,
        version: String,
        apkFile: File,
        githubUrl: String,
        ownerJob: Job?
    ) {
        val result = validateDownloadedApk(context, version, apkFile)
        if (!isCurrentJob(ownerJob)) return
        when (result) {
            is ApkValidationResult.Valid -> triggerInstallOrRequestPermission(context, version, apkFile, githubUrl)
            is ApkValidationResult.SignatureMismatch -> {
                _state.value = InAppUpdateState.SignatureMismatch(version, result.reason, githubUrl)
            }
            is ApkValidationResult.Invalid -> {
                runCatching { apkFile.delete() }
                _state.value = InAppUpdateState.Failed(version, result.reason, githubUrl)
            }
        }
    }

    @Suppress("DEPRECATION")
    private suspend fun validateDownloadedApk(
        context: Context,
        targetVersion: String,
        apkFile: File
    ): ApkValidationResult = withContext(Dispatchers.IO) {
        val pm = context.packageManager
        val sigFlag = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            PackageManager.GET_SIGNING_CERTIFICATES
        } else {
            PackageManager.GET_SIGNATURES
        }
        val installedInfo = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageInfo(context.packageName, PackageManager.PackageInfoFlags.of(sigFlag.toLong()))
            } else {
                pm.getPackageInfo(context.packageName, sigFlag)
            }
        }.getOrNull()
        val archiveInfo = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageArchiveInfo(apkFile.absolutePath, PackageManager.PackageInfoFlags.of(sigFlag.toLong()))
            } else {
                pm.getPackageArchiveInfo(apkFile.absolutePath, sigFlag)
            }
        }.getOrNull()

        ApkArchiveValidator.validate(
            installedPackage = context.packageName,
            installedVersionCode = installedInfo?.let(::versionCodeOf) ?: 0L,
            installedCertDigests = installedInfo?.let(::certDigestsOf).orEmpty(),
            archivePackage = archiveInfo?.packageName,
            archiveVersionCode = archiveInfo?.let(::versionCodeOf),
            archiveCertDigests = archiveInfo?.let(::certDigestsOf).orEmpty(),
            targetVersion = targetVersion
        )
    }

    @Suppress("DEPRECATION")
    private fun versionCodeOf(info: PackageInfo): Long =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) info.longVersionCode else info.versionCode.toLong()

    @Suppress("DEPRECATION")
    private fun certDigestsOf(info: PackageInfo): Set<String> {
        val signatures = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val signingInfo = info.signingInfo ?: return emptySet()
            if (signingInfo.hasMultipleSigners()) signingInfo.apkContentsSigners else signingInfo.signingCertificateHistory
        } else {
            info.signatures
        } ?: return emptySet()

        return signatures.mapNotNull { sig ->
            runCatching {
                MessageDigest.getInstance("SHA-256")
                    .digest(sig.toByteArray())
                    .joinToString("") { "%02x".format(it) }
            }.getOrNull()
        }.toSet()
    }

    private fun triggerInstallOrRequestPermission(
        context: Context,
        version: String,
        apkFile: File,
        githubUrl: String
    ) {
        if (!canRequestPackageInstalls(context)) {
            _state.value = InAppUpdateState.NeedsPermission(version, apkFile, githubUrl)
            return
        }
        _state.value = InAppUpdateState.ReadyToInstall(version, apkFile)
        launchInstaller(context, apkFile, version, githubUrl)
    }

    fun launchInstaller(context: Context, apkFile: File, version: String? = null, githubUrl: String? = null) {
        val resolvedVersion = version ?: _available.value?.latest.orEmpty()
        val resolvedGithubUrl = githubUrl
            ?: _available.value?.releasePageUrl?.takeIf { it.startsWith("https://") }
            ?: AndroidUpdateChecker.GITHUB_RELEASES_PAGE_URL
        val uri = runCatching {
            FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                apkFile
            )
        }.getOrElse { error ->
            _state.value = InAppUpdateState.Failed(
                version = resolvedVersion,
                message = error.message?.take(120) ?: "Could not open the downloaded installer file.",
                githubUrl = resolvedGithubUrl
            )
            return
        }
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching {
            context.startActivity(intent)
        }.onFailure { error ->
            _state.value = InAppUpdateState.Failed(
                version = resolvedVersion,
                message = error.message?.take(120) ?: "Could not launch the Android installer.",
                githubUrl = resolvedGithubUrl
            )
        }
    }

    private fun apkFileForVersion(context: Context, version: String): File {
        val safe = version.replace(Regex("[^A-Za-z0-9._-]"), "_")
        return File(File(context.cacheDir, UPDATES_DIR), "FudCast-$safe.apk")
    }

    fun cleanupOldApks(context: Context) {
        val dir = File(context.cacheDir, UPDATES_DIR)
        if (!dir.exists()) return
        dir.listFiles()?.forEach { runCatching { it.delete() } }
    }
}
