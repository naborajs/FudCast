package com.apoorvdarshan.calorietracker.services.update

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import com.apoorvdarshan.calorietracker.MainActivity
import com.apoorvdarshan.calorietracker.R
import com.apoorvdarshan.calorietracker.services.SecureHttpClient
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.concurrent.TimeUnit

sealed class AndroidUpdateState {
    object Idle : AndroidUpdateState()
    object Checking : AndroidUpdateState()
    data class UpToDate(val current: String, val latest: String?) : AndroidUpdateState()
    data class Available(
        val current: String,
        val latest: String,
        val latestBuild: Int? = null,
        val downloadUrl: String? = null,
        val releasePageUrl: String = AndroidUpdateChecker.GITHUB_RELEASES_PAGE_URL,
        val releaseNotes: String? = null
    ) : AndroidUpdateState()
    data class Failed(val current: String) : AndroidUpdateState()

    val isUpdateAvailable: Boolean get() = this is Available

    /** A transient failed refresh does not erase an already confirmed update. */
    fun resolving(result: AndroidUpdateState): AndroidUpdateState =
        if (this is Available && result is Failed) this else result
}

object AndroidUpdateChecker {
    const val RELEASE_PACKAGE_NAME = "com.naborajs.fudcast"
    const val ACTION_OPEN_PLAY_STORE = "com.naborajs.fudcast.action.OPEN_UPDATE"
    const val GITHUB_REPO = "naborajs/FudCast"
    const val GITHUB_RELEASES_API_URL = "https://api.github.com/repos/$GITHUB_REPO/releases/latest"
    const val GITHUB_RELEASES_PAGE_URL = "https://github.com/$GITHUB_REPO/releases/latest"
    const val PLAY_STORE_WEB_URL = GITHUB_RELEASES_PAGE_URL
    const val PLAY_STORE_MARKET_URL = GITHUB_RELEASES_PAGE_URL

    private val httpClient: OkHttpClient by lazy {
        SecureHttpClient.builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(10, TimeUnit.SECONDS)
            .build()
    }

    /** Opens the direct APK download or latest GitHub Release page in the user's browser. */
    fun openPlayStore(context: Context, urlOverride: String? = null) {
        val target = urlOverride?.takeIf { it.startsWith("https://") } ?: GITHUB_RELEASES_PAGE_URL
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(target)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(intent) }
    }

    /** Explicit activity PendingIntent so update notifications stay non-implicit. */
    fun playStoreLaunchPendingIntent(context: Context, requestCode: Int): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            action = ACTION_OPEN_PLAY_STORE
            setPackage(context.packageName)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        return PendingIntent.getActivity(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
    }

    fun currentVersion(context: Context): String =
        context.packageManager.getPackageInfo(context.packageName, 0)
            .versionName
            ?.substringBefore("-")
            ?.ifBlank { null }
            ?: context.getString(R.string.about_version_unknown)

    /** Checks GitHub Releases directly so sideloaded & open-source users get auto-update notices. */
    suspend fun check(context: Context, current: String): AndroidUpdateState = withContext(Dispatchers.IO) {
        try {
            val request = Request.Builder()
                .url(GITHUB_RELEASES_API_URL)
                .header("Accept", "application/vnd.github+json")
                .header("User-Agent", "FudCast-Android/$current (+https://github.com/$GITHUB_REPO)")
                .get()
                .build()
            httpClient.newCall(request).execute().use { response ->
                if (response.code == 404) {
                    // Repo has no published GitHub Release yet — cleanly up to date.
                    return@withContext AndroidUpdateState.UpToDate(current = current, latest = current)
                }
                if (!response.isSuccessful) {
                    return@withContext AndroidUpdateState.Failed(current)
                }
                val body = response.body.string()
                val preferredAbi = android.os.Build.SUPPORTED_ABIS.firstOrNull().orEmpty()
                parseGitHubRelease(body, current, preferredAbi)
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            AndroidUpdateState.Failed(current)
        }
    }

    /** Pure JVM parser for testing without network. */
    internal fun parseGitHubRelease(
        jsonText: String,
        currentVersion: String,
        preferredAbi: String = "arm64-v8a"
    ): AndroidUpdateState {
        return try {
            val obj = JSONObject(jsonText)
            val rawTag = obj.optString("tag_name").trim()
            if (rawTag.isEmpty()) return AndroidUpdateState.UpToDate(currentVersion, currentVersion)
            val cleanLatest = rawTag.removePrefix("v").removePrefix("V").substringBefore("-")
            if (!isNewerVersion(cleanLatest, currentVersion)) {
                return AndroidUpdateState.UpToDate(currentVersion, cleanLatest)
            }
            val htmlUrl = obj.optString("html_url").takeIf { it.startsWith("https://") }
                ?: GITHUB_RELEASES_PAGE_URL
            val notes = obj.optString("body").trim().take(500).takeIf { it.isNotEmpty() }
            val candidates = mutableListOf<Pair<String, String>>()
            val assets = obj.optJSONArray("assets")
            if (assets != null) {
                for (i in 0 until assets.length()) {
                    val asset = assets.optJSONObject(i) ?: continue
                    val name = asset.optString("name").lowercase()
                    val url = asset.optString("browser_download_url")
                    if (name.endsWith(".apk") && url.startsWith("https://")) {
                        candidates += name to url
                    }
                }
            }
            val apkUrl = pickBestApkAsset(candidates, preferredAbi)
            AndroidUpdateState.Available(
                current = currentVersion,
                latest = cleanLatest,
                downloadUrl = apkUrl ?: htmlUrl,
                releasePageUrl = htmlUrl,
                releaseNotes = notes
            )
        } catch (_: Exception) {
            AndroidUpdateState.Failed(currentVersion)
        }
    }

    /** Picks the matching ABI APK asset when multiple split APKs exist (defaults to arm64-v8a). */
    internal fun pickBestApkAsset(candidates: List<Pair<String, String>>, preferredAbi: String): String? {
        if (candidates.isEmpty()) return null
        val targetAbi = preferredAbi.trim().lowercase()
        if (targetAbi.isNotEmpty()) {
            candidates.firstOrNull { (name, _) -> name.contains(targetAbi) }?.let { return it.second }
        }
        candidates.firstOrNull { (name, _) -> name.contains("arm64") }?.let { return it.second }
        return candidates.first().second
    }

    /** Returns true when semantic version [latest] is strictly newer than [current]. */
    internal fun isNewerVersion(latest: String, current: String): Boolean {
        val lParts = latest.removePrefix("v").removePrefix("V").substringBefore("-").split('.').mapNotNull { it.toIntOrNull() }
        val cParts = current.removePrefix("v").removePrefix("V").substringBefore("-").split('.').mapNotNull { it.toIntOrNull() }
        if (lParts.isEmpty() || cParts.isEmpty()) return false
        val maxLen = maxOf(lParts.size, cParts.size)
        for (i in 0 until maxLen) {
            val l = lParts.getOrElse(i) { 0 }
            val c = cParts.getOrElse(i) { 0 }
            if (l != c) return l > c
        }
        return false
    }
}
