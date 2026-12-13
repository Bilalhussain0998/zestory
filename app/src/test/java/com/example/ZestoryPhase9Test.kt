package com.example

import com.example.core.data.DashboardRepository
import com.example.core.database.DashboardDao
import com.example.core.database.DashboardLayoutEntity
import com.example.core.database.InsightFeedbackEntity
import com.example.core.intelligence.AnalyticsExportManager
import com.example.core.intelligence.DateRangeResolver
import com.example.core.intelligence.KitchenAnalyticsEngine
import com.example.core.intelligence.KitchenIntelligenceAssistantEngine
import com.example.core.intelligence.PredictiveKitchenEngine
import com.example.core.model.AllergyOption
import com.example.core.model.AnalyticsFilter
import com.example.core.model.AnalyticsReportScope
import com.example.core.model.AnalyticsTimeRangePreset
import com.example.core.model.AssistantActionKind
import com.example.core.model.DashboardStagePreset
import com.example.core.model.DashboardWidgetType
import com.example.core.model.DataCompletenessLevel
import com.example.core.model.DietaryTag
import com.example.core.model.ExpiryDateSource
import com.example.core.model.FoodWasteRecord
import com.example.core.model.FreshnessObservationTag
import com.example.core.model.Household
import com.example.core.model.HouseholdActivityCategory
import com.example.core.model.HouseholdActivityEntry
import com.example.core.model.HouseholdMember
import com.example.core.model.HouseholdMembershipStatus
import com.example.core.model.HouseholdRole
import com.example.core.model.IngredientCategory
import com.example.core.model.InsightKind
import com.example.core.model.InventoryCategory
import com.example.core.model.InventoryEventRecord
import com.example.core.model.InventoryEventType
import com.example.core.model.InventoryFreshnessStatus
import com.example.core.model.InventoryItem
import com.example.core.model.InventoryPackageBatch
import com.example.core.model.KitchenPermission
import com.example.core.model.KitchenTask
import com.example.core.model.LeftoverRecord
import com.example.core.model.LocalDateHelper
import com.example.core.model.MealPlanEntry
import com.example.core.model.MealPlanStatus
import com.example.core.model.MealSlotType
import com.example.core.model.MealType
import com.example.core.model.MetricNature
import com.example.core.model.PurchaseLineItem
import com.example.core.model.PurchaseRecord
import com.example.core.model.Recipe
import com.example.core.model.RecipeDifficulty
import com.example.core.model.RecipeIngredient
import com.example.core.model.RecipeStep
import com.example.core.model.ShoppingListGroup
import com.example.core.model.ShoppingListItem
import com.example.core.model.StorageLocation
import com.example.core.model.StorageLocationType
import com.example.core.model.WasteReason
import java.util.TimeZone
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

private class Phase9FakeDashboardDao : DashboardDao {
  private val layouts = MutableStateFlow<List<DashboardLayoutEntity>>(emptyList())
  private val feedback = MutableStateFlow<List<InsightFeedbackEntity>>(emptyList())

  override fun observeLayoutForWorkspace(workspaceKey: String): Flow<DashboardLayoutEntity?> =
    layouts.map { list -> list.firstOrNull { it.workspaceKey == workspaceKey } }

  override suspend fun getLayoutForWorkspaceOnce(workspaceKey: String): DashboardLayoutEntity? =
    layouts.value.firstOrNull { it.workspaceKey == workspaceKey }

  override suspend fun getAllLayoutsOnce(): List<DashboardLayoutEntity> = layouts.value

  override suspend fun upsertLayout(entity: DashboardLayoutEntity) {
    layouts.value = layouts.value.filterNot { it.workspaceKey == entity.workspaceKey } + entity
  }

  override suspend fun deleteLayout(workspaceKey: String) {
    layouts.value = layouts.value.filterNot { it.workspaceKey == workspaceKey }
  }

  override fun observeAllInsightFeedback(): Flow<List<InsightFeedbackEntity>> = feedback

  override suspend fun getInsightFeedback(dedupKey: String): InsightFeedbackEntity? =
    feedback.value.firstOrNull { it.dedupKey == dedupKey }

  override suspend fun upsertInsightFeedback(entity: InsightFeedbackEntity) {
    feedback.value = feedback.value.filterNot { it.dedupKey == entity.dedupKey } + entity
  }

  override suspend fun clearAllInsightFeedback() {
    feedback.value = emptyList()
  }
}

class ZestoryPhase9Test {
  private val oneDayMs = 86_400_000L
  private val fixedNow = 1_796_550_000_000L // Deterministic timestamp

  private val defaultStorage = listOf(
    StorageLocation("loc_fridge", "Refrigerator", StorageLocationType.REFRIGERATOR, isDefault = true),
    StorageLocation("loc_freezer", "Freezer", StorageLocationType.FREEZER, isDefault = true),
    StorageLocation("loc_pantry", "Pantry", StorageLocationType.PANTRY, isDefault = true),
  )

  private fun sampleRecipe(
    id: String,
    title: String,
    ingredients: List<Pair<String, String>>,
    cookMins: Int = 20,
    mealType: MealType = MealType.DINNER,
  ): Recipe = Recipe(
    id = id,
    title = title,
    subtitle = "Test dish",
    cuisine = "Mediterranean",
    mealType = mealType,
    cookMinutes = cookMins,
    prepMinutes = 5,
    defaultServings = 2,
    difficulty = RecipeDifficulty.EASY,
    dietaryTags = listOf(DietaryTag.QUICK),
    imageRes = 0,
    ingredients = ingredients.mapIndexed { idx, (name, unit) ->
      RecipeIngredient(
        id = "${id}_ing_$idx",
        name = name,
        normalizedKey = name.lowercase(),
        baseQuantity = 100.0,
        unit = unit,
        category = IngredientCategory.PRODUCE,
      )
    },
    steps = listOf(RecipeStep(1, "Cook", "Cook everything together.")),
  )

  @Test
  fun metricTransparencyAndIncompatibleUnitAndMissingPriceExclusion() {
    val unmeasuredFlour = InventoryItem(
      id = "inv_flour",
      canonicalKey = "flour",
      displayName = "Flour",
      category = InventoryCategory.GRAINS,
      minimumStockQuantity = 500.0,
      minimumStockUnit = "g",
      batches = listOf(
        InventoryPackageBatch("b1", "inv_flour", quantity = 300.0, unit = "g", storageLocationId = "loc_pantry"),
        InventoryPackageBatch("b2", "inv_flour", quantity = 2.0, unit = "cups", storageLocationId = "loc_pantry"),
      ),
    )
    val tomatoes = InventoryItem(
      id = "inv_tom",
      canonicalKey = "tomato",
      displayName = "Tomatoes",
      category = InventoryCategory.VEGETABLES,
      minimumStockQuantity = 500.0,
      minimumStockUnit = "g",
      batches = listOf(
        InventoryPackageBatch(
          id = "b_tom",
          inventoryItemId = "inv_tom",
          quantity = 200.0,
          unit = "g",
          storageLocationId = "loc_fridge",
          expiryDateMillis = fixedNow + 2 * oneDayMs,
          expiryDateSource = ExpiryDateSource.PRINTED_LABEL,
        ),
      ),
    )

    // Unpriced purchase trip -> must NOT fabricate 0.0 spend, must mark UNAVAILABLE
    val unpricedPurchase = PurchaseRecord(
      id = "pur_1",
      storeName = "Market",
      purchaseDateMillis = fixedNow - oneDayMs,
      currencySymbol = "$",
      totalPaid = null,
      source = com.example.core.model.InventoryInputSource.MANUAL_ENTRY,
      lineItems = listOf(PurchaseLineItem("li_1", "tomato", "Tomatoes", InventoryCategory.VEGETABLES, 200.0, 200.0, "g", unitPrice = null)),
    )

    val snapshot = KitchenAnalyticsEngine.computeUnifiedSnapshot(
      filter = AnalyticsFilter(timeRangePreset = AnalyticsTimeRangePreset.LAST_7_DAYS),
      inventory = listOf(unmeasuredFlour, tomatoes),
      storageLocations = defaultStorage,
      events = emptyList(),
      purchases = listOf(unpricedPurchase),
      wasteRecords = emptyList(),
      leftovers = emptyList(),
      recipes = emptyList(),
      savedRecipeIds = emptySet(),
      shoppingLists = emptyList(),
      shoppingItems = emptyList(),
      mealPlanEntries = emptyList(),
      tasks = emptyList(),
      activeHousehold = null,
      currentMember = null,
      householdMembers = emptyList(),
      householdActivities = emptyList(),
      nowMs = fixedNow,
    )

    assertEquals(2, snapshot.inventory.totalActiveItems.value)
    assertEquals(MetricNature.MEASURED, snapshot.inventory.totalActiveItems.nature)
    // Incompatible g + cups on flour marks completeness PARTIAL and excludes 1 item from unit aggregation
    assertEquals(DataCompletenessLevel.PARTIAL, snapshot.inventory.totalActiveItems.completeness)
    assertEquals(1, snapshot.inventory.totalActiveItems.excludedRecordCount)
    assertNotNull(snapshot.inventory.unmeasuredOrIncompatibleNote)

    // Missing price never fabricates $0.00
    assertNull(snapshot.shopping.recordedSpendingTotal.value)
    assertEquals(MetricNature.UNAVAILABLE, snapshot.shopping.recordedSpendingTotal.nature)
    assertEquals(1, snapshot.shopping.recordedSpendingTotal.excludedRecordCount)
    assertEquals("No price records", snapshot.shopping.recordedSpendingTotal.displayValue)
  }

  @Test
  fun undoReversalExclusionAndWasteUnitSeparation() {
    val activeUse = InventoryEventRecord(
      id = "ev_1",
      inventoryItemId = "inv_1",
      batchId = "b_1",
      canonicalKey = "spinach",
      itemDisplayName = "Spinach",
      eventType = InventoryEventType.RECIPE_COOKING,
      quantityDelta = 150.0,
      unit = "g",
      previousQuantity = 300.0,
      newQuantity = 150.0,
      relatedRecipeId = "rec_1",
      relatedRecipeTitle = "Spinach Salad",
      isUndone = false,
      createdAtMillis = fixedNow - oneDayMs,
    )
    val undoneUse = InventoryEventRecord(
      id = "ev_2",
      inventoryItemId = "inv_2",
      batchId = "b_2",
      canonicalKey = "egg",
      itemDisplayName = "Eggs",
      eventType = InventoryEventType.RECIPE_COOKING,
      quantityDelta = 4.0,
      unit = "pcs",
      previousQuantity = 12.0,
      newQuantity = 8.0,
      relatedRecipeId = "rec_2",
      relatedRecipeTitle = "Omelet",
      isUndone = true,
      createdAtMillis = fixedNow - oneDayMs,
    )

    val wasteGrams = FoodWasteRecord(
      id = "w_1",
      itemName = "Spinach",
      canonicalKey = "spinach",
      category = InventoryCategory.VEGETABLES,
      reason = WasteReason.SPOILED,
      disposedQuantity = 200.0,
      unit = "g",
      estimatedFinancialLoss = 2.50,
      isUserConfirmed = true,
      recordedAtMillis = fixedNow - oneDayMs,
    )
    val wastePieces = FoodWasteRecord(
      id = "w_2",
      itemName = "Eggs",
      canonicalKey = "egg",
      category = InventoryCategory.EGGS,
      reason = WasteReason.EXPIRED_AND_DISCARDED,
      disposedQuantity = 2.0,
      unit = "pcs",
      estimatedFinancialLoss = null,
      isUserConfirmed = true,
      recordedAtMillis = fixedNow - oneDayMs,
    )

    val snapshot = KitchenAnalyticsEngine.computeUnifiedSnapshot(
      filter = AnalyticsFilter(timeRangePreset = AnalyticsTimeRangePreset.LAST_30_DAYS),
      inventory = emptyList(),
      storageLocations = defaultStorage,
      events = listOf(activeUse, undoneUse),
      purchases = emptyList(),
      wasteRecords = listOf(wasteGrams, wastePieces),
      leftovers = emptyList(),
      recipes = listOf(sampleRecipe("rec_1", "Spinach Salad", listOf("Spinach" to "g"))),
      savedRecipeIds = setOf("rec_1"),
      shoppingLists = emptyList(),
      shoppingItems = emptyList(),
      mealPlanEntries = emptyList(),
      tasks = emptyList(),
      activeHousehold = null,
      currentMember = null,
      householdMembers = emptyList(),
      householdActivities = emptyList(),
      nowMs = fixedNow,
    )

    // Only active (non-undone) cooking event counts!
    assertEquals(1, snapshot.recipes.recipesCookedCount.value)
    assertEquals(1, snapshot.foodWaste.wastePreventedActionsCount.value)
    // Units stay cleanly separated ("200 g" and "2 pcs")
    assertTrue(snapshot.foodWaste.wasteQuantitiesByUnitSummary.any { it.contains("g") })
    assertTrue(snapshot.foodWaste.wasteQuantitiesByUnitSummary.any { it.contains("pcs") })
    assertEquals(2.5, snapshot.foodWaste.measuredFinancialLoss.value ?: 0.0, 0.01)
  }

  @Test
  fun dateRangeTimezoneResolutionAndComparisonWarning() {
    val tz = TimeZone.getTimeZone("America/Los_Angeles")
    val customFilter = AnalyticsFilter(
      timeRangePreset = AnalyticsTimeRangePreset.CUSTOM,
      customStartDateKey = "2026-11-01",
      customEndDateKey = "2026-11-10",
    )
    val resolved = DateRangeResolver.resolve(customFilter, nowMs = fixedNow, timeZone = tz)
    assertEquals("2026-11-01", resolved.startDateKey)
    assertEquals("2026-11-10", resolved.endDateKey)
    assertEquals(10, resolved.dayCount)

    val diffPeriodWarning = DateRangeResolver.previousPeriodComparisonNote(resolved, previousPeriodDayCount = 7, timeZone = tz)
    assertTrue(diffPeriodWarning.contains("differs in length"))
  }

  @Test
  fun predictiveInsightsRespectAllergiesStrictDietsAndHazardBlocking() {
    val spoiledPeanutItem = InventoryItem(
      id = "inv_peanut",
      canonicalKey = "peanut",
      displayName = "Peanut Butter",
      category = InventoryCategory.PANTRY,
      batches = listOf(
        InventoryPackageBatch(
          id = "b_pb",
          inventoryItemId = "inv_peanut",
          quantity = 100.0,
          unit = "g",
          storageLocationId = "loc_pantry",
          expiryDateMillis = fixedNow + oneDayMs,
          userObservationTags = listOf(FreshnessObservationTag.MOLD_OR_SLIME.name),
        ),
      ),
    )
    val safeSpinach = InventoryItem(
      id = "inv_spinach",
      canonicalKey = "spinach",
      displayName = "Spinach",
      category = InventoryCategory.VEGETABLES,
      batches = listOf(
        InventoryPackageBatch(
          id = "b_sp",
          inventoryItemId = "inv_spinach",
          quantity = 150.0,
          unit = "g",
          storageLocationId = "loc_fridge",
          expiryDateMillis = fixedNow + oneDayMs,
          expiryDateSource = ExpiryDateSource.USER_ENTERED,
        ),
      ),
    )
    val peanutRecipe = sampleRecipe("rec_pb", "Peanut Noodles", listOf("Peanut Butter" to "g", "Spinach" to "g"))
    val safeSpinachRecipe = sampleRecipe("rec_sp", "Garlic Spinach", listOf("Spinach" to "g"))

    val insights = PredictiveKitchenEngine.generatePersonalizedInsights(
      inventory = listOf(spoiledPeanutItem, safeSpinach),
      storageLocations = defaultStorage,
      events = emptyList(),
      wasteRecords = emptyList(),
      leftovers = emptyList(),
      recipes = listOf(peanutRecipe, safeSpinachRecipe),
      mealPlanEntries = emptyList(),
      shoppingItems = emptyList(),
      tasks = emptyList(),
      activeHousehold = null,
      currentMember = null,
      allergies = setOf(AllergyOption.PEANUTS),
      strictDietaryTags = setOf(DietaryTag.VEGAN),
      feedbackMap = emptyMap(),
      nowMs = fixedNow,
    )

    val useSoonInsight = insights.firstOrNull { it.dedupKey.startsWith("use_soon:") }
    assertNotNull(useSoonInsight)
    // Peanut recipe must NEVER be suggested; safe Garlic Spinach recipe should be picked
    assertEquals("rec_sp", useSoonInsight?.relatedRecipeId)
    // Inspection-flagged item produces inspection warning insight
    assertTrue(insights.any { it.dedupKey.startsWith("inspect:") })
  }

  @Test
  fun dashboardLayoutPresetsReorderVisibilityAndRestorePrevious() = runBlocking {
    val dao = Phase9FakeDashboardDao()
    val repo = DashboardRepository(dao)

    // Stage preset inference checks
    assertEquals(DashboardStagePreset.GUEST_USER, DashboardRepository.inferStagePreset(false, false, null, 0))
    assertEquals(DashboardStagePreset.EXTENSIVE_INVENTORY, DashboardRepository.inferStagePreset(true, true, null, 12))
    assertEquals(DashboardStagePreset.HOUSEHOLD, DashboardRepository.inferStagePreset(true, true, "hh_1", 5))

    val initial = repo.ensureOrGetLayout(null, DashboardStagePreset.PERSONAL)
    val firstType = initial.widgets.first().widgetType

    // Toggle visibility & verify 1-step restorePreviousLayout rolls back visibility
    repo.toggleWidgetVisibility(null, DashboardWidgetType.RECENT_ACTIVITY, DashboardStagePreset.PERSONAL)
    val afterToggle = repo.observeLayout(null).first()!!
    assertTrue(afterToggle.widgets.first { it.widgetType == DashboardWidgetType.RECENT_ACTIVITY }.isVisible)
    assertTrue(repo.restorePreviousLayout(null))
    val restoredVisibility = repo.observeLayout(null).first()!!
    assertFalse(restoredVisibility.widgets.first { it.widgetType == DashboardWidgetType.RECENT_ACTIVITY }.isVisible)

    // Reorder widget & verify move + restorePreviousLayout
    repo.moveWidget(null, DashboardWidgetType.SAVED_RECIPES, delta = -5, fallbackPreset = DashboardStagePreset.PERSONAL)
    val afterMove = repo.observeLayout(null).first()!!
    assertFalse(afterMove.widgets.first().widgetType == firstType && afterMove.widgets.first { it.widgetType == DashboardWidgetType.SAVED_RECIPES }.orderIndex == 11)
    assertTrue(repo.restorePreviousLayout(null))
    val restoredOrder = repo.observeLayout(null).first()!!
    assertEquals(11, restoredOrder.widgets.first { it.widgetType == DashboardWidgetType.SAVED_RECIPES }.orderIndex)

    // Dismiss + snooze insight feedback persistence
    repo.dismissInsight("ins_key_1")
    val fbMap = repo.insightFeedback.first()
    assertTrue(fbMap["ins_key_1"]?.isDismissed == true)
  }

  @Test
  fun householdPermissionsAndExportFilteringEnforced() {
    val household = Household(id = "hh_1", name = "Family Kitchen", ownerMemberId = "m_owner")
    val limitedMember = HouseholdMember(
      id = "m_guest",
      householdId = "hh_1",
      userId = "u_guest",
      displayName = "Guest Member",
      role = HouseholdRole.LIMITED_MEMBER,
      revokedPermissions = setOf(KitchenPermission.VIEW_INVENTORY, KitchenPermission.VIEW_ACTIVITY),
      membershipStatus = HouseholdMembershipStatus.ACTIVE,
    )

    val hhItem = InventoryItem(
      id = "inv_hh",
      canonicalKey = "milk",
      displayName = "Milk",
      category = InventoryCategory.DAIRY,
      workspaceId = "hh_1",
      batches = listOf(InventoryPackageBatch("b_m", "inv_hh", quantity = 1.0, unit = "L", storageLocationId = "loc_fridge")),
    )

    val restrictedSnap = KitchenAnalyticsEngine.computeUnifiedSnapshot(
      filter = AnalyticsFilter(workspaceId = "hh_1"),
      inventory = listOf(hhItem),
      storageLocations = defaultStorage,
      events = emptyList(),
      purchases = emptyList(),
      wasteRecords = emptyList(),
      leftovers = emptyList(),
      recipes = emptyList(),
      savedRecipeIds = emptySet(),
      shoppingLists = emptyList(),
      shoppingItems = emptyList(),
      mealPlanEntries = emptyList(),
      tasks = emptyList(),
      activeHousehold = household,
      currentMember = limitedMember,
      householdMembers = listOf(limitedMember),
      householdActivities = listOf(
        HouseholdActivityEntry("a1", "hh_1", HouseholdActivityCategory.INVENTORY, "m_owner", "Owner", "Added Milk", "1L"),
      ),
      nowMs = fixedNow,
    )

    // Revoked VIEW_INVENTORY hides household inventory & activity metrics
    assertEquals(0, restrictedSnap.inventory.totalActiveItems.value)
    assertEquals("Restricted", restrictedSnap.household.inventoryContributionsCount.displayValue)

    val exportPayload = AnalyticsExportManager.buildPayload(
      scope = AnalyticsReportScope.DATE_RANGE_FULL,
      snapshot = restrictedSnap,
      activeHousehold = household,
      currentMember = limitedMember,
      nowMs = fixedNow,
    )
    // Limited member cannot export household report without EXPORT_DATA permission
    assertTrue(exportPayload.excludedUnauthorizedNotes.any { it.contains("EXPORT_DATA") })
    assertTrue(exportPayload.sections.isEmpty())
    assertTrue(exportPayload.csvContent.contains("PermissionNotice"))
  }

  @Test
  fun assistantClarificationPermissionAndConfirmationGating() = runBlocking {
    val snapshot = KitchenAnalyticsEngine.computeUnifiedSnapshot(
      filter = AnalyticsFilter(),
      inventory = emptyList(),
      storageLocations = defaultStorage,
      events = emptyList(),
      purchases = emptyList(),
      wasteRecords = emptyList(),
      leftovers = emptyList(),
      recipes = emptyList(),
      savedRecipeIds = emptySet(),
      shoppingLists = emptyList(),
      shoppingItems = emptyList(),
      mealPlanEntries = emptyList(),
      tasks = emptyList(),
      activeHousehold = null,
      currentMember = null,
      householdMembers = emptyList(),
      householdActivities = emptyList(),
      nowMs = fixedNow,
    )

    // 1. Ambiguous query asks clarifying question
    val ambiguous = KitchenIntelligenceAssistantEngine.answerQuery(
      query = "stats",
      snapshot = snapshot,
      inventory = emptyList(),
      storageLocations = defaultStorage,
      events = emptyList(),
      purchases = emptyList(),
      recipes = emptyList(),
      shoppingItems = emptyList(),
      mealPlanEntries = emptyList(),
      tasks = emptyList(),
      activeHousehold = null,
      currentMember = null,
      allergies = emptySet(),
      strictDietaryTags = emptySet(),
      currencySymbol = "$",
      nowMs = fixedNow,
    )
    assertNotNull(ambiguous.clarificationPrompt)

    // 2. Mutation query produces preview with requiresConfirmation = true and checks allergies
    val addPreviewMsg = KitchenIntelligenceAssistantEngine.answerQuery(
      query = "Add Peanut Butter to shopping list",
      snapshot = snapshot,
      inventory = emptyList(),
      storageLocations = defaultStorage,
      events = emptyList(),
      purchases = emptyList(),
      recipes = emptyList(),
      shoppingItems = emptyList(),
      mealPlanEntries = emptyList(),
      tasks = emptyList(),
      activeHousehold = null,
      currentMember = null,
      allergies = setOf(AllergyOption.PEANUTS),
      strictDietaryTags = emptySet(),
      currencySymbol = "$",
      nowMs = fixedNow,
    )
    assertNotNull(addPreviewMsg.proposedAction)
    assertEquals(AssistantActionKind.ADD_SHOPPING_ITEM_CONFIRMED, addPreviewMsg.proposedAction?.actionKind)
    assertTrue(addPreviewMsg.proposedAction?.requiresConfirmation == true)
    assertFalse(addPreviewMsg.proposedAction?.isExecuted == true)
    assertTrue(addPreviewMsg.safetyNotes.any { it.contains("Peanuts") })
  }
}
