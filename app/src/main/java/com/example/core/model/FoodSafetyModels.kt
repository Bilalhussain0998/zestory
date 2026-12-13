package com.example.core.model

enum class DateConfidenceTier(val label: String, val isVerifiedSource: Boolean) {
  HIGH_PRINTED_VERIFIED("Printed Manufacturer Date", true),
  USER_CONFIRMED("User Entered / Confirmed", true),
  AI_EXTRACTED_UNCONFIRMED("AI-Extracted — Needs Verification", false),
  ESTIMATED_GUIDANCE("Estimated Freshness Window", false),
  MISSING_OR_UNCERTAIN("Date Missing or Uncertain", false),
}

enum class AssessedFreshnessStatus(val label: String, val needsAttention: Boolean) {
  FRESH("Fresh", false),
  USE_SOON("Use Soon", true),
  FRESHNESS_UNCERTAIN("Freshness Uncertain", true),
  PAST_DATE("Past Recorded Date", true),
  NEEDS_INSPECTION("Needs Inspection", true),
}

enum class FreshnessObservationTag(val label: String, val indicatesConcern: Boolean) {
  NORMAL_APPEARANCE("Looks normal", false),
  WILTING_SOFTENING("Wilting or softening", true),
  DISCOLORATION("Discoloration or bruising", true),
  UNUSUAL_ODOR("Unusual odor noted", true),
  BULGING_OR_COMPROMISED_PACK("Package swollen / damaged", true),
  MOLD_OR_SLIME("Visible mold or slime", true),
  FREEZER_BURN("Freezer burn / ice crystals", true),
}

enum class PackageIntegrityState(val label: String) {
  SEALED("Unopened / Sealed"),
  OPENED("Opened"),
  RESEALED_AIRTIGHT("Transferred to Airtight Container"),
  DAMAGED_OR_COMPROMISED("Damaged / Compromised Seal"),
  UNKNOWN("Unknown"),
}

data class FreshnessAssessmentOutput(
  val batchId: String,
  val itemName: String,
  val assessedStatus: AssessedFreshnessStatus,
  val legacyFreshnessStatus: InventoryFreshnessStatus,
  val dateConfidence: DateConfidenceTier,
  val daysUntilUseBy: Int?,
  val daysUntilBestBefore: Int?,
  val daysSinceOpened: Int?,
  val isEstimatedWindowOnly: Boolean,
  val hasDateConflict: Boolean,
  val missingOrInconsistentNote: String?,
  val contributingFactors: List<String>,
  val recommendedAction: String,
  val safetyGuardrailNotice: String =
    "Date labels and visual cues are guidance only. Visual appearance alone cannot prove safety. If in doubt, do not taste — inspect safely or discard.",
)

enum class StorageZoneType(val label: String, val referenceTempRange: String) {
  REFRIGERATOR("Refrigerator (General)", "Reference: <= 4 C / 40 F"),
  FRIDGE_CRISPER("Fridge Crisper Drawer", "High humidity for leafy produce"),
  FRIDGE_RAW_BOTTOM("Fridge Bottom Shelf (Raw Meat/Fish)", "Keep sealed below ready-to-eat foods"),
  FREEZER("Freezer", "Reference: <= -18 C / 0 F"),
  PANTRY_COOL_DARK("Pantry (Cool & Dry)", "Away from heat, light & moisture"),
  ROOM_TEMPERATURE("Room Temperature Counter", "Cool spot away from direct sun"),
}

data class FoodSafetyReferenceEntry(
  val id: String,
  val title: String,
  val categories: List<InventoryCategory>,
  val recommendedZone: StorageZoneType,
  val unopenedGuidance: String,
  val openedGuidance: String,
  val containerRecommendation: String,
  val crossContaminationNote: String,
  val sourceAttribution: String,
  val lastReviewedDate: String,
  val regionNotes: String = "US FDA / USDA FoodSafety.gov general consumer reference (regional rules may vary).",
  val isStaticBundledReference: Boolean = true,
  val disclaimer: String =
    "General educational storage reference — always follow printed manufacturer instructions on packaged food.",
)

enum class WasteReason(val label: String, val countsAsAvoidableWaste: Boolean) {
  DISCARDED("Discarded", true),
  SPOILED("Spoiled / Quality Degraded", true),
  DAMAGED("Damaged Package / Spilled", true),
  EXPIRED_AND_DISCARDED("Past Date & Discarded", true),
  DONATED("Donated / Shared", false),
  USED_COMPLETELY("Used Completely", false),
  OTHER("Other Disposal", true),
}

data class FoodWasteRecord(
  val id: String,
  val inventoryItemId: String? = null,
  val batchId: String? = null,
  val leftoverId: String? = null,
  val itemName: String,
  val canonicalKey: String,
  val category: InventoryCategory,
  val reason: WasteReason,
  val disposedQuantity: Double?,
  val unit: String = "",
  val estimatedFinancialLoss: Double? = null,
  val currencySymbol: String = "$",
  val isFinancialImpactEstimate: Boolean = true,
  val isUserConfirmed: Boolean = true,
  val notes: String = "",
  val workspaceId: String? = null,
  val recordedByMemberId: String? = null,
  val recordedByMemberName: String? = null,
  val recordedAtMillis: Long = System.currentTimeMillis(),
)

enum class LeftoverStorageMethod(val label: String) {
  REFRIGERATED("Refrigerated"),
  FROZEN("Frozen"),
  ROOM_TEMPERATURE("Room Temp (Short Holding)"),
  OTHER("Other"),
}

data class ReheatingLogEntry(
  val timestampMillis: Long,
  val method: String,
  val temperatureConfirmed: Boolean,
  val notes: String = "",
)

data class LeftoverRecord(
  val id: String,
  val title: String,
  val sourceRecipeId: String? = null,
  val sourceRecipeTitle: String? = null,
  val sourceMealPlanId: String? = null,
  val preparedAtMillis: Long,
  val storageLocationId: String = "loc_fridge",
  val storageMethod: LeftoverStorageMethod = LeftoverStorageMethod.REFRIGERATED,
  val containerInfo: String = "Shallow airtight container",
  val initialServings: Double,
  val remainingServings: Double,
  val unit: String = "servings",
  val qualityWindowDaysEstimate: Int? = null,
  val reviewByMillis: Long? = null,
  val isConfirmedConsumed: Boolean = false,
  val isConfirmedDiscarded: Boolean = false,
  val reheatingHistory: List<ReheatingLogEntry> = emptyList(),
  val handlingGuidanceNote: String =
    "Cool cooked foods promptly in shallow covered containers and refrigerate/freeze within conservative food safety limits. Reheating improves serving quality but does not reverse spoilage or toxins if food was mishandled.",
  val workspaceId: String? = null,
  val ownerMemberId: String? = null,
  val ownerMemberName: String? = null,
  val updatedAtMillis: Long = System.currentTimeMillis(),
) {
  val isActive: Boolean
    get() = !isConfirmedConsumed && !isConfirmedDiscarded && remainingServings > 0.0
}

enum class WasteRecommendationType(val label: String) {
  PRIORITY_RECIPE("Use-Soon Recipe"),
  LEFTOVER_REUSE("Leftover Reuse"),
  MEAL_PLAN_ADJUSTMENT("Meal Plan Shift"),
  SUBSTITUTION_IDEA("Ingredient Swap"),
  BATCH_PREP("Batch Prep / Preserve"),
  BETTER_STORAGE("Storage Improvement"),
  SHOPPING_ADJUSTMENT("Buy Smaller Qty"),
  FREEZE_SUITABLE("Freeze to Extend Quality"),
}

data class WasteReductionRecommendation(
  val id: String,
  val type: WasteRecommendationType,
  val title: String,
  val explanation: String,
  val priorityScore: Int,
  val targetIngredientNames: List<String>,
  val relatedRecipeId: String? = null,
  val relatedInventoryItemId: String? = null,
  val isEstimate: Boolean = true,
  val allergyCheckedSafe: Boolean = true,
  val isAiSuggested: Boolean = false,
  val disclaimer: String = "Recommendation prioritizes items needing attention without overriding allergy/diet rules or safety inspections.",
)

enum class RecallStatus(val label: String) {
  UNVERIFIED_OFFLINE("No Live Recall Source Configured"),
  NO_KNOWN_MATCH("No Match in Active Feed"),
  POTENTIAL_MATCH_NEEDS_REVIEW("Potential Recall Match — Verify Lot"),
  CONFIRMED_AFFECTED("User Confirmed Affected"),
  USER_DISMISSED_NOT_AFFECTED("Verified Not Affected (Different Lot/UPC)"),
}

enum class RecallMatchConfidence(val label: String) {
  EXACT_BARCODE_LOT("Barcode + Batch/Lot Match"),
  BRAND_PRODUCT_TEXT("Brand & Product Name Similarity"),
  LOW_CONFIDENCE_TEXT("Partial Name Match Only"),
  NONE("No Match"),
}

data class FoodRecallNotice(
  val recallId: String,
  val productName: String,
  val brandName: String,
  val barcodeOrGtin: String? = null,
  val affectedLotCodes: List<String> = emptyList(),
  val reasonSummary: String,
  val advisoryAction: String,
  val sourceAttribution: String,
  val publishedAtLabel: String,
  val regionCode: String = "US",
  val isSimulatedDemo: Boolean = false,
)

data class RecallVerificationRecord(
  val id: String,
  val inventoryItemId: String,
  val batchId: String,
  val itemDisplayName: String,
  val recallId: String,
  val recallTitle: String,
  val recallReason: String,
  val sourceAttribution: String,
  val status: RecallStatus,
  val matchConfidence: RecallMatchConfidence,
  val lastCheckedAtMillis: Long,
  val verifiedByMemberName: String? = null,
  val notes: String = "",
)

data class FoodSafetyAuditEntry(
  val id: String,
  val actionType: String,
  val targetItemId: String? = null,
  val targetBatchId: String? = null,
  val summary: String,
  val actorMemberName: String? = null,
  val workspaceId: String? = null,
  val createdAtMillis: Long = System.currentTimeMillis(),
)

data class FoodWasteAnalyticsSnapshot(
  val totalConfirmedWasteRecords: Int = 0,
  val avoidableWasteCount: Int = 0,
  val completelyUsedOrDonatedCount: Int = 0,
  val wasteByReason: Map<WasteReason, Int> = emptyMap(),
  val topWastedIngredients: List<Pair<String, Int>> = emptyList(),
  val measuredFinancialLossByCurrency: Map<String, Double> = emptyMap(),
  val estimatedFinancialLossNote: String = "Financial loss is shown only from recorded purchase prices when available.",
  val estimatedWastePreventedUsesCount: Int = 0,
  val leftoversUtilizedCount: Int = 0,
  val leftoversDiscardedCount: Int = 0,
  val analyticsDisclaimer: String =
    "Measured counts reflect user-confirmed logs only; financial estimates use available purchase records and do not fabricate unrecorded prices.",
)
