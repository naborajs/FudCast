package com.apoorvdarshan.calorietracker.ui.home

import android.graphics.Bitmap
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.FactCheck
import androidx.compose.material.icons.outlined.FitnessCenter
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.LocalFireDepartment
import androidx.compose.material.icons.outlined.Restaurant
import androidx.compose.material.icons.outlined.WaterDrop
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.apoorvdarshan.calorietracker.models.FoodEntry
import com.apoorvdarshan.calorietracker.models.OptionalNutrientGoals
import com.apoorvdarshan.calorietracker.models.SupplementalNutrient
import com.apoorvdarshan.calorietracker.models.UserProfile
import com.apoorvdarshan.calorietracker.models.WaterEntry
import com.apoorvdarshan.calorietracker.models.WaterUnit
import com.apoorvdarshan.calorietracker.models.WorkoutSession
import com.apoorvdarshan.calorietracker.services.FoodImageStore
import com.apoorvdarshan.calorietracker.services.ai.MealAuditResult
import com.apoorvdarshan.calorietracker.ui.components.AppCard
import com.apoorvdarshan.calorietracker.ui.components.AppLayout
import com.apoorvdarshan.calorietracker.ui.components.LocalEnergyUnit
import com.apoorvdarshan.calorietracker.ui.components.OnCalorie
import com.apoorvdarshan.calorietracker.ui.components.energyText
import com.apoorvdarshan.calorietracker.ui.theme.AppColors
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.UUID
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Full-detail Daily & 7-Day Report bottom sheet.
 * Shows saved meal photos, expandable ingredient breakdowns, full minerals & vitamins,
 * fair logged-day weekly balance math, and optional AI re-verification against saved images.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DailyReportSheet(
    initialDate: LocalDate,
    initialTab: String = "daily",
    allFoods: List<FoodEntry>,
    allWaters: List<WaterEntry>,
    allWorkouts: List<WorkoutSession>,
    allWeights: List<com.apoorvdarshan.calorietracker.models.WeightEntry>,
    profile: UserProfile?,
    waterGoalMl: Int,
    waterUnit: WaterUnit,
    weightMetric: Boolean,
    today: LocalDate = LocalDate.now(),
    imageStore: FoodImageStore? = null,
    optionalNutrientGoals: OptionalNutrientGoals = OptionalNutrientGoals.Default,
    onVerifyDay: (suspend (List<FoodEntry>, (Int, Int) -> Unit) -> List<MealAuditResult>)? = null,
    onApplyVerified: (suspend (List<FoodEntry>) -> Unit)? = null,
    onAskCoach: ((String) -> Unit)? = null,
    onDismiss: () -> Unit
) {
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var activeDate by rememberSaveable(initialDate) { mutableStateOf(initialDate) }
    var tab by rememberSaveable(initialTab) { mutableStateOf(if (initialTab == "weekly") "weekly" else "daily") }
    var expandedMealId by remember { mutableStateOf<UUID?>(null) }
    var showAllMicros by remember { mutableStateOf(true) }
    var showWeeklyMicros by remember { mutableStateOf(true) }
    val energyUnit = LocalEnergyUnit.current

    val scope = rememberCoroutineScope()
    var verifyJob by remember { mutableStateOf<Job?>(null) }
    var verifying by remember { mutableStateOf(false) }
    var applying by remember(activeDate) { mutableStateOf(false) }
    var verifyStep by remember { mutableStateOf("") }
    var verifyError by remember { mutableStateOf<String?>(null) }
    var auditResults by remember(activeDate) { mutableStateOf<List<MealAuditResult>?>(null) }
    var appliedToast by remember(activeDate) { mutableStateOf<String?>(null) }
    val primaryAccent = MaterialTheme.colorScheme.primary

    LaunchedEffect(activeDate) {
        verifyJob?.cancel()
        verifyJob = null
        verifying = false
        verifyStep = ""
        verifyError = null
    }

    val zone = remember { ZoneId.systemDefault() }
    val dayFmt = remember { DateTimeFormatter.ofPattern("EEE, MMM d", Locale.getDefault()) }
    val shortFmt = remember { DateTimeFormatter.ofPattern("E", Locale.getDefault()) }

    val calorieGoal = profile?.effectiveCalories ?: 0
    val proteinGoal = profile?.effectiveProtein ?: 0
    val carbsGoal = profile?.effectiveCarbs ?: 0
    val fatGoal = profile?.effectiveFat ?: 0

    val daily = remember(activeDate, allFoods, allWaters, allWorkouts, calorieGoal, proteinGoal, carbsGoal, fatGoal, waterGoalMl) {
        DailyReportCalculator.computeDaily(
            date = activeDate,
            allFoods = allFoods,
            allWaters = allWaters,
            allWorkouts = allWorkouts,
            calorieGoal = calorieGoal,
            proteinGoal = proteinGoal,
            carbsGoal = carbsGoal,
            fatGoal = fatGoal,
            waterGoalMl = waterGoalMl,
            zone = zone
        )
    }

    val weekly = remember(activeDate, allFoods, allWaters, allWorkouts, allWeights, calorieGoal, proteinGoal, carbsGoal, fatGoal, waterGoalMl) {
        DailyReportCalculator.computeWeekly(
            endDate = activeDate,
            allFoods = allFoods,
            allWaters = allWaters,
            allWorkouts = allWorkouts,
            allWeights = allWeights,
            calorieGoal = calorieGoal,
            proteinGoal = proteinGoal,
            zone = zone,
            carbsGoal = carbsGoal,
            fatGoal = fatGoal,
            waterGoalMl = waterGoalMl
        )
    }

    val dayEntriesFlat = remember(daily) {
        daily.mealsByType.values.flatten().sortedBy { it.timestamp }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = state,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        containerColor = MaterialTheme.colorScheme.background
    ) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding()) {
            // Header: title + Daily/7 Days switcher + date navigation arrows
            Column(
                Modifier.fillMaxWidth().padding(horizontal = AppLayout.SideMargin),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        if (tab == "weekly") "Weekly Report" else "Daily Report",
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Row(
                        Modifier
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f))
                            .padding(3.dp),
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        listOf("daily" to "Daily", "weekly" to "7 Days").forEach { (id, label) ->
                            val selected = tab == id
                            Text(
                                text = label,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (selected) AppColors.OnCalorie else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.72f),
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(if (selected) AppColors.Calorie else Color.Transparent)
                                    .clickable { tab = id }
                                    .padding(horizontal = 14.dp, vertical = 6.dp)
                            )
                        }
                    }
                }

                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    IconButton(onClick = { activeDate = activeDate.minusDays(if (tab == "weekly") 7 else 1) }) {
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = "Previous")
                    }
                    Text(
                        text = if (tab == "weekly") {
                            "${weekly.startDate.format(dayFmt)} – ${weekly.endDate.format(dayFmt)}"
                        } else {
                            when (activeDate) {
                                today -> "Today · ${activeDate.format(dayFmt)}"
                                today.minusDays(1) -> "Yesterday · ${activeDate.format(dayFmt)}"
                                else -> activeDate.format(dayFmt)
                            }
                        },
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    IconButton(
                        enabled = activeDate.isBefore(today),
                        onClick = {
                            val next = activeDate.plusDays(if (tab == "weekly") 7 else 1)
                            activeDate = if (next.isAfter(today)) today else next
                        }
                    ) {
                        Icon(
                            Icons.AutoMirrored.Filled.KeyboardArrowRight,
                            contentDescription = "Next",
                            tint = if (activeDate.isBefore(today)) MaterialTheme.colorScheme.onSurface
                            else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.28f)
                        )
                    }
                }
            }

            LazyColumn(
                modifier = Modifier.weight(1f, fill = false).fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = AppLayout.SideMargin, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (tab == "daily") {
                    item {
                        AppCard(padding = PaddingValues(16.dp)) {
                            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                Row(
                                    Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.Bottom
                                ) {
                                    Column {
                                        Text(
                                            "Calories Logged",
                                            fontSize = 12.sp,
                                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.62f)
                                        )
                                        Text(
                                            energyText(daily.totalCalories),
                                            fontSize = 30.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            style = TextStyle(fontFeatureSettings = "tnum")
                                        )
                                    }
                                    if (daily.calorieGoal > 0) {
                                        val deltaLabel = when {
                                            daily.isCalorieOnTarget -> "On target"
                                            daily.caloriesRemaining > 0 -> "${energyText(daily.caloriesRemaining)} left"
                                            else -> "${energyText(abs(daily.caloriesRemaining))} over"
                                        }
                                        Text(
                                            deltaLabel,
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = when {
                                                daily.isCalorieOnTarget -> primaryAccent
                                                daily.caloriesRemaining > 0 -> AppColors.AccentOrange
                                                else -> MaterialTheme.colorScheme.error
                                            },
                                            modifier = Modifier
                                                .clip(CircleShape)
                                                .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.06f))
                                                .padding(horizontal = 10.dp, vertical = 5.dp)
                                        )
                                    }
                                }

                                ReportMacroBar("Protein", daily.totalProtein, daily.proteinGoal.toDouble(), "g", primaryAccent)
                                ReportMacroBar("Carbs", daily.totalCarbs, daily.carbsGoal.toDouble(), "g", MaterialTheme.colorScheme.onSurface.copy(alpha = 0.72f))
                                ReportMacroBar("Fat", daily.totalFat, daily.fatGoal.toDouble(), "g", AppColors.AccentOrange)
                                Text(
                                    "Fiber: ${daily.totalFiber.roundToInt()} g · Streak: ${daily.activeStreakDays} day${if (daily.activeStreakDays == 1) "" else "s"} · Photos: ${daily.imageMealCount}/${daily.mealCount}",
                                    fontSize = 12.sp,
                                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f),
                                    style = TextStyle(fontFeatureSettings = "tnum")
                                )
                            }
                        }
                    }

                    // Gentle calibration hint when 1–2 meals logged far below target
                    if (daily.underLoggedHint) {
                        item {
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(AppColors.AccentOrange.copy(alpha = 0.11f))
                                    .padding(horizontal = 14.dp, vertical = 10.dp),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.Top
                            ) {
                                Icon(Icons.Outlined.Info, null, tint = AppColors.AccentOrange, modifier = Modifier.size(18.dp).padding(top = 1.dp))
                                Text(
                                    "Only ${daily.mealCount} meal${if (daily.mealCount == 1) "" else "s"} logged (${energyText(daily.totalCalories)} vs ${energyText(daily.calorieGoal)} goal). If you felt full, hidden cooking oil, tadka, gravy, or rice depth may be underestimated — tap Verify & Refine below to re-audit saved photos.",
                                    fontSize = 12.sp,
                                    lineHeight = 16.sp,
                                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.86f)
                                )
                            }
                        }
                    }

                    item {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            AppCard(modifier = Modifier.weight(1f), padding = PaddingValues(14.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Icon(Icons.Outlined.WaterDrop, null, tint = primaryAccent, modifier = Modifier.size(18.dp))
                                    Column {
                                        Text("Water", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.62f))
                                        Text(
                                            waterUnit.format(daily.waterMl),
                                            fontSize = 15.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            style = TextStyle(fontFeatureSettings = "tnum")
                                        )
                                    }
                                }
                            }
                            AppCard(modifier = Modifier.weight(1f), padding = PaddingValues(14.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Icon(
                                        if (daily.workoutBurnCalories > 0) Icons.Outlined.LocalFireDepartment else Icons.Outlined.FitnessCenter,
                                        null,
                                        tint = AppColors.AccentOrange,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Column {
                                        Text("Workouts", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.62f))
                                        Text(
                                            if (daily.workoutCount == 0) "None"
                                            else if (daily.workoutBurnCalories > 0) "${daily.workoutCount} · ${energyText(daily.workoutBurnCalories)}"
                                            else "${daily.workoutCount} · ${daily.workoutMinutes}m",
                                            fontSize = 15.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            style = TextStyle(fontFeatureSettings = "tnum")
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // AI Verify & Refine card (re-scans saved meal images + profile check)
                    if (onVerifyDay != null && dayEntriesFlat.isNotEmpty()) {
                        item {
                            AppCard(padding = PaddingValues(14.dp)) {
                                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Row(
                                        Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Row(
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            modifier = Modifier.weight(1f)
                                        ) {
                                            Icon(Icons.Outlined.FactCheck, null, tint = primaryAccent, modifier = Modifier.size(18.dp))
                                            Column {
                                                Text("Verify & Refine with AI", fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                                                Text(
                                                    "Re-checks saved photos for oil, tadka, Bengali/Indian portions & minerals",
                                                    fontSize = 11.sp,
                                                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.62f)
                                                )
                                            }
                                        }
                                        if (verifying) {
                                            CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp, color = primaryAccent)
                                        } else {
                                            Text(
                                                if (auditResults == null) "Verify" else "Re-run",
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = primaryAccent,
                                                modifier = Modifier
                                                    .clip(CircleShape)
                                                    .background(primaryAccent.copy(alpha = 0.12f))
                                                    .clickable {
                                                        verifyJob?.cancel()
                                                        val requestedDate = activeDate
                                                        verifyError = null
                                                        appliedToast = null
                                                        verifying = true
                                                        verifyStep = "Starting verification…"
                                                        verifyJob = scope.launch {
                                                            try {
                                                                val results = onVerifyDay(dayEntriesFlat) { done, total ->
                                                                    if (activeDate == requestedDate) {
                                                                        verifyStep = "Re-checking meal $done of $total…"
                                                                    }
                                                                }
                                                                if (activeDate == requestedDate) {
                                                                    auditResults = results
                                                                }
                                                            } catch (e: CancellationException) {
                                                                throw e
                                                            } catch (err: Exception) {
                                                                if (activeDate == requestedDate) {
                                                                    verifyError = err.localizedMessage ?: "Verification failed. Check your AI key or network."
                                                                }
                                                            } finally {
                                                                if (activeDate == requestedDate) {
                                                                    verifying = false
                                                                }
                                                            }
                                                        }
                                                    }
                                                    .padding(horizontal = 12.dp, vertical = 6.dp)
                                            )
                                        }
                                    }

                                    if (verifying && verifyStep.isNotBlank()) {
                                        Text(verifyStep, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.68f))
                                    }
                                    verifyError?.let {
                                        Text(it, fontSize = 12.sp, color = MaterialTheme.colorScheme.error)
                                    }
                                    appliedToast?.let {
                                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            Icon(Icons.Outlined.CheckCircle, null, tint = primaryAccent, modifier = Modifier.size(16.dp))
                                            Text(it, fontSize = 12.sp, color = primaryAccent, fontWeight = FontWeight.Medium)
                                        }
                                    }
                                    auditResults?.let { results ->
                                        val changedList = results.filter { it.changed }
                                        if (changedList.isEmpty()) {
                                            Text(
                                                "All ${results.size} meal${if (results.size == 1) "" else "s"} verified — numbers and micronutrients already look solid.",
                                                fontSize = 12.sp,
                                                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.72f)
                                            )
                                        } else {
                                            HorizontalDivider(color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f))
                                            changedList.forEach { res ->
                                                val deltaText = if (res.deltaCalories >= 0) {
                                                    "+${energyText(res.deltaCalories)}"
                                                } else {
                                                    "-${energyText(abs(res.deltaCalories))}"
                                                }
                                                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                                    Text(
                                                        "${res.original.name}: ${energyText(res.original.calories)} → ${energyText(res.refined.calories)} ($deltaText)",
                                                        fontSize = 12.sp,
                                                        fontWeight = FontWeight.SemiBold,
                                                        style = TextStyle(fontFeatureSettings = "tnum")
                                                    )
                                                    val microNote = if (res.newlyFilledMicronutrients > 0) " · +${res.newlyFilledMicronutrients} minerals/vitamins" else ""
                                                    Text(
                                                        res.reason + microNote,
                                                        fontSize = 11.sp,
                                                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.66f)
                                                    )
                                                }
                                            }
                                            if (onApplyVerified != null) {
                                                TextButton(
                                                    enabled = !applying,
                                                    onClick = {
                                                        if (applying) return@TextButton
                                                        val requestedDate = activeDate
                                                        applying = true
                                                        verifyError = null
                                                        scope.launch {
                                                            runCatching {
                                                                onApplyVerified(changedList.map { it.refined })
                                                            }.onSuccess {
                                                                if (activeDate == requestedDate) {
                                                                    appliedToast = "Updated ${changedList.size} meal${if (changedList.size == 1) "" else "s"} with verified numbers."
                                                                    auditResults = null
                                                                }
                                                            }.onFailure { err ->
                                                                if (activeDate == requestedDate) {
                                                                    verifyError = err.localizedMessage ?: "Failed to apply upgrades."
                                                                }
                                                            }
                                                            if (activeDate == requestedDate) {
                                                                applying = false
                                                            }
                                                        }
                                                    },
                                                    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 2.dp)
                                                ) {
                                                    Text(
                                                        if (applying) "Applying…" else "Apply ${changedList.size} upgrade${if (changedList.size == 1) "" else "s"}",
                                                        fontWeight = FontWeight.SemiBold,
                                                        color = primaryAccent
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Meals with photos + expandable ingredients & per-meal micronutrients
                    item {
                        AppCard(padding = PaddingValues(16.dp)) {
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Text(
                                    "Meals (${daily.mealCount})",
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                                if (daily.mealsByType.isEmpty()) {
                                    Text(
                                        "No meals logged on this day.",
                                        fontSize = 13.sp,
                                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                                    )
                                } else {
                                    daily.mealsByType.entries.forEachIndexed { groupIdx, (mealType, list) ->
                                        if (groupIdx > 0) HorizontalDivider(color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f))
                                        Text(
                                            "${stringResource(mealType.displayNameRes)} · ${energyText(list.sumOf { it.calories })}",
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = AppColors.AccentOrange,
                                            style = TextStyle(fontFeatureSettings = "tnum")
                                        )
                                        list.forEach { entry ->
                                            val isExpanded = expandedMealId == entry.id
                                            ReportMealRow(
                                                entry = entry,
                                                imageStore = imageStore,
                                                expanded = isExpanded,
                                                onToggle = { expandedMealId = if (isExpanded) null else entry.id }
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Full Minerals, Vitamins & Fats/Sugar Card
                    item {
                        MicronutrientBreakdownCard(
                            title = "Minerals, Vitamins & Detail",
                            micros = daily.micros,
                            userGoals = optionalNutrientGoals,
                            expanded = showAllMicros,
                            onToggle = { showAllMicros = !showAllMicros }
                        )
                    }
                } else {
                    // 7-DAY WEEKLY TAB
                    item {
                        AppCard(padding = PaddingValues(16.dp)) {
                            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    ReportStatCell("Avg / Day", weekly.avgCalories?.let { energyText(it) } ?: "—")
                                    ReportStatCell("Days Logged", "${weekly.loggedDays} / 7")
                                    ReportStatCell("Protein Hits", "${weekly.proteinGoalDays} / 7")
                                }
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    ReportStatCell("On Target", "${weekly.calorieTargetDays} days")
                                    ReportStatCell("Workouts", "${weekly.totalWorkouts}")
                                    ReportStatCell(
                                        "Weight Δ",
                                        weekly.weightChangeKg?.let { delta ->
                                            val value = if (weightMetric) delta else delta * 2.20462
                                            val unit = if (weightMetric) "kg" else "lb"
                                            String.format(Locale.US, "%+.1f %s", value, unit)
                                        } ?: "—"
                                    )
                                }
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    ReportStatCell("Total Water", waterUnit.format(weekly.totalWaterMl))
                                    ReportStatCell("Workout Burn", if (weekly.totalWorkoutBurn > 0) energyText(weekly.totalWorkoutBurn) else "—")
                                    ReportStatCell("Avg Fiber", weekly.avgFiber?.let { "${it.roundToInt()} g" } ?: "—")
                                }
                                if (weekly.loggedDays > 0) {
                                    HorizontalDivider(color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f))
                                    Text(
                                        "Average Daily Macros",
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    ReportMacroBar("Avg Protein", weekly.avgProtein ?: 0.0, weekly.proteinGoal.toDouble(), "g", primaryAccent)
                                    ReportMacroBar("Avg Carbs", weekly.avgCarbs ?: 0.0, weekly.carbsGoal.toDouble(), "g", MaterialTheme.colorScheme.onSurface.copy(alpha = 0.72f))
                                    ReportMacroBar("Avg Fat", weekly.avgFat ?: 0.0, weekly.fatGoal.toDouble(), "g", AppColors.AccentOrange)
                                    ReportMacroBar(
                                        "Avg Fiber",
                                        weekly.avgFiber ?: 0.0,
                                        optionalNutrientGoals.fiber.takeIf { it > 0 }?.toDouble() ?: 30.0,
                                        "g",
                                        primaryAccent.copy(alpha = 0.8f)
                                    )
                                }
                                if (weekly.loggedDays > 0 && weekly.calorieGoal > 0) {
                                    val bal = weekly.loggedDaysBalance
                                    val label = if (bal >= 0) "${energyText(bal)} under goal across ${weekly.loggedDays} logged day${if (weekly.loggedDays == 1) "" else "s"}"
                                    else "${energyText(abs(bal))} over goal across ${weekly.loggedDays} logged day${if (weekly.loggedDays == 1) "" else "s"}"
                                    val excluded = if (weekly.unloggedDays > 0) " (${weekly.unloggedDays} unlogged day${if (weekly.unloggedDays == 1) "" else "s"} excluded)" else ""
                                    Text(
                                        label + excluded,
                                        fontSize = 12.sp,
                                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f),
                                        style = TextStyle(fontFeatureSettings = "tnum")
                                    )
                                }
                            }
                        }
                    }

                    item {
                        AppCard(padding = PaddingValues(16.dp)) {
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Text("7-Day Calorie Pattern (tap bar to inspect)", fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                                val maxKcal = maxOf(
                                    weekly.calorieGoal,
                                    weekly.days.maxOfOrNull { it.calories } ?: 0,
                                    1
                                )
                                Row(
                                    Modifier.fillMaxWidth().height(130.dp),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalAlignment = Alignment.Bottom
                                ) {
                                    weekly.days.forEach { d ->
                                        val frac = (d.calories.toFloat() / maxKcal.toFloat()).coerceIn(0f, 1f)
                                        val barColor = when {
                                            d.mealCount == 0 -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)
                                            weekly.calorieGoal > 0 && abs(d.calories - weekly.calorieGoal) <= weekly.calorieGoal * 0.12 -> primaryAccent
                                            else -> AppColors.AccentOrange
                                        }
                                        Column(
                                            modifier = Modifier
                                                .weight(1f)
                                                .fillMaxHeight()
                                                .clip(RoundedCornerShape(8.dp))
                                                .clickable {
                                                    activeDate = d.date
                                                    tab = "daily"
                                                },
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                            verticalArrangement = Arrangement.Bottom
                                        ) {
                                            Text(
                                                if (d.calories > 0) "${energyUnit.displayValue(d.calories)}" else "",
                                                fontSize = 9.sp,
                                                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.58f),
                                                style = TextStyle(fontFeatureSettings = "tnum")
                                            )
                                            Spacer(Modifier.height(3.dp))
                                            Box(
                                                Modifier
                                                    .fillMaxWidth(0.7f)
                                                    .height((80.dp * frac).coerceAtLeast(4.dp))
                                                    .clip(RoundedCornerShape(6.dp))
                                                    .background(barColor)
                                            )
                                            Spacer(Modifier.height(5.dp))
                                            Text(
                                                d.date.format(shortFmt).take(2),
                                                fontSize = 11.sp,
                                                fontWeight = if (d.date == activeDate) FontWeight.Bold else FontWeight.Normal,
                                                color = MaterialTheme.colorScheme.onSurface.copy(
                                                    alpha = if (d.date == activeDate) 1f else 0.6f
                                                )
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // 7-day average minerals & vitamins
                    item {
                        MicronutrientBreakdownCard(
                            title = "Avg Minerals & Vitamins / Day",
                            micros = weekly.avgMicros,
                            userGoals = optionalNutrientGoals,
                            expanded = showWeeklyMicros,
                            onToggle = { showWeeklyMicros = !showWeeklyMicros }
                        )
                    }
                }
            }

            if (onAskCoach != null) {
                val avgKcal = if (weekly.loggedDays > 0) (weekly.avgCalories ?: 0) else 0
                val avgProt = if (weekly.loggedDays > 0) (weekly.avgProtein?.roundToInt() ?: 0) else 0
                val prompt = remember(daily, avgKcal, avgProt, weekly.loggedDays, calorieGoal, proteinGoal, energyUnit, waterUnit) {
                    buildImprovePrompt(daily, avgKcal, avgProt, weekly.loggedDays, calorieGoal, proteinGoal, energyUnit, waterUnit)
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = AppLayout.SideMargin)
                        .padding(top = 8.dp)
                        .heightIn(min = 44.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f))
                        .clickable {
                            onDismiss()
                            onAskCoach(prompt)
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        "Ask Coach how to improve",
                        color = primaryAccent,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = AppLayout.SideMargin, vertical = 12.dp)
                    .heightIn(min = 50.dp)
                    .clip(CircleShape)
                    .background(AppColors.Calorie)
                    .clickable(onClick = onDismiss),
                contentAlignment = Alignment.Center
            ) {
                Text("Done", color = AppColors.OnCalorie, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
private fun ReportMealRow(
    entry: FoodEntry,
    imageStore: FoodImageStore?,
    expanded: Boolean,
    onToggle: () -> Unit
) {
    val thumbName = entry.thumbnailImageFilenames.firstOrNull()
    val thumb by produceState<Bitmap?>(initialValue = null, thumbName, imageStore) {
        value = if (thumbName != null && imageStore != null) {
            withContext(Dispatchers.IO) { imageStore.loadThumbnail(thumbName, maxDimension = 180) }
        } else null
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onToggle)
            .padding(vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            val thumbBitmap = thumb
            if (thumbBitmap != null) {
                Image(
                    bitmap = thumbBitmap.asImageBitmap(),
                    contentDescription = entry.name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .border(0.5.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.2f), RoundedCornerShape(10.dp))
                )
            } else {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.06f)),
                    contentAlignment = Alignment.Center
                ) {
                    if (!entry.emoji.isNullOrBlank()) {
                        Text(entry.emoji, fontSize = 20.sp)
                    } else {
                        Icon(Icons.Outlined.Restaurant, null, modifier = Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f))
                    }
                }
            }
            Column(Modifier.weight(1f)) {
                Text(
                    entry.name,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = if (expanded) 3 else 1,
                    overflow = TextOverflow.Ellipsis
                )
                val gramsTail = entry.servingSizeGrams?.takeIf { it > 0 }?.let { " · ${it.roundToInt()}g" }.orEmpty()
                Text(
                    "P ${entry.protein.roundToInt()}g · C ${entry.carbs.roundToInt()}g · F ${entry.fat.roundToInt()}g$gramsTail",
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.58f),
                    style = TextStyle(fontFeatureSettings = "tnum")
                )
            }
            Text(
                energyText(entry.calories),
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                style = TextStyle(fontFeatureSettings = "tnum")
            )
            Icon(
                if (expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
                tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f)
            )
        }
        AnimatedVisibility(visible = expanded) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.045f))
                    .padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                entry.customNote?.takeIf { it.isNotBlank() }?.let {
                    Text("Note: $it", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f))
                }
                if (entry.ingredients.isNotEmpty()) {
                    Text("Ingredients & pieces:", fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                    entry.ingredients.forEach { ing ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(
                                "${ing.name} (${ing.grams.roundToInt()}g)",
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.8f),
                                modifier = Modifier.weight(1f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                "${energyText(ing.calories)} · P${ing.protein.roundToInt()} F${ing.fat.roundToInt()}",
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f),
                                style = TextStyle(fontFeatureSettings = "tnum")
                            )
                        }
                    }
                }
                val quickMicros = buildList {
                    entry.fiber?.takeIf { it > 0 }?.let { add("Fiber ${it.roundToInt()}g") }
                    entry.iron?.takeIf { it > 0 }?.let { add("Fe ${String.format(Locale.US, "%.1f", it)}mg") }
                    entry.calcium?.takeIf { it > 0 }?.let { add("Ca ${it.roundToInt()}mg") }
                    entry.sodium?.takeIf { it > 0 }?.let { add("Na ${it.roundToInt()}mg") }
                    entry.potassium?.takeIf { it > 0 }?.let { add("K ${it.roundToInt()}mg") }
                    entry.vitaminB12?.takeIf { it > 0 }?.let { add("B12 ${String.format(Locale.US, "%.1f", it)}mcg") }
                    entry.omega3?.takeIf { it > 0 }?.let { add("Ω3 ${String.format(Locale.US, "%.1f", it)}g") }
                }
                if (quickMicros.isNotEmpty()) {
                    Text(
                        quickMicros.joinToString(" · "),
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.primary,
                        style = TextStyle(fontFeatureSettings = "tnum")
                    )
                }
            }
        }
    }
}

private data class MicroRowSpec(val label: String, val value: Double, val dv: Double, val unit: String, val isMineral: Boolean)

@Composable
private fun MicronutrientBreakdownCard(
    title: String,
    micros: MicronutrientTotals,
    userGoals: OptionalNutrientGoals = OptionalNutrientGoals.Default,
    expanded: Boolean,
    onToggle: () -> Unit
) {
    val rows = remember(micros, userGoals) {
        val base = listOf(
            MicroRowSpec("Iron", micros.iron, userGoals.iron.takeIf { it > 0 }?.toDouble() ?: 18.0, "mg", true),
            MicroRowSpec("Calcium", micros.calcium, userGoals.calcium.takeIf { it > 0 }?.toDouble() ?: 1000.0, "mg", true),
            MicroRowSpec("Magnesium", micros.magnesium, userGoals.magnesium.takeIf { it > 0 }?.toDouble() ?: 400.0, "mg", true),
            MicroRowSpec("Potassium", micros.potassium, userGoals.potassium.takeIf { it > 0 }?.toDouble() ?: 3500.0, "mg", true),
            MicroRowSpec("Zinc", micros.zinc, userGoals.zinc.takeIf { it > 0 }?.toDouble() ?: 11.0, "mg", true),
            MicroRowSpec("Sodium", micros.sodium, userGoals.sodium.takeIf { it > 0 }?.toDouble() ?: 2300.0, "mg", true),
            MicroRowSpec("Fiber", micros.fiber, userGoals.fiber.takeIf { it > 0 }?.toDouble() ?: 30.0, "g", false),
            MicroRowSpec("Sugar", micros.sugar, userGoals.sugar.takeIf { it > 0 }?.toDouble() ?: 50.0, "g", false),
            MicroRowSpec("Added Sugar", micros.addedSugar, userGoals.addedSugar.takeIf { it > 0 }?.toDouble() ?: 25.0, "g", false),
            MicroRowSpec("Saturated Fat", micros.saturatedFat, userGoals.saturatedFat.takeIf { it > 0 }?.toDouble() ?: 20.0, "g", false),
            MicroRowSpec("Monounsaturated Fat", micros.monounsaturatedFat, 20.0, "g", false),
            MicroRowSpec("Polyunsaturated Fat", micros.polyunsaturatedFat, 15.0, "g", false),
            MicroRowSpec("Trans Fat", micros.transFat, userGoals.transFat.takeIf { it > 0 }?.toDouble() ?: 2.0, "g", false),
            MicroRowSpec("Omega-3", micros.omega3, userGoals.omega3.takeIf { it > 0 }?.toDouble() ?: 1.6, "g", false),
            MicroRowSpec("Cholesterol", micros.cholesterol, userGoals.cholesterol.takeIf { it > 0 }?.toDouble() ?: 300.0, "mg", false),
            MicroRowSpec("Caffeine", micros.caffeine, userGoals.caffeine.takeIf { it > 0 }?.toDouble() ?: 400.0, "mg", false),
            MicroRowSpec("Vitamin A", micros.vitaminA, userGoals.vitaminA.takeIf { it > 0 }?.toDouble() ?: 900.0, "mcg", false),
            MicroRowSpec("Vitamin C", micros.vitaminC, userGoals.vitaminC.takeIf { it > 0 }?.toDouble() ?: 90.0, "mg", false),
            MicroRowSpec("Vitamin D", micros.vitaminD, userGoals.vitaminD.takeIf { it > 0 }?.toDouble() ?: 15.0, "mcg", false),
            MicroRowSpec("Vitamin B12", micros.vitaminB12, userGoals.vitaminB12.takeIf { it > 0 }?.toDouble() ?: 2.4, "mcg", false),
            MicroRowSpec("Vitamin E", micros.vitaminE, userGoals.vitaminE.takeIf { it > 0 }?.toDouble() ?: 15.0, "mg", false),
            MicroRowSpec("Vitamin K", micros.vitaminK, userGoals.vitaminK.takeIf { it > 0 }?.toDouble() ?: 120.0, "mcg", false),
            MicroRowSpec("Folate", micros.folate, userGoals.folate.takeIf { it > 0 }?.toDouble() ?: 400.0, "mcg", false)
        )
        val supplemental = micros.supplementalNutrients.entries
            .filter { it.value > 0.0 }
            .sortedBy { it.key }
            .map { (key, value) ->
                val spec = SupplementalNutrient.entries.firstOrNull { it.storageKey == key }
                val label = spec?.displayName ?: key.replaceFirstChar { it.uppercaseChar() }
                val goal = userGoals.supplementalNutrients[key]?.takeIf { it > 0 }?.toDouble() ?: 0.0
                MicroRowSpec(label = label, value = value, dv = goal, unit = "g", isMineral = true)
            }
        base + supplemental
    }

    AppCard(padding = PaddingValues(16.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                Modifier.fillMaxWidth().clickable(onClick = onToggle),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(title, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                Icon(
                    if (expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                )
            }
            if (!micros.hasAnyTracked) {
                Text(
                    "No detailed minerals or vitamins recorded for these entries yet. Tap Verify & Refine above to estimate them from your saved photos.",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                )
            } else if (expanded) {
                rows.filter { it.value > 0.0 }.forEach { spec ->
                    val isLimit = spec.label == "Sodium" || spec.label == "Added Sugar" ||
                        spec.label == "Saturated Fat" || spec.label == "Trans Fat" || spec.label == "Caffeine"
                    val pct = if (spec.dv > 0.0) (spec.value / spec.dv).coerceIn(0.0, 1.0).toFloat() else 1f
                    val color = when {
                        isLimit -> if (spec.dv > 0.0 && spec.value > spec.dv) MaterialTheme.colorScheme.error else AppColors.AccentOrange
                        spec.isMineral -> MaterialTheme.colorScheme.primary
                        else -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.72f)
                    }
                    val valFmt = if (spec.value >= 10) "${spec.value.roundToInt()}" else String.format(Locale.US, "%.1f", spec.value)
                    val dvSuffix = if (spec.dv > 0.0) " (${((spec.value / spec.dv) * 100).roundToInt()}% DV)" else ""
                    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(spec.label, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.85f))
                            Text(
                                "$valFmt ${spec.unit}$dvSuffix",
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f),
                                style = TextStyle(fontFeatureSettings = "tnum")
                            )
                        }
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .height(5.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f))
                        ) {
                            Box(
                                Modifier
                                    .fillMaxWidth(pct)
                                    .fillMaxHeight()
                                    .clip(CircleShape)
                                    .background(color)
                            )
                        }
                    }
                }
                val missing = rows.filter { it.value <= 0.0 }.map { it.label }
                if (missing.isNotEmpty()) {
                    Text(
                        "Not estimated yet: ${missing.take(6).joinToString(", ")}" + if (missing.size > 6) "…" else "",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.48f)
                    )
                }
            }
        }
    }
}

private enum class MacroGoalStatus { HIT, OVER, LEFT }

@Composable
private fun ReportMacroBar(label: String, value: Double, goal: Double, unit: String, tint: Color) {
    val fraction = if (goal > 0) (value / goal).coerceIn(0.0, 1.0).toFloat() else 0f
    val valueInt = value.roundToInt()
    val goalInt = goal.roundToInt()
    val status: Pair<MacroGoalStatus, String>? = when {
        goalInt <= 0 -> null
        valueInt in goalInt..(goalInt * 1.05).roundToInt() -> MacroGoalStatus.HIT to "Goal hit"
        valueInt > (goalInt * 1.05).roundToInt() -> MacroGoalStatus.OVER to "+${valueInt - goalInt}$unit over"
        else -> MacroGoalStatus.LEFT to "${goalInt - valueInt}$unit left"
    }
    val statusColor = when (status?.first) {
        MacroGoalStatus.HIT -> MaterialTheme.colorScheme.primary
        MacroGoalStatus.OVER -> MaterialTheme.colorScheme.error
        MacroGoalStatus.LEFT, null -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.58f)
    }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text(label, fontSize = 13.sp, fontWeight = FontWeight.Medium)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                val tail = if (goalInt > 0) " / $goalInt$unit" else ""
                Text(
                    "$valueInt$unit$tail",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.72f),
                    style = TextStyle(fontFeatureSettings = "tnum")
                )
                if (status != null) {
                    Text(
                        status.second,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = statusColor,
                        style = TextStyle(fontFeatureSettings = "tnum")
                    )
                }
            }
        }
        Box(
            Modifier
                .fillMaxWidth()
                .height(7.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f))
        ) {
            Box(
                Modifier
                    .fillMaxWidth(fraction)
                    .fillMaxHeight()
                    .clip(CircleShape)
                    .background(tint)
            )
        }
    }
}

@Composable
private fun ReportStatCell(label: String, value: String) {
    Column(horizontalAlignment = Alignment.Start, modifier = Modifier.width(100.dp)) {
        Text(
            label,
            fontSize = 11.sp,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
        )
        Text(
            value,
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
            style = TextStyle(fontFeatureSettings = "tnum")
        )
    }
}
