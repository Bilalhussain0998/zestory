package com.example.core.safety

import com.example.core.ai.engine.IngredientIntelligenceEngine
import com.example.core.ai.engine.SafetyValidationEngine
import com.example.core.ai.engine.SafetyVerdict
import com.example.core.model.AllergyOption
import com.example.core.model.AssessedFreshnessStatus
import com.example.core.model.DietaryTag
import com.example.core.model.FoodWasteAnalyticsSnapshot
import com.example.core.model.FoodWasteRecord
import com.example.core.model.InventoryCategory
import com.example.core.model.InventoryEventRecord
import com.example.core.model.InventoryEventType
import com.example.core.model.InventoryItem
import com.example.core.model.InventoryPackageBatch
import com.example.core.model.LeftoverRecord
import com.example.core.model.MealPlanEntry
import com.example.core.model.PurchaseRecord
import com.example.core.model.Recipe
import com.example.core.model.StorageLocation
import com.example.core.model.StorageLocationType
import com.example.core.model.WasteReason
import com.example.core.model.WasteRecommendationType
import com.example.core.model.WasteReductionRecommendation
import kotlin.math.roundToInt

data class ForgottenInventoryCandidate(
  val item: InventoryItem,
  val daysSinceLastActivity: Int,
  val reason: String,
)

object FoodWasteAndRecommendationEngine {
  private const val ONE_DAY_MS = 86_400_000L

  fun findForgottenOrLowUsageItems(
    inventory: List<InventoryItem>,
    events: List<InventoryEventRecord>,
    staleDaysThreshold: Int = 14,
    nowMs: Long = System.currentTimeMillis(),
  ): List<ForgottenInventoryCandidate> {
    val activeEventsByItem = events.filter { !it.isUndone }.groupBy { it.inventoryItemId }
    return inventory.filter { !it.isArchived && it.activeBatches.isNotEmpty() }.mapNotNull { item ->
      val lastConsumption = activeEventsByItem[item.id]
        .orEmpty()
        .filter {
          it.eventType in setOf(
            InventoryEventType.RECIPE_COOKING,
            InventoryEventType.MANUAL_CONSUMPTION,
            InventoryEventType.HOUSEHOLD_USE,
          )
        }
        .maxOfOrNull { it.createdAtMillis }
      val referenceTime = lastConsumption ?: item.createdAtMillis
      val days = ((nowMs - referenceTime) / ONE_DAY_MS).toInt().coerceAtLeast(0)
      if (days >= staleDaysThreshold) {
        ForgottenInventoryCandidate(
          item = item,
          daysSinceLastActivity = days,
          reason = if (lastConsumption == null) {
            "Stored $days day(s) ago with no recorded usage yet."
          } else {
            "No recorded usage in $days day(s)."
          },
        )
      } else null
    }.sortedByDescending { it.daysSinceLastActivity }
  }

  fun computeAnalytics(
    wasteRecords: List<FoodWasteRecord>,
    events: List<InventoryEventRecord>,
    leftovers: List<LeftoverRecord>,
    purchases: List<PurchaseRecord>,
  ): FoodWasteAnalyticsSnapshot {
    val confirmedRecords = wasteRecords.filter { it.isUserConfirmed }
    val avoidable = confirmedRecords.filter { it.reason.countsAsAvoidableWaste }
    val usedOrDonated = confirmedRecords.filter { !it.reason.countsAsAvoidableWaste }
    val byReason = confirmedRecords.groupingBy { it.reason }.eachCount()

    val topWasted = avoidable.groupingBy { it.itemName }
      .eachCount()
      .entries
      .sortedByDescending { it.value }
      .take(5)
      .map { it.key to it.value }

    // Measured financial loss ONLY from recorded disposal losses or matched purchase price records
    val lossByCurrency = mutableMapOf<String, Double>()
    avoidable.forEach { rec ->
      val measuredLoss = rec.estimatedFinancialLoss ?: lookupRecordedUnitPrice(rec.canonicalKey, purchases)
      if (measuredLoss != null && measuredLoss > 0.0) {
        lossByCurrency[rec.currencySymbol] = (lossByCurrency[rec.currencySymbol] ?: 0.0) + measuredLoss
      }
    }

    val preventedCount = events.count {
      !it.isUndone && it.eventType in setOf(
        InventoryEventType.RECIPE_COOKING,
        InventoryEventType.MANUAL_CONSUMPTION,
        InventoryEventType.HOUSEHOLD_USE,
      )
    }

    return FoodWasteAnalyticsSnapshot(
      totalConfirmedWasteRecords = confirmedRecords.size,
      avoidableWasteCount = avoidable.size,
      completelyUsedOrDonatedCount = usedOrDonated.size,
      wasteByReason = byReason,
      topWastedIngredients = topWasted,
      measuredFinancialLossByCurrency = lossByCurrency.mapValues { (_, v) -> (v * 100.0).roundToInt() / 100.0 },
      estimatedFinancialLossNote = if (lossByCurrency.isEmpty()) {
        "No purchase-price-backed financial loss recorded yet — enter unit prices in Purchase Receiving or disposal logs to measure impact."
      } else {
        "Calculated only from user-entered purchase/disposal prices (items without price records are excluded rather than fabricated)."
      },
      estimatedWastePreventedUsesCount = preventedCount,
      leftoversUtilizedCount = leftovers.count { it.isConfirmedConsumed },
      leftoversDiscardedCount = leftovers.count { it.isConfirmedDiscarded },
    )
  }

  private fun lookupRecordedUnitPrice(canonicalKey: String, purchases: List<PurchaseRecord>): Double? {
    val matching = purchases.flatMap { it.lineItems }.firstOrNull {
      IngredientIntelligenceEngine.canonicalKey(it.canonicalKey) == IngredientIntelligenceEngine.canonicalKey(canonicalKey) &&
        it.unitPrice != null && it.unitPrice > 0.0
    }
    return matching?.unitPrice
  }

  /**
   * Builds prioritized waste reduction suggestions respecting allergies, strict diets,
   * and refusing to recommend cooking/reusing items flagged PAST_DATE (Use-By) or NEEDS_INSPECTION.
   */
  fun generateRecommendations(
    inventory: List<InventoryItem>,
    leftovers: List<LeftoverRecord>,
    recipes: List<Recipe>,
    mealPlanEntries: List<MealPlanEntry>,
    wasteRecords: List<FoodWasteRecord>,
    storageLocations: List<StorageLocation>,
    allergies: Set<AllergyOption>,
    strictDietaryTags: Set<DietaryTag>,
    alertThresholdDays: Int = 3,
    nowMs: Long = System.currentTimeMillis(),
  ): List<WasteReductionRecommendation> {
    val recs = mutableListOf<WasteReductionRecommendation>()
    val locMap = storageLocations.associateBy { it.id }

    // Safe priority batches (exclude NEEDS_INSPECTION and expired Use-By items from recipe suggestions)
    val prioritySafeItems = mutableListOf<Pair<InventoryItem, InventoryPackageBatch>>()
    val freezeCandidates = mutableListOf<Pair<InventoryItem, InventoryPackageBatch>>()
    val storageImproveCandidates = mutableListOf<Pair<InventoryItem, InventoryPackageBatch>>()

    inventory.filter { !it.isArchived }.forEach { item ->
      item.activeBatches.forEach { batch ->
        val loc = locMap[batch.storageLocationId]
        val assessed = FoodFreshnessAssessmentEngine.assessBatch(
          itemName = item.displayName,
          category = item.category,
          batch = batch,
          storageLocation = loc,
          alertThresholdDays = alertThresholdDays,
          nowMs = nowMs,
        )
        // Safety gate: never recommend unsafe/inspection-flagged food for recipes
        val isHazardBlocked = assessed.assessedStatus == AssessedFreshnessStatus.NEEDS_INSPECTION ||
          (assessed.assessedStatus == AssessedFreshnessStatus.PAST_DATE && assessed.daysUntilUseBy != null && assessed.daysUntilUseBy < 0)
        if (!isHazardBlocked && assessed.assessedStatus == AssessedFreshnessStatus.USE_SOON) {
          prioritySafeItems.add(item to batch)
          if (loc?.type != StorageLocationType.FREEZER &&
            FoodSafetyReferenceCatalog.isFreezableForWastePrevention(item.category, item.displayName)
          ) {
            freezeCandidates.add(item to batch)
          }
        }
        if (loc?.type == StorageLocationType.PANTRY && FoodSafetyReferenceCatalog.isRoomTempSensitivePerishable(item.category)) {
          storageImproveCandidates.add(item to batch)
        }
      }
    }

    // 1. Safe Allergy- & Diet-Checked Priority Recipes using Use-Soon items
    val priorityKeys = prioritySafeItems.map { IngredientIntelligenceEngine.canonicalKey(it.first.canonicalKey) }.toSet()
    if (priorityKeys.isNotEmpty()) {
      recipes.forEach { recipe ->
        val safety = SafetyValidationEngine.validateRecipe(recipe, allergies, strictDietaryTags)
        if (safety.verdict == SafetyVerdict.BLOCKED) return@forEach
        val matchedNames = recipe.ingredients.filter {
          IngredientIntelligenceEngine.canonicalKey(it.normalizedKey) in priorityKeys
        }.map { it.name }.distinct()
        if (matchedNames.isNotEmpty()) {
          recs.add(
            WasteReductionRecommendation(
              id = "rec_recipe_${recipe.id}",
              type = WasteRecommendationType.PRIORITY_RECIPE,
              title = "Cook ${recipe.title}",
              explanation = "Uses priority Use-Soon item(s): ${matchedNames.joinToString(", ")} while honoring your allergy/diet settings.",
              priorityScore = 90 + matchedNames.size * 5,
              targetIngredientNames = matchedNames,
              relatedRecipeId = recipe.id,
              isEstimate = true,
              allergyCheckedSafe = true,
            ),
          )
        }
      }
    }

    // 2. Leftover Reuse Suggestions
    leftovers.filter { it.isActive }.take(3).forEach { lo ->
      recs.add(
        WasteReductionRecommendation(
          id = "rec_leftover_${lo.id}",
          type = WasteRecommendationType.LEFTOVER_REUSE,
          title = "Schedule Leftover: ${lo.title}",
          explanation = "${InventoryNumberFormat.format(lo.remainingServings)} ${lo.unit} ready in ${lo.storageMethod.label}. Reuse in tomorrow's lunch/dinner slot to prevent waste.",
          priorityScore = 88,
          targetIngredientNames = listOf(lo.title),
          isEstimate = true,
          allergyCheckedSafe = true,
        ),
      )
    }

    // 3. Freezing Suitable Use-Soon Ingredients
    freezeCandidates.distinctBy { it.first.id }.take(2).forEach { (item, _) ->
      recs.add(
        WasteReductionRecommendation(
          id = "rec_freeze_${item.id}",
          type = WasteRecommendationType.FREEZE_SUITABLE,
          title = "Freeze ${item.displayName} Before Quality Drops",
          explanation = "${item.displayName} is approaching its Use-Soon window in non-freezer storage. Freezing while fresh extends usable life safely.",
          priorityScore = 82,
          targetIngredientNames = listOf(item.displayName),
          relatedInventoryItemId = item.id,
          isEstimate = true,
        ),
      )
    }

    // 4. Storage Improvement Suggestions
    storageImproveCandidates.distinctBy { it.first.id }.take(2).forEach { (item, _) ->
      val ref = FoodSafetyReferenceCatalog.referenceForCategory(item.category)
      recs.add(
        WasteReductionRecommendation(
          id = "rec_storage_${item.id}",
          type = WasteRecommendationType.BETTER_STORAGE,
          title = "Check Storage Zone for ${item.displayName}",
          explanation = "Currently tracked in Pantry; ${ref.recommendedZone.label} (${ref.recommendedZone.referenceTempRange}) is recommended unless shelf-stable.",
          priorityScore = 86,
          targetIngredientNames = listOf(item.displayName),
          relatedInventoryItemId = item.id,
          isEstimate = false,
        ),
      )
    }

    // 5. Meal Plan Adjustment & Batch Prep
    if (prioritySafeItems.size >= 2 && mealPlanEntries.size < 4) {
      recs.add(
        WasteReductionRecommendation(
          id = "rec_plan_shift",
          type = WasteRecommendationType.MEAL_PLAN_ADJUSTMENT,
          title = "Prioritize Use-Soon Ingredients in Meal Plan",
          explanation = "${prioritySafeItems.map { it.first.displayName }.distinct().take(3).joinToString(", ")} should be moved ahead of longer-life pantry meals.",
          priorityScore = 76,
          targetIngredientNames = prioritySafeItems.map { it.first.displayName }.distinct().take(3),
          isEstimate = true,
        ),
      )
    }

    if (prioritySafeItems.any { it.first.category in setOf(InventoryCategory.VEGETABLES, InventoryCategory.HERBS) }) {
      recs.add(
        WasteReductionRecommendation(
          id = "rec_batch_prep",
          type = WasteRecommendationType.BATCH_PREP,
          title = "Batch Prep Extras into Sauces or Soup Base",
          explanation = "Combining nearing-date vegetables or herbs into a roasted tray or cooked base preserves them evenly.",
          priorityScore = 72,
          targetIngredientNames = prioritySafeItems.filter {
            it.first.category in setOf(InventoryCategory.VEGETABLES, InventoryCategory.HERBS)
          }.map { it.first.displayName }.distinct(),
          isEstimate = true,
        ),
      )
    }

    // 6. Shopping Quantity Adjustments for Repeatedly Wasted Ingredients
    val repeatWasted = wasteRecords.filter { it.isUserConfirmed && it.reason.countsAsAvoidableWaste }
      .groupingBy { it.itemName }
      .eachCount()
      .filter { it.value >= 2 }
    repeatWasted.keys.take(2).forEach { name ->
      recs.add(
        WasteReductionRecommendation(
          id = "rec_shop_adj_${IngredientIntelligenceEngine.canonicalKey(name)}",
          type = WasteRecommendationType.SHOPPING_ADJUSTMENT,
          title = "Buy Smaller Pack of $name",
          explanation = "Confirmed disposal history shows $name was wasted ${repeatWasted[name]} times — reducing pack size helps match actual usage.",
          priorityScore = 70,
          targetIngredientNames = listOf(name),
          isEstimate = true,
        ),
      )
    }

    return recs.sortedByDescending { it.priorityScore }
  }
}

private object InventoryNumberFormat {
  fun format(value: Double): String = if (value % 1.0 == 0.0) value.toInt().toString() else value.toString()
}
