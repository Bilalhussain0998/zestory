package com.example.core.database

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "saved_recipes")
data class SavedRecipeEntity(
  @PrimaryKey val recipeId: String,
  val savedAtMillis: Long = System.currentTimeMillis(),
)

@Entity(tableName = "recipe_collections")
data class RecipeCollectionEntity(
  @PrimaryKey val id: String,
  val name: String,
  val isDefault: Boolean = false,
  val createdAtMillis: Long = System.currentTimeMillis(),
  val description: String = "",
  val sortOrder: Int = 0,
  val isCurated: Boolean = false,
  val isSharedWithHousehold: Boolean = false,
  val updatedAtMillis: Long = System.currentTimeMillis(),
)

@Entity(
  tableName = "collection_recipe_cross_ref",
  primaryKeys = ["collectionId", "recipeId"],
  indices = [Index(name = "index_collection_recipe_recipeId", value = ["recipeId"])],
)
data class CollectionRecipeCrossRef(
  val collectionId: String,
  val recipeId: String,
)

@Entity(tableName = "recently_viewed")
data class RecentlyViewedEntity(
  @PrimaryKey val recipeId: String,
  val viewedAtMillis: Long = System.currentTimeMillis(),
)

@Entity(
  tableName = "shopping_lists",
  indices = [
    Index(name = "index_shopping_lists_archived_created", value = ["isArchived", "createdAtMillis"]),
    Index(name = "index_shopping_lists_workspace", value = ["workspaceId"]),
  ],
)
data class ShoppingListEntity(
  @PrimaryKey val id: String,
  val name: String,
  val templateType: String,
  val createdAtMillis: Long = System.currentTimeMillis(),
  val isArchived: Boolean = false,
  val isTemplate: Boolean = false,
  val budgetLimit: Double? = null,
  val notes: String = "",
  val updatedAtMillis: Long = System.currentTimeMillis(),
  val workspaceId: String? = null,
  val ownerMemberId: String? = null,
  val requiresPurchaseApproval: Boolean = false,
  val syncStatus: String = "LOCAL_ONLY",
  val version: Long = 1L,
)

@Entity(
  tableName = "shopping_items",
  indices = [
    Index(name = "index_shopping_items_list_key", value = ["listId", "normalizedKey"]),
    Index(name = "index_shopping_items_list_checked_sort", value = ["listId", "isChecked", "sortOrder"]),
  ],
)
data class ShoppingItemEntity(
  @PrimaryKey val id: String,
  val listId: String,
  val name: String,
  val normalizedKey: String,
  val quantity: String,
  val category: String,
  val sourceRecipeTitle: String?,
  val isChecked: Boolean = false,
  val estimatedPrice: Double? = null,
  val isPriceVerified: Boolean = false,
  val updatedAtMillis: Long = System.currentTimeMillis(),
  val notes: String = "",
  val preferredProduct: String? = null,
  val unit: String = "",
  val sortOrder: Int = 0,
  val sourceInventoryRef: String? = null,
  val sourceMealPlanId: String? = null,
  val isUnavailable: Boolean = false,
  val workspaceId: String? = null,
  val assignedMemberId: String? = null,
  val assignedMemberName: String? = null,
  val completedByMemberId: String? = null,
  val completedByMemberName: String? = null,
  val lastModifiedByName: String? = null,
  val syncStatus: String = "LOCAL_ONLY",
  val version: Long = 1L,
)

@Entity(tableName = "inventory_items")
data class InventoryItemEntity(
  @PrimaryKey val id: String,
  val name: String,
  val normalizedKey: String,
  val category: String,
  val quantityLabel: String,
  val storageLocation: String,
  val lifecycleState: String,
  val freshnessObservation: String,
  val addedAtMillis: Long = System.currentTimeMillis(),
  val expiryHintMillis: Long? = null,
)

@Entity(tableName = "scanner_session_items")
data class ScannerSessionItemEntity(
  @PrimaryKey val id: String,
  val normalizedKey: String,
  val displayName: String,
  val category: String,
  val confidence: Float,
  val confidenceTier: String,
  val possibleMatchesJoined: String,
  val freshness: String,
  val source: String,
  val isSelected: Boolean,
  val isRecentlyRemoved: Boolean,
  val quantity: String,
  val unit: String,
  val bboxLeft: Float?,
  val bboxTop: Float?,
  val bboxRight: Float?,
  val bboxBottom: Float?,
  val packagedProductName: String?,
  val packagedIngredientsJoined: String?,
  val packagedConfidence: Float?,
  val packagedReadable: Boolean?,
  val updatedAtMillis: Long = System.currentTimeMillis(),
)

@Entity(tableName = "scanner_suppressed_keys")
data class ScannerSuppressedKeyEntity(
  @PrimaryKey val normalizedKey: String,
  val suppressedAtMillis: Long = System.currentTimeMillis(),
)
