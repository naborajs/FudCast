package com.apoorvdarshan.calorietracker.services

import java.time.LocalDate
import kotlin.math.roundToInt

enum class CalorieBalanceDirection {
    DEFICIT,
    SURPLUS,
    BALANCED
}

internal data class DailyCalorieBalance(
    val eatenCalories: Int,
    val burnedCalories: Int,
    val differenceCalories: Int,
    val direction: CalorieBalanceDirection
)

internal enum class GoalAlertKind {
    CALORIE_TARGET,
    PROTEIN_GOAL,
    WATER_GOAL,
    STREAK_MILESTONE
}

internal data class GoalAlertCandidate(
    val kind: GoalAlertKind,
    val key: String,
    val title: String,
    val body: String
)

/** Pure nightly-summary and goal-alert math, separated from Android/Health Connect for JVM tests. */
internal object DailySummaryPolicy {
    /**
     * Schedules strictly before this hour (e.g. 08:00 morning or 12:00 PM next-day recap)
     * summarize **yesterday**; schedules at or after this hour summarize **today**.
     */
    const val YESTERDAY_CUTOFF_HOUR = 16

    val STREAK_MILESTONES: Set<Int> = setOf(3, 7, 14, 21, 30, 60, 100)

    fun isYesterdayRecap(scheduledHour: Int): Boolean =
        scheduledHour.coerceIn(0, 23) < YESTERDAY_CUTOFF_HOUR

    fun reportDateFor(nowDate: LocalDate, scheduledHour: Int): LocalDate =
        if (isYesterdayRecap(scheduledHour)) nowDate.minusDays(1) else nowDate

    fun resolveBurnedCalories(
        measuredTotalCalories: Int?,
        externalActiveCalories: Int,
        profileBmrCalories: Int?
    ): Int? {
        measuredTotalCalories?.takeIf { it > 0 }?.let { return it }
        val bmr = profileBmrCalories?.takeIf { it > 0 } ?: return null
        val active = externalActiveCalories.takeIf { it > 0 } ?: return null
        return bmr + active
    }

    fun balance(eatenCalories: Int, burnedCalories: Int): DailyCalorieBalance {
        val eaten = eatenCalories.coerceAtLeast(0)
        val burned = burnedCalories.coerceAtLeast(0)
        val signedDifference = burned - eaten
        val direction = when {
            signedDifference > 0 -> CalorieBalanceDirection.DEFICIT
            signedDifference < 0 -> CalorieBalanceDirection.SURPLUS
            else -> CalorieBalanceDirection.BALANCED
        }
        return DailyCalorieBalance(
            eatenCalories = eaten,
            burnedCalories = burned,
            differenceCalories = kotlin.math.abs(signedDifference),
            direction = direction
        )
    }

    fun parseAlertState(raw: String): Set<String> =
        raw.split(',')
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .toSet()

    /**
     * Keeps all streak milestone markers and prunes daily markers older than [keepDays]
     * so DataStore never grows unboundedly.
     */
    fun encodeAlertState(keys: Set<String>, today: LocalDate = LocalDate.now(), keepDays: Long = 14): String {
        val cutoff = today.minusDays(keepDays)
        val pruned = keys.filter { key ->
            if (key.startsWith("streak:")) return@filter true
            val datePart = key.substringAfter(':', missingDelimiterValue = "")
            val parsed = runCatching { LocalDate.parse(datePart) }.getOrNull()
            parsed == null || !parsed.isBefore(cutoff)
        }
        return pruned.sorted().joinToString(",")
    }

    /**
     * Determines which goal / streak alerts should fire for [date], strictly deduplicated
     * against [alreadySentKeys].
     */
    fun evaluateGoalAlerts(
        date: LocalDate,
        totalCalories: Int,
        calorieGoal: Int,
        totalProtein: Double,
        proteinGoal: Int,
        waterMl: Int,
        waterGoalMl: Int,
        waterTrackingEnabled: Boolean,
        activeStreakDays: Int,
        alreadySentKeys: Set<String>,
        calorieDisplay: String = "$totalCalories / $calorieGoal kcal",
        waterDisplay: String = "$waterMl / $waterGoalMl ml",
        today: LocalDate = date
    ): List<GoalAlertCandidate> = buildList {
        val isToday = date == today
        if (isToday && calorieGoal > 0) {
            val minTarget = (calorieGoal * 0.90).roundToInt()
            val maxTarget = (calorieGoal * 1.05).roundToInt()
            val key = "calorie:$date"
            if (totalCalories in minTarget..maxTarget && key !in alreadySentKeys) {
                add(
                    GoalAlertCandidate(
                        kind = GoalAlertKind.CALORIE_TARGET,
                        key = key,
                        title = "Calorie goal hit!",
                        body = "You landed right on target ($calorieDisplay). Great consistency!"
                    )
                )
            }
        }
        if (isToday && proteinGoal > 0) {
            val proteinRounded = totalProtein.roundToInt()
            val key = "protein:$date"
            if (proteinRounded >= proteinGoal && key !in alreadySentKeys) {
                add(
                    GoalAlertCandidate(
                        kind = GoalAlertKind.PROTEIN_GOAL,
                        key = key,
                        title = "Protein goal reached!",
                        body = "You hit ${proteinRounded}g / ${proteinGoal}g protein today."
                    )
                )
            }
        }
        if (isToday && waterTrackingEnabled && waterGoalMl > 0) {
            val key = "water:$date"
            if (waterMl >= waterGoalMl && key !in alreadySentKeys) {
                add(
                    GoalAlertCandidate(
                        kind = GoalAlertKind.WATER_GOAL,
                        key = key,
                        title = "Hydration goal reached!",
                        body = "You drank $waterDisplay today. Nicely done!"
                    )
                )
            }
        }
        if (activeStreakDays in STREAK_MILESTONES) {
            val key = "streak:$activeStreakDays"
            if (key !in alreadySentKeys) {
                add(
                    GoalAlertCandidate(
                        kind = GoalAlertKind.STREAK_MILESTONE,
                        key = key,
                        title = "$activeStreakDays-day logging streak!",
                        body = "You've logged meals for $activeStreakDays days in a row. Keep it going!"
                    )
                )
            }
        }
    }
}
