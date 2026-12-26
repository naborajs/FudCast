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
import com.apoorvdarshan.calorietracker.models.UserProfile
import com.apoorvdarshan.calorietracker.models.WaterEntry
import com.apoorvdarshan.calorietracker.models.WaterUnit
import com.apoorvdarshan.calorietracker.models.WorkoutSession
import com.apoorvdarshan.calorietracker.services.FoodImageStore
import com.apoorvdarshan.calorietracker.services.ai.MealAuditResult
import com.apoorvdarshan.calorietracker.ui.components.AppCard
import com.apoorvdarshan.calorietracker.ui.components.AppLayout
import com.apoorvdarshan.calorietracker.ui.components.OnCalorie
import com.apoorvdarshan.calorietracker.ui.components.energyText
import com.apoorvdarshan.calorietracker.ui.theme.AppColors
import kotlinx.coroutines.Dispatchers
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

    val scope = rememberCoroutineScope()
    var verifying by remember { mutableStateOf(false) }
    var verifyStep by remember { mutableStateOf("") }
    var verifyError by remember { mutableStateOf<String?>(null) }
    var auditResults by remember(activeDate) { mutableStateOf<List<MealAuditResult>?>(null) }
    var appliedToast by remember(activeDate) { mutableStateOf<String?>(null) }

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

    val weekly = remember(activeDate, allFoods, allWaters, allWorkouts, allWeights, calorieGoal, proteinGoal) {
        DailyReportCalculator.computeWeekly(
            endDate = activeDate,
            allFoods = allFoods,
            allWaters = allWaters,
            allWorkouts = allWorkouts,
            allWeights = allWeights,
            calorieGoal = calorieGoal,
            proteinGoal = proteinGoal,
            zone = zone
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
                            if (activeDate == today) "Today · ${activeDate.format(dayFmt)}"
                            else activeDate.format(dayFmt)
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
                                                daily.isCalorieOnTarget -> AppColors.AccentBlue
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

                                ReportMacroBar("Protein", daily.totalProtein, daily.proteinGoal.toDouble(), "g", AppColors.AccentBlue)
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
                                    Icon(Icons.Outlined.WaterDrop, null, tint = AppColors.AccentBlue, modifier = Modifier.size(18.dp))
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
                                            Icon(Icons.Outlined.FactCheck, null, tint = AppColors.AccentBlue, modifier = Modifier.size(18.dp))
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
                                            CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp, color = AppColors.AccentBlue)
                                        } else {
                                            Text(
                                                if (auditResults == null) "Verify" else "Re-run",
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = AppColors.AccentBlue,
                                                modifier = Modifier
                                                    .clip(CircleShape)
                                                    .background(AppColors.AccentBlue.copy(alpha = 0.12f))
                                                    .clickable {
                                                        verifyError = null
                                                        appliedToast = null
                                                        verifying = true
                                                        verifyStep = "Starting verification…"
                                                        scope.launch {
                                                            runCatching {
                                                                onVerifyDay(dayEntriesFlat) { done, total ->
                                                                    verifyStep = "Re-checking meal $done of $total…"
                                                                }
                                                            }.onSuccess { results ->
                                                                auditResults = results
                                                            }.onFailure { err ->
                                                                verifyError = err.localizedMessage ?: "Verification failed. Check your AI key or network."
                                                            }
                                                            verifying = false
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
                                            Icon(Icons.Outlined.CheckCircle, null, tint = AppColors.AccentBlue, modifier = Modifier.size(16.dp))
                                            Text(it, fontSize = 12.sp, color = AppColors.AccentBlue, fontWeight = FontWeight.Medium)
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
                                                val deltaSign = if (res.deltaCalories >= 0) "+" else ""
                                                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                                    Text(
                                                        "${res.original.name}: ${res.original.calories} → ${res.refined.calories} kcal ($deltaSign${res.deltaCalories})",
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
                                                    onClick = {
                                                        scope.launch {
                                                            onApplyVerified(changedList.map { it.refined })
                                                            appliedToast = "Updated ${changedList.size} meal${if (changedList.size == 1) "" else "s"} with verified numbers."
                                                            auditResults = null
                                                        }
                                                    },
                                                    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 2.dp)
                                                ) {
                                                    Text(
                                                        "Apply ${changedList.size} upgrade${if (changedList.size == 1) "" else "s"}",
                                                        fontWeight = FontWeight.SemiBold,
                                                        color = AppColors.AccentBlue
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
                                    ReportStatCell("Logged Days", "${weekly.loggedDays} / 7")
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
                                            weekly.calorieGoal > 0 && abs(d.calories - weekly.calorieGoal) <= weekly.calorieGoal * 0.12 -> AppColors.AccentBlue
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
                                                if (d.calories > 0) "${d.calories}" else "",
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
                            expanded = true,
                            onToggle = {}
                        )
                    }
                }
            }

            if (onAskCoach != null) {
                val avgKcal = if (weekly.loggedDays > 0) (weekly.avgCalories ?: 0) else 0
                val avgProt = if (weekly.loggedDays > 0) (weekly.avgProtein?.roundToInt() ?: 0) else 0
                val prompt = remember(daily, avgKcal, avgProt, weekly.loggedDays, calorieGoal, proteinGoal) {
                    buildImprovePrompt(daily, avgKcal, avgProt, weekly.loggedDays, calorieGoal, proteinGoal)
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
                        color = AppColors.AccentBlue,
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
            if (thumb != null) {
                Image(
                    bitmap = thumb!!.asImageBitmap(),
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
                                "${ing.calories} kcal · P${ing.protein.roundToInt()} F${ing.fat.roundToInt()}",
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
                        color = AppColors.AccentBlue,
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
    expanded: Boolean,
    onToggle: () -> Unit
) {
    val rows = remember(micros) {
        listOf(
            MicroRowSpec("Iron", micros.iron, 18.0, "mg", true),
            MicroRowSpec("Calcium", micros.calcium, 1000.0, "mg", true),
            MicroRowSpec("Magnesium", micros.magnesium, 400.0, "mg", true),
            MicroRowSpec("Potassium", micros.potassium, 3500.0, "mg", true),
            MicroRowSpec("Zinc", micros.zinc, 11.0, "mg", true),
            MicroRowSpec("Sodium", micros.sodium, 2300.0, "mg", true),
            MicroRowSpec("Fiber", micros.fiber, 30.0, "g", false),
            MicroRowSpec("Sugar", micros.sugar, 50.0, "g", false),
            MicroRowSpec("Added Sugar", micros.addedSugar, 25.0, "g", false),
            MicroRowSpec("Saturated Fat", micros.saturatedFat, 20.0, "g", false),
            MicroRowSpec("Omega-3", micros.omega3, 1.6, "g", false),
            MicroRowSpec("Cholesterol", micros.cholesterol, 300.0, "mg", false),
            MicroRowSpec("Vitamin A", micros.vitaminA, 900.0, "mcg", false),
            MicroRowSpec("Vitamin C", micros.vitaminC, 90.0, "mg", false),
            MicroRowSpec("Vitamin D", micros.vitaminD, 15.0, "mcg", false),
            MicroRowSpec("Vitamin B12", micros.vitaminB12, 2.4, "mcg", false),
            MicroRowSpec("Vitamin E", micros.vitaminE, 15.0, "mg", false),
            MicroRowSpec("Vitamin K", micros.vitaminK, 120.0, "mcg", false),
            MicroRowSpec("Folate", micros.folate, 400.0, "mcg", false)
        )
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
                    val pct = (spec.value / spec.dv).coerceIn(0.0, 1.0).toFloat()
                    val color = when {
                        spec.label == "Sodium" || spec.label == "Added Sugar" || spec.label == "Saturated Fat" ->
                            if (spec.value > spec.dv) MaterialTheme.colorScheme.error else AppColors.AccentOrange
                        spec.isMineral -> AppColors.AccentBlue
                        else -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.72f)
                    }
                    val valFmt = if (spec.value >= 10) "${spec.value.roundToInt()}" else String.format(Locale.US, "%.1f", spec.value)
                    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(spec.label, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.85f))
                            Text(
                                "$valFmt ${spec.unit} (${((spec.value / spec.dv) * 100).roundToInt()}% DV)",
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

@Composable
private fun ReportMacroBar(label: String, value: Double, goal: Double, unit: String, tint: Color) {
    val fraction = if (goal > 0) (value / goal).coerceIn(0.0, 1.0).toFloat() else 0f
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, fontSize = 13.sp, fontWeight = FontWeight.Medium)
            val tail = if (goal > 0) " / ${goal.roundToInt()}$unit" else ""
            Text(
                "${value.roundToInt()}$unit$tail",
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.68f),
                style = TextStyle(fontFeatureSettings = "tnum")
            )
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
