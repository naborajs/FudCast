package com.apoorvdarshan.calorietracker.ui.home

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.DriveFileRenameOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.TextButton
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.apoorvdarshan.calorietracker.AppContainer
import com.apoorvdarshan.calorietracker.R
import com.apoorvdarshan.calorietracker.data.AdaptiveFoodMemory
import com.apoorvdarshan.calorietracker.data.LocalFoodDatabase
import com.apoorvdarshan.calorietracker.data.LocalFoodItem
import com.apoorvdarshan.calorietracker.data.FoodSearchHit
import com.apoorvdarshan.calorietracker.models.MacroValueFormatter
import kotlin.math.roundToInt
import com.apoorvdarshan.calorietracker.models.MealIngredient
import com.apoorvdarshan.calorietracker.models.toMealIngredient
import com.apoorvdarshan.calorietracker.services.FoodImageDecoder
import com.apoorvdarshan.calorietracker.services.ai.AiError
import com.apoorvdarshan.calorietracker.services.ai.AnalysisProgressReporter
import com.apoorvdarshan.calorietracker.services.ai.FoodAnalysis
import com.apoorvdarshan.calorietracker.ui.components.FudGlassDialog
import com.apoorvdarshan.calorietracker.ui.components.FudGlassPrimaryButton
import com.apoorvdarshan.calorietracker.ui.components.FudGlassTextField
import com.apoorvdarshan.calorietracker.ui.components.LocalEnergyUnit
import com.apoorvdarshan.calorietracker.ui.components.WaitingFactCard
import com.apoorvdarshan.calorietracker.ui.components.energyText
import com.apoorvdarshan.calorietracker.ui.components.energyUnitLabel
import com.apoorvdarshan.calorietracker.ui.theme.AppColors
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** External one-tap trigger for the quick-action bar in [EditFoodEntrySheet]. */
internal enum class IngredientQuickAction {
    CAMERA,
    GALLERY,
    VOICE,
    TEXT,
    SEARCH_DB
}

/**
 * Add-ingredient plus menu for review/edit sheets. Analysis and saved-meal
 * picks append a [MealIngredient] (or full [FoodAnalysis] via [onAnalysis])
 * to the open draft — they do not create a second diary row.
 */
@Composable
internal fun IngredientIntakeSection(
    container: AppContainer,
    analyzeText: suspend (String) -> FoodAnalysis,
    lookupBarcode: suspend (String) -> FoodAnalysis,
    analyzeImage: suspend (ByteArray) -> FoodAnalysis,
    onIngredient: (MealIngredient) -> Unit,
    onManual: () -> Unit,
    onAnalysis: ((FoodAnalysis, String?) -> Unit)? = null,
    pendingQuickAction: IngredientQuickAction? = null,
    onQuickActionHandled: () -> Unit = {}
) {
    val ctx = LocalContext.current
    val sessionId = rememberSaveable { UUID.randomUUID().toString() }
    val intake: IngredientIntakeViewModel = viewModel(key = "ingredient-intake-$sessionId")
    val intakeState by intake.state.collectAsStateWithLifecycle()
    val currentOnIngredient by rememberUpdatedState(onIngredient)
    val currentOnAnalysis by rememberUpdatedState(onAnalysis)
    val lifecycleOwner = LocalLifecycleOwner.current
    val activity = ctx.ingredientIntakeActivity()
    var menuExpanded by rememberSaveable { mutableStateOf(false) }
    var showText by rememberSaveable { mutableStateOf(false) }
    var showVoice by rememberSaveable { mutableStateOf(false) }
    var showBarcode by rememberSaveable { mutableStateOf(false) }
    var showCamera by rememberSaveable { mutableStateOf(false) }
    var showLocalDb by rememberSaveable { mutableStateOf(false) }
    var savedTab by rememberSaveable { mutableStateOf<SavedTab?>(null) }
    var pendingPhotoBytes by remember { mutableStateOf<ByteArray?>(null) }

    LaunchedEffect(intake, lifecycleOwner) {
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            intake.state.collect { state ->
                val fullAnalysis = state.resultAnalysis
                val imgFilename = state.resultImageFilename
                val ingredient = state.result
                if (fullAnalysis != null && currentOnAnalysis != null) {
                    currentOnAnalysis?.invoke(fullAnalysis, imgFilename)
                    intake.consumeResult()
                } else if (ingredient != null) {
                    currentOnIngredient(ingredient)
                    intake.consumeResult()
                }
            }
        }
    }
    DisposableEffect(intake, activity) {
        onDispose {
            if (activity?.isChangingConfigurations != true) intake.discard()
        }
    }

    val analysisFailedMessage = stringResource(R.string.error_analysis_failed)
    val appContext = ctx.applicationContext
    val failureMessage = { error: Exception ->
        (error as? AiError)?.userMessage(appContext)
            ?: error.message?.takeIf { it.isNotBlank() }
            ?: analysisFailedMessage
    }

    fun runAnalysis(imageBytes: ByteArray? = null, block: suspend (AnalysisProgressReporter) -> FoodAnalysis) {
        intake.analyze(imageBytes, container.imageStore, failureMessage, block)
    }

    fun runPhotoWithOptionalNote(bytes: ByteArray, note: String?) {
        val cleanNote = note?.trim()?.takeIf { it.isNotEmpty() }
        runAnalysis(imageBytes = bytes) { reporter ->
            if (cleanNote != null) {
                container.foodAnalysis.analyzeFood(
                    imageBytes = bytes,
                    description = cleanNote,
                    progress = reporter
                ).copy(customNote = cleanNote)
            } else {
                container.foodAnalysis.analyzeAuto(bytes, progress = reporter)
            }
        }
    }

    val photoPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        intake.analyzeImportedPhoto(
            ctx.applicationContext.contentResolver,
            uri,
            container.imageStore,
            failureMessage
        ) { bytes, reporter ->
            container.foodAnalysis.analyzeAuto(bytes, progress = reporter)
        }
    }

    val cameraPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) showCamera = true
    }

    val barcodePermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) showBarcode = true
    }

    fun openCamera() {
        if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.CAMERA) ==
            PackageManager.PERMISSION_GRANTED
        ) {
            showCamera = true
        } else {
            cameraPermission.launch(Manifest.permission.CAMERA)
        }
    }

    fun openBarcode() {
        if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.CAMERA) ==
            PackageManager.PERMISSION_GRANTED
        ) {
            showBarcode = true
        } else {
            barcodePermission.launch(Manifest.permission.CAMERA)
        }
    }

    LaunchedEffect(pendingQuickAction) {
        val action = pendingQuickAction ?: return@LaunchedEffect
        onQuickActionHandled()
        when (action) {
            IngredientQuickAction.CAMERA -> openCamera()
            IngredientQuickAction.GALLERY -> photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
            IngredientQuickAction.VOICE -> showVoice = true
            IngredientQuickAction.TEXT -> showText = true
            IngredientQuickAction.SEARCH_DB -> showLocalDb = true
        }
    }

    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        // Direct 1-tap frosted action chips avoid flaky nested dropdown popups inside bottom sheets.
        FlowRow(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            IngredientChip(Icons.Filled.Search, "Search DB", AppColors.AccentBlue) { showLocalDb = true }
            IngredientChip(Icons.Filled.DriveFileRenameOutline, "Manual", MaterialTheme.colorScheme.onSurface) { onManual() }
            IngredientChip(Icons.Filled.Edit, "Type / AI", AppColors.AccentOrange) { showText = true }
            IngredientChip(Icons.Filled.Mic, "Voice", AppColors.AccentOrange) { showVoice = true }
            IngredientChip(Icons.Filled.CameraAlt, "Camera", AppColors.AccentBlue) { openCamera() }
            IngredientChip(Icons.Filled.QrCodeScanner, "Barcode", MaterialTheme.colorScheme.onSurface) { openBarcode() }
            IngredientChip(Icons.Filled.PhotoLibrary, "Photos", MaterialTheme.colorScheme.onSurface) {
                photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
            }
            IngredientChip(Icons.Filled.History, "Recents", MaterialTheme.colorScheme.onSurface) { savedTab = SavedTab.RECENTS }
        }
    }

    if (showLocalDb) {
        LocalIngredientSearchDialog(
            onPick = { ingredient ->
                showLocalDb = false
                onIngredient(ingredient)
            },
            onDismiss = { showLocalDb = false }
        )
    }

    if (intakeState.busy) {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            val progress = intakeState.progress
            AnalysisProgressIndicator(animate = true)
            if (progress != null) {
                AnalysisProgressView(progress)
            } else {
                Text(
                    "Analyzing item…",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            WaitingFactCard()
        }
    }

    intakeState.error?.let { message ->
        FudGlassDialog(onDismissRequest = { intake.dismissError() }) {
            Text(message, color = MaterialTheme.colorScheme.onSurface)
            TextButton(onClick = { intake.dismissError() }, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.action_ok))
            }
        }
    }

    pendingPhotoBytes?.let { bytes ->
        IngredientPhotoNoteDialog(
            imageBytes = bytes,
            onAnalyze = { note ->
                pendingPhotoBytes = null
                runPhotoWithOptionalNote(bytes, note)
            },
            onCancel = { pendingPhotoBytes = null }
        )
    }

    if (showText) {
        IngredientTextDialog(
            onDismiss = { showText = false },
            onSubmit = { text ->
                showText = false
                runAnalysis { analyzeText(text) }
            }
        )
    }

    if (showVoice) {
        VoiceInputSheet(
            container = container,
            onDismiss = { showVoice = false },
            onSubmit = { text ->
                showVoice = false
                runAnalysis { analyzeText(text) }
            }
        )
    }

    if (showBarcode) {
        BarcodeScannerSheet(
            onBarcode = { code ->
                showBarcode = false
                runAnalysis { lookupBarcode(code) }
            },
            onDismiss = { showBarcode = false }
        )
    }

    if (showCamera) {
        FoodCameraDialog(
            prefs = container.prefs,
            barcodeAvailable = true,
            onBarcode = { code ->
                showCamera = false
                runAnalysis { lookupBarcode(code) }
            },
            onCapture = { bytes ->
                showCamera = false
                pendingPhotoBytes = bytes
            },
            onDismiss = { showCamera = false }
        )
    }

    savedTab?.let { tab ->
        SavedMealsSheet(
            container = container,
            tab = tab,
            onDismiss = { savedTab = null },
            onRelogEntry = { entry ->
                savedTab = null
                onIngredient(entry.toMealIngredient())
            }
        )
    }
}

@Composable
private fun IngredientPhotoNoteDialog(
    imageBytes: ByteArray,
    onAnalyze: (String?) -> Unit,
    onCancel: () -> Unit
) {
    var note by rememberSaveable { mutableStateOf("") }
    val preview by produceState<Bitmap?>(initialValue = null, imageBytes) {
        value = withContext(Dispatchers.IO) {
            imageBytes.takeIf { it.size <= 3_000_000 }?.let { FoodImageDecoder.decode(it, 480) }
        }
    }
    FudGlassDialog(onDismissRequest = onCancel) {
        Text("Add item to meal", fontSize = 18.sp, fontWeight = FontWeight.Bold)
        preview?.let { bmp ->
            Image(
                bitmap = bmp.asImageBitmap(),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 160.dp)
                    .clip(RoundedCornerShape(14.dp))
            )
        }
        FudGlassTextField(
            value = note,
            onValueChange = { note = it },
            placeholder = "Optional note (e.g. \"2 pieces tawa fried rohu\" or \"1 more boiled egg\")",
            singleLine = false,
            minLines = 2,
            maxLines = 4,
            modifier = Modifier.fillMaxWidth()
        )
        FudGlassPrimaryButton(
            text = if (note.isBlank()) "Analyze Photo" else "Analyze with Note",
            onClick = { onAnalyze(note.trim().takeIf { it.isNotEmpty() }) }
        )
        SheetCancelButton(onCancel, Modifier.fillMaxWidth())
    }
}

@Composable
private fun IngredientTextDialog(onDismiss: () -> Unit, onSubmit: (String) -> Unit) {
    var input by rememberSaveable { mutableStateOf("") }
    FudGlassDialog(onDismissRequest = onDismiss) {
        FudGlassTextField(
            value = input,
            onValueChange = { input = it },
            placeholder = stringResource(R.string.text_input_placeholder_1),
            singleLine = false,
            minLines = 3,
            maxLines = 5,
            modifier = Modifier.fillMaxWidth()
        )
        FudGlassPrimaryButton(
            text = stringResource(R.string.action_analyze),
            onClick = { if (input.isNotBlank()) onSubmit(input.trim()) },
            enabled = input.isNotBlank()
        )
        SheetCancelButton(onDismiss, Modifier.fillMaxWidth())
    }
}

@Composable
private fun IngredientChip(
    icon: ImageVector,
    label: String,
    tint: Color,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.07f))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 11.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(15.dp))
        Text(label, fontSize = 12.sp, fontWeight = FontWeight.Medium, color = MaterialTheme.colorScheme.onSurface)
    }
}

@Composable
private fun LocalIngredientSearchDialog(
    onPick: (MealIngredient) -> Unit,
    onDismiss: () -> Unit
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val bundledItems by produceState<List<LocalFoodItem>>(initialValue = emptyList(), ctx) {
        value = withContext(Dispatchers.IO) { LocalFoodDatabase.load(ctx) }
    }
    var memory by remember(ctx) { mutableStateOf(AdaptiveFoodMemory()) }
    LaunchedEffect(ctx) {
        memory = withContext(Dispatchers.IO) { LocalFoodDatabase.readMemory(ctx) }
    }
    var query by rememberSaveable { mutableStateOf("") }
    var addingCustom by rememberSaveable { mutableStateOf(false) }

    val hits by produceState<List<FoodSearchHit>>(
        initialValue = emptyList(),
        bundledItems,
        memory,
        query
    ) {
        value = withContext(Dispatchers.Default) {
            LocalFoodDatabase.searchAdaptive(
                items = bundledItems,
                query = query,
                memory = memory,
                limit = 45
            )
        }
    }

    if (addingCustom) {
        QuickAddCustomFoodDialog(
            initialName = query.trim(),
            onSaveAndAdd = { item ->
                scope.launch {
                    val (ingredient, updatedMemory) = withContext(Dispatchers.IO) {
                        val saved = LocalFoodDatabase.saveCustomFood(ctx, item)
                        saved to LocalFoodDatabase.readMemory(ctx)
                    }
                    memory = updatedMemory
                    addingCustom = false
                    onPick(ingredient)
                }
            },
            onCancel = { addingCustom = false }
        )
        return
    }

    FudGlassDialog(onDismissRequest = onDismiss) {
        Text("Indian Food & Ingredient DB", fontSize = 18.sp, fontWeight = FontWeight.Bold)
        Text(
            "${bundledItems.size + memory.customFoods.size} foods · adapts to what you log",
            fontSize = 12.sp,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
        )
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            singleLine = true,
            placeholder = { Text("Search brinjal fry, begun, dal, paneer, ghee…", fontSize = 13.sp) },
            shape = RoundedCornerShape(12.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = AppColors.AccentBlue,
                cursorColor = AppColors.AccentBlue
            ),
            modifier = Modifier.fillMaxWidth()
        )
        LazyColumn(modifier = Modifier.fillMaxWidth().heightIn(max = 290.dp)) {
            if (hits.isEmpty()) {
                item(key = "empty") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 18.dp, horizontal = 6.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            "No match for \"${query.trim()}\"",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.78f)
                        )
                        FudGlassPrimaryButton(
                            text = "Save \"${query.trim()}\" to your DB",
                            onClick = { addingCustom = true },
                            enabled = query.trim().length >= 2
                        )
                    }
                }
            }
            items(hits, key = { "${it.item.isCustom}:${it.item.name}" }) { hit ->
                val item = hit.item
                val sample = item.toIngredient(hit.preferredGrams)
                val portionText = if (hit.preferredGrams != item.servingGrams) {
                    "${hit.preferredGrams.roundToInt()}g (your usual)"
                } else {
                    "${item.servingLabel} (${item.servingGrams.roundToInt()}g)"
                }
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            scope.launch(Dispatchers.IO) {
                                LocalFoodDatabase.recordSelection(
                                    context = ctx,
                                    ingredient = sample,
                                    category = item.category,
                                    servingLabel = item.servingLabel
                                )
                            }
                            onPick(sample)
                        }
                        .padding(vertical = 10.dp, horizontal = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            item.name,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.weight(1f)
                        )
                        val badge = when {
                            item.isCustom -> "Your food" to AppColors.AccentBlue
                            hit.useCount > 0 -> "Used ×${hit.useCount}" to AppColors.AccentOrange
                            hit.matchedViaSynonym -> "Match" to MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f)
                            else -> null
                        }
                        if (badge != null) {
                            Text(
                                badge.first,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Medium,
                                color = badge.second,
                                modifier = Modifier
                                    .padding(start = 8.dp)
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(badge.second.copy(alpha = 0.12f))
                                    .padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                    Text(
                        "$portionText · ${energyText(sample.calories)} · P ${MacroValueFormatter.string(sample.protein)}g · C ${MacroValueFormatter.string(sample.carbs)}g · F ${MacroValueFormatter.string(sample.fat)}g",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f)
                    )
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f))
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            TextButton(onClick = { addingCustom = true }) {
                Text(
                    if (query.isNotBlank()) "+ Add \"${query.trim().take(18)}\"" else "+ Add custom food",
                    color = AppColors.AccentBlue,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium
                )
            }
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel), color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.72f))
            }
        }
    }
}

@Composable
private fun QuickAddCustomFoodDialog(
    initialName: String,
    onSaveAndAdd: (LocalFoodItem) -> Unit,
    onCancel: () -> Unit
) {
    val energyUnit = LocalEnergyUnit.current
    var name by rememberSaveable { mutableStateOf(initialName) }
    var gramsText by rememberSaveable { mutableStateOf("100") }
    var energyInputText by rememberSaveable { mutableStateOf("") }
    var proteinText by rememberSaveable { mutableStateOf("0") }
    var carbsText by rememberSaveable { mutableStateOf("0") }
    var fatText by rememberSaveable { mutableStateOf("0") }

    val grams = gramsText.toDoubleOrNull()?.takeIf { it > 0.0 }
    val energyValue = energyInputText.toDoubleOrNull()?.takeIf { it >= 0.0 }
    val valid = name.trim().length >= 2 && grams != null && energyValue != null

    FudGlassDialog(onDismissRequest = onCancel) {
        Text("Save Custom Food", fontSize = 18.sp, fontWeight = FontWeight.Bold)
        Text(
            "Saved offline on this device so it appears automatically next time you search.",
            fontSize = 12.sp,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f)
        )
        OutlinedTextField(
            value = name,
            onValueChange = { name = it },
            label = { Text("Food name") },
            singleLine = true,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth()
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = gramsText,
                onValueChange = { gramsText = it },
                label = { Text("Serving (g)") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.weight(1f)
            )
            OutlinedTextField(
                value = energyInputText,
                onValueChange = { energyInputText = it },
                label = { Text("Energy (${energyUnitLabel()})") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.weight(1f)
            )
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = proteinText,
                onValueChange = { proteinText = it },
                label = { Text("Protein (g)") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.weight(1f)
            )
            OutlinedTextField(
                value = carbsText,
                onValueChange = { carbsText = it },
                label = { Text("Carbs (g)") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.weight(1f)
            )
            OutlinedTextField(
                value = fatText,
                onValueChange = { fatText = it },
                label = { Text("Fat (g)") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.weight(1f)
            )
        }
        FudGlassPrimaryButton(
            text = "Save to DB & Add",
            enabled = valid,
            onClick = {
                val safeGrams = grams ?: return@FudGlassPrimaryButton
                val safeEnergy = energyValue ?: return@FudGlassPrimaryButton
                val safeKcal = energyUnit.kcalAmount(safeEnergy)
                val factor = 100.0 / safeGrams
                val item = LocalFoodItem(
                    name = name.trim(),
                    servingLabel = "${safeGrams.roundToInt()}g",
                    servingGrams = safeGrams,
                    kcalPer100g = safeKcal * factor,
                    proteinPer100g = (proteinText.toDoubleOrNull() ?: 0.0) * factor,
                    carbsPer100g = (carbsText.toDoubleOrNull() ?: 0.0) * factor,
                    fatPer100g = (fatText.toDoubleOrNull() ?: 0.0) * factor,
                    fiberPer100g = 0.0,
                    category = "custom",
                    isCustom = true
                )
                onSaveAndAdd(item)
            }
        )
        SheetCancelButton(onCancel, Modifier.fillMaxWidth())
    }
}

private tailrec fun Context.ingredientIntakeActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.ingredientIntakeActivity()
    else -> null
}
