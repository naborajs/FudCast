package com.apoorvdarshan.calorietracker.ui.progress

import android.graphics.Bitmap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.apoorvdarshan.calorietracker.AppContainer
import com.apoorvdarshan.calorietracker.R
import com.apoorvdarshan.calorietracker.data.BodyProgressPhoto
import com.apoorvdarshan.calorietracker.data.BodyProgressPhotoRepository
import com.apoorvdarshan.calorietracker.ui.components.AppCard
import com.apoorvdarshan.calorietracker.ui.components.AppSecondaryButton
import com.apoorvdarshan.calorietracker.ui.components.GlassAlertDialog
import com.apoorvdarshan.calorietracker.ui.components.GlassSwitch
import com.apoorvdarshan.calorietracker.ui.util.mediumDateFormatter
import java.time.Instant
import java.time.ZoneId
import java.util.Locale
import kotlinx.coroutines.launch

/**
 * Opt-in, strictly local weekly body progress photos card for BodyMeasurementsScreen.
 *
 * Disabled by default; images remain in private internal app storage and are never uploaded
 * or exported to the shared system gallery.
 */
@Composable
fun BodyProgressPhotosCard(
    container: AppContainer,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val repository = remember(context.applicationContext) {
        BodyProgressPhotoRepository(context.applicationContext)
    }

    val enabled by repository.enabled.collectAsState()
    val photos by repository.photos.collectAsState()
    val latestWeight by container.weightRepository.latest.collectAsState(initial = null)
    val weightUnit by container.prefs.weightUnit.collectAsState(initial = "kg")
    val useMetricWeight = weightUnit == "kg"

    var previewPhoto by remember { mutableStateOf<BodyProgressPhoto?>(null) }
    var deleteCandidate by remember { mutableStateOf<BodyProgressPhoto?>(null) }

    val cameraLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicturePreview()
    ) { bitmap ->
        if (bitmap != null) {
            scope.launch {
                repository.saveFromBitmap(
                    bitmap = bitmap,
                    weightKgSnapshot = latestWeight?.weightKg
                )
            }
        }
    }

    val galleryLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                repository.saveFromUri(
                    uri = uri,
                    weightKgSnapshot = latestWeight?.weightKg
                )
            }
        }
    }

    val dateFormatter = remember { mediumDateFormatter().withZone(ZoneId.systemDefault()) }

    AppCard(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = stringResource(R.string.body_photos_title),
                    fontSize = 17.sp,
                    lineHeight = 22.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = stringResource(R.string.body_photos_subtitle),
                    fontSize = 13.sp,
                    lineHeight = 18.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            GlassSwitch(
                checked = enabled,
                onCheckedChange = { checked -> repository.setEnabled(checked) }
            )
        }

        if (enabled) {
            Text(
                text = stringResource(R.string.body_photos_weekly_hint),
                fontSize = 12.sp,
                lineHeight = 16.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                AppSecondaryButton(
                    text = stringResource(R.string.body_photos_add_camera),
                    onClick = { cameraLauncher.launch(null) },
                    modifier = Modifier.weight(1f),
                    icon = Icons.Filled.CameraAlt
                )
                AppSecondaryButton(
                    text = stringResource(R.string.body_photos_add_gallery),
                    onClick = {
                        galleryLauncher.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    },
                    modifier = Modifier.weight(1f),
                    icon = Icons.Filled.PhotoLibrary
                )
            }

            if (photos.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.04f))
                        .padding(horizontal = 16.dp, vertical = 20.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = stringResource(R.string.body_photos_empty),
                        fontSize = 13.sp,
                        lineHeight = 18.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    contentPadding = PaddingValues(end = 4.dp)
                ) {
                    items(photos, key = { it.id }) { photo ->
                        BodyProgressThumbnailItem(
                            photo = photo,
                            repository = repository,
                            dateLabel = dateFormatter.format(Instant.ofEpochMilli(photo.capturedAtEpochMs)),
                            weightLabel = photo.weightKgSnapshot?.let { kg ->
                                formatWeightSnapshot(kg, useMetricWeight)
                            },
                            onClick = { previewPhoto = photo }
                        )
                    }
                }
            }
        }
    }

    previewPhoto?.let { selected ->
        BodyProgressPhotoPreviewDialog(
            photo = selected,
            repository = repository,
            dateLabel = dateFormatter.format(Instant.ofEpochMilli(selected.capturedAtEpochMs)),
            weightLabel = selected.weightKgSnapshot?.let { kg ->
                formatWeightSnapshot(kg, useMetricWeight)
            },
            onRequestDelete = {
                deleteCandidate = selected
            },
            onDismiss = { previewPhoto = null }
        )
    }

    deleteCandidate?.let { candidate ->
        GlassAlertDialog(
            onDismissRequest = { deleteCandidate = null },
            title = { Text(stringResource(R.string.body_photos_delete_title)) },
            text = { Text(stringResource(R.string.body_photos_delete_confirm)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        scope.launch {
                            repository.deletePhoto(candidate.id)
                            if (previewPhoto?.id == candidate.id) {
                                previewPhoto = null
                            }
                            deleteCandidate = null
                        }
                    }
                ) {
                    Text(
                        text = stringResource(R.string.action_delete),
                        color = Color(0xFFFF453A),
                        fontWeight = FontWeight.SemiBold
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteCandidate = null }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }
}

@Composable
private fun BodyProgressThumbnailItem(
    photo: BodyProgressPhoto,
    repository: BodyProgressPhotoRepository,
    dateLabel: String,
    weightLabel: String?,
    onClick: () -> Unit
) {
    var bitmap by remember(photo.id) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(photo.id) {
        bitmap = repository.loadBitmap(photo, maxDimensionPx = 400)
    }

    Column(
        modifier = Modifier
            .width(104.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.05f))
            .clickable(onClick = onClick)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(126.dp)
                .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)),
            contentAlignment = Alignment.Center
        ) {
            val loaded = bitmap
            if (loaded != null) {
                Image(
                    bitmap = loaded.asImageBitmap(),
                    contentDescription = dateLabel,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }
        }
        Column(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = dateLabel,
                fontSize = 11.sp,
                lineHeight = 14.sp,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (weightLabel != null) {
                Text(
                    text = weightLabel,
                    fontSize = 11.sp,
                    lineHeight = 14.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
private fun BodyProgressPhotoPreviewDialog(
    photo: BodyProgressPhoto,
    repository: BodyProgressPhotoRepository,
    dateLabel: String,
    weightLabel: String?,
    onRequestDelete: () -> Unit,
    onDismiss: () -> Unit
) {
    var bitmap by remember(photo.id) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(photo.id) {
        bitmap = repository.loadBitmap(photo, maxDimensionPx = 1600)
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
            dismissOnBackPress = true,
            dismissOnClickOutside = true
        )
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.94f))
        ) {
            val loaded = bitmap
            if (loaded != null) {
                Image(
                    bitmap = loaded.asImageBitmap(),
                    contentDescription = dateLabel,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(vertical = 72.dp, horizontal = 12.dp)
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.TopCenter)
                    .statusBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = dateLabel,
                        color = Color.White,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    if (weightLabel != null) {
                        Text(
                            text = weightLabel,
                            color = Color.White.copy(alpha = 0.72f),
                            fontSize = 13.sp
                        )
                    }
                }
                IconButton(
                    onClick = onRequestDelete,
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.16f))
                ) {
                    Icon(
                        imageVector = Icons.Filled.Delete,
                        contentDescription = stringResource(R.string.action_delete),
                        tint = Color(0xFFFF6961)
                    )
                }
                Spacer(Modifier.width(8.dp))
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.18f))
                ) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = stringResource(R.string.cd_close),
                        tint = Color.White
                    )
                }
            }

            photo.note?.let { note ->
                Text(
                    text = note,
                    color = Color.White.copy(alpha = 0.9f),
                    fontSize = 14.sp,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(horizontal = 24.dp, vertical = 32.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(Color.White.copy(alpha = 0.14f))
                        .padding(horizontal = 14.dp, vertical = 8.dp)
                )
            }
        }
    }
}

private fun formatWeightSnapshot(weightKg: Double, useMetric: Boolean): String =
    if (useMetric) {
        String.format(Locale.US, "%.1f kg", weightKg)
    } else {
        String.format(Locale.US, "%.1f lbs", weightKg * 2.20462262)
    }
