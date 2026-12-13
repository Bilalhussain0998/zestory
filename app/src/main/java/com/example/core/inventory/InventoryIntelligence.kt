package com.example.core.inventory

import com.example.core.ai.engine.IngredientIntelligenceEngine
import com.example.core.model.AutomationActionType
import com.example.core.model.AutomationExecutionLog
import com.example.core.model.AutomationTriggerType
import com.example.core.model.ExpiryDateSource
import com.example.core.model.InventoryAlert
import com.example.core.model.InventoryAlertPriority
import com.example.core.model.InventoryAlertType
import com.example.core.model.InventoryAutomationRule
import com.example.core.model.InventoryCategory
import com.example.core.model.InventoryEventRecord
import com.example.core.model.InventoryEventType
import com.example.core.model.InventoryFilterState
import com.example.core.model.InventoryFreshnessStatus
import com.example.core.model.InventoryItem
import com.example.core.model.InventoryNotificationPreferences
import com.example.core.model.InventoryPackageBatch
import com.example.core.model.InventorySortOption
import com.example.core.model.PurchaseRecord
import com.example.core.model.Recipe
import com.example.core.model.RecipeIngredient
import com.example.core.model.StorageLocation
import java.util.Calendar
import kotlin.math.roundToInt

// --- 1. Unit-Aware Stock Aggregation ---

data class AggregatedStockResult(
  val totalQuantity: Double?,
  val unitLabel: String,
  val hasCompatibleUnitsOnly: Boolean,
  val hasUnknownQuantityBatch: Boolean,
  val displaySummary: String,
)

object InventoryUnitAggregator {
  fun aggregateItemStock(item: InventoryItem): AggregatedStockResult {
    val active = item.activeBatches
    if (active.isEmpty()) {
      return AggregatedStockResult(0.0, "", true, false, "Out of stock")
    }
    val unknownCount = active.count { it.quantity == null }
    val withQty = active.filter { it.quantity != null }
    if (withQty.isEmpty()) {
      return AggregatedStockResult(
        totalQuantity = null,
        unitLabel = "",
        hasCompatibleUnitsOnly = true,
        hasUnknownQuantityBatch = true,
        displaySummary = "${active.size} pkg (qty unspecified)",
      )
    }

    val normalized = withQty.mapNotNull { b ->
      IngredientIntelligenceEngine.normalizeUnit(b.quantity, b.unit)
    }
    val families = normalized.map { it.family }.distinct()
    return if (families.size == 1 && families.first() != "raw") {
      val sum = normalized.sumOf { it.quantity }
      val targetUnit = normalized.first().canonicalUnit
      val (displayVal, displayUnit) = if (targetUnit == "g" && sum >= 1000.0) {
        (sum / 1000.0) to "kg"
      } else if (targetUnit == "ml" && sum >= 1000.0) {
        (sum / 1000.0) to "L"
      } else {
        sum to targetUnit
      }
      val rounded = formatDecimal(displayVal)
      val suffix = if (unknownCount > 0) " + $unknownCount unspecified" else ""
      AggregatedStockResult(
        totalQuantity = sum,
        unitLabel = targetUnit,
        hasCompatibleUnitsOnly = true,
        hasUnknownQuantityBatch = unknownCount > 0,
        displaySummary = "$rounded $displayUnit$suffix",
      )
    } else {
      val distinctSummaries = withQty.mapNotNull { batch ->
        batch.quantity?.let { qty -> "${formatDecimal(qty)} ${batch.unit}".trim() }
      }
      AggregatedStockResult(
        totalQuantity = null,
        unitLabel = "mixed",
        hasCompatibleUnitsOnly = false,
        hasUnknownQuantityBatch = unknownCount > 0,
        displaySummary = "${distinctSummaries.joinToString(" + ")}${if (unknownCount > 0) " + $unknownCount pkg" else ""}",
      )
    }
  }

  fun isLowStock(item: InventoryItem): Boolean {
    val minQty = item.minimumStockQuantity ?: return false
    val agg = aggregateItemStock(item)
    if (item.activeBatches.isEmpty()) return true
    if (!agg.hasCompatibleUnitsOnly || agg.totalQuantity == null) return false
    val minNorm = IngredientIntelligenceEngine.normalizeUnit(minQty, item.minimumStockUnit) ?: return false
    return if (minNorm.family != "raw" && (agg.unitLabel == minNorm.canonicalUnit)) {
      agg.totalQuantity <= minNorm.quantity
    } else {
      agg.totalQuantity <= minQty
    }
  }

  fun formatDecimal(v: Double): String {
    val rounded = (v * 100.0).roundToInt() / 100.0
    return if (rounded % 1.0 == 0.0) rounded.toInt().toString() else rounded.toString()
  }
}

// --- 2. Freshness & Expiry Evaluator ---

object FreshnessIntelligence {
  private const val ONE_DAY_MS = 86_400_000L

  fun evaluateBatchStatus(batch: InventoryPackageBatch, nowMs: Long = System.currentTimeMillis()): InventoryFreshnessStatus {
    if (batch.freshnessStatus == InventoryFreshnessStatus.POSSIBLE_SPOILAGE) {
      return InventoryFreshnessStatus.POSSIBLE_SPOILAGE
    }
    val relevantExpiry = batch.expiryDateMillis ?: batch.bestBeforeDateMillis
    if (relevantExpiry != null) {
      return when {
        relevantExpiry < nowMs -> InventoryFreshnessStatus.EXPIRED
        relevantExpiry - nowMs <= 3 * ONE_DAY_MS -> InventoryFreshnessStatus.USE_SOON
        relevantExpiry - nowMs <= 6 * ONE_DAY_MS && batch.isOpened -> InventoryFreshnessStatus.MAY_BE_AGING
        else -> InventoryFreshnessStatus.FRESH_LOOKING
      }
    }
    if (batch.isOpened && batch.openingDateMillis != null && nowMs - batch.openingDateMillis >= 4 * ONE_DAY_MS) {
      return InventoryFreshnessStatus.USE_SOON
    }
    return batch.freshnessStatus
  }

  fun daysUntilExpiry(batch: InventoryPackageBatch, nowMs: Long = System.currentTimeMillis()): Int? {
    val exp = batch.expiryDateMillis ?: batch.bestBeforeDateMillis ?: return null
    val diff = exp - nowMs
    return (diff / ONE_DAY_MS).toInt()
  }

  fun provenanceBadgeText(batch: InventoryPackageBatch): String = when (batch.expiryDateSource) {
    ExpiryDateSource.PRINTED_LABEL -> "Printed label date"
    ExpiryDateSource.USER_ENTERED -> "User-entered date"
    ExpiryDateSource.AI_EXTRACTED -> "AI-extracted date (needs review)"
    ExpiryDateSource.ESTIMATED_GUIDANCE -> "Estimated shelf guidance"
    ExpiryDateSource.NONE_PROVIDED -> if (!batch.aiVisualObservationNote.isNullOrBlank()) {
      "AI visual observation only"
    } else {
      "No expiry date entered"
    }
  }
}

// --- 3. Recipe & Inventory Bridge (Matching + Post-Cook Deduction Preview) ---

enum class RecipeIngredientStockMatch {
  AVAILABLE_SUFFICIENT,
  AVAILABLE_UNKNOWN_OR_PARTIAL,
  INSUFFICIENT_QUANTITY,
  MISSING,
}

data class RecipeInventoryCheck(
  val ingredient: RecipeIngredient,
  val matchStatus: RecipeIngredientStockMatch,
  val inventoryItem: InventoryItem?,
  val availableSummary: String,
)

data class ProposedBatchDeduction(
  val id: String,
  val ingredientName: String,
  val inventoryItemId: String,
  val inventoryItemName: String,
  val batchId: String,
  val batchLabel: String,
  val currentQuantity: Double?,
  val unit: String,
  val suggestedDeductQuantity: Double?,
  val isSelected: Boolean,
  val uncertaintyNote: String? = null,
)

object InventoryRecipeBridge {
  fun compareRecipeAgainstInventory(
    recipe: Recipe,
    inventory: List<InventoryItem>,
    targetServings: Int,
  ): List<RecipeInventoryCheck> {
    val byKey = inventory.filter { !it.isArchived && it.activeBatches.isNotEmpty() }
      .associateBy { IngredientIntelligenceEngine.canonicalKey(it.canonicalKey) }
    val scale = targetServings.toDouble() / recipe.defaultServings.coerceAtLeast(1)

    return recipe.ingredients.map { ing ->
      val key = IngredientIntelligenceEngine.canonicalKey(ing.normalizedKey)
      val matched = byKey[key]
      if (matched == null) {
        RecipeInventoryCheck(ing, RecipeIngredientStockMatch.MISSING, null, "Not in inventory")
      } else {
        val agg = InventoryUnitAggregator.aggregateItemStock(matched)
        val reqQty = ing.baseQuantity?.times(scale)
        val reqNorm = IngredientIntelligenceEngine.normalizeUnit(reqQty, ing.unit)
        when {
          agg.totalQuantity == null || agg.hasUnknownQuantityBatch -> {
            // Never assume a package with unknown quantity is fully sufficient!
            RecipeInventoryCheck(
              ing,
              RecipeIngredientStockMatch.AVAILABLE_UNKNOWN_OR_PARTIAL,
              matched,
              "In inventory (${agg.displaySummary}) — confirm qty",
            )
          }
          reqNorm == null -> {
            RecipeInventoryCheck(ing, RecipeIngredientStockMatch.AVAILABLE_SUFFICIENT, matched, "In inventory (${agg.displaySummary})")
          }
          reqNorm.family != "raw" && agg.unitLabel == reqNorm.canonicalUnit -> {
            if (agg.totalQuantity >= reqNorm.quantity) {
              RecipeInventoryCheck(ing, RecipeIngredientStockMatch.AVAILABLE_SUFFICIENT, matched, "Ready (${agg.displaySummary})")
            } else {
              RecipeInventoryCheck(
                ing,
                RecipeIngredientStockMatch.INSUFFICIENT_QUANTITY,
                matched,
                "Short (${agg.displaySummary} vs ${InventoryUnitAggregator.formatDecimal(reqQty ?: 0.0)} ${ing.unit})",
              )
            }
          }
          else -> {
            RecipeInventoryCheck(
              ing,
              RecipeIngredientStockMatch.AVAILABLE_UNKNOWN_OR_PARTIAL,
              matched,
              "Different unit (${agg.displaySummary} vs ${ing.unit})",
            )
          }
        }
      }
    }
  }

  /**
   * Builds a user-reviewable deduction plan prioritizing earliest-expiring (FEFO) batches.
   * Never silently deducts uncertain quantities or auto-applies without confirmation.
   */
  fun proposePostCookDeductions(
    recipe: Recipe,
    inventory: List<InventoryItem>,
    targetServings: Int,
  ): List<ProposedBatchDeduction> {
    val byKey = inventory.filter { !it.isArchived && it.activeBatches.isNotEmpty() }
      .associateBy { IngredientIntelligenceEngine.canonicalKey(it.canonicalKey) }
    val scale = targetServings.toDouble() / recipe.defaultServings.coerceAtLeast(1)

    return recipe.ingredients.mapIndexedNotNull { idx, ing ->
      val key = IngredientIntelligenceEngine.canonicalKey(ing.normalizedKey)
      val matched = byKey[key] ?: return@mapIndexedNotNull null
      // Earliest expiry first (FEFO)
      val primaryBatch = matched.activeBatches.sortedBy { it.expiryDateMillis ?: Long.MAX_VALUE }.first()
      val scaledReq = ing.baseQuantity?.times(scale)
      val batchNorm = IngredientIntelligenceEngine.normalizeUnit(primaryBatch.quantity, primaryBatch.unit)
      val reqNorm = IngredientIntelligenceEngine.normalizeUnit(scaledReq, ing.unit)

      val deductInBatchUnit: Double?
      val uncertainty: String?
      if (primaryBatch.quantity == null) {
        deductInBatchUnit = null
        uncertainty = "Batch quantity unknown — enter deducted amount manually"
      } else if (batchNorm != null && reqNorm != null && batchNorm.family != "raw" && batchNorm.family == reqNorm.family) {
        // Convert back from canonical unit to batch unit
        val ratioPerBatchUnit = batchNorm.quantity / primaryBatch.quantity.coerceAtLeast(0.0001)
        val rawDeduct = (reqNorm.quantity / ratioPerBatchUnit).coerceAtMost(primaryBatch.quantity)
        deductInBatchUnit = (rawDeduct * 100.0).roundToInt() / 100.0
        uncertainty = null
      } else {
        deductInBatchUnit = null
        uncertainty = "Unit mismatch (${ing.unit.ifBlank { "unmeasured" }} vs ${primaryBatch.unit.ifBlank { "unmeasured" }}) — confirm amount"
      }

      ProposedBatchDeduction(
        id = "ded_${idx}_${primaryBatch.id}",
        ingredientName = ing.name,
        inventoryItemId = matched.id,
        inventoryItemName = matched.displayName,
        batchId = primaryBatch.id,
        batchLabel = primaryBatch.batchLabel.ifBlank { "Pkg (${primaryBatch.unit.ifBlank { "unitless" }})" },
        currentQuantity = primaryBatch.quantity,
        unit = primaryBatch.unit,
        suggestedDeductQuantity = deductInBatchUnit,
        isSelected = deductInBatchUnit != null,
        uncertaintyNote = uncertainty,
      )
    }
  }
}

// --- 4. Restocking & Food Waste Intelligence ---

data class RestockingRecommendation(
  val itemId: String,
  val displayName: String,
  val canonicalKey: String,
  val category: InventoryCategory,
  val currentSummary: String,
  val suggestedBuyQuantity: Double?,
  val suggestedUnit: String,
  val reason: String,
  val isEstimate: Boolean,
  val hasSufficientHistory: Boolean,
)

data class UseFirstCandidate(
  val item: InventoryItem,
  val urgentBatch: InventoryPackageBatch,
  val freshnessStatus: InventoryFreshnessStatus,
  val urgencyScore: Int,
  val reason: String,
  val matchingRecipeIds: List<String>,
)

object RestockingAndWasteEngine {
  fun buildRestockingRecommendations(
    inventory: List<InventoryItem>,
    events: List<InventoryEventRecord>,
    nowMs: Long = System.currentTimeMillis(),
  ): List<RestockingRecommendation> {
    val activeConsumptionEvents = events.filter {
      !it.isUndone && it.eventType in setOf(
        InventoryEventType.RECIPE_COOKING,
        InventoryEventType.MANUAL_CONSUMPTION,
        InventoryEventType.HOUSEHOLD_USE,
      )
    }

    return inventory.filter { !it.isArchived }.mapNotNull { item ->
      val agg = InventoryUnitAggregator.aggregateItemStock(item)
      val lowStock = InventoryUnitAggregator.isLowStock(item)
      val outOfStock = item.activeBatches.isEmpty()
      val itemConsumptionCount = activeConsumptionEvents.count { it.inventoryItemId == item.id }
      val hasSufficientHistory = itemConsumptionCount >= 2

      when {
        outOfStock -> RestockingRecommendation(
          itemId = item.id,
          displayName = item.displayName,
          canonicalKey = item.canonicalKey,
          category = item.category,
          currentSummary = "0 left",
          suggestedBuyQuantity = item.preferredRestockQuantity ?: item.minimumStockQuantity,
          suggestedUnit = item.preferredRestockUnit.ifBlank { item.minimumStockUnit },
          reason = "Out of stock${if (hasSufficientHistory) " • Used $itemConsumptionCount times recently" else ""}",
          isEstimate = item.preferredRestockQuantity == null,
          hasSufficientHistory = hasSufficientHistory,
        )
        lowStock -> RestockingRecommendation(
          itemId = item.id,
          displayName = item.displayName,
          canonicalKey = item.canonicalKey,
          category = item.category,
          currentSummary = agg.displaySummary,
          suggestedBuyQuantity = item.preferredRestockQuantity ?: item.minimumStockQuantity,
          suggestedUnit = item.preferredRestockUnit.ifBlank { item.minimumStockUnit },
          reason = "Below minimum stock (${item.minimumStockQuantity?.let { InventoryUnitAggregator.formatDecimal(it) } ?: ""} ${item.minimumStockUnit})",
          isEstimate = true,
          hasSufficientHistory = hasSufficientHistory,
        )
        hasSufficientHistory && agg.totalQuantity != null -> {
          val recent7d = activeConsumptionEvents.count {
            it.inventoryItemId == item.id && nowMs - it.createdAtMillis <= 7 * 86_400_000L
          }
          if (recent7d >= 2) {
            RestockingRecommendation(
              itemId = item.id,
              displayName = item.displayName,
              canonicalKey = item.canonicalKey,
              category = item.category,
              currentSummary = agg.displaySummary,
              suggestedBuyQuantity = item.preferredRestockQuantity,
              suggestedUnit = item.preferredRestockUnit.ifBlank { agg.unitLabel },
              reason = "Estimate: high weekly usage ($recent7d recorded uses)",
              isEstimate = true,
              hasSufficientHistory = true,
            )
          } else null
        }
        else -> null
      }
    }
  }

  fun buildUseFirstQueue(
    inventory: List<InventoryItem>,
    recipes: List<Recipe>,
    events: List<InventoryEventRecord>,
    nowMs: Long = System.currentTimeMillis(),
  ): List<UseFirstCandidate> {
    val consumptionCounts = events.filter {
      !it.isUndone && it.eventType in setOf(InventoryEventType.RECIPE_COOKING, InventoryEventType.MANUAL_CONSUMPTION)
    }.groupingBy { it.inventoryItemId }.eachCount()

    return inventory.filter { !it.isArchived }.flatMap { item ->
      item.activeBatches.mapNotNull { batch ->
        val status = FreshnessIntelligence.evaluateBatchStatus(batch, nowMs)
        val days = FreshnessIntelligence.daysUntilExpiry(batch, nowMs)
        val score = when {
          batch.isMarkedForDisposal -> 100
          status == InventoryFreshnessStatus.EXPIRED -> 95
          status == InventoryFreshnessStatus.POSSIBLE_SPOILAGE -> 90
          days != null && days <= 2 -> 80
          status == InventoryFreshnessStatus.USE_SOON -> 70
          batch.isOpened -> 55
          item.category == InventoryCategory.LEFTOVERS -> 60
          (consumptionCounts[item.id] ?: 0) >= 2 -> 35
          else -> 0
        }
        if (score == 0) return@mapNotNull null

        val reason = when {
          batch.isMarkedForDisposal -> "Marked for disposal / review"
          status == InventoryFreshnessStatus.EXPIRED -> "Expiry date passed — inspect carefully"
          status == InventoryFreshnessStatus.POSSIBLE_SPOILAGE -> "Possible visible spoilage signs"
          days != null -> if (days <= 0) "Expires today" else "Expires in $days day(s)"
          item.category == InventoryCategory.LEFTOVERS -> "Leftovers — prioritize soon"
          batch.isOpened -> "Opened package"
          else -> "Frequently used item (${consumptionCounts[item.id]}x)"
        }
        val matchingRecipes = recipes.filter { r ->
          r.ingredients.any {
            IngredientIntelligenceEngine.canonicalKey(it.normalizedKey) == IngredientIntelligenceEngine.canonicalKey(item.canonicalKey)
          }
        }.map { it.id }

        UseFirstCandidate(
          item = item,
          urgentBatch = batch,
          freshnessStatus = status,
          urgencyScore = score,
          reason = reason,
          matchingRecipeIds = matchingRecipes,
        )
      }
    }.sortedByDescending { it.urgencyScore }
  }
}

// --- 5. Grounded Inventory Analytics ---

data class InventoryAnalyticsSnapshot(
  val totalRecordedIngredients: Int = 0,
  val totalActiveBatches: Int = 0,
  val recordedConsumptionEvents: Int = 0,
  val recordedWasteEvents: Int = 0,
  val recordedSpendingByCurrency: Map<String, Double> = emptyMap(),
  val lowStockCount: Int = 0,
  val approachingExpiryCount: Int = 0,
  val categoryDistribution: Map<InventoryCategory, Int> = emptyMap(),
  val storageDistribution: Map<String, Int> = emptyMap(),
  val topUsedIngredients: List<Pair<String, Int>> = emptyList(),
  val analyticsDisclaimer: String = "Metrics reflect strictly recorded inventory events and entered prices — no fabricated estimates.",
)

object InventoryAnalyticsEngine {
  fun compute(
    inventory: List<InventoryItem>,
    events: List<InventoryEventRecord>,
    purchases: List<PurchaseRecord>,
    locations: List<StorageLocation>,
    nowMs: Long = System.currentTimeMillis(),
  ): InventoryAnalyticsSnapshot {
    val activeItems = inventory.filter { !it.isArchived }
    val activeBatches = activeItems.flatMap { it.activeBatches }
    val validEvents = events.filter { !it.isUndone }
    val consumptionEvents = validEvents.filter {
      it.eventType in setOf(InventoryEventType.RECIPE_COOKING, InventoryEventType.MANUAL_CONSUMPTION, InventoryEventType.HOUSEHOLD_USE)
    }
    val wasteEvents = validEvents.filter { it.eventType == InventoryEventType.SPOILAGE_DISCARD }

    val spending = mutableMapOf<String, Double>()
    purchases.forEach { p ->
      val amt = p.totalPaid ?: p.lineItems.mapNotNull { it.unitPrice }.takeIf { it.isNotEmpty() }?.sum()
      if (amt != null && amt > 0.0) {
        spending[p.currencySymbol] = (spending[p.currencySymbol] ?: 0.0) + amt
      }
    }

    val locMap = locations.associateBy { it.id }
    val storageDist = activeBatches.groupingBy { batch ->
      locMap[batch.storageLocationId]?.name ?: batch.storageLocationId
    }.eachCount()

    val topUsed = consumptionEvents.groupingBy { it.itemDisplayName }
      .eachCount()
      .entries
      .sortedByDescending { it.value }
      .take(5)
      .map { it.key to it.value }

    return InventoryAnalyticsSnapshot(
      totalRecordedIngredients = activeItems.size,
      totalActiveBatches = activeBatches.size,
      recordedConsumptionEvents = consumptionEvents.size,
      recordedWasteEvents = wasteEvents.size,
      recordedSpendingByCurrency = spending,
      lowStockCount = activeItems.count { InventoryUnitAggregator.isLowStock(it) },
      approachingExpiryCount = activeBatches.count {
        val st = FreshnessIntelligence.evaluateBatchStatus(it, nowMs)
        st == InventoryFreshnessStatus.USE_SOON || st == InventoryFreshnessStatus.EXPIRED
      },
      categoryDistribution = activeItems.groupingBy { it.category }.eachCount(),
      storageDistribution = storageDist,
      topUsedIngredients = topUsed,
    )
  }
}

// --- 6. Search, Filter, Sort ---

object InventoryFilterEngine {
  fun apply(
    items: List<InventoryItem>,
    filter: InventoryFilterState,
    storageMap: Map<String, StorageLocation>,
    nowMs: Long = System.currentTimeMillis(),
  ): List<InventoryItem> {
    val q = filter.searchQuery.trim().lowercase()
    val batchQ = filter.batchCodeQuery.trim().lowercase()

    val filtered = items.filter { item ->
      if (!filter.includeArchived && item.isArchived) return@filter false
      val matchesName = q.isBlank() ||
        item.displayName.lowercase().contains(q) ||
        item.canonicalKey.contains(q) ||
        item.tags.any { it.lowercase().contains(q) } ||
        item.subCategory.lowercase().contains(q) ||
        item.batches.any { (it.productBrand ?: "").lowercase().contains(q) || (it.productName ?: "").lowercase().contains(q) }

      val matchesCategory = filter.category == null || item.category == filter.category
      val matchesStorage = filter.storageLocationId == null ||
        item.primaryStorageId == filter.storageLocationId ||
        item.activeBatches.any { it.storageLocationId == filter.storageLocationId }

      val matchesFreshness = filter.freshnessStatus == null ||
        item.activeBatches.any { FreshnessIntelligence.evaluateBatchStatus(it, nowMs) == filter.freshnessStatus }

      val matchesLowStock = !filter.lowStockOnly || InventoryUnitAggregator.isLowStock(item)
      val matchesOpened = filter.openedOnly == null || item.activeBatches.any { it.isOpened == filter.openedOnly }
      val matchesBatch = batchQ.isBlank() || item.activeBatches.any { it.batchLabel.lowercase().contains(batchQ) }
      val matchesPurchaseWindow = filter.purchasedWithinDays == null || item.activeBatches.any { b ->
        b.purchaseDateMillis != null && nowMs - b.purchaseDateMillis <= filter.purchasedWithinDays * 86_400_000L
      }

      matchesName && matchesCategory && matchesStorage && matchesFreshness && matchesLowStock && matchesOpened && matchesBatch && matchesPurchaseWindow
    }

    return when (filter.sortOption) {
      InventorySortOption.NAME -> filtered.sortedBy { it.displayName.lowercase() }
      InventorySortOption.CATEGORY -> filtered.sortedBy { it.category.label }
      InventorySortOption.EXPIRY -> filtered.sortedBy { item ->
        item.activeBatches.mapNotNull { it.expiryDateMillis ?: it.bestBeforeDateMillis }.minOrNull() ?: Long.MAX_VALUE
      }
      InventorySortOption.QUANTITY -> filtered.sortedByDescending { item ->
        InventoryUnitAggregator.aggregateItemStock(item).totalQuantity ?: -1.0
      }
      InventorySortOption.RECENTLY_ADDED -> filtered.sortedByDescending { it.createdAtMillis }
      InventorySortOption.STORAGE -> filtered.sortedBy { item ->
        storageMap[item.primaryStorageId]?.name ?: item.primaryStorageId
      }
    }
  }
}

// --- 7. Rule-Based Alerts & Automation Evaluator ---

object InventoryAlertAndAutomationEngine {
  fun defaultRules(): List<InventoryAutomationRule> = listOf(
    InventoryAutomationRule(
      id = "rule_expiry_reminder",
      name = "Expiry Approaching Reminder (≤ 3 days)",
      triggerType = AutomationTriggerType.EXPIRY_APPROACHING,
      actionType = AutomationActionType.CREATE_REMINDER,
      autoRunEnabled = true,
      isPaused = false,
      thresholdDaysOrPercent = 3,
    ),
    InventoryAutomationRule(
      id = "rule_low_stock_suggest",
      name = "Low Stock Shopping Suggestion",
      triggerType = AutomationTriggerType.LOW_STOCK,
      actionType = AutomationActionType.SUGGEST_SHOPPING_ITEM,
      autoRunEnabled = true,
      isPaused = false,
      thresholdDaysOrPercent = 1,
    ),
    InventoryAutomationRule(
      id = "rule_recipe_deduct_confirm",
      name = "Post-Cook Deduction Review",
      triggerType = AutomationTriggerType.RECIPE_COMPLETED,
      actionType = AutomationActionType.REQUEST_DEDUCTION_CONFIRMATION,
      autoRunEnabled = false, // High-risk inventory changes always require confirmation
      isPaused = false,
      thresholdDaysOrPercent = 0,
    ),
  )

  fun evaluateAlerts(
    inventory: List<InventoryItem>,
    existingAlerts: List<InventoryAlert>,
    prefs: InventoryNotificationPreferences,
    nowMs: Long = System.currentTimeMillis(),
    storageLocations: List<StorageLocation> = emptyList(),
  ): List<InventoryAlert> {
    if (prefs.quietHoursEnabled && isInQuietHours(prefs, nowMs)) {
      return existingAlerts.filter { !it.isDismissed && (it.snoozedUntilMillis == null || it.snoozedUntilMillis <= nowMs) }
    }
    val existingByDedup = existingAlerts.associateBy { it.dedupKey }
    val storageMap = storageLocations.associateBy { it.id }
    val generated = mutableListOf<InventoryAlert>()
    val expiryThreshold = prefs.alertDaysBeforeExpiry.coerceIn(1, 30)

    fun shouldKeepOrCreate(dedup: String): Boolean {
      val prev = existingByDedup[dedup] ?: return true
      if (prev.isDismissed) return false
      val snoozedUntil = prev.snoozedUntilMillis
      return snoozedUntil == null || snoozedUntil <= nowMs
    }

    inventory.filter { !it.isArchived }.forEach { item ->
      if (prefs.lowStockAlertsEnabled && InventoryUnitAggregator.isLowStock(item)) {
        val dedup = "low_stock:${item.id}"
        val prev = existingByDedup[dedup]
        if (shouldKeepOrCreate(dedup)) {
          generated.add(
            InventoryAlert(
              id = prev?.id ?: "alert_$dedup",
              dedupKey = dedup,
              type = InventoryAlertType.LOW_STOCK,
              priority = InventoryAlertPriority.MEDIUM,
              title = "Low stock: ${item.displayName}",
              message = "Current stock is at or below your minimum threshold.",
              inventoryItemId = item.id,
              createdAtMillis = prev?.createdAtMillis ?: nowMs,
              workspaceId = item.workspaceId,
              lastReviewedAtMillis = prev?.lastReviewedAtMillis,
            ),
          )
        }
      }

      item.activeBatches.forEach { batch ->
        val loc = storageMap[batch.storageLocationId]
        val assessed = com.example.core.safety.FoodFreshnessAssessmentEngine.assessBatch(
          itemName = item.displayName,
          category = item.category,
          batch = batch,
          storageLocation = loc,
          alertThresholdDays = expiryThreshold,
          nowMs = nowMs,
        )
        val status = FreshnessIntelligence.evaluateBatchStatus(batch, nowMs)
        val days = FreshnessIntelligence.daysUntilExpiry(batch, nowMs)

        if (assessed.assessedStatus == com.example.core.model.AssessedFreshnessStatus.NEEDS_INSPECTION) {
          val dedup = "inspect:${batch.id}"
          val prev = existingByDedup[dedup]
          if (shouldKeepOrCreate(dedup)) {
            generated.add(
              InventoryAlert(
                id = prev?.id ?: "alert_$dedup",
                dedupKey = dedup,
                type = InventoryAlertType.INSPECTION_REQUIRED,
                priority = InventoryAlertPriority.HIGH,
                title = "Inspect ${item.displayName}",
                message = assessed.recommendedAction,
                inventoryItemId = item.id,
                batchId = batch.id,
                createdAtMillis = prev?.createdAtMillis ?: nowMs,
                workspaceId = item.workspaceId,
                lastReviewedAtMillis = prev?.lastReviewedAtMillis,
              ),
            )
          }
        }

        if (prefs.expiryAlertsEnabled && (status == InventoryFreshnessStatus.EXPIRED || (days != null && days <= expiryThreshold))) {
          val dedup = "expiry:${batch.id}"
          val prev = existingByDedup[dedup]
          if (shouldKeepOrCreate(dedup)) {
            generated.add(
              InventoryAlert(
                id = prev?.id ?: "alert_$dedup",
                dedupKey = dedup,
                type = InventoryAlertType.EXPIRY_APPROACHING,
                priority = InventoryAlertPriority.HIGH,
                title = if (status == InventoryFreshnessStatus.EXPIRED) "${item.displayName} past recorded date" else "${item.displayName} approaching date",
                message = if (days != null && days < 0) "Recorded date passed ${-days}d ago (${batch.expiryDateSource.label}). Inspect before use." else "Date in ${days ?: 0} day(s) (${batch.expiryDateSource.label}).",
                inventoryItemId = item.id,
                batchId = batch.id,
                createdAtMillis = prev?.createdAtMillis ?: nowMs,
                workspaceId = item.workspaceId,
                lastReviewedAtMillis = prev?.lastReviewedAtMillis,
              ),
            )
          }
        } else if (prefs.openedPackageAlertsEnabled && batch.isOpened && status == InventoryFreshnessStatus.USE_SOON) {
          val dedup = "opened:${batch.id}"
          val prev = existingByDedup[dedup]
          if (shouldKeepOrCreate(dedup)) {
            generated.add(
              InventoryAlert(
                id = prev?.id ?: "alert_$dedup",
                dedupKey = dedup,
                type = InventoryAlertType.OPENED_PACKAGE,
                priority = InventoryAlertPriority.LOW,
                title = "Opened package: ${item.displayName}",
                message = "Opened ${assessed.daysSinceOpened ?: 0}d ago — consider using soon.",
                inventoryItemId = item.id,
                batchId = batch.id,
                createdAtMillis = prev?.createdAtMillis ?: nowMs,
                workspaceId = item.workspaceId,
                lastReviewedAtMillis = prev?.lastReviewedAtMillis,
              ),
            )
          }
        }

        if (prefs.storageReviewAlertsEnabled && assessed.missingOrInconsistentNote != null) {
          val dedup = "missing_date:${batch.id}"
          val prev = existingByDedup[dedup]
          if (shouldKeepOrCreate(dedup)) {
            generated.add(
              InventoryAlert(
                id = prev?.id ?: "alert_$dedup",
                dedupKey = dedup,
                type = InventoryAlertType.MISSING_DATE_INFO,
                priority = InventoryAlertPriority.MEDIUM,
                title = "Date check: ${item.displayName}",
                message = assessed.missingOrInconsistentNote,
                inventoryItemId = item.id,
                batchId = batch.id,
                createdAtMillis = prev?.createdAtMillis ?: nowMs,
                workspaceId = item.workspaceId,
                lastReviewedAtMillis = prev?.lastReviewedAtMillis,
              ),
            )
          }
        }

        if (prefs.storageReviewAlertsEnabled && loc?.type == com.example.core.model.StorageLocationType.FREEZER) {
          val storedAgeDays = ((nowMs - (batch.storageDateMillis ?: batch.createdAtMillis)) / 86_400_000L).toInt()
          if (storedAgeDays >= 60) {
            val dedup = "frozen_review:${batch.id}"
            val prev = existingByDedup[dedup]
            if (shouldKeepOrCreate(dedup)) {
              generated.add(
                InventoryAlert(
                  id = prev?.id ?: "alert_$dedup",
                  dedupKey = dedup,
                  type = InventoryAlertType.FROZEN_TRACKING,
                  priority = InventoryAlertPriority.LOW,
                  title = "Frozen quality review: ${item.displayName}",
                  message = "Stored in freezer for ${storedAgeDays}d — rotate or check packaging seal for freezer burn.",
                  inventoryItemId = item.id,
                  batchId = batch.id,
                  createdAtMillis = prev?.createdAtMillis ?: nowMs,
                  workspaceId = item.workspaceId,
                  lastReviewedAtMillis = prev?.lastReviewedAtMillis,
                ),
              )
            }
          }
        }
      }
    }

    return generated.sortedByDescending { it.priority.rank }
  }

  private fun isInQuietHours(prefs: InventoryNotificationPreferences, nowMs: Long): Boolean {
    val cal = Calendar.getInstance().apply { timeInMillis = nowMs }
    val hr = cal.get(Calendar.HOUR_OF_DAY)
    return if (prefs.quietStartHour > prefs.quietEndHour) {
      hr >= prefs.quietStartHour || hr < prefs.quietEndHour
    } else {
      hr in prefs.quietStartHour until prefs.quietEndHour
    }
  }
}

// --- 8. Cloud Sync Integration Point, Conflict Handling & Data Export ---

enum class ConflictResolutionChoice { KEEP_LOCAL, KEEP_REMOTE }

data class InventorySyncConflict(
  val itemId: String,
  val displayName: String,
  val localUpdatedAtMillis: Long,
  val remoteUpdatedAtMillis: Long,
  val localSummary: String,
  val remoteSummary: String,
)

sealed interface InventorySyncResult {
  data class Synced(val uploadedCount: Int, val downloadedCount: Int) : InventorySyncResult
  data class ConflictDetected(val conflicts: List<InventorySyncConflict>) : InventorySyncResult
  data class NotConfiguredGuestOnly(val message: String) : InventorySyncResult
}

interface InventorySyncProvider {
  val isConfigured: Boolean
  suspend fun syncWithCloud(
    localItems: List<InventoryItem>,
    resolutions: Map<String, ConflictResolutionChoice> = emptyMap(),
  ): InventorySyncResult
}

class LocalOnlyGuestSyncProvider : InventorySyncProvider {
  override val isConfigured: Boolean = false
  override suspend fun syncWithCloud(
    localItems: List<InventoryItem>,
    resolutions: Map<String, ConflictResolutionChoice>,
  ): InventorySyncResult = InventorySyncResult.NotConfiguredGuestOnly(
    "Cloud backup awaits backend authentication & deployment. Guest local-first storage is active with ${localItems.size} item(s).",
  )
}

object InventoryConflictResolver {
  fun resolveConflicts(
    localItems: List<InventoryItem>,
    remoteItems: List<InventoryItem>,
    userChoices: Map<String, ConflictResolutionChoice> = emptyMap(),
  ): Pair<List<InventoryItem>, List<InventorySyncConflict>> {
    val localMap = localItems.associateBy { it.id }
    val remoteMap = remoteItems.associateBy { it.id }
    val allIds = (localMap.keys + remoteMap.keys).distinct()
    val resolved = mutableListOf<InventoryItem>()
    val pendingConflicts = mutableListOf<InventorySyncConflict>()

    for (id in allIds) {
      val local = localMap[id]
      val remote = remoteMap[id]
      when {
        local != null && remote == null -> resolved.add(local)
        local == null && remote != null -> resolved.add(remote)
        local != null && remote != null -> {
          if (local.updatedAtMillis == remote.updatedAtMillis && local.displayName == remote.displayName) {
            resolved.add(local)
          } else {
            when (userChoices[id]) {
              ConflictResolutionChoice.KEEP_LOCAL -> resolved.add(local)
              ConflictResolutionChoice.KEEP_REMOTE -> resolved.add(remote)
              null -> {
                pendingConflicts.add(
                  InventorySyncConflict(
                    itemId = id,
                    displayName = local.displayName,
                    localUpdatedAtMillis = local.updatedAtMillis,
                    remoteUpdatedAtMillis = remote.updatedAtMillis,
                    localSummary = "${local.batches.size} batch(es)",
                    remoteSummary = "${remote.batches.size} batch(es)",
                  ),
                )
                // Preserve local copy safely until user picks a resolution
                resolved.add(local)
              }
            }
          }
        }
      }
    }
    return resolved to pendingConflicts
  }
}
