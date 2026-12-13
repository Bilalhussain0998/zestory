package com.example.core.model

enum class IngredientCategory(val displayName: String) {
  PRODUCE("Produce"),
  DAIRY("Dairy"),
  MEAT_SEAFOOD("Meat & Seafood"),
  PANTRY("Pantry"),
  BAKERY("Bakery"),
  FROZEN("Frozen"),
  BEVERAGES("Beverages"),
  OTHER("Other"),
}

enum class ConfidenceTier(val label: String) {
  HIGH("Confirmed match"),
  NEEDS_CONFIRMATION("Possible match — tap to confirm"),
  UNCERTAIN("Uncertain — identify manually"),
}

enum class FreshnessObservation(val label: String, val disclaimer: String) {
  FRESH_LOOKING("Fresh-looking", "Visual cue only — always inspect smell and texture."),
  MAY_BE_AGING("May be aging", "Visual cue only — check before cooking."),
  POSSIBLE_SPOILAGE("Possible spoilage signs", "Do not rely on camera checks alone for food safety."),
  UNABLE_TO_ASSESS("Unable to assess", "Insufficient visual detail to estimate freshness."),
}

enum class DetectionSource {
  CAMERA_VISION,
  PACKAGED_LABEL,
  MANUAL_ENTRY,
  DEMO_SAMPLE,
}

data class PackagedFoodInfo(
  val productName: String?,
  val extractedIngredients: List<String>,
  val extractionConfidence: Float,
  val isReadable: Boolean,
)

data class DetectedIngredient(
  val id: String,
  val normalizedKey: String,
  val displayName: String,
  val category: IngredientCategory,
  val confidence: Float,
  val confidenceTier: ConfidenceTier,
  val possibleMatches: List<String> = emptyList(),
  val freshness: FreshnessObservation = FreshnessObservation.UNABLE_TO_ASSESS,
  val source: DetectionSource = DetectionSource.MANUAL_ENTRY,
  val isSelected: Boolean = true,
  val quantity: String = "",
  val unit: String = "",
  val boundingBoxNormalized: BoundingBox? = null,
  val packagedFoodInfo: PackagedFoodInfo? = null,
)

data class BoundingBox(
  val left: Float,
  val top: Float,
  val right: Float,
  val bottom: Float,
)

sealed interface ScannerDetectionStatus {
  data object Idle : ScannerDetectionStatus
  data object ScanningForIngredients : ScannerDetectionStatus
  data object AnalyzingFood : ScannerDetectionStatus
  data class ConnectionIssueRetrying(val reason: String) : ScannerDetectionStatus
  data class OfflineFallback(val reason: String) : ScannerDetectionStatus
}
