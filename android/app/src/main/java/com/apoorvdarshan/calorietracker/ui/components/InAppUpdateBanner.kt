package com.apoorvdarshan.calorietracker.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.apoorvdarshan.calorietracker.services.update.AndroidUpdateChecker
import com.apoorvdarshan.calorietracker.services.update.AndroidUpdateState
import com.apoorvdarshan.calorietracker.services.update.InAppApkUpdater
import com.apoorvdarshan.calorietracker.services.update.InAppUpdateState
import com.apoorvdarshan.calorietracker.ui.theme.AppColors

/**
 * Daily Home banner reminding users when a newer FudCast release is out.
 * Dismissing hides it for today only — it returns tomorrow until updated.
 */
@Composable
fun HomeUpdateBanner(
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val available by InAppApkUpdater.available.collectAsState()
    val progressState by InAppApkUpdater.state.collectAsState()
    val dismissTick by InAppApkUpdater.bannerDismissRevision.collectAsState()

    val info = available
    val visible = info != null && dismissTick >= 0 && InAppApkUpdater.shouldShowBannerToday(context, info)

    AnimatedVisibility(
        visible = visible,
        enter = fadeIn() + slideInVertically { -it / 3 },
        exit = fadeOut() + slideOutVertically { -it / 3 },
        modifier = modifier
    ) {
        if (info == null) return@AnimatedVisibility
        val isDownloading = progressState is InAppUpdateState.Downloading
        val dl = progressState as? InAppUpdateState.Downloading
        val needsPerm = progressState is InAppUpdateState.NeedsPermission
        val ready = progressState is InAppUpdateState.ReadyToInstall
        val mismatch = progressState as? InAppUpdateState.SignatureMismatch
        val failed = progressState as? InAppUpdateState.Failed

        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = AppLayout.SideMargin),
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
        ) {
            Column(
                modifier = Modifier.padding(start = 14.dp, end = 8.dp, top = 12.dp, bottom = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(AppColors.AccentOrange.copy(alpha = 0.14f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Filled.SystemUpdate,
                            contentDescription = null,
                            tint = AppColors.AccentOrange,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Update available · v${info.latest}",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = when {
                                dl != null && dl.percent >= 0 ->
                                    "Downloading ${dl.percent}% (${InAppApkUpdater.formatBytesMb(dl.downloadedBytes)} / ${InAppApkUpdater.formatBytesMb(dl.totalBytes)})"
                                dl != null ->
                                    "Downloading ${InAppApkUpdater.formatBytesMb(dl.downloadedBytes)}…"
                                needsPerm -> "Allow install permission to update in-app, or use GitHub."
                                ready -> "Ready to install v${info.latest}."
                                mismatch != null -> mismatch.message
                                failed != null -> failed.message
                                else -> "Current v${info.current} · tap Update to install inside the app."
                            },
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            lineHeight = 16.sp
                        )
                    }
                    if (!isDownloading) {
                        IconButton(
                            onClick = { InAppApkUpdater.dismissBannerForToday(context, info.latest) },
                            modifier = Modifier.size(30.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Close,
                                contentDescription = "Dismiss for today",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }

                if (dl != null) {
                    if (dl.percent >= 0) {
                        LinearProgressIndicator(
                            progress = { dl.percent / 100f },
                            modifier = Modifier.fillMaxWidth().padding(end = 6.dp).height(4.dp).clip(CircleShape),
                            color = MaterialTheme.colorScheme.primary,
                            trackColor = MaterialTheme.colorScheme.outlineVariant
                        )
                    } else {
                        LinearProgressIndicator(
                            modifier = Modifier.fillMaxWidth().padding(end = 6.dp).height(4.dp).clip(CircleShape),
                            color = MaterialTheme.colorScheme.primary,
                            trackColor = MaterialTheme.colorScheme.outlineVariant
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth().padding(end = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val primaryLabel = when {
                        isDownloading -> "Cancel"
                        needsPerm -> "Allow & install"
                        ready -> "Install now"
                        mismatch != null -> "Get on GitHub"
                        failed != null -> "Retry"
                        else -> "Update"
                    }
                    Text(
                        text = primaryLabel,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primary)
                            .clickable {
                                when {
                                    isDownloading -> InAppApkUpdater.cancelDownload()
                                    needsPerm -> InAppApkUpdater.openInstallPermissionSettings(context)
                                    mismatch != null -> AndroidUpdateChecker.openPlayStore(context, mismatch.githubUrl)
                                    else -> InAppApkUpdater.startOrResumeUpdate(context, info, scope)
                                }
                            }
                            .padding(horizontal = 16.dp, vertical = 7.dp)
                    )
                    Text(
                        text = "GitHub",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .clip(CircleShape)
                            .clickable {
                                AndroidUpdateChecker.openPlayStore(context, info.releasePageUrl)
                            }
                            .padding(horizontal = 12.dp, vertical = 7.dp)
                    )
                    Spacer(Modifier.weight(1f))
                }
            }
        }
    }

    val permState = progressState as? InAppUpdateState.NeedsPermission
    var dismissedPermVersion by remember { mutableStateOf<String?>(null) }
    if (permState == null && dismissedPermVersion != null) {
        dismissedPermVersion = null
    }
    if (permState != null && info != null && dismissedPermVersion != permState.version) {
        UpdateInstallPermissionDialog(
            version = permState.version,
            onAllow = {
                dismissedPermVersion = permState.version
                InAppApkUpdater.openInstallPermissionSettings(context)
            },
            onOpenGitHub = {
                dismissedPermVersion = permState.version
                AndroidUpdateChecker.openPlayStore(context, permState.githubUrl)
            },
            onDismiss = { dismissedPermVersion = permState.version }
        )
    }
}

@Composable
fun UpdateInstallPermissionDialog(
    version: String,
    onAllow: () -> Unit,
    onOpenGitHub: () -> Unit,
    onDismiss: () -> Unit
) {
    FudGlassDialog(onDismissRequest = onDismiss) {
        Text(
            text = "Allow in-app update?",
            fontSize = 19.sp,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface
        )
        Text(
            text = "FudCast v$version is downloaded and ready. Allow \"Install unknown apps\" for FudCast to install it directly here, or grab the APK from GitHub instead.",
            fontSize = 14.sp,
            lineHeight = 20.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        FudGlassDialogActions(
            primaryText = "Allow & install",
            onPrimary = onAllow,
            dismissText = "Get from GitHub",
            onDismiss = onOpenGitHub
        )
    }
}
