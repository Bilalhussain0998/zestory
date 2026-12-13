package com.example.core.model

import androidx.annotation.DrawableRes

enum class CookingSessionStatus(val label: String) {
  PREPARING("Preparing"),
  ACTIVE("Cooking"),
  PAUSED("Paused"),
  COMPLETED("Completed"),
  ABANDONED("Abandoned"),
  CANCELLED("Cancelled"),
}

enum class CookingDifficultyFeedback(val label: String) {
  TOO_EASY("Easier than listed"),
  JUST_RIGHT("Just right"),
  CHALLENGING("More challenging"),
}

enum class ContextHelpTopic(val label: String) {
  EXPLAIN_STEP("Explain Step"),
  SIMPLIFY_INSTRUCTION("Simplify"),
  SHOW_TECHNIQUE("Technique"),
  PREP_INGREDIENT("Prep Guide"),
  EQUIPMENT_ALTERNATIVE("Equipment Alt"),
  COMMON_MISTAKES("Common Mistakes"),
  CORRECTIVE_ACTION("Fix Issue"),
  TRANSLATE_INSTRUCTION("Translate"),
  REPEAT_INSTRUCTION("Repeat"),
}

enum class VoiceCommandIntent(val label: String) {
  NEXT_STEP("Next Step"),
  PREVIOUS_STEP("Previous Step"),
  REPEAT_INSTRUCTION("Repeat Step"),
  START_TIMER("Start Timer"),
  PAUSE_TIMER("Pause Timer"),
  RESUME_TIMER("Resume Timer"),
  QUERY_REMAINING_TIME("Remaining Time"),
  ASK_QUESTION("Ask Cooking Assistant"),
  STOP_VOICE("Stop Voice"),
}

data class VoiceCommandParseResult(
  val rawTranscript: String,
  val intent: VoiceCommandIntent,
  val extractedMinutes: Int? = null,
  val extractedQuestion: String? = null,
  val feedbackSpokenText: String,
)

enum class TimerHistoryEventType(val label: String) {
  STARTED("Started"),
  PAUSED("Paused"),
  RESUMED("Resumed"),
  ADJUSTED("Adjusted"),
  COMPLETED("Completed"),
  CANCELLED("Cancelled"),
}

data class CookingTimer(
  val id: String,
  val sessionId: String = "default_session",
  val label: String,
  val stepNumber: Int? = null,
  val stepTitle: String? = null,
  val remainingSeconds: Int,
  val totalSeconds: Int,
  val isRunning: Boolean,
  val isCompleted: Boolean = false,
  val targetEndEpochMs: Long? = null,
  val createdAtMillis: Long = System.currentTimeMillis(),
  val completedAtMillis: Long? = null,
)

data class TimerHistoryEvent(
  val id: String,
  val timerId: String,
  val timerLabel: String,
  val stepNumber: Int?,
  val eventType: TimerHistoryEventType,
  val detail: String,
  val occurredAtMillis: Long = System.currentTimeMillis(),
)

data class StepTemperatureGuidance(
  val displayText: String,
  val isVerifiedSafetyReference: Boolean,
  val sourceAttribution: String,
)

data class StructuredStepIngredientRef(
  val ingredientId: String,
  val name: String,
  val formattedQuantity: String,
  val preparationAction: String,
  val isOptional: Boolean,
)

data class StructuredCookingStep(
  val stepNumber: Int,
  val title: String,
  val adaptedInstruction: String,
  val rawInstruction: String,
  val requiredIngredients: List<StructuredStepIngredientRef>,
  val preparationActions: List<String>,
  val cookingTechnique: String,
  val requiredEquipment: List<String>,
  val estimatedMinutes: Int?,
  val suggestedTimerSeconds: Int?,
  val temperatureGuidance: StepTemperatureGuidance?,
  @DrawableRes val visualRes: Int?,
  val visualDescription: String,
  val safetyNotes: List<String>,
  val commonMistakesNote: String,
  val tipNote: String?,
  val isCompleted: Boolean = false,
  val personalNote: String = "",
)

data class ContextHelpAdvice(
  val topic: ContextHelpTopic,
  val stepNumber: Int,
  val title: String,
  val content: String,
  val provenanceLabel: String,
  val isVerifiedSafetyGuidance: Boolean = false,
  val safetyDisclaimer: String? = null,
)

data class CookingSafetyItem(
  val id: String,
  val categoryLabel: String,
  val guidance: String,
  val sourceAttribution: String,
  val isVerifiedReference: Boolean,
)

data class CookingSessionState(
  val sessionId: String,
  val recipeId: String,
  val recipeTitle: String,
  val status: CookingSessionStatus = CookingSessionStatus.ACTIVE,
  val currentStepIndex: Int = 0,
  val servings: Int = 2,
  val completedStepNumbers: Set<Int> = emptySet(),
  val checkedIngredientIds: Set<String> = emptySet(),
  val checkedEquipment: Set<String> = emptySet(),
  val checkedPrepTasks: Set<String> = emptySet(),
  val stepNotes: Map<Int, String> = emptyMap(),
  val instructionDetailLevel: InstructionDetailLevel = InstructionDetailLevel.STANDARD,
  val highContrastCooking: Boolean = false,
  val cookingTextScale: Float = 1.0f,
  val reducedMotion: Boolean = false,
  val keepScreenAwake: Boolean = true,
  val workspaceId: String? = null,
  val sessionStartedAtMillis: Long = System.currentTimeMillis(),
  val lastActiveAtMillis: Long = System.currentTimeMillis(),
  val completedAtMillis: Long? = null,
  val actualTotalMinutes: Int? = null,
  val userRating: Int? = null,
  val difficultyFeedback: CookingDifficultyFeedback? = null,
  val postCookNotes: String = "",
  val recordedModifications: String = "",
  val recordedSubstitutions: String = "",
  val completionPhotoUri: String? = null,
)

data class CookingSessionSummaryIntelligence(
  val completedStepsCount: Int,
  val totalStepsCount: Int,
  val incompletePriorSteps: List<Int>,
  val pendingTimersCount: Int,
  val unfinishedPrepItemsCount: Int,
  val uncheckedIngredientsCount: Int,
  val suggestedResumeStepIndex: Int,
  val nextActionSuggestion: String,
)

data class CookingFeedbackRecord(
  val id: String,
  val sessionId: String,
  val recipeId: String,
  val recipeTitle: String,
  val rating: Int,
  val difficultyFeedback: CookingDifficultyFeedback,
  val actualTotalMinutes: Int?,
  val actualServings: Int,
  val cookingNotes: String,
  val modifications: String,
  val substitutions: String,
  val photoUri: String?,
  val savedPersonalImprovementRecipeId: String?,
  val createdAtMillis: Long = System.currentTimeMillis(),
)
