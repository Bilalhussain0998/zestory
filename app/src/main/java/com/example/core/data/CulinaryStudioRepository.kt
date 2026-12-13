package com.example.core.data

import com.example.core.ai.engine.VisualAssetManager
import com.example.core.ai.validation.RecipeVersionEntry
import com.example.core.database.CreatedRecipeEntity
import com.example.core.database.CulinaryStudioDao
import com.example.core.database.RecipeDraftEntity
import com.example.core.database.RecipeGenerationHistoryEntity
import com.example.core.database.RecipeJsonCodec
import com.example.core.database.RecipeVersionEntity
import com.example.core.database.RecipeVisualAssetEntity
import com.example.core.model.GenerationAttemptStatus
import com.example.core.model.Recipe
import com.example.core.model.RecipeGenerationHistoryItem
import com.example.core.model.RecipeProvenanceType
import com.example.core.model.RecipeVersionDiff
import com.example.core.model.RecipeVisualAsset
import com.example.core.model.RecipeVisualAssetType
import com.example.core.model.StudioDraftSnapshot
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class CulinaryStudioRepository(
  private val dao: CulinaryStudioDao,
  private val recipeRepository: RecipeRepository,
) {
  val persistedRecipes: Flow<List<Recipe>> = dao.observeCreatedRecipes().map { entities ->
    entities.mapNotNull { RecipeJsonCodec.decodeRecipe(it.recipeJson) }
  }

  val generationHistory: Flow<List<RecipeGenerationHistoryItem>> = dao.observeGenerationHistory().map { list ->
    list.map { e ->
      RecipeGenerationHistoryItem(
        id = e.id,
        modeLabel = e.modeLabel,
        promptSummary = e.promptSummary,
        status = runCatching { GenerationAttemptStatus.valueOf(e.status) }.getOrDefault(GenerationAttemptStatus.FAILED),
        resultRecipeId = e.resultRecipeId,
        resultRecipeTitle = e.resultRecipeTitle,
        errorMessage = e.errorMessage,
        partialRecoveryHint = e.partialRecoveryHint,
        canRetry = e.status == GenerationAttemptStatus.FAILED.name || e.status == GenerationAttemptStatus.CANCELLED.name,
        createdAtMillis = e.createdAtMillis,
      )
    }
  }

  suspend fun hydratePersistedRecipesIntoCatalog() {
    val all = dao.getCreatedRecipesOnce().mapNotNull { RecipeJsonCodec.decodeRecipe(it.recipeJson) }
    recipeRepository.loadPersistedCreatedRecipes(all)
  }

  suspend fun saveCreatedOrUpdatedRecipe(
    recipe: Recipe,
    saveToBookmarkedSavedList: Boolean = true,
    changeSummary: String = "Saved from Studio",
    modifiedFields: List<String> = listOf("initial"),
  ): Recipe {
    val now = System.currentTimeMillis()
    val enriched = recipe.copy(lastModifiedAtMillis = now)
    dao.upsertCreatedRecipe(
      CreatedRecipeEntity(
        id = enriched.id,
        title = enriched.title,
        recipeJson = RecipeJsonCodec.encodeRecipe(enriched),
        provenanceType = enriched.provenanceType.name,
        originalRecipeId = enriched.originalRecipeId,
        sourceAttribution = enriched.sourceAttribution,
        isSaved = saveToBookmarkedSavedList,
        createdAtMillis = enriched.createdAtMillis,
        updatedAtMillis = now,
      ),
    )
    recipeRepository.registerGeneratedOrEditedRecipe(enriched)
    if (saveToBookmarkedSavedList) {
      recipeRepository.ensureSaved(enriched.id)
    }
    recordVersionSnapshot(enriched, changeSummary, modifiedFields)
    return enriched
  }

  suspend fun saveAsNewRecipeCopy(
    baseRecipe: Recipe,
    provenanceType: RecipeProvenanceType = RecipeProvenanceType.EDITED_EXISTING,
    changeSummary: String = "Saved as new recipe copy",
  ): Recipe {
    val now = System.currentTimeMillis()
    val copy = baseRecipe.copy(
      id = "studio_${now}_${(100..999).random()}",
      originalRecipeId = baseRecipe.originalRecipeId ?: baseRecipe.id,
      provenanceType = provenanceType,
      sourceAttribution = when (provenanceType) {
        RecipeProvenanceType.AI_GENERATED -> baseRecipe.sourceAttribution
        RecipeProvenanceType.USER_CREATED -> "User Created in Zestory Studio"
        RecipeProvenanceType.EDITED_EXISTING -> "Edited from ${baseRecipe.title}"
        else -> baseRecipe.sourceAttribution
      },
      isDevelopmentSample = false,
      createdAtMillis = now,
      lastModifiedAtMillis = now,
    )
    return saveCreatedOrUpdatedRecipe(
      recipe = copy,
      saveToBookmarkedSavedList = true,
      changeSummary = changeSummary,
      modifiedFields = listOf("copied_from_${baseRecipe.id}"),
    )
  }

  suspend fun duplicateRecipe(sourceRecipe: Recipe): Recipe =
    saveAsNewRecipeCopy(
      baseRecipe = sourceRecipe.copy(title = "${sourceRecipe.title} (Copy)"),
      provenanceType = RecipeProvenanceType.EDITED_EXISTING,
      changeSummary = "Duplicated from ${sourceRecipe.title}",
    )

  fun observeVersionsForRecipe(recipeId: String): Flow<List<RecipeVersionEntry>> =
    dao.observeVersionsForRecipe(recipeId).map { list ->
      list.mapNotNull { ent ->
        val r = RecipeJsonCodec.decodeRecipe(ent.recipeJson) ?: return@mapNotNull null
        RecipeVersionEntry(
          versionNumber = ent.versionNumber,
          recipe = r,
          changeSummary = ent.changeSummary,
          modifiedFields = ent.modifiedFieldsJoined.split(",").filter { it.isNotBlank() },
          timestampMs = ent.createdAtMillis,
        )
      }
    }

  suspend fun getVersionsOnce(recipeId: String): List<RecipeVersionEntry> =
    dao.getVersionsForRecipeOnce(recipeId).mapNotNull { ent ->
      val r = RecipeJsonCodec.decodeRecipe(ent.recipeJson) ?: return@mapNotNull null
      RecipeVersionEntry(
        versionNumber = ent.versionNumber,
        recipe = r,
        changeSummary = ent.changeSummary,
        modifiedFields = ent.modifiedFieldsJoined.split(",").filter { it.isNotBlank() },
        timestampMs = ent.createdAtMillis,
      )
    }

  suspend fun recordVersionSnapshot(
    recipe: Recipe,
    changeSummary: String,
    modifiedFields: List<String>,
  ): RecipeVersionEntry {
    val existing = dao.getVersionsForRecipeOnce(recipe.id)
    val nextVer = (existing.maxOfOrNull { it.versionNumber } ?: 0) + 1
    val now = System.currentTimeMillis()
    dao.insertVersion(
      RecipeVersionEntity(
        id = "${recipe.id}_v$nextVer",
        recipeId = recipe.id,
        versionNumber = nextVer,
        recipeJson = RecipeJsonCodec.encodeRecipe(recipe),
        changeSummary = changeSummary,
        modifiedFieldsJoined = modifiedFields.joinToString(","),
        createdAtMillis = now,
      ),
    )
    return RecipeVersionEntry(
      versionNumber = nextVer,
      recipe = recipe,
      changeSummary = changeSummary,
      modifiedFields = modifiedFields,
      timestampMs = now,
    )
  }

  fun computeVersionDiff(older: RecipeVersionEntry, newer: RecipeVersionEntry): RecipeVersionDiff {
    val lines = mutableListOf<String>()
    val changed = mutableListOf<String>()
    val a = older.recipe
    val b = newer.recipe
    if (a.title != b.title) {
      changed.add("title")
      lines.add("Title: \"${a.title}\" -> \"${b.title}\"")
    }
    if (a.cuisine != b.cuisine) {
      changed.add("cuisine")
      lines.add("Cuisine: ${a.cuisine} -> ${b.cuisine}")
    }
    if (a.defaultServings != b.defaultServings) {
      changed.add("servings")
      lines.add("Servings: ${a.defaultServings} -> ${b.defaultServings}")
    }
    if (a.totalMinutes != b.totalMinutes) {
      changed.add("time")
      lines.add("Total Time: ${a.totalMinutes}m -> ${b.totalMinutes}m")
    }
    if (a.ingredients.size != b.ingredients.size || a.ingredients.map { it.name } != b.ingredients.map { it.name }) {
      changed.add("ingredients")
      val added = b.ingredients.map { it.name } - a.ingredients.map { it.name }.toSet()
      val removed = a.ingredients.map { it.name } - b.ingredients.map { it.name }.toSet()
      if (added.isNotEmpty()) lines.add("Added ingredients: ${added.joinToString()}")
      if (removed.isNotEmpty()) lines.add("Removed ingredients: ${removed.joinToString()}")
      if (added.isEmpty() && removed.isEmpty()) lines.add("Ingredient quantities or prep notes updated.")
    }
    if (a.steps.size != b.steps.size || a.steps.map { it.instruction } != b.steps.map { it.instruction }) {
      changed.add("steps")
      lines.add("Cooking steps updated (${a.steps.size} -> ${b.steps.size} steps).")
    }
    if (lines.isEmpty()) lines.add("Metadata or guidance refreshed.")
    return RecipeVersionDiff(
      fromVersion = older.versionNumber,
      toVersion = newer.versionNumber,
      changedFields = changed.distinct(),
      diffLines = lines,
    )
  }

  suspend fun saveStudioDraft(draft: StudioDraftSnapshot, workingRecipe: Recipe? = null) {
    dao.upsertDraft(
      RecipeDraftEntity(
        draftId = draft.draftId,
        sourceRecipeId = draft.sourceRecipeId,
        modeName = draft.modeName,
        selectedIngredientsJson = RecipeJsonCodec.encodeStringList(draft.selectedIngredients),
        manualIngredientInput = draft.manualIngredientInput,
        promptIdea = draft.promptIdea,
        preferencesJson = RecipeJsonCodec.encodeDraftPreferences(draft),
        workingRecipeJson = workingRecipe?.let { RecipeJsonCodec.encodeRecipe(it) },
        updatedAtMillis = System.currentTimeMillis(),
      ),
    )
  }

  suspend fun loadStudioDraft(draftId: String = "studio_active_draft"): Pair<StudioDraftSnapshot, Recipe?>? {
    val entity = dao.getDraft(draftId) ?: return null
    val snapshot = RecipeJsonCodec.decodeDraft(entity)
    val working = entity.workingRecipeJson?.let { RecipeJsonCodec.decodeRecipe(it) }
    return snapshot to working
  }

  suspend fun clearStudioDraft(draftId: String = "studio_active_draft") {
    dao.deleteDraft(draftId)
  }

  suspend fun recordGenerationAttempt(
    attemptId: String,
    modeLabel: String,
    promptSummary: String,
    status: GenerationAttemptStatus,
    resultRecipe: Recipe? = null,
    errorMessage: String? = null,
    partialRecoveryHint: String? = null,
  ) {
    dao.upsertGenerationHistory(
      RecipeGenerationHistoryEntity(
        id = attemptId,
        modeLabel = modeLabel,
        promptSummary = promptSummary,
        status = status.name,
        resultRecipeId = resultRecipe?.id,
        resultRecipeTitle = resultRecipe?.title,
        errorMessage = errorMessage,
        partialRecoveryHint = partialRecoveryHint,
        createdAtMillis = System.currentTimeMillis(),
      ),
    )
  }

  suspend fun getCachedOrBuildVisualVariants(
    recipe: Recipe,
    isAiVisualAvailable: Boolean,
    forceRegenerate: Boolean = false,
  ): List<RecipeVisualAsset> {
    if (!forceRegenerate) {
      val cached = dao.getVisualAssetsForRecipeOnce(recipe.id)
      if (cached.isNotEmpty()) {
        return cached.map { e ->
          RecipeVisualAsset(
            id = e.id,
            recipeId = e.recipeId,
            stepNumber = e.stepNumber,
            assetType = runCatching { RecipeVisualAssetType.valueOf(e.assetType) }.getOrDefault(RecipeVisualAssetType.HERO),
            promptUsed = e.promptUsed,
            fallbackDrawableRes = e.fallbackDrawableRes,
            variantIndex = e.variantIndex,
            isAiGeneratedConcept = e.isAiGeneratedConcept,
            isVerifiedRealPhoto = e.isVerifiedRealPhoto,
            threeDAssetRef = e.threeDAssetRef,
            isConsistentWithRecipe = e.isConsistentWithRecipe,
            validationNotes = e.validationNotesJoined.split("|").filter { it.isNotBlank() },
            createdAtMillis = e.createdAtMillis,
          )
        }
      }
    }
    val built = VisualAssetManager.buildVisualVariantsForRecipe(recipe, isAiVisualAvailable)
    dao.clearVisualAssetsForRecipe(recipe.id)
    dao.upsertVisualAssets(
      built.map { v ->
        RecipeVisualAssetEntity(
          id = v.id,
          recipeId = v.recipeId,
          stepNumber = v.stepNumber,
          assetType = v.assetType.name,
          promptUsed = v.promptUsed,
          fallbackDrawableRes = v.fallbackDrawableRes,
          variantIndex = v.variantIndex,
          isAiGeneratedConcept = v.isAiGeneratedConcept,
          isVerifiedRealPhoto = v.isVerifiedRealPhoto,
          threeDAssetRef = v.threeDAssetRef,
          isConsistentWithRecipe = v.isConsistentWithRecipe,
          validationNotesJoined = v.validationNotes.joinToString("|"),
          createdAtMillis = v.createdAtMillis,
        )
      },
    )
    return built
  }
}
