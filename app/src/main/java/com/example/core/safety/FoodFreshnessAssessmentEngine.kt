package com.example.core.safety

import com.example.core.model.AssessedFreshnessStatus
import com.example.core.model.DateConfidenceTier
import com.example.core.model.ExpiryDateSource
import com.example.core.model.FreshnessAssessmentOutput
import com.example.core.model.FreshnessObservationTag
import com.example.core.model.InventoryCategory
import com.example.core.model.InventoryFreshnessStatus
import com.example.core.model.InventoryPackageBatch
import com.example.core.model.StorageLocation
import com.example.core.model.StorageLocationType
import kotlin.math.floor

/**
 * Deterministic freshness & safety assessment engine.
 * Enforces strict food-safety guardrails:
 * - Never converts an estimated window into a verified printed/user date.
 * - Never assumes passed Best-Before automatically means unsafe, nor that visual cues alone guarantee safety.
 * - Flags questionable odors, mold, swollen packaging, or unrefrigerated perishables for inspection/discard without recommending tasting.
 */
object FoodFreshnessAssessmentEngine {
  private const val ONE_DAY_MS = 86_400_000L

  fun assessBatch(
    itemName: String,
    category: InventoryCategory,
    batch: InventoryPackageBatch,
    storageLocation: StorageLocation?,
    alertThresholdDays: Int = 3,
    nowMs: Long = System.currentTimeMillis(),
  ): FreshnessAssessmentOutput {
    val factors = mutableListOf<String>()
    val effectiveUseBy = batch.useByDateMillis
      ?: if (batch.expiryDateMillis != null && batch.bestBeforeDateMillis == null && batch.expiryDateSource != ExpiryDateSource.ESTIMATED_GUIDANCE) {
        batch.expiryDateMillis
      } else null
    val effectiveBestBefore = batch.bestBeforeDateMillis
      ?: if (batch.expiryDateSource == ExpiryDateSource.ESTIMATED_GUIDANCE) batch.expiryDateMillis else null

    val daysToUseBy = effectiveUseBy?.let { floor((it - nowMs).toDouble() / ONE_DAY_MS).toInt() }
    val daysToBestBefore = effectiveBestBefore?.let { floor((it - nowMs).toDouble() / ONE_DAY_MS).toInt() }
    val daysSinceOpened = batch.openingDateMillis?.let { ((nowMs - it) / ONE_DAY_MS).toInt().coerceAtLeast(0) }

    val primaryDateSource = when {
      effectiveUseBy != null && batch.useByDateSource != ExpiryDateSource.NONE_PROVIDED -> batch.useByDateSource
      effectiveUseBy != null -> batch.expiryDateSource
      effectiveBestBefore != null && batch.bestBeforeDateSource != ExpiryDateSource.NONE_PROVIDED -> batch.bestBeforeDateSource
      else -> batch.expiryDateSource
    }
    val dateConfidence = resolveDateConfidence(batch, primaryDateSource, effectiveUseBy ?: effectiveBestBefore)
    val isEstimatedOnly = dateConfidence == DateConfidenceTier.ESTIMATED_GUIDANCE ||
      primaryDateSource == ExpiryDateSource.ESTIMATED_GUIDANCE

    val storageType = storageLocation?.type ?: when {
      batch.storageLocationId.contains("fridge", ignoreCase = true) -> StorageLocationType.REFRIGERATOR
      batch.storageLocationId.contains("freezer", ignoreCase = true) -> StorageLocationType.FREEZER
      batch.storageLocationId.contains("pantry", ignoreCase = true) -> StorageLocationType.PANTRY
      else -> null
    }
    val isFrozen = storageType == StorageLocationType.FREEZER
    val isRoomTemp = storageType != null &&
      storageType in setOf(StorageLocationType.PANTRY, StorageLocationType.CABINET, StorageLocationType.SHELF, StorageLocationType.RACK)

    // Check missing or inconsistent dates
    val hasDateConflict = when {
      batch.purchaseDateMillis != null && effectiveUseBy != null && effectiveUseBy < batch.purchaseDateMillis -> true
      batch.purchaseDateMillis != null && effectiveBestBefore != null && effectiveBestBefore < batch.purchaseDateMillis -> true
      effectiveUseBy != null && effectiveBestBefore != null && effectiveBestBefore > effectiveUseBy -> false
      else -> false
    }
    val missingDateForPerishable = effectiveUseBy == null && effectiveBestBefore == null &&
      FoodSafetyReferenceCatalog.isRoomTempSensitivePerishable(category)

    val missingOrInconsistentNote = when {
      hasDateConflict -> "Recorded date precedes purchase date — double-check printed label."
      missingDateForPerishable -> "Perishable item without a recorded Use-By or Best-Before date."
      effectiveUseBy == null && effectiveBestBefore == null && batch.estimatedFreshnessWindowDays != null ->
        "Showing an estimated ${batch.estimatedFreshnessWindowDays}-day quality window only (not a verified expiry date)."
      else -> null
    }

    // Check adverse observations & package integrity
    val obsTags = batch.userObservationTags.mapNotNull { raw ->
      runCatching { FreshnessObservationTag.valueOf(raw) }.getOrNull()
    }
    val hasCriticalObservation = obsTags.any {
      it in setOf(
        FreshnessObservationTag.UNUSUAL_ODOR,
        FreshnessObservationTag.MOLD_OR_SLIME,
        FreshnessObservationTag.BULGING_OR_COMPROMISED_PACK,
      )
    } || batch.freshnessStatus == InventoryFreshnessStatus.POSSIBLE_SPOILAGE ||
      batch.packageConditionNote.contains("swollen", ignoreCase = true) ||
      batch.packageConditionNote.contains("damaged", ignoreCase = true) ||
      batch.packageConditionNote.contains("leak", ignoreCase = true)

    val hasModerateObservation = obsTags.any {
      it in setOf(
        FreshnessObservationTag.WILTING_SOFTENING,
        FreshnessObservationTag.DISCOLORATION,
        FreshnessObservationTag.FREEZER_BURN,
      )
    }

    val perishableStoredAtRoomTemp = isRoomTemp && FoodSafetyReferenceCatalog.isRoomTempSensitivePerishable(category)
    if (perishableStoredAtRoomTemp) {
      factors.add("${category.label} logged under ${storageLocation?.name ?: storageType.label} — requires cold storage unless shelf-stable.")
    }
    if (batch.isOpened) {
      factors.add(
        if (daysSinceOpened != null) "Opened $daysSinceOpened day(s) ago" else "Package marked opened",
      )
    }
    if (isFrozen) {
      factors.add("Frozen storage slows bacterial growth; track texture & freezer-burn quality.")
    }
    if (dateConfidence == DateConfidenceTier.AI_EXTRACTED_UNCONFIRMED) {
      factors.add("Date was AI-extracted — verify physically on the package.")
    }
    if (isEstimatedOnly) {
      factors.add("Estimated freshness window only — never treated as a verified expiry date.")
    }
    obsTags.filter { it.indicatesConcern }.forEach { factors.add("Observation: ${it.label}") }
    if (batch.packageConditionNote.isNotBlank()) {
      factors.add("Package note: ${batch.packageConditionNote}")
    }

    // Determine AssessedFreshnessStatus & conservative recommendation
    val threshold = alertThresholdDays.coerceIn(1, 30)
    val (status, legacy, action) = when {
      hasCriticalObservation -> Triple(
        AssessedFreshnessStatus.NEEDS_INSPECTION,
        InventoryFreshnessStatus.POSSIBLE_SPOILAGE,
        "Adverse safety signs noted (odor, mold, or package damage). Do not taste to test — discard safely if food safety is doubtful.",
      )
      perishableStoredAtRoomTemp && !batch.storageConditionNote.contains("shelf-stable", ignoreCase = true) -> Triple(
        AssessedFreshnessStatus.NEEDS_INSPECTION,
        InventoryFreshnessStatus.UNABLE_TO_ASSESS,
        "Verify whether this item is shelf-stable UHT/canned or move/discard if perishable food sat at room temperature.",
      )
      batch.isMarkedForDisposal -> Triple(
        AssessedFreshnessStatus.NEEDS_INSPECTION,
        InventoryFreshnessStatus.POSSIBLE_SPOILAGE,
        "Marked for disposal review — confirm disposal reason or restore if still intact.",
      )
      daysToUseBy != null && daysToUseBy < 0 -> Triple(
        AssessedFreshnessStatus.PAST_DATE,
        InventoryFreshnessStatus.EXPIRED,
        "Past recorded Use-By date (${-daysToUseBy}d ago). Safety-critical dates should not be stretched — inspect storage history or discard.",
      )
      daysToBestBefore != null && daysToBestBefore < 0 && !isFrozen -> Triple(
        AssessedFreshnessStatus.PAST_DATE,
        InventoryFreshnessStatus.EXPIRED,
        "Past recorded Best-Before quality date (${-daysToBestBefore}d ago). Passing Best-Before does not automatically mean unsafe, but inspect package integrity, aroma, and storage history before deciding.",
      )
      hasDateConflict -> Triple(
        AssessedFreshnessStatus.FRESHNESS_UNCERTAIN,
        InventoryFreshnessStatus.UNABLE_TO_ASSESS,
        "Verify package dates physically because recorded dates appear inconsistent.",
      )
      missingDateForPerishable && batch.purchaseDateMillis != null &&
        ((nowMs - batch.purchaseDateMillis) / ONE_DAY_MS) >= 4 && !isFrozen -> Triple(
        AssessedFreshnessStatus.NEEDS_INSPECTION,
        InventoryFreshnessStatus.MAY_BE_AGING,
        "Perishable item without a printed date has been stored ${((nowMs - batch.purchaseDateMillis) / ONE_DAY_MS)}d. Inspect carefully before cooking.",
      )
      missingDateForPerishable && !isFrozen -> Triple(
        AssessedFreshnessStatus.FRESHNESS_UNCERTAIN,
        InventoryFreshnessStatus.UNABLE_TO_ASSESS,
        "No Use-By or Best-Before date recorded for perishable item — enter printed label date or inspect closely.",
      )
      hasModerateObservation -> Triple(
        AssessedFreshnessStatus.NEEDS_INSPECTION,
        InventoryFreshnessStatus.MAY_BE_AGING,
        "Quality signs (wilting, discoloration, or freezer burn) noted — inspect and prioritize using soon if intact.",
      )
      daysToUseBy != null && daysToUseBy <= threshold -> Triple(
        AssessedFreshnessStatus.USE_SOON,
        InventoryFreshnessStatus.USE_SOON,
        "Within $daysToUseBy day(s) of recorded Use-By date — prioritize in recipes or freeze if suitable before the date passes.",
      )
      daysToBestBefore != null && daysToBestBefore <= threshold && !isFrozen -> Triple(
        AssessedFreshnessStatus.USE_SOON,
        InventoryFreshnessStatus.USE_SOON,
        "Approaching Best-Before quality date (${daysToBestBefore}d left) — prioritize for best texture and flavor.",
      )
      batch.isOpened && category in setOf(InventoryCategory.MEAT, InventoryCategory.SEAFOOD, InventoryCategory.DAIRY, InventoryCategory.LEFTOVERS) &&
        (daysSinceOpened == null || daysSinceOpened >= 2) && !isFrozen -> Triple(
        AssessedFreshnessStatus.USE_SOON,
        InventoryFreshnessStatus.USE_SOON,
        "Opened refrigerated item${daysSinceOpened?.let { " (${it}d opened)" }.orEmpty()} — follow printed 'use within X days after opening' instructions.",
      )
      effectiveUseBy == null && effectiveBestBefore == null && batch.estimatedFreshnessWindowDays != null &&
        batch.purchaseDateMillis != null -> {
        val elapsed = ((nowMs - batch.purchaseDateMillis) / ONE_DAY_MS).toInt()
        val remaining = batch.estimatedFreshnessWindowDays - elapsed
        when {
          remaining < 0 -> Triple(
            AssessedFreshnessStatus.FRESHNESS_UNCERTAIN,
            InventoryFreshnessStatus.MAY_BE_AGING,
            "Estimated ${batch.estimatedFreshnessWindowDays}-day freshness window has elapsed (${elapsed}d since purchase). Inspect carefully.",
          )
          remaining <= threshold -> Triple(
            AssessedFreshnessStatus.USE_SOON,
            InventoryFreshnessStatus.USE_SOON,
            "Estimated freshness window (~${remaining}d left) is nearing completion — plan a meal soon.",
          )
          else -> Triple(
            AssessedFreshnessStatus.FRESH,
            InventoryFreshnessStatus.FRESH_LOOKING,
            "Within estimated ${batch.estimatedFreshnessWindowDays}-day quality window ($elapsed day(s) stored).",
          )
        }
      }
      dateConfidence == DateConfidenceTier.AI_EXTRACTED_UNCONFIRMED -> Triple(
        AssessedFreshnessStatus.FRESHNESS_UNCERTAIN,
        InventoryFreshnessStatus.UNABLE_TO_ASSESS,
        "Confirm AI-extracted date against the physical package before relying on reminders.",
      )
      batch.freshnessStatus == InventoryFreshnessStatus.UNABLE_TO_ASSESS && effectiveUseBy == null && effectiveBestBefore == null -> Triple(
        AssessedFreshnessStatus.FRESHNESS_UNCERTAIN,
        InventoryFreshnessStatus.UNABLE_TO_ASSESS,
        "Add purchase/opening/expiry date when available for accurate freshness tracking.",
      )
      else -> Triple(
        AssessedFreshnessStatus.FRESH,
        InventoryFreshnessStatus.FRESH_LOOKING,
        if (isFrozen) "Stored frozen — monitor freezer seal quality and rotation." else "No urgent freshness concerns recorded.",
      )
    }

    return FreshnessAssessmentOutput(
      batchId = batch.id,
      itemName = itemName,
      assessedStatus = status,
      legacyFreshnessStatus = legacy,
      dateConfidence = dateConfidence,
      daysUntilUseBy = daysToUseBy,
      daysUntilBestBefore = daysToBestBefore,
      daysSinceOpened = daysSinceOpened,
      isEstimatedWindowOnly = isEstimatedOnly,
      hasDateConflict = hasDateConflict,
      missingOrInconsistentNote = missingOrInconsistentNote,
      contributingFactors = factors.distinct(),
      recommendedAction = action,
    )
  }

  private fun resolveDateConfidence(
    batch: InventoryPackageBatch,
    source: ExpiryDateSource,
    hasAnyDateMillis: Long?,
  ): DateConfidenceTier = when {
    hasAnyDateMillis == null && batch.estimatedFreshnessWindowDays != null -> DateConfidenceTier.ESTIMATED_GUIDANCE
    hasAnyDateMillis == null -> DateConfidenceTier.MISSING_OR_UNCERTAIN
    source == ExpiryDateSource.PRINTED_LABEL -> DateConfidenceTier.HIGH_PRINTED_VERIFIED
    source == ExpiryDateSource.USER_ENTERED -> DateConfidenceTier.USER_CONFIRMED
    source == ExpiryDateSource.AI_EXTRACTED -> DateConfidenceTier.AI_EXTRACTED_UNCONFIRMED
    source == ExpiryDateSource.ESTIMATED_GUIDANCE -> DateConfidenceTier.ESTIMATED_GUIDANCE
    else -> runCatching { DateConfidenceTier.valueOf(batch.dateConfidenceName) }.getOrDefault(DateConfidenceTier.MISSING_OR_UNCERTAIN)
  }
}
