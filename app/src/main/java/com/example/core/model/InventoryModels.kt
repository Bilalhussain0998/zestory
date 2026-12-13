package com.example.core.model

enum class InventoryCategory(
  val label: String,
  val defaultSubcategories: List<String> = emptyList(),
) {
  FRUITS("Fruits", listOf("Citrus", "Berries", "Stone Fruit", "Tropical")),
  VEGETABLES("Vegetables", listOf("Leafy Greens", "Roots", "Alliums", "Nightshades")),
  HERBS("Herbs", listOf("Fresh Leafy", "Woody", "Dried")),
  MEAT("Meat", listOf("Poultry", "Beef", "Lamb", "Processed")),
  SEAFOOD("Seafood", listOf("Fish", "Shellfish")),
  DAIRY("Dairy", listOf("Milk", "Cheese", "Yogurt & Cream", "Butter")),
  EGGS("Eggs", listOf("Chicken Eggs", "Specialty Eggs")),
  GRAINS("Grains", listOf("Rice", "Pasta", "Quinoa & Oats", "Flour")),
  BAKERY("Bakery", listOf("Bread", "Pastry", "Tortillas")),
  PANTRY("Pantry", listOf("Oils & Vinegars", "Legumes & Canned", "Nuts & Seeds", "Condiments")),
  SPICES("Spices", listOf("Whole Spices", "Ground Blends", "Salts & Peppers")),
  FROZEN_FOOD("Frozen Food", listOf("Frozen Produce", "Frozen Meals", "Ice Cream")),
  BEVERAGES("Beverages", listOf("Plant Milks", "Juices", "Tea & Coffee", "Sparkling")),
  PACKAGED_FOOD("Packaged Food", listOf("Snacks", "Ready Sauces", "Breakfast Boxed")),
  LEFTOVERS("Leftovers", listOf("Cooked Mains", "Prepped Components", "Sauces")),
  OTHER("Other", listOf("Custom"));

  fun toRecipeCategory(): IngredientCategory = when (this) {
    FRUITS, VEGETABLES, HERBS -> IngredientCategory.PRODUCE
    MEAT, SEAFOOD, EGGS -> IngredientCategory.MEAT_SEAFOOD
    DAIRY -> IngredientCategory.DAIRY
    BAKERY -> IngredientCategory.BAKERY
    FROZEN_FOOD -> IngredientCategory.FROZEN
    BEVERAGES -> IngredientCategory.BEVERAGES
    GRAINS, PANTRY, SPICES, PACKAGED_FOOD -> IngredientCategory.PANTRY
    LEFTOVERS, OTHER -> IngredientCategory.OTHER
  }

  companion object {
    fun fromIngredientCategory(cat: IngredientCategory, keyHint: String = ""): InventoryCategory {
      val k = keyHint.lowercase()
      return when {
        k in listOf("lemon", "lime", "avocado", "mixed berries", "blueberry", "strawberry", "apple", "banana") -> FRUITS
        k in listOf("basil", "parsley", "mint", "cilantro") -> HERBS
        k in listOf("egg", "eggs") -> EGGS
        k in listOf("salmon", "shrimp", "tuna", "cod", "prawns") -> SEAFOOD
        k in listOf("chicken", "beef", "pork", "lamb", "turkey") -> MEAT
        k in listOf("rice", "pasta", "quinoa", "oats", "flour") -> GRAINS
        k in listOf("salt", "black pepper", "cumin", "paprika", "cinnamon") -> SPICES
        cat == IngredientCategory.PRODUCE -> VEGETABLES
        cat == IngredientCategory.DAIRY -> DAIRY
        cat == IngredientCategory.MEAT_SEAFOOD -> MEAT
        cat == IngredientCategory.BAKERY -> BAKERY
        cat == IngredientCategory.FROZEN -> FROZEN_FOOD
        cat == IngredientCategory.BEVERAGES -> BEVERAGES
        cat == IngredientCategory.PANTRY -> PANTRY
        else -> OTHER
      }
    }
  }
}

enum class StorageLocationType(val label: String) {
  REFRIGERATOR("Refrigerator"),
  FREEZER("Freezer"),
  PANTRY("Pantry"),
  CABINET("Cabinet"),
  SHELF("Shelf"),
  DRAWER("Drawer"),
  CONTAINER("Container"),
  RACK("Rack"),
  OTHER("Other"),
}

data class StorageLocation(
  val id: String,
  val name: String,
  val type: StorageLocationType,
  val parentLocationId: String? = null,
  val userCapacityNote: String = "",
  val userCapacityMaxItems: Int? = null,
  val isDefault: Boolean = false,
  val createdAtMillis: Long = System.currentTimeMillis(),
)

enum class InventoryInputSource(val label: String, val requiresReview: Boolean) {
  MANUAL_ENTRY("Manual Entry", false),
  BULK_ENTRY("Bulk Entry", false),
  LIVE_CAMERA("Live Camera AI", true),
  GALLERY_IMAGE("Gallery Image", true),
  BARCODE_SCAN("Barcode Lookup", true),
  PACKAGED_LABEL("Packaged Label Scan", true),
  RECEIPT_SCAN("Receipt Scan", true),
  SHOPPING_RECEIPT("Shopping List Receive", true),
  PURCHASE_HISTORY_IMPORT("Purchase History Import", true),
}

enum class InventoryVerificationStatus(val label: String) {
  USER_CONFIRMED("User Confirmed"),
  BARCODE_VERIFIED("Verified Product Data"),
  PARTIALLY_VERIFIED("Partially Verified"),
  AI_ESTIMATE_UNCONFIRMED("AI Suggestion — Needs Review"),
  UNREADABLE_UNKNOWN("Unreadable / Unknown"),
}

enum class ExpiryDateSource(val label: String) {
  PRINTED_LABEL("Printed on Package"),
  USER_ENTERED("User Entered"),
  AI_EXTRACTED("AI-Extracted Date (Review)"),
  ESTIMATED_GUIDANCE("Estimated Shelf Guidance"),
  NONE_PROVIDED("Not Provided"),
}

enum class InventoryFreshnessStatus(val label: String, val isWarningOrCritical: Boolean) {
  FRESH_LOOKING("Fresh-looking", false),
  USE_SOON("Use soon", true),
  MAY_BE_AGING("May be aging", true),
  POSSIBLE_SPOILAGE("Possible visible spoilage signs", true),
  EXPIRED("Expiry date passed", true),
  UNABLE_TO_ASSESS("Unable to assess", false),
}

enum class InventorySyncState(val label: String) {
  LOCAL_ONLY("Guest Local-Only"),
  PENDING_SYNC("Queued for Cloud Sync"),
  SYNCED("Synced"),
  CONFLICT("Sync Conflict — Review Required"),
}

data class ProductIdentity(
  val productId: String,
  val barcode: String? = null,
  val brand: String? = null,
  val productName: String,
  val packageSizeLabel: String? = null,
  val ingredientsList: List<String> = emptyList(),
  val allergenTags: List<String> = emptyList(),
  val nutritionSummary: String? = null,
  val imageUrl: String? = null,
  val regionCode: String? = null,
  val dataSource: String,
  val verificationStatus: InventoryVerificationStatus,
)

data class InventoryPackageBatch(
  val id: String,
  val inventoryItemId: String,
  val productIdentityId: String? = null,
  val productBrand: String? = null,
  val productName: String? = null,
  val barcode: String? = null,
  val batchLabel: String = "",
  val quantity: Double?,
  val unit: String = "",
  val storageLocationId: String,
  val purchaseDateMillis: Long? = null,
  val openingDateMillis: Long? = null,
  val expiryDateMillis: Long? = null,
  val bestBeforeDateMillis: Long? = null,
  val expiryDateSource: ExpiryDateSource = ExpiryDateSource.NONE_PROVIDED,
  val isOpened: Boolean = false,
  val freshnessStatus: InventoryFreshnessStatus = InventoryFreshnessStatus.UNABLE_TO_ASSESS,
  val aiVisualObservationNote: String? = null,
  val storageGuidanceNote: String? = null,
  val source: InventoryInputSource = InventoryInputSource.MANUAL_ENTRY,
  val verificationStatus: InventoryVerificationStatus = InventoryVerificationStatus.USER_CONFIRMED,
  val imageUris: List<String> = emptyList(),
  val isMarkedForDisposal: Boolean = false,
  val isArchived: Boolean = false,
  val createdAtMillis: Long = System.currentTimeMillis(),
  val updatedAtMillis: Long = System.currentTimeMillis(),
  val storageDateMillis: Long? = null,
  val useByDateMillis: Long? = null,
  val useByDateSource: ExpiryDateSource = ExpiryDateSource.NONE_PROVIDED,
  val bestBeforeDateSource: ExpiryDateSource = ExpiryDateSource.NONE_PROVIDED,
  val dateConfidenceName: String = "MISSING_OR_UNCERTAIN",
  val packageConditionNote: String = "",
  val storageConditionNote: String = "",
  val userObservationTags: List<String> = emptyList(),
  val lastReviewedAtMillis: Long? = null,
  val estimatedFreshnessWindowDays: Int? = null,
  val retainAttachedPhotos: Boolean = true,
)

data class InventoryItem(
  val id: String,
  val canonicalKey: String,
  val displayName: String,
  val category: InventoryCategory,
  val subCategory: String = "",
  val customCategoryLabel: String = "",
  val tags: List<String> = emptyList(),
  val minimumStockQuantity: Double? = null,
  val minimumStockUnit: String = "",
  val preferredRestockQuantity: Double? = null,
  val preferredRestockUnit: String = "",
  val notes: String = "",
  val primaryStorageId: String = "loc_pantry",
  val batches: List<InventoryPackageBatch> = emptyList(),
  val isArchived: Boolean = false,
  val syncState: InventorySyncState = InventorySyncState.LOCAL_ONLY,
  val workspaceId: String? = null,
  val lastModifiedByMemberId: String? = null,
  val lastModifiedByName: String? = null,
  val version: Long = 1L,
  val createdAtMillis: Long = System.currentTimeMillis(),
  val updatedAtMillis: Long = System.currentTimeMillis(),
) {
  val activeBatches: List<InventoryPackageBatch>
    get() = batches.filter { !it.isArchived && (it.quantity == null || it.quantity > 0.0) }
}

enum class InventoryEventType(val label: String) {
  ADDED("Added Stock"),
  RECIPE_COOKING("Consumed in Recipe"),
  MANUAL_CONSUMPTION("Manual Consumption"),
  HOUSEHOLD_USE("Household Use"),
  SPOILAGE_DISCARD("Spoilage / Discarded"),
  ADJUSTMENT("Manual Adjustment"),
  MOVED_STORAGE("Moved Storage"),
  OPENED_PACKAGE("Opened Package"),
  UNDO_REVERT("Undone Action"),
}

data class InventoryEventRecord(
  val id: String,
  val inventoryItemId: String,
  val batchId: String?,
  val canonicalKey: String,
  val itemDisplayName: String,
  val eventType: InventoryEventType,
  val quantityDelta: Double?,
  val unit: String,
  val previousQuantity: Double?,
  val newQuantity: Double?,
  val note: String = "",
  val relatedRecipeId: String? = null,
  val relatedRecipeTitle: String? = null,
  val isUndone: Boolean = false,
  val createdAtMillis: Long = System.currentTimeMillis(),
)

data class PurchaseLineItem(
  val id: String,
  val canonicalKey: String,
  val displayName: String,
  val category: InventoryCategory,
  val expectedQuantity: Double?,
  val receivedQuantity: Double?,
  val unit: String,
  val unitPrice: Double? = null,
  val batchLabel: String = "",
  val barcode: String? = null,
  val expiryDateMillis: Long? = null,
  val storageLocationId: String = "loc_pantry",
  val isConfirmedReceived: Boolean = false,
  val discrepancyNote: String? = null,
)

data class PurchaseRecord(
  val id: String,
  val storeName: String,
  val purchaseDateMillis: Long,
  val currencySymbol: String,
  val totalPaid: Double? = null,
  val source: InventoryInputSource,
  val lineItems: List<PurchaseLineItem> = emptyList(),
  val notes: String = "",
  val createdAtMillis: Long = System.currentTimeMillis(),
)

enum class InventoryAlertPriority(val rank: Int, val label: String) {
  HIGH(3, "Priority"),
  MEDIUM(2, "Reminder"),
  LOW(1, "Info"),
}

enum class InventoryAlertType(val label: String) {
  EXPIRY_APPROACHING("Expiry Approaching"),
  OPENED_PACKAGE("Opened Package"),
  LOW_STOCK("Low Stock"),
  RESTOCKING("Restocking Suggestion"),
  STORAGE_GUIDANCE("Storage Guidance"),
  DISCREPANCY("Quantity / Stock Discrepancy"),
  INSPECTION_REQUIRED("Needs Inspection"),
  MISSING_DATE_INFO("Missing or Inconsistent Date"),
  FROZEN_TRACKING("Frozen Storage Review"),
  RECALL_MATCH("Product Recall Check"),
}

data class InventoryAlert(
  val id: String,
  val dedupKey: String,
  val type: InventoryAlertType,
  val priority: InventoryAlertPriority,
  val title: String,
  val message: String,
  val inventoryItemId: String? = null,
  val batchId: String? = null,
  val snoozedUntilMillis: Long? = null,
  val isDismissed: Boolean = false,
  val createdAtMillis: Long = System.currentTimeMillis(),
  val workspaceId: String? = null,
  val lastReviewedAtMillis: Long? = null,
)

data class InventoryNotificationPreferences(
  val expiryAlertsEnabled: Boolean = true,
  val lowStockAlertsEnabled: Boolean = true,
  val openedPackageAlertsEnabled: Boolean = true,
  val quietHoursEnabled: Boolean = false,
  val quietStartHour: Int = 22,
  val quietEndHour: Int = 7,
  val alertDaysBeforeExpiry: Int = 3,
  val storageReviewAlertsEnabled: Boolean = true,
  val leftoverAlertsEnabled: Boolean = true,
)

enum class AutomationTriggerType(val label: String) {
  LOW_STOCK("Low stock reached"),
  EXPIRY_APPROACHING("Expiry approaching"),
  PACKAGE_OPENED("Package opened"),
  RECIPE_COMPLETED("Recipe cooking finished"),
  SHOPPING_RECEIVED("Shopping item received"),
  SCHEDULED_REVIEW("Scheduled inventory review"),
}

enum class AutomationActionType(val label: String, val isLowRisk: Boolean) {
  CREATE_REMINDER("Create smart reminder", true),
  SUGGEST_SHOPPING_ITEM("Suggest shopping list item", true),
  SUGGEST_RECIPE("Suggest Use-First recipe", true),
  UPDATE_APPROVED_FIELD("Update approved freshness tag", true),
  REQUEST_DEDUCTION_CONFIRMATION("Propose stock deduction (confirm)", false),
}

data class InventoryAutomationRule(
  val id: String,
  val name: String,
  val triggerType: AutomationTriggerType,
  val actionType: AutomationActionType,
  val autoRunEnabled: Boolean,
  val isPaused: Boolean = false,
  val thresholdDaysOrPercent: Int = 3,
)

data class AutomationExecutionLog(
  val id: String,
  val ruleId: String,
  val ruleName: String,
  val summary: String,
  val wasAutoExecuted: Boolean,
  val requiredConfirmation: Boolean,
  val executedAtMillis: Long = System.currentTimeMillis(),
)

enum class InventorySortOption(val label: String) {
  NAME("Name"),
  CATEGORY("Category"),
  EXPIRY("Expiry Date"),
  QUANTITY("Quantity"),
  RECENTLY_ADDED("Recently Added"),
  STORAGE("Storage Location"),
}

data class InventoryFilterState(
  val searchQuery: String = "",
  val category: InventoryCategory? = null,
  val storageLocationId: String? = null,
  val freshnessStatus: InventoryFreshnessStatus? = null,
  val lowStockOnly: Boolean = false,
  val openedOnly: Boolean? = null, // true=Opened, false=Unopened, null=Any
  val batchCodeQuery: String = "",
  val purchasedWithinDays: Int? = null,
  val includeArchived: Boolean = false,
  val sortOption: InventorySortOption = InventorySortOption.NAME,
)

data class InventorySavedView(
  val id: String,
  val name: String,
  val filter: InventoryFilterState,
)
