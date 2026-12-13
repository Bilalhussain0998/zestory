package com.example.core.safety

import com.example.core.ai.config.AiOperatingMode
import com.example.core.model.FoodRecallNotice
import com.example.core.model.InventoryItem
import com.example.core.model.InventoryPackageBatch
import com.example.core.model.RecallMatchConfidence
import com.example.core.model.RecallStatus
import com.example.core.model.RecallVerificationRecord

interface FoodRecallProvider {
  val providerName: String
  val isConfigured: Boolean
  val isRealTimeMonitoring: Boolean
  val statusMessage: String
  suspend fun fetchActiveRecallNotices(regionCode: String): List<FoodRecallNotice>
}

class UnconfiguredFoodRecallProvider : FoodRecallProvider {
  override val providerName: String = "Official Recall Feed (Not Configured)"
  override val isConfigured: Boolean = false
  override val isRealTimeMonitoring: Boolean = false
  override val statusMessage: String =
    "Live official recall monitoring (FDA / USDA / FSA / EFSA) awaits backend source configuration. Local alerts do not represent real-time recall surveillance."

  override suspend fun fetchActiveRecallNotices(regionCode: String): List<FoodRecallNotice> = emptyList()
}

class DemoSimulatedFoodRecallProvider : FoodRecallProvider {
  override val providerName: String = "Demo Simulated Recall Sample Feed"
  override val isConfigured: Boolean = true
  override val isRealTimeMonitoring: Boolean = false
  override val statusMessage: String =
    "Simulated demo recall sample active — NOT live official FDA/USDA/EFSA recall monitoring."

  override suspend fun fetchActiveRecallNotices(regionCode: String): List<FoodRecallNotice> = listOf(
    FoodRecallNotice(
      recallId = "demo_rec_milk_001",
      productName = "Organic Whole Milk (Demo)",
      brandName = "Demo Creamery",
      barcodeOrGtin = "004119601012",
      affectedLotCodes = listOf("LOT-DEMO-99", "B442"),
      reasonSummary = "[Simulated Sample] Undeclared trace testing alert for demonstration only.",
      advisoryAction = "Check physical carton lot number before confirming if affected.",
      sourceAttribution = "Simulated Demo Feed (Testing Only — Not an Actual Recall)",
      publishedAtLabel = "2026-12-01 (Demo)",
      regionCode = regionCode,
      isSimulatedDemo = true,
    ),
  )
}

object FoodRecallMatchingEngine {
  fun recallProviderForMode(mode: AiOperatingMode): FoodRecallProvider =
    if (mode == AiOperatingMode.DEMO_SIMULATED) DemoSimulatedFoodRecallProvider()
    else UnconfiguredFoodRecallProvider()

  fun evaluateInventoryAgainstNotices(
    inventory: List<InventoryItem>,
    notices: List<FoodRecallNotice>,
    existingVerifications: List<RecallVerificationRecord>,
    nowMs: Long = System.currentTimeMillis(),
  ): List<RecallVerificationRecord> {
    if (notices.isEmpty()) return emptyList()
    val existingByKey = existingVerifications.associateBy { "${it.batchId}:${it.recallId}" }
    val results = mutableListOf<RecallVerificationRecord>()

    inventory.filter { !it.isArchived }.forEach { item ->
      item.activeBatches.forEach { batch ->
        notices.forEach { notice ->
          val confidence = matchBatchToNotice(item, batch, notice)
          if (confidence != RecallMatchConfidence.NONE) {
            val key = "${batch.id}:${notice.recallId}"
            val prev = existingByKey[key]
            results.add(
              RecallVerificationRecord(
                id = prev?.id ?: "rcver_${batch.id}_${notice.recallId}",
                inventoryItemId = item.id,
                batchId = batch.id,
                itemDisplayName = item.displayName,
                recallId = notice.recallId,
                recallTitle = "${notice.brandName} — ${notice.productName}",
                recallReason = notice.reasonSummary,
                sourceAttribution = notice.sourceAttribution,
                status = prev?.status ?: RecallStatus.POTENTIAL_MATCH_NEEDS_REVIEW,
                matchConfidence = confidence,
                lastCheckedAtMillis = nowMs,
                verifiedByMemberName = prev?.verifiedByMemberName,
                notes = prev?.notes ?: notice.advisoryAction,
              ),
            )
          }
        }
      }
    }
    return results
  }

  fun matchBatchToNotice(
    item: InventoryItem,
    batch: InventoryPackageBatch,
    notice: FoodRecallNotice,
  ): RecallMatchConfidence {
    val batchBarcode = batch.barcode?.trim()?.takeIf { it.isNotBlank() }
    val noticeBarcode = notice.barcodeOrGtin?.trim()?.takeIf { it.isNotBlank() }
    val lotMatch = batch.batchLabel.isNotBlank() &&
      notice.affectedLotCodes.any { it.equals(batch.batchLabel.trim(), ignoreCase = true) }

    if (batchBarcode != null && noticeBarcode != null && batchBarcode == noticeBarcode) {
      return if (lotMatch || notice.affectedLotCodes.isEmpty()) {
        RecallMatchConfidence.EXACT_BARCODE_LOT
      } else {
        RecallMatchConfidence.BRAND_PRODUCT_TEXT
      }
    }

    val prodText = listOfNotNull(batch.productName, item.displayName).joinToString(" ").lowercase()
    val brandMatch = !batch.productBrand.isNullOrBlank() &&
      notice.brandName.contains(batch.productBrand, ignoreCase = true)
    val nameTokens = notice.productName.lowercase().split(Regex("\\s+")).filter { it.length >= 4 }
    val nameHit = nameTokens.count { prodText.contains(it) }

    return when {
      brandMatch && nameHit >= 1 -> RecallMatchConfidence.BRAND_PRODUCT_TEXT
      nameHit >= 2 -> RecallMatchConfidence.LOW_CONFIDENCE_TEXT
      else -> RecallMatchConfidence.NONE
    }
  }
}
