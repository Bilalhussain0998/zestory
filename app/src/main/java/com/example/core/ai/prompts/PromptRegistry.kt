package com.example.core.ai.prompts

import com.example.core.ai.config.AiProviderRegistry

data class PromptTemplateDefinition(
  val promptId: String,
  val version: String,
  val purpose: String,
  val inputSchemaDescription: String,
  val outputSchemaDescription: String,
  val safetyConstraints: List<String>,
  val supportedProviderId: String,
  val changeHistory: List<String>,
)

/**
 * Centralized, version-controlled prompt contract registry.
 * Production system prompts live server-side inside `backend/src/prompts` and are referenced
 * from Android strictly by promptId + version so prompts are never scattered in Compose UI code.
 */
object PromptRegistry {
  val templates: Map<String, PromptTemplateDefinition> = listOf(
    PromptTemplateDefinition(
      promptId = "food_recognition",
      version = "1.0.0",
      purpose = "Identify visible whole, chopped, and prepared food items without inventing unseen ingredients.",
      inputSchemaDescription = "{ frameDigestId, localeCode, imageQualityFlags }",
      outputSchemaDescription = "{ detections: [{ candidateFoodNames[], normalizedIdentity, category, explanation, confirmationRequired }] }",
      safetyConstraints = listOf(
        "Never fabricate confidence numbers when detector confidence is absent.",
        "Never fabricate bounding box coordinates.",
        "Mark ambiguous items as confirmationRequired=true.",
      ),
      supportedProviderId = AiProviderRegistry.PROVIDER_NEMOTRON,
      changeHistory = listOf("1.0.0 — Initial food recognition contract"),
    ),
    PromptTemplateDefinition(
      promptId = "ingredient_normalization",
      version = "1.0.0",
      purpose = "Map raw ingredient text or scan labels to canonical Zestory ingredient keys while keeping distinct items separate.",
      inputSchemaDescription = "{ rawNames[], unitHints[], languageCode }",
      outputSchemaDescription = "{ normalized: [{ canonicalKey, displayName, category, foodForm, isDistinctWarning }] }",
      safetyConstraints = listOf("Never merge allergen-distinct items such as milk vs almond milk or peanut vs walnut."),
      supportedProviderId = AiProviderRegistry.PROVIDER_ERNIE_5_5,
      changeHistory = listOf("1.0.0 — Canonical normalization schema"),
    ),
    PromptTemplateDefinition(
      promptId = "ambiguous_food_resolution",
      version = "1.0.0",
      purpose = "Provide candidate matches and clarifying questions when visual detail is uncertain or occluded.",
      inputSchemaDescription = "{ regionId, visualSummary, lightingCondition }",
      outputSchemaDescription = "{ candidates[], clarifyingPrompt, confirmationRequired: true }",
      safetyConstraints = listOf("Always require user confirmation before adding uncertain items."),
      supportedProviderId = AiProviderRegistry.PROVIDER_NEMOTRON,
      changeHistory = listOf("1.0.0 — Disambiguation flow"),
    ),
    PromptTemplateDefinition(
      promptId = "packaged_food_interpretation",
      version = "1.0.0",
      purpose = "Extract brand/product identity, readable ingredients, and allergen uncertainty from food packaging.",
      inputSchemaDescription = "{ frameDigestId, localeCode, readabilityScore }",
      outputSchemaDescription = "{ productName, brand, extractedIngredients[], unreadableSectionsDetected }",
      safetyConstraints = listOf("Flag unreadable or partially obscured ingredient panels as unsafe for auto-clearance."),
      supportedProviderId = AiProviderRegistry.PROVIDER_NEMOTRON,
      changeHistory = listOf("1.0.0 — Packaged label OCR contract"),
    ),
    PromptTemplateDefinition(
      promptId = "recipe_generation",
      version = "1.0.0",
      purpose = "Generate structured recipes for Quick, Advanced, Creative, Use What I Have, and Specific Dish modes.",
      inputSchemaDescription = "{ mode, availableIngredients[], inventory[], missingTolerance, cuisine, mealType, maxMinutes, difficulty, servings, allergies[], dietary[], equipment[], budget, language }",
      outputSchemaDescription = "{ ValidatedRecipePayload with ingredients[], orderedSteps[], equipment[], nutritionEstimate, provenance }",
      safetyConstraints = listOf(
        "Respect allergy exclusions and strict dietary rules; output still undergoes deterministic client/server SafetyValidationEngine checks.",
        "Clearly separate available vs missing ingredients.",
      ),
      supportedProviderId = AiProviderRegistry.PROVIDER_ERNIE_5_5,
      changeHistory = listOf("1.0.0 — Multi-mode recipe schema"),
    ),
    PromptTemplateDefinition(
      promptId = "recipe_regeneration",
      version = "1.0.0",
      purpose = "Regenerate a recipe with targeted goal adjustments (quicker, healthier, fewer ingredients, fewer missing, cuisine/difficulty/budget).",
      inputSchemaDescription = "{ baseRecipeId, regenerationGoal, contextSnapshot }",
      outputSchemaDescription = "{ ValidatedRecipePayload, changeSummary }",
      safetyConstraints = listOf("Maintain all active allergy and strict dietary constraints across regenerations."),
      supportedProviderId = AiProviderRegistry.PROVIDER_ERNIE_5_5,
      changeHistory = listOf("1.0.0 — Targeted regeneration directives"),
    ),
    PromptTemplateDefinition(
      promptId = "recipe_editing",
      version = "1.0.0",
      purpose = "Perform selective recipe editing while preserving unaffected ingredients and steps.",
      inputSchemaDescription = "{ originalRecipeSnapshot, editOperation, targetIngredientOrField }",
      outputSchemaDescription = "{ editedRecipe, modifiedFieldKeys[], editSummary }",
      safetyConstraints = listOf("Selective edits only; do not rewrite unrelated recipe sections."),
      supportedProviderId = AiProviderRegistry.PROVIDER_ERNIE_5_5,
      changeHistory = listOf("1.0.0 — Selective diff editing"),
    ),
    PromptTemplateDefinition(
      promptId = "ingredient_substitution",
      version = "1.0.0",
      purpose = "Recommend safe, practical ingredient substitutes with ratio conversion and sensory impact.",
      inputSchemaDescription = "{ originalIngredient, quantity, unit, recipeContext, userInventory[], allergies[], dietary[], cookingMethod }",
      outputSchemaDescription = "{ alternatives[{ name, replacementQuantity, replacementUnit, tasteImpact, textureImpact, methodImpact, limitations, isSafetyCleared }] }",
      safetyConstraints = listOf("Never suggest an ingredient matching user allergies or violating strict diets."),
      supportedProviderId = AiProviderRegistry.PROVIDER_ERNIE_5_5,
      changeHistory = listOf("1.0.0 — Contextual substitution schema"),
    ),
    PromptTemplateDefinition(
      promptId = "recipe_translation",
      version = "1.0.0",
      purpose = "Translate recipe text into target language while preserving canonical ingredient identities, quantities, units, temps, and food safety.",
      inputSchemaDescription = "{ recipeSnapshot, targetLanguageCode, preserveUnitSystem }",
      outputSchemaDescription = "{ translatedTitle, description, translatedIngredients[], translatedSteps[], preservedTermsMap }",
      safetyConstraints = listOf("Never alter numeric quantities, unit values, or safe cooking temperatures."),
      supportedProviderId = AiProviderRegistry.PROVIDER_ERNIE_5_5,
      changeHistory = listOf("1.0.0 — Identity-preserving translation"),
    ),
    PromptTemplateDefinition(
      promptId = "nutrition_estimation",
      version = "1.0.0",
      purpose = "Estimate calories and macronutrients per serving and whole recipe with explicit uncertainty notes.",
      inputSchemaDescription = "{ ingredients[{ name, quantity, unit }], servings }",
      outputSchemaDescription = "{ perServing, wholeRecipe, missingQuantityIngredients[], estimationMethod, disclaimer }",
      safetyConstraints = listOf("Always mark outputs as estimates; never claim lab-verified nutrition precision."),
      supportedProviderId = AiProviderRegistry.PROVIDER_ERNIE_5_5,
      changeHistory = listOf("1.0.0 — Estimate-labeled nutrition schema"),
    ),
    PromptTemplateDefinition(
      promptId = "cooking_assistant",
      version = "1.0.0",
      purpose = "Answer practical in-step cooking questions aware of recipe step, timers, servings, and equipment.",
      inputSchemaDescription = "{ question, recipeTitle, currentStep, activeTimers[], availableEquipment[], dietaryRestrictions[] }",
      outputSchemaDescription = "{ answerText, conservativeSafetyNotes[], suggestedTimerSeconds }",
      safetyConstraints = listOf("Use conservative food safety guidance; never invent doneness temperatures or guarantee microbial safety."),
      supportedProviderId = AiProviderRegistry.PROVIDER_ERNIE_5_5,
      changeHistory = listOf("1.0.0 — Step-aware cooking companion"),
    ),
    PromptTemplateDefinition(
      promptId = "natural_language_search",
      version = "1.0.0",
      purpose = "Interpret natural-language, multilingual, and typo-laden recipe queries into structured filters and ranked intent.",
      inputSchemaDescription = "{ query, userPreferences, localeCode }",
      outputSchemaDescription = "{ intentSummary, extractedIngredients[], suggestedMaxMinutes, dietaryHints[], explanation }",
      safetyConstraints = listOf("Local deterministic database search remains active as fallback when offline or unconfigured."),
      supportedProviderId = AiProviderRegistry.PROVIDER_ERNIE_5_5,
      changeHistory = listOf("1.0.0 — Semantic query parser"),
    ),
    PromptTemplateDefinition(
      promptId = "kitchen_command_planning",
      version = "1.0.0",
      purpose = "Classify user kitchen commands into structured action plans gated by preview and confirmation.",
      inputSchemaDescription = "{ commandText, activeRecipeId, selectedIngredients[], inventorySummary[], shoppingLists[] }",
      outputSchemaDescription = "{ intentType, humanSummary, proposedActions[], requiresConfirmation }",
      safetyConstraints = listOf("All inventory or shopping-list mutations require user confirmation before execution."),
      supportedProviderId = AiProviderRegistry.PROVIDER_ERNIE_5_5,
      changeHistory = listOf("1.0.0 — Confirmation-gated command planner"),
    ),
    PromptTemplateDefinition(
      promptId = "freshness_observation",
      version = "1.0.0",
      purpose = "Provide cautious visual freshness cues only when lighting and focus allow.",
      inputSchemaDescription = "{ frameDigestId, ingredientName, lightingScore }",
      outputSchemaDescription = "{ observationTier, visualExplanation, lightingUncertain, requiresUserCheck }",
      safetyConstraints = listOf("Never claim expiry dates, absence of pathogens, or smell/storage history from an image."),
      supportedProviderId = AiProviderRegistry.PROVIDER_NEMOTRON,
      changeHistory = listOf("1.0.0 — Conservative visual freshness contract"),
    ),
    PromptTemplateDefinition(
      promptId = "recipe_visual_guidance",
      version = "1.0.0",
      purpose = "Generate visual plating/step image prompts for dedicated imaging providers separate from ERNIE 5.5 text generation.",
      inputSchemaDescription = "{ recipeTitle, stepNumber, stepTitle, stylePreset }",
      outputSchemaDescription = "{ promptText, aspectRatio, fallbackDrawableHint }",
      safetyConstraints = listOf("Always fall back to bundled photography when visual generation is unavailable."),
      supportedProviderId = AiProviderRegistry.PROVIDER_VISUAL_IMAGING,
      changeHistory = listOf("1.0.0 — Separated visual generation contract"),
    ),
  ).associateBy { it.promptId }

  fun get(promptId: String): PromptTemplateDefinition? = templates[promptId]

  fun all(): List<PromptTemplateDefinition> = templates.values.toList()
}
