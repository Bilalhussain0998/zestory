package com.example

import com.example.core.data.RecipeCatalogSeed
import com.example.core.data.RecipeRepository
import com.example.core.data.ShoppingRepository
import com.example.core.database.CollectionRecipeCrossRef
import com.example.core.database.RecentlyViewedDao
import com.example.core.database.RecentlyViewedEntity
import com.example.core.database.RecipeCollectionEntity
import com.example.core.database.SavedRecipeDao
import com.example.core.database.SavedRecipeEntity
import com.example.core.database.ShoppingDao
import com.example.core.database.ShoppingItemEntity
import com.example.core.database.ShoppingListEntity
import com.example.core.model.AllergyOption
import com.example.core.model.AvailabilityFilter
import com.example.core.model.ConfidenceTier
import com.example.core.model.DetectedIngredient
import com.example.core.model.DetectionSource
import com.example.core.model.DietaryTag
import com.example.core.model.IngredientCategory
import com.example.core.model.MealType
import com.example.core.model.RecipeFilter
import com.example.feature.recipedetail.RecipeQuantityFormatter
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ZestoryPhase3Test {

  private fun createRepo(): RecipeRepository = RecipeRepository(
    savedRecipeDao = FakeSavedRecipeDao(),
    recentlyViewedDao = FakeRecentlyViewedDao(),
  )

  @Test
  fun `development catalog covers all meal types and stays marked as sample data`() {
    val recipes = RecipeCatalogSeed.recipes
    assertTrue(recipes.all { it.isDevelopmentSample })
    assertTrue(recipes.any { it.mealType == MealType.BREAKFAST })
    assertTrue(recipes.any { it.mealType == MealType.LUNCH })
    assertTrue(recipes.any { it.mealType == MealType.DINNER })
    assertTrue(recipes.any { it.mealType == MealType.SNACK })
    assertTrue(recipes.any { it.mealType == MealType.DESSERT })
    assertTrue(recipes.any { it.ingredients.any { ing -> ing.normalizedKey == "chicken" } })
    assertTrue(recipes.any { it.ingredients.any { ing -> ing.normalizedKey == "salmon" } })
  }

  @Test
  fun `matching engine ranks by required availability and distinguishes optional ingredients`() {
    val repo = createRepo()
    // Provide all REQUIRED ingredients for Cucumber & Whipped Tahini Bites (cucumber, tahini, lemon)
    val scanned = listOf("cucumber", "tahini", "lemon").mapIndexed { idx, key ->
      DetectedIngredient(
        id = "id_$idx",
        normalizedKey = key,
        displayName = key,
        category = IngredientCategory.PRODUCE,
        confidence = 0.95f,
        confidenceTier = ConfidenceTier.HIGH,
        source = DetectionSource.MANUAL_ENTRY,
        isSelected = true,
      )
    }

    val results = repo.matchAndFilterRecipes(
      availableIngredients = scanned,
      filter = RecipeFilter(),
      allergies = emptySet(),
      strictDietaryTags = emptySet(),
    )

    val top = results.first()
    assertEquals("rec_tahini_cucumber_bites", top.recipe.id)
    assertEquals(100, top.availabilityPercent) // optional chickpeas/mint don't penalize required %
    assertEquals(2, top.missingOptionalIngredients.size)
  }

  @Test
  fun `typo tolerant search and multi-filter work together cleanly`() {
    val repo = createRepo()
    val results = repo.matchAndFilterRecipes(
      availableIngredients = emptyList(),
      filter = RecipeFilter(
        searchQuery = "salmn", // 1-edit typo for salmon
        mealType = MealType.DINNER,
        dietaryTag = DietaryTag.GLUTEN_FREE,
      ),
      allergies = emptySet(),
      strictDietaryTags = emptySet(),
    )
    assertEquals(1, results.size)
    assertEquals("rec_lemon_herb_salmon", results.first().recipe.id)
  }

  @Test
  fun `allergy restrictions deprioritize conflicting recipes even with high ingredient match`() {
    val repo = createRepo()
    val scanned = listOf("cucumber", "tahini", "lemon").mapIndexed { idx, key ->
      DetectedIngredient(
        id = "id_$idx",
        normalizedKey = key,
        displayName = key,
        category = IngredientCategory.PRODUCE,
        confidence = 0.95f,
        confidenceTier = ConfidenceTier.HIGH,
        source = DetectionSource.MANUAL_ENTRY,
        isSelected = true,
      )
    }
    val results = repo.matchAndFilterRecipes(
      availableIngredients = scanned,
      filter = RecipeFilter(availabilityFilter = AvailabilityFilter.ALL),
      allergies = setOf(AllergyOption.SESAME),
      strictDietaryTags = emptySet(),
    )
    // Top result should NOT be a sesame-containing dish
    assertTrue(results.first().allergyWarnings.isEmpty())
    val tahiniResult = results.first { it.recipe.id == "rec_tahini_cucumber_bites" }
    assertFalse(tahiniResult.allergyWarnings.isEmpty())
  }

  @Test
  fun `serving formatter produces clean culinary fractions`() {
    assertEquals("½ whole", RecipeQuantityFormatter.formatScaledQuantity(1.0, 2, 1, "whole"))
    assertEquals("1½ tbsp", RecipeQuantityFormatter.formatScaledQuantity(1.5, 2, 2, "tbsp"))
    assertEquals("3 tbsp", RecipeQuantityFormatter.formatScaledQuantity(1.5, 2, 4, "tbsp"))
    assertEquals("¼ whole", RecipeQuantityFormatter.formatScaledQuantity(0.5, 2, 1, "whole"))
  }

  @Test
  fun `shopping repository merges only compatible units`() {
    val shoppingRepo = ShoppingRepository(FakeShoppingDao())
    assertEquals("480 g", shoppingRepo.mergeCompatibleQuantities("180 g", "300 grams"))
    assertEquals("3 tbsp", shoppingRepo.mergeCompatibleQuantities("1 tbsp", "2 tablespoons"))
    assertEquals("1 whole + 180 g", shoppingRepo.mergeCompatibleQuantities("1 whole", "180 g"))
  }

  private class FakeSavedRecipeDao : SavedRecipeDao {
    override fun observeSavedRecipeIds(): Flow<List<String>> = flowOf(emptyList())
    override fun observeIsSaved(recipeId: String): Flow<Boolean> = flowOf(false)
    override suspend fun insertSaved(entity: SavedRecipeEntity) {}
    override suspend fun deleteSaved(recipeId: String) {}
    override fun observeCollections(): Flow<List<RecipeCollectionEntity>> = flowOf(emptyList())
    override suspend fun getCollectionById(collectionId: String): RecipeCollectionEntity? = null
    override suspend fun insertCollection(entity: RecipeCollectionEntity) {}
    override suspend fun renameCollection(collectionId: String, newName: String, updatedAt: Long) {}
    override suspend fun updateCollectionMeta(collectionId: String, description: String, shared: Boolean, updatedAt: Long) {}
    override suspend fun updateCollectionSortOrder(collectionId: String, sortOrder: Int, updatedAt: Long) {}
    override suspend fun deleteCollection(collectionId: String) {}
    override fun observeCollectionRefs(): Flow<List<CollectionRecipeCrossRef>> = flowOf(emptyList())
    override suspend fun getCollectionRefsOnce(collectionId: String): List<CollectionRecipeCrossRef> = emptyList()
    override suspend fun addRecipeToCollection(ref: CollectionRecipeCrossRef) {}
    override suspend fun removeRecipeFromCollection(collectionId: String, recipeId: String) {}
    override suspend fun clearCollectionRefs(collectionId: String) {}
  }

  private class FakeRecentlyViewedDao : RecentlyViewedDao {
    override fun observeRecentlyViewedIds(): Flow<List<String>> = flowOf(emptyList())
    override suspend fun recordView(entity: RecentlyViewedEntity) {}
    override suspend fun clearHistory() {}
  }

  private class FakeShoppingDao : ShoppingDao {
    override fun observeLists(): Flow<List<ShoppingListEntity>> = flowOf(emptyList())
    override suspend fun getListById(listId: String): ShoppingListEntity? = null
    override suspend fun insertList(list: ShoppingListEntity) {}
    override suspend fun renameList(listId: String, name: String, updatedAt: Long) {}
    override suspend fun setListArchived(listId: String, archived: Boolean, updatedAt: Long) {}
    override suspend fun updateListDetails(listId: String, budget: Double?, notes: String, updatedAt: Long) {}
    override suspend fun deleteList(listId: String) {}
    override fun observeItemsForList(listId: String): Flow<List<ShoppingItemEntity>> = flowOf(emptyList())
    override suspend fun getItemsForListOnce(listId: String): List<ShoppingItemEntity> = emptyList()
    override fun observeAllItems(): Flow<List<ShoppingItemEntity>> = flowOf(emptyList())
    override suspend fun findByKeyInList(listId: String, normalizedKey: String): ShoppingItemEntity? = null
    override suspend fun findAllByKeyInList(listId: String, normalizedKey: String): List<ShoppingItemEntity> = emptyList()
    override suspend fun upsertItem(item: ShoppingItemEntity) {}
    override suspend fun upsertItems(items: List<ShoppingItemEntity>) {}
    override suspend fun updateItem(item: ShoppingItemEntity) {}
    override suspend fun deleteItem(itemId: String) {}
    override suspend fun clearCheckedInList(listId: String) {}
    override suspend fun deleteItemsInList(listId: String) {}
  }
}
