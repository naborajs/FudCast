package com.apoorvdarshan.calorietracker.models

import com.apoorvdarshan.calorietracker.data.ExerciseItem
import org.junit.Assert.assertTrue
import org.junit.Test

class WorkoutVoiceAliasesTest {

    @Test
    fun `candidates match natural spoken pushups pullups and bicep curls`() {
        val library = listOf(
            ExerciseItem(
                id = "Pushups",
                name = "Push-up",
                level = "beginner",
                imagePaths = emptyList(),
                force = "push",
                mechanic = "compound",
                category = "strength",
                equipment = "body only",
                primaryMuscles = listOf("chest"),
                secondaryMuscles = listOf("triceps"),
                instructions = emptyList()
            ),
            ExerciseItem(
                id = "Pullups",
                name = "Pull-up",
                level = "intermediate",
                imagePaths = emptyList(),
                force = "pull",
                mechanic = "compound",
                category = "strength",
                equipment = "body only",
                primaryMuscles = listOf("lats"),
                secondaryMuscles = listOf("biceps"),
                instructions = emptyList()
            ),
            ExerciseItem(
                id = "Dumbbell_Bicep_Curl",
                name = "Dumbbell Curl",
                level = "beginner",
                imagePaths = emptyList(),
                force = "pull",
                mechanic = "isolation",
                category = "strength",
                equipment = "dumbbell",
                primaryMuscles = listOf("biceps"),
                secondaryMuscles = emptyList(),
                instructions = emptyList()
            )
        )

        val matched = WorkoutTextDraft.candidates(
            "Today I did 4 pushups, 6 pullups, and bicep curls for almost 30 minutes",
            library
        )
        val ids = matched.map { it.id }.toSet()
        assertTrue("Expected push-up match", "Pushups" in ids)
        assertTrue("Expected pull-up match", "Pullups" in ids)
        assertTrue("Expected bicep curl match", "Dumbbell_Bicep_Curl" in ids)
    }
}
