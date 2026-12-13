package com.example.core.database

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "storage_locations")
data class StorageLocationEntity(
  @PrimaryKey val id: String,
  val name: String,
  val type: String,
  val parentLocationId: String?,
  val userCapacityNote: String,
  val userCapacityMaxItems: Int?,
  val isDefault: Boolean,
  val createdAtMillis: Long,
)

@Entity(
  tableName = "product_identities",
  indices = [Index(name = "index_product_identities_barcode", value = ["barcode"])],
)
data class ProductIdentityEntity(
  @PrimaryKey val productId: String,
  val barcode: String?,
  val brand: String?,
  val productName: String,
  val packageSizeLabel: String?,
  val ingredientsJson: String,
  val allergenTagsJson: String,
  val nutritionSummary: String?,
  val imageUrl: String?,
  val regionCode: String?,
  val dataSource: String,
  val verificationStatus: String,
)

@Entity(
  tableName = "inventory_entries",
  indices = [
    Index(name = "index_inventory_entries_canonical_archived", value = ["canonicalKey", "isArchived"]),
    Index(name = "index_inventory_entries_updated", value = ["updatedAtMillis"]),
    Index(name = "index_inventory_entries_workspace", value = ["workspaceId"]),
  ],
)
data class InventoryEntryEntity(
  @PrimaryKey val id: String,
  val canonicalKey: String,
  val displayName: String,
  val category: String,
  val subCategory: String,
  val customCategoryLabel: String,
  val tagsJoined: String,
  val minimumStockQuantity: Double?,
  val minimumStockUnit: String,
  val preferredRestockQuantity: Double?,
  val preferredRestockUnit: String,
  val notes: String,
  val primaryStorageId: String,
  val isArchived: Boolean,
  val syncState: String,
  val createdAtMillis: Long,
  val updatedAtMillis: Long,
  val workspaceId: String? = null,
  val lastModifiedByMemberId: String? = null,
  val lastModifiedByName: String? = null,
  val version: Long = 1L,
)

@Entity(
  tableName = "inventory_batches",
  indices = [
    Index(name = "index_inventory_batches_item_expiry", value = ["inventoryItemId", "expiryDateMillis"]),
    Index(name = "index_inventory_batches_storage", value = ["storageLocationId"]),
  ],
)
data class InventoryBatchEntity(
  @PrimaryKey val id: String,
  val inventoryItemId: String,
  val productIdentityId: String?,
  val productBrand: String?,
  val productName: String?,
  val barcode: String?,
  val batchLabel: String,
  val quantity: Double?,
  val unit: String,
  val storageLocationId: String,
  val purchaseDateMillis: Long?,
  val openingDateMillis: Long?,
  val expiryDateMillis: Long?,
  val bestBeforeDateMillis: Long?,
  val expiryDateSource: String,
  val isOpened: Boolean,
  val freshnessStatus: String,
  val aiVisualObservationNote: String?,
  val storageGuidanceNote: String?,
  val source: String,
  val verificationStatus: String,
  val imageUrisJoined: String,
  val isMarkedForDisposal: Boolean,
  val isArchived: Boolean,
  val createdAtMillis: Long,
  val updatedAtMillis: Long,
  val storageDateMillis: Long? = null,
  val useByDateMillis: Long? = null,
  val useByDateSource: String = "NONE_PROVIDED",
  val bestBeforeDateSource: String = "NONE_PROVIDED",
  val dateConfidenceName: String = "MISSING_OR_UNCERTAIN",
  val packageConditionNote: String = "",
  val storageConditionNote: String = "",
  val userObservationTagsJoined: String = "",
  val lastReviewedAtMillis: Long? = null,
  val estimatedFreshnessWindowDays: Int? = null,
  val retainAttachedPhotos: Boolean = true,
)

@Entity(
  tableName = "inventory_events",
  indices = [Index(name = "index_inventory_events_item_created", value = ["inventoryItemId", "createdAtMillis"])],
)
data class InventoryEventEntity(
  @PrimaryKey val id: String,
  val inventoryItemId: String,
  val batchId: String?,
  val canonicalKey: String,
  val itemDisplayName: String,
  val eventType: String,
  val quantityDelta: Double?,
  val unit: String,
  val previousQuantity: Double?,
  val newQuantity: Double?,
  val note: String,
  val relatedRecipeId: String?,
  val relatedRecipeTitle: String?,
  val isUndone: Boolean,
  val createdAtMillis: Long,
)

@Entity(tableName = "purchase_records")
data class PurchaseRecordEntity(
  @PrimaryKey val id: String,
  val storeName: String,
  val purchaseDateMillis: Long,
  val currencySymbol: String,
  val totalPaid: Double?,
  val source: String,
  val lineItemsJson: String,
  val notes: String,
  val createdAtMillis: Long,
)

@Entity(
  tableName = "inventory_alerts",
  indices = [Index(name = "index_inventory_alerts_dedup_dismissed", value = ["dedupKey", "isDismissed"])],
)
data class InventoryAlertEntity(
  @PrimaryKey val id: String,
  val dedupKey: String,
  val type: String,
  val priority: String,
  val title: String,
  val message: String,
  val inventoryItemId: String?,
  val batchId: String?,
  val snoozedUntilMillis: Long?,
  val isDismissed: Boolean,
  val createdAtMillis: Long,
  val workspaceId: String? = null,
  val lastReviewedAtMillis: Long? = null,
)

@Entity(tableName = "inventory_automation_rules")
data class InventoryAutomationRuleEntity(
  @PrimaryKey val id: String,
  val name: String,
  val triggerType: String,
  val actionType: String,
  val autoRunEnabled: Boolean,
  val isPaused: Boolean,
  val thresholdDaysOrPercent: Int,
)

@Entity(tableName = "inventory_automation_logs")
data class AutomationExecutionLogEntity(
  @PrimaryKey val id: String,
  val ruleId: String,
  val ruleName: String,
  val summary: String,
  val wasAutoExecuted: Boolean,
  val requiredConfirmation: Boolean,
  val executedAtMillis: Long,
)

@Entity(tableName = "inventory_saved_views")
data class InventorySavedViewEntity(
  @PrimaryKey val id: String,
  val name: String,
  val filterJson: String,
)
