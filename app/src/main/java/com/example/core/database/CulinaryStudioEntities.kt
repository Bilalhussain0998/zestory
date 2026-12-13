package com.example.core.database

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import com.example.R
import com.example.core.model.DietaryTag
import com.example.core.model.IngredientCategory
import com.example.core.model.MealType
import com.example.core.model.NutritionEstimate
import com.example.core.model.Recipe
import com.example.core.model.RecipeDifficulty
import com.example.core.model.RecipeIngredient
import com.example.core.model.RecipeProvenanceType
import com.example.core.model.RecipeStep
import com.example.core.model.StudioDraftSnapshot
import com.squareup.moshi.Moshi
import com.squareup.moshi.Types
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "created_recipes")
data class CreatedRecipeEntity(
  @PrimaryKey val id: String,
  val title: String,
  val recipeJson: String,
  val provenanceType: String,
  val originalRecipeId: String? = null,
  val sourceAttribution: String = "",
  val isSaved: Boolean = true,
  val createdAtMillis: Long = System.currentTimeMillis(),
  val updatedAtMillis: Long = System.currentTimeMillis(),
)

@Entity(tableName = "recipe_drafts")
data class RecipeDraftEntity(
  @PrimaryKey val draftId: String,
  val sourceRecipeId: String? = null,
  val modeName: String = "USE_WHAT_I_HAVE",
  val selectedIngredientsJson: String = "[]",
  val manualIngredientInput: String = "",
  val promptIdea: String = "",
  val preferencesJson: String = "{}",
  val workingRecipeJson: String? = null,
  val updatedAtMillis: Long = System.currentTimeMillis(),
)

@Entity(
  tableName = "recipe_versions",
  indices = [Index(name = "index_recipe_versions_recipe_ver", value = ["recipeId", "versionNumber"])],
)
data class RecipeVersionEntity(
  @PrimaryKey val id: String,
  val recipeId: String,
  val versionNumber: Int,
  val recipeJson: String,
  val changeSummary: String,
  val modifiedFieldsJoined: String,
  val createdAtMillis: Long = System.currentTimeMillis(),
)

@Entity(tableName = "recipe_generation_history")
data class RecipeGenerationHistoryEntity(
  @PrimaryKey val id: String,
  val modeLabel: String,
  val promptSummary: String,
  val status: String, // PENDING, SUCCEEDED, FAILED, CANCELLED
  val resultRecipeId: String? = null,
  val resultRecipeTitle: String? = null,
  val errorMessage: String? = null,
  val partialRecoveryHint: String? = null,
  val createdAtMillis: Long = System.currentTimeMillis(),
)

@Entity(
  tableName = "recipe_visual_assets",
  indices = [Index(name = "index_recipe_visual_assets_recipe_var", value = ["recipeId", "variantIndex"])],
)
data class RecipeVisualAssetEntity(
  @PrimaryKey val id: String,
  val recipeId: String,
  val stepNumber: Int? = null,
  val assetType: String,
  val promptUsed: String,
  val fallbackDrawableRes: Int,
  val variantIndex: Int = 1,
  val isAiGeneratedConcept: Boolean = false,
  val isVerifiedRealPhoto: Boolean = true,
  val threeDAssetRef: String? = null,
  val isConsistentWithRecipe: Boolean = true,
  val validationNotesJoined: String = "",
  val createdAtMillis: Long = System.currentTimeMillis(),
)

@Dao
interface CulinaryStudioDao {
  @Query("SELECT * FROM created_recipes ORDER BY updatedAtMillis DESC")
  fun observeCreatedRecipes(): Flow<List<CreatedRecipeEntity>>

  @Query("SELECT * FROM created_recipes ORDER BY updatedAtMillis DESC")
  suspend fun getCreatedRecipesOnce(): List<CreatedRecipeEntity>

  @Query("SELECT * FROM created_recipes WHERE id = :id LIMIT 1")
  suspend fun getCreatedRecipeById(id: String): CreatedRecipeEntity?

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsertCreatedRecipe(entity: CreatedRecipeEntity)

  @Query("DELETE FROM created_recipes WHERE id = :id")
  suspend fun deleteCreatedRecipe(id: String)

  @Query("SELECT * FROM recipe_drafts WHERE draftId = :draftId LIMIT 1")
  suspend fun getDraft(draftId: String): RecipeDraftEntity?

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsertDraft(draft: RecipeDraftEntity)

  @Query("DELETE FROM recipe_drafts WHERE draftId = :draftId")
  suspend fun deleteDraft(draftId: String)

  @Query("SELECT * FROM recipe_versions WHERE recipeId = :recipeId ORDER BY versionNumber DESC")
  fun observeVersionsForRecipe(recipeId: String): Flow<List<RecipeVersionEntity>>

  @Query("SELECT * FROM recipe_versions WHERE recipeId = :recipeId ORDER BY versionNumber DESC")
  suspend fun getVersionsForRecipeOnce(recipeId: String): List<RecipeVersionEntity>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insertVersion(entity: RecipeVersionEntity)

  @Query("SELECT * FROM recipe_generation_history ORDER BY createdAtMillis DESC LIMIT 40")
  fun observeGenerationHistory(): Flow<List<RecipeGenerationHistoryEntity>>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsertGenerationHistory(entry: RecipeGenerationHistoryEntity)

  @Query("SELECT * FROM recipe_visual_assets WHERE recipeId = :recipeId ORDER BY variantIndex ASC")
  suspend fun getVisualAssetsForRecipeOnce(recipeId: String): List<RecipeVisualAssetEntity>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsertVisualAssets(assets: List<RecipeVisualAssetEntity>)

  @Query("DELETE FROM recipe_visual_assets WHERE recipeId = :recipeId")
  suspend fun clearVisualAssetsForRecipe(recipeId: String)
}

/**
 * Deterministic Moshi serializer for persisted Recipe and Draft snapshots.
 * Avoids reflection pitfalls across Android ProGuard/R8 builds.
 */
object RecipeJsonCodec {
  private val moshi = Moshi.Builder().build()
  private val mapAdapter = moshi.adapter<Map<String, Any?>>(
    Types.newParameterizedType(Map::class.java, String::class.java, Any::class.java),
  )
  private val stringListAdapter = moshi.adapter<List<String>>(
    Types.newParameterizedType(List::class.java, String::class.java),
  )

  fun encodeRecipe(recipe: Recipe): String {
    val root = mapOf(
      "id" to recipe.id,
      "title" to recipe.title,
      "subtitle" to recipe.subtitle,
      "cuisine" to recipe.cuisine,
      "mealType" to recipe.mealType.name,
      "cookMinutes" to recipe.cookMinutes,
      "prepMinutes" to recipe.prepMinutes,
      "defaultServings" to recipe.defaultServings,
      "difficulty" to recipe.difficulty.name,
      "dietaryTags" to recipe.dietaryTags.map { it.name },
      "imageRes" to recipe.imageRes,
      "equipment" to recipe.equipment,
      "isAiGenerated" to recipe.isAiGenerated,
      "isDevelopmentSample" to recipe.isDevelopmentSample,
      "nutritionIsEstimate" to recipe.nutritionIsEstimate,
      "sourceAttribution" to recipe.sourceAttribution,
      "createdAtMillis" to recipe.createdAtMillis,
      "provenanceType" to recipe.provenanceType.name,
      "originalRecipeId" to recipe.originalRecipeId,
      "lastModifiedAtMillis" to recipe.lastModifiedAtMillis,
      "servingSuggestions" to recipe.servingSuggestions,
      "storageGuidance" to recipe.storageGuidance,
      "substitutionSuggestions" to recipe.substitutionSuggestions,
      "cookingTechniques" to recipe.cookingTechniques,
      "threeDModelAssetRef" to recipe.threeDModelAssetRef,
      "isNutritionVerified" to recipe.isNutritionVerified,
      "nutritionEstimate" to recipe.nutritionEstimate?.let { n ->
        mapOf(
          "caloriesPerServing" to n.caloriesPerServing,
          "proteinGrams" to n.proteinGrams,
          "carbsGrams" to n.carbsGrams,
          "fatGrams" to n.fatGrams,
          "isEstimate" to n.isEstimate,
        )
      },
      "ingredients" to recipe.ingredients.map { ing ->
        mapOf(
          "id" to ing.id,
          "name" to ing.name,
          "normalizedKey" to ing.normalizedKey,
          "baseQuantity" to ing.baseQuantity,
          "unit" to ing.unit,
          "category" to ing.category.name,
          "preparationNote" to ing.preparationNote,
          "allergenTags" to ing.allergenTags,
          "isOptional" to ing.isOptional,
          "preparationState" to ing.preparationState,
          "ingredientGroup" to ing.ingredientGroup,
        )
      },
      "steps" to recipe.steps.map { st ->
        mapOf(
          "stepNumber" to st.stepNumber,
          "title" to st.title,
          "instruction" to st.instruction,
          "suggestedTimerSeconds" to st.suggestedTimerSeconds,
          "estimatedMinutes" to st.estimatedMinutes,
          "techniqueNote" to st.techniqueNote,
          "imageRes" to st.imageRes,
        )
      },
    )
    return mapAdapter.toJson(root)
  }

  fun decodeRecipe(json: String): Recipe? {
    val m = runCatching { mapAdapter.fromJson(json) }.getOrNull() ?: return null
    val id = (m["id"] as? String)?.takeIf { it.isNotBlank() } ?: return null
    val title = (m["title"] as? String)?.takeIf { it.isNotBlank() } ?: return null
    val rawIngs = (m["ingredients"] as? List<*>) ?: emptyList<Any>()
    val ings = rawIngs.mapIndexedNotNull { idx, item ->
      val im = item as? Map<*, *> ?: return@mapIndexedNotNull null
      val name = (im["name"] as? String) ?: return@mapIndexedNotNull null
      RecipeIngredient(
        id = (im["id"] as? String) ?: "ing_$idx",
        name = name,
        normalizedKey = (im["normalizedKey"] as? String) ?: name.lowercase(),
        baseQuantity = (im["baseQuantity"] as? Number)?.toDouble(),
        unit = (im["unit"] as? String).orEmpty(),
        category = (im["category"] as? String)?.let { runCatching { IngredientCategory.valueOf(it) }.getOrNull() }
          ?: IngredientCategory.OTHER,
        preparationNote = (im["preparationNote"] as? String).orEmpty(),
        allergenTags = (im["allergenTags"] as? List<*>)?.mapNotNull { it as? String }.orEmpty(),
        isOptional = (im["isOptional"] as? Boolean) ?: false,
        preparationState = (im["preparationState"] as? String) ?: (im["preparationNote"] as? String).orEmpty(),
        ingredientGroup = (im["ingredientGroup"] as? String) ?: "Main",
      )
    }
    val rawSteps = (m["steps"] as? List<*>) ?: emptyList<Any>()
    val steps = rawSteps.mapIndexedNotNull { idx, item ->
      val sm = item as? Map<*, *> ?: return@mapIndexedNotNull null
      RecipeStep(
        stepNumber = (sm["stepNumber"] as? Number)?.toInt() ?: (idx + 1),
        title = (sm["title"] as? String) ?: "Step ${idx + 1}",
        instruction = (sm["instruction"] as? String) ?: return@mapIndexedNotNull null,
        suggestedTimerSeconds = (sm["suggestedTimerSeconds"] as? Number)?.toInt(),
        estimatedMinutes = (sm["estimatedMinutes"] as? Number)?.toInt(),
        techniqueNote = sm["techniqueNote"] as? String,
        imageRes = (sm["imageRes"] as? Number)?.toInt(),
      )
    }
    val nutMap = m["nutritionEstimate"] as? Map<*, *>
    val nut = nutMap?.let {
      NutritionEstimate(
        caloriesPerServing = (it["caloriesPerServing"] as? Number)?.toInt() ?: 0,
        proteinGrams = (it["proteinGrams"] as? Number)?.toInt() ?: 0,
        carbsGrams = (it["carbsGrams"] as? Number)?.toInt() ?: 0,
        fatGrams = (it["fatGrams"] as? Number)?.toInt() ?: 0,
        isEstimate = (it["isEstimate"] as? Boolean) ?: true,
      )
    }
    return Recipe(
      id = id,
      title = title,
      subtitle = (m["subtitle"] as? String).orEmpty(),
      cuisine = (m["cuisine"] as? String) ?: "Mediterranean",
      mealType = (m["mealType"] as? String)?.let { runCatching { MealType.valueOf(it) }.getOrNull() } ?: MealType.DINNER,
      cookMinutes = (m["cookMinutes"] as? Number)?.toInt() ?: 15,
      prepMinutes = (m["prepMinutes"] as? Number)?.toInt() ?: 10,
      defaultServings = (m["defaultServings"] as? Number)?.toInt() ?: 2,
      difficulty = (m["difficulty"] as? String)?.let { runCatching { RecipeDifficulty.valueOf(it) }.getOrNull() }
        ?: RecipeDifficulty.EASY,
      dietaryTags = (m["dietaryTags"] as? List<*>)?.mapNotNull { tagName ->
        (tagName as? String)?.let { runCatching { DietaryTag.valueOf(it) }.getOrNull() }
      }.orEmpty(),
      imageRes = (m["imageRes"] as? Number)?.toInt()?.takeIf { it != 0 } ?: R.drawable.img_dish_harvest_bowl,
      ingredients = ings,
      steps = steps,
      equipment = (m["equipment"] as? List<*>)?.mapNotNull { it as? String }.orEmpty(),
      nutritionEstimate = nut,
      estimatedCaloriesPerServing = nut?.caloriesPerServing,
      isAiGenerated = (m["isAiGenerated"] as? Boolean) ?: false,
      isDevelopmentSample = (m["isDevelopmentSample"] as? Boolean) ?: false,
      nutritionIsEstimate = (m["nutritionIsEstimate"] as? Boolean) ?: true,
      sourceAttribution = (m["sourceAttribution"] as? String) ?: "Zestory Studio",
      createdAtMillis = (m["createdAtMillis"] as? Number)?.toLong() ?: System.currentTimeMillis(),
      provenanceType = (m["provenanceType"] as? String)?.let { runCatching { RecipeProvenanceType.valueOf(it) }.getOrNull() }
        ?: RecipeProvenanceType.USER_CREATED,
      originalRecipeId = m["originalRecipeId"] as? String,
      lastModifiedAtMillis = (m["lastModifiedAtMillis"] as? Number)?.toLong() ?: System.currentTimeMillis(),
      servingSuggestions = (m["servingSuggestions"] as? List<*>)?.mapNotNull { it as? String }.orEmpty(),
      storageGuidance = m["storageGuidance"] as? String,
      substitutionSuggestions = (m["substitutionSuggestions"] as? List<*>)?.mapNotNull { it as? String }.orEmpty(),
      cookingTechniques = (m["cookingTechniques"] as? List<*>)?.mapNotNull { it as? String }.orEmpty(),
      threeDModelAssetRef = m["threeDModelAssetRef"] as? String,
      isNutritionVerified = (m["isNutritionVerified"] as? Boolean) ?: false,
    )
  }

  fun encodeStringList(items: List<String>): String = stringListAdapter.toJson(items)
  fun decodeStringList(json: String): List<String> = runCatching { stringListAdapter.fromJson(json) }.getOrNull().orEmpty()

  fun encodeDraftPreferences(draft: StudioDraftSnapshot): String = mapAdapter.toJson(
    mapOf(
      "cuisine" to draft.cuisine,
      "mealTypeName" to draft.mealTypeName,
      "maxMinutes" to draft.maxMinutes,
      "difficultyName" to draft.difficultyName,
      "selectedEquipment" to draft.selectedEquipment,
      "dietaryTags" to draft.dietaryTags,
      "servingCount" to draft.servingCount,
      "budgetLimitAmount" to draft.budgetLimitAmount,
      "instructionDetailName" to draft.instructionDetailName,
    ),
  )

  fun decodeDraft(entity: RecipeDraftEntity): StudioDraftSnapshot {
    val pm = runCatching { mapAdapter.fromJson(entity.preferencesJson) }.getOrNull().orEmpty()
    return StudioDraftSnapshot(
      draftId = entity.draftId,
      sourceRecipeId = entity.sourceRecipeId,
      modeName = entity.modeName,
      selectedIngredients = decodeStringList(entity.selectedIngredientsJson),
      manualIngredientInput = entity.manualIngredientInput,
      promptIdea = entity.promptIdea,
      cuisine = pm["cuisine"] as? String,
      mealTypeName = pm["mealTypeName"] as? String,
      maxMinutes = (pm["maxMinutes"] as? Number)?.toInt(),
      difficultyName = pm["difficultyName"] as? String,
      selectedEquipment = (pm["selectedEquipment"] as? List<*>)?.mapNotNull { it as? String }.orEmpty(),
      dietaryTags = (pm["dietaryTags"] as? List<*>)?.mapNotNull { it as? String }.orEmpty(),
      servingCount = (pm["servingCount"] as? Number)?.toInt() ?: 2,
      budgetLimitAmount = (pm["budgetLimitAmount"] as? String).orEmpty(),
      instructionDetailName = (pm["instructionDetailName"] as? String) ?: "STANDARD",
      updatedAtMillis = entity.updatedAtMillis,
    )
  }
}
