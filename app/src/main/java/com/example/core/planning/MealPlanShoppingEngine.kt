package com.example.core.planning

import com.example.core.ai.engine.IngredientIntelligenceEngine
import com.example.core.ai.engine.NormalizedUnitValue
import com.example.core.inventory.FreshnessIntelligence
import com.example.core.inventory.InventoryUnitAggregator
import com.example.core.model.IngredientCategory
import com.example.core.model.InventoryFreshnessStatus
import com.example.core.model.InventoryItem
import com.example.core.model.MealEntryInsight
import com.example.core.model.MealPlanEntry
import com.example.core.model.MealPlanStatus
import com.example.core.model.PlanIngredientNeedStatus
import com.example.core.model.PlannedShoppingCandidate
import com.example.core.model.Recipe
import com.example.core.model.UserPreferences
import com.example.core.network.IngredientIdentityResolver
import kotlin.math.roundToInt

/**
 * Computes shopping requirements from selected meal plans, scaling by serving size
 * and subtracting ONLY verified usable inventory stock without double counting across meals.
 */
object MealPlanShoppingEngine {

  private data class UsableInventoryPool(
    val canonicalKey: String,
    var remainingMassGrams: Double = 0.0,
    var remainingVolumeMl: Double = 0.0,
    val countByUnit: MutableMap<String, Double> = mutableMapOf(),
    val rawByUnit: MutableMap<String, Double> = mutableMapOf(),
    var hasUnknownQty: Boolean = false,
  )

  private data class NeedBucket(
    val canonicalKey: String,
    val displayName: String,
    val category: IngredientCategory,
    val family: String,
    val targetUnit: String,
    var totalQuantity: Double? = null,
    val sourceRecipeTitles: MutableList<String> = mutableListOf(),
    val sourceMealPlanIds: MutableList<String> = mutableListOf(),
  )

  fun calculateShoppingNeeds(
    entries: List<MealPlanEntry>,
    recipesById: Map<String, Recipe>,
    inventory: List<InventoryItem>,
    nowMs: Long = System.currentTimeMillis(),
  ): List<PlannedShoppingCandidate> {
    val activeEntries = entries.filter {
      it.status == MealPlanStatus.PLANNED && !it.isLeftoverReuse && it.recipeId != null
    }
    if (activeEntries.isEmpty()) return emptyList()

    val inventoryPools = buildUsableInventoryPools(inventory, nowMs)
    val buckets = linkedMapOf<String, NeedBucket>()

    for (entry in activeEntries) {
      val recipe = recipesById[entry.recipeId] ?: continue
      val scale = entry.servings.toDouble() / recipe.defaultServings.coerceAtLeast(1)

      for (ing in recipe.ingredients) {
        if (ing.isOptional) continue
        val key = IngredientIntelligenceEngine.canonicalKey(ing.normalizedKey).ifBlank {
          IngredientIdentityResolver.normalizeKey(ing.name)
        }
        val scaledQty = ing.baseQuantity?.times(scale)
        val norm = IngredientIntelligenceEngine.normalizeUnit(scaledQty, ing.unit)
        val bucketFamily = norm?.family ?: "unspecified"
        val bucketKey = when {
          bucketFamily == "mass" -> "$key|mass"
          bucketFamily == "volume" -> "$key|volume"
          bucketFamily == "count" -> "$key|count|${norm?.canonicalUnit.orEmpty()}"
          else -> "$key|raw|${ing.unit.lowercase()}"
        }

        val bucket = buckets.getOrPut(bucketKey) {
          NeedBucket(
            canonicalKey = key,
            displayName = ing.name,
            category = ing.category,
            family = bucketFamily,
            targetUnit = when (bucketFamily) {
              "mass" -> "g"
              "volume" -> if (ing.unit.lowercase() in listOf("ml", "l", "liter", "liters")) "ml" else ing.unit
              else -> ing.unit
            },
            totalQuantity = if (norm != null) 0.0 else null,
          )
        }
        val curTotal = bucket.totalQuantity
        if (norm != null && curTotal != null) {
          val addAmount = when (bucketFamily) {
            "mass" -> norm.quantity // already grams
            "volume" -> norm.quantity // already ml
            else -> scaledQty ?: 0.0
          }
          bucket.totalQuantity = curTotal + addAmount
        } else if (norm == null) {
          bucket.totalQuantity = null
        }
        bucket.sourceRecipeTitles.add(recipe.title)
        bucket.sourceMealPlanIds.add(entry.id)
      }
    }

    return buckets.values.map { bucket ->
      val pool = inventoryPools[bucket.canonicalKey]
      val reqTotal = bucket.totalQuantity

      if (pool == null) {
        val (dispQty, dispUnit) = formatBucketQtyAndUnit(bucket, reqTotal)
        PlannedShoppingCandidate(
          canonicalKey = bucket.canonicalKey,
          displayName = bucket.displayName,
          category = bucket.category,
          requiredQuantity = dispQty,
          requiredUnit = dispUnit,
          availableInventoryQuantity = 0.0,
          availableInventoryUnit = dispUnit,
          shortfallQuantity = dispQty,
          shortfallDisplay = formatShortfall(dispQty, dispUnit),
          status = PlanIngredientNeedStatus.MISSING,
          hasUncertainInventory = false,
          sourceRecipeTitles = bucket.sourceRecipeTitles.distinct(),
          sourceMealPlanIds = bucket.sourceMealPlanIds.distinct(),
          isSelectedForList = true,
        )
      } else if (pool.hasUnknownQty || reqTotal == null) {
        val (dispQty, dispUnit) = formatBucketQtyAndUnit(bucket, reqTotal)
        PlannedShoppingCandidate(
          canonicalKey = bucket.canonicalKey,
          displayName = bucket.displayName,
          category = bucket.category,
          requiredQuantity = dispQty,
          requiredUnit = dispUnit,
          availableInventoryQuantity = null,
          availableInventoryUnit = "",
          shortfallQuantity = dispQty,
          shortfallDisplay = formatShortfall(dispQty, dispUnit),
          status = PlanIngredientNeedStatus.UNCERTAIN_QTY,
          hasUncertainInventory = true,
          sourceRecipeTitles = bucket.sourceRecipeTitles.distinct(),
          sourceMealPlanIds = bucket.sourceMealPlanIds.distinct(),
          isSelectedForList = true,
          uncertaintyWarning = "Inventory batch quantity is unspecified — verify before shopping",
        )
      } else {
        consumeFromPool(bucket, reqTotal, pool)
      }
    }
  }

  private fun consumeFromPool(
    bucket: NeedBucket,
    reqCanonicalQty: Double,
    pool: UsableInventoryPool,
  ): PlannedShoppingCandidate {
    var availableInCanonical = 0.0
    var unitMismatch = false

    when (bucket.family) {
      "mass" -> {
        availableInCanonical = pool.remainingMassGrams
        val used = minOf(availableInCanonical, reqCanonicalQty)
        pool.remainingMassGrams = (availableInCanonical - used).coerceAtLeast(0.0)
        if (availableInCanonical == 0.0 && (pool.remainingVolumeMl > 0.0 || pool.countByUnit.isNotEmpty() || pool.rawByUnit.isNotEmpty())) {
          unitMismatch = true
        }
      }
      "volume" -> {
        availableInCanonical = pool.remainingVolumeMl
        val used = minOf(availableInCanonical, reqCanonicalQty)
        pool.remainingVolumeMl = (availableInCanonical - used).coerceAtLeast(0.0)
        if (availableInCanonical == 0.0 && (pool.remainingMassGrams > 0.0 || pool.countByUnit.isNotEmpty() || pool.rawByUnit.isNotEmpty())) {
          unitMismatch = true
        }
      }
      "count" -> {
        val unitKey = normalizeCountKey(bucket.targetUnit)
        availableInCanonical = pool.countByUnit[unitKey] ?: 0.0
        val used = minOf(availableInCanonical, reqCanonicalQty)
        pool.countByUnit[unitKey] = (availableInCanonical - used).coerceAtLeast(0.0)
        if (availableInCanonical == 0.0 && (pool.remainingMassGrams > 0.0 || pool.remainingVolumeMl > 0.0 || pool.countByUnit.values.any { it > 0.0 })) {
          unitMismatch = true
        }
      }
      else -> {
        val unitKey = bucket.targetUnit.lowercase()
        availableInCanonical = pool.rawByUnit[unitKey] ?: 0.0
        val used = minOf(availableInCanonical, reqCanonicalQty)
        pool.rawByUnit[unitKey] = (availableInCanonical - used).coerceAtLeast(0.0)
        if (availableInCanonical == 0.0) unitMismatch = true
      }
    }

    val (reqDisplayQty, displayUnit) = formatBucketQtyAndUnit(bucket, reqCanonicalQty)
    val (availDisplayQty, _) = formatBucketQtyAndUnit(bucket, availableInCanonical)
    val shortfallCanonical = (reqCanonicalQty - availableInCanonical).coerceAtLeast(0.0)
    val (shortfallDisplayQty, _) = formatBucketQtyAndUnit(bucket, shortfallCanonical)

    val status = when {
      unitMismatch -> PlanIngredientNeedStatus.UNCERTAIN_QTY
      shortfallCanonical <= 0.01 -> PlanIngredientNeedStatus.AVAILABLE
      availableInCanonical > 0.01 -> PlanIngredientNeedStatus.PARTIAL
      else -> PlanIngredientNeedStatus.MISSING
    }

    return PlannedShoppingCandidate(
      canonicalKey = bucket.canonicalKey,
      displayName = bucket.displayName,
      category = bucket.category,
      requiredQuantity = reqDisplayQty,
      requiredUnit = displayUnit,
      availableInventoryQuantity = availDisplayQty,
      availableInventoryUnit = displayUnit,
      shortfallQuantity = if (status == PlanIngredientNeedStatus.AVAILABLE) 0.0 else shortfallDisplayQty,
      shortfallDisplay = if (status == PlanIngredientNeedStatus.AVAILABLE) "In Stock" else formatShortfall(shortfallDisplayQty, displayUnit),
      status = status,
      hasUncertainInventory = unitMismatch,
      sourceRecipeTitles = bucket.sourceRecipeTitles.distinct(),
      sourceMealPlanIds = bucket.sourceMealPlanIds.distinct(),
      isSelectedForList = status != PlanIngredientNeedStatus.AVAILABLE,
      uncertaintyWarning = if (unitMismatch) "Inventory uses a different unit — verify quantity manually" else null,
    )
  }

  private fun buildUsableInventoryPools(
    inventory: List<InventoryItem>,
    nowMs: Long,
  ): Map<String, UsableInventoryPool> {
    val pools = mutableMapOf<String, UsableInventoryPool>()
    for (item in inventory.filter { !it.isArchived }) {
      val key = IngredientIntelligenceEngine.canonicalKey(item.canonicalKey).ifBlank {
        IngredientIdentityResolver.normalizeKey(item.displayName)
      }
      val usableBatches = item.activeBatches.filter { b ->
        if (b.isMarkedForDisposal) return@filter false
        val status = FreshnessIntelligence.evaluateBatchStatus(b, nowMs)
        status != InventoryFreshnessStatus.EXPIRED && status != InventoryFreshnessStatus.POSSIBLE_SPOILAGE
      }
      if (usableBatches.isEmpty()) continue

      val pool = pools.getOrPut(key) { UsableInventoryPool(key) }
      for (batch in usableBatches) {
        val qty = batch.quantity
        if (qty == null) {
          pool.hasUnknownQty = true
          continue
        }
        val norm: NormalizedUnitValue = IngredientIntelligenceEngine.normalizeUnit(qty, batch.unit) ?: continue
        when (norm.family) {
          "mass" -> pool.remainingMassGrams += norm.quantity
          "volume" -> pool.remainingVolumeMl += norm.quantity
          "count" -> {
            val uKey = normalizeCountKey(norm.canonicalUnit)
            pool.countByUnit[uKey] = (pool.countByUnit[uKey] ?: 0.0) + norm.quantity
          }
          else -> {
            val uKey = batch.unit.lowercase()
            pool.rawByUnit[uKey] = (pool.rawByUnit[uKey] ?: 0.0) + qty
          }
        }
      }
    }
    return pools
  }

  private fun normalizeCountKey(u: String): String = when (u.trim().lowercase()) {
    "", "whole", "piece", "pieces", "pc", "pcs" -> "whole"
    "clove", "cloves" -> "cloves"
    "slice", "slices" -> "slices"
    else -> u.trim().lowercase()
  }

  private fun formatBucketQtyAndUnit(bucket: NeedBucket, canonicalAmount: Double?): Pair<Double?, String> {
    if (canonicalAmount == null) return null to bucket.targetUnit
    return when (bucket.family) {
      "mass" -> {
        if (canonicalAmount >= 1000.0) {
          round2(canonicalAmount / 1000.0) to "kg"
        } else {
          round2(canonicalAmount) to "g"
        }
      }
      "volume" -> {
        val u = bucket.targetUnit.lowercase()
        when {
          u in listOf("tbsp", "tablespoon", "tablespoons") -> round2(canonicalAmount / 15.0) to "tbsp"
          u in listOf("tsp", "teaspoon", "teaspoons") -> round2(canonicalAmount / 5.0) to "tsp"
          u in listOf("cup", "cups") -> round2(canonicalAmount / 240.0) to "cups"
          canonicalAmount >= 1000.0 -> round2(canonicalAmount / 1000.0) to "L"
          else -> round2(canonicalAmount) to "ml"
        }
      }
      else -> round2(canonicalAmount) to bucket.targetUnit
    }
  }

  private fun round2(v: Double): Double = (v * 100.0).roundToInt() / 100.0

  private fun formatShortfall(qty: Double?, unit: String): String = buildString {
    if (qty != null) append(InventoryUnitAggregator.formatDecimal(qty))
    if (unit.isNotBlank()) {
      if (isNotEmpty()) append(" ")
      append(unit)
    }
  }.ifBlank { "Needed" }

  fun buildEntryInsights(
    entries: List<MealPlanEntry>,
    recipesById: Map<String, Recipe>,
    inventory: List<InventoryItem>,
    prefs: UserPreferences,
    nowMs: Long = System.currentTimeMillis(),
  ): Map<String, MealEntryInsight> {
    val activeSlotCounts = entries
      .filter { it.status != MealPlanStatus.SKIPPED }
      .groupingBy { "${it.localDateKey}|${it.slotDisplayName}" }
      .eachCount()

    val inventoryKeys = inventory
      .filter { !it.isArchived }
      .filter { item ->
        item.activeBatches.any { b ->
          !b.isMarkedForDisposal &&
            FreshnessIntelligence.evaluateBatchStatus(b, nowMs) !in setOf(
              InventoryFreshnessStatus.EXPIRED,
              InventoryFreshnessStatus.POSSIBLE_SPOILAGE,
            )
        }
      }
      .map { IngredientIntelligenceEngine.canonicalKey(it.canonicalKey) }
      .toSet()

    return entries.associate { entry ->
      val recipe = entry.recipeId?.let { recipesById[it] }
      val title = recipe?.title ?: entry.customMealTitle ?: "Planned Meal"
      val required = recipe?.ingredients?.filterNot { it.isOptional }.orEmpty()
      val missing = required.filter {
        IngredientIntelligenceEngine.canonicalKey(it.normalizedKey) !in inventoryKeys
      }
      val warnings = recipe?.let { IngredientIdentityResolver.detectAllergyConflicts(it, prefs.allergies) }.orEmpty()
      val conflict = (activeSlotCounts["${entry.localDateKey}|${entry.slotDisplayName}"] ?: 0) > 1
      val totalTime = (entry.estimatedPrepMinutes ?: recipe?.prepMinutes ?: 0) +
        (entry.estimatedCookMinutes ?: recipe?.cookMinutes ?: 0)

      entry.id to MealEntryInsight(
        entryId = entry.id,
        title = title,
        availableIngredientCount = required.size - missing.size,
        missingIngredientCount = missing.size,
        missingIngredientNames = missing.map { it.name },
        allergyWarnings = warnings,
        hasSlotConflict = conflict,
        totalTimeMinutes = totalTime,
      )
    }
  }
}
