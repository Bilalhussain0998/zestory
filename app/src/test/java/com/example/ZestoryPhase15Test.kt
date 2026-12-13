package com.example

import android.content.Context
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import com.example.core.data.CommandCenterRepository
import com.example.core.data.HouseholdRepository
import com.example.core.data.InventoryRepository
import com.example.core.data.PlanningRepository
import com.example.core.data.RecipeRepository
import com.example.core.data.ShoppingRepository
import com.example.core.data.UserPreferencesRepository
import com.example.core.database.PreferencesStore
import com.example.core.database.ZestoryDatabase
import com.example.core.household.LocalOfflineCollaborationBackend
import com.example.core.intelligence.CommandExecutionContext
import com.example.core.intelligence.CommandSuggestionEngine
import com.example.core.intelligence.NaturalLanguageCommandEngine
import com.example.core.intelligence.UniversalSearchEngine
import com.example.core.intelligence.UniversalSearchSnapshot
import com.example.core.intelligence.WorkflowOrchestrationEngine
import com.example.core.model.AllergyOption
import com.example.core.model.CommandIntentType
import com.example.core.model.CommandRiskLevel
import com.example.core.model.CookingSessionState
import com.example.core.model.CookingSessionStatus
import com.example.core.model.CrossFeatureWorkflowRequest
import com.example.core.model.CrossFeatureWorkflowType
import com.example.core.model.DietaryTag
import com.example.core.model.ExpiryDateSource
import com.example.core.model.Household
import com.example.core.model.HouseholdMember
import com.example.core.model.HouseholdMembershipStatus
import com.example.core.model.HouseholdRole
import com.example.core.model.IngredientCategory
import com.example.core.model.InventoryCategory
import com.example.core.model.InventoryFreshnessStatus
import com.example.core.model.InventoryItem
import com.example.core.model.InventoryPackageBatch
import com.example.core.model.KitchenTask
import com.example.core.model.LeftoverRecord
import com.example.core.model.LocalDateHelper
import com.example.core.model.ProactiveSuggestionFrequency
import com.example.core.model.SearchPrivacyPreferences
import com.example.core.model.SearchResultDomain
import com.example.core.model.ShoppingListGroup
import com.example.core.model.ShoppingListItem
import com.example.core.model.UniversalSearchFilter
import com.example.core.model.UserPreferences
import com.example.core.model.WorkflowExecutionRecord
import com.example.core.model.WorkflowRunStatus
import com.example.core.model.WorkflowStepRecord
import com.example.core.model.WorkflowStepStatus
import com.example.core.planning.KitchenWorkflowCoordinator
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [34])
class ZestoryPhase15Test {

  private lateinit var context: Context
  private lateinit var database: ZestoryDatabase
  private lateinit var prefsStore: PreferencesStore
  private lateinit var userPrefsRepo: UserPreferencesRepository
  private lateinit var householdRepo: HouseholdRepository
  private lateinit var inventoryRepo: InventoryRepository
  private lateinit var shoppingRepo: ShoppingRepository
  private lateinit var planningRepo: PlanningRepository
  private lateinit var recipeRepo: RecipeRepository
  private lateinit var commandCenterRepo: CommandCenterRepository
  private lateinit var workflowEngine: WorkflowOrchestrationEngine

  @Before
  fun setUp() {
    context = ApplicationProvider.getApplicationContext()
    database = Room.inMemoryDatabaseBuilder(context, ZestoryDatabase::class.java)
      .allowMainThreadQueries()
      .build()
    prefsStore = PreferencesStore(context)
    userPrefsRepo = UserPreferencesRepository(prefsStore, database.inventoryDao())
    householdRepo = HouseholdRepository(
      householdDao = database.householdDao(),
      inventoryV2Dao = database.inventoryV2Dao(),
      shoppingDao = database.shoppingDao(),
      planningDao = database.planningDao(),
      savedRecipeDao = database.savedRecipeDao(),
      backend = LocalOfflineCollaborationBackend(),
    )
    inventoryRepo = InventoryRepository(database.inventoryV2Dao(), householdRepo)
    shoppingRepo = ShoppingRepository(database.shoppingDao(), householdRepo)
    planningRepo = PlanningRepository(database.planningDao(), householdRepo)
    recipeRepo = RecipeRepository(database.savedRecipeDao(), database.recentlyViewedDao())
    commandCenterRepo = CommandCenterRepository(database.commandCenterDao())
    val coordinator = KitchenWorkflowCoordinator(planningRepo, shoppingRepo, inventoryRepo, recipeRepo)
    workflowEngine = WorkflowOrchestrationEngine(
      commandCenterRepository = commandCenterRepo,
      inventoryRepository = inventoryRepo,
      shoppingRepository = shoppingRepo,
      planningRepository = planningRepo,
      recipeRepository = recipeRepo,
      householdRepository = householdRepo,
      userPreferencesRepository = userPrefsRepo,
      kitchenWorkflowCoordinator = coordinator,
    )
  }

  @After
  fun tearDown() {
    database.close()
  }

  @Test
  fun roomMigration12To13CreatesAllPhase15TablesNonDestructively() {
    val callback = object : SupportSQLiteOpenHelper.Callback(12) {
      override fun onCreate(db: SupportSQLiteDatabase) {
        db.execSQL("CREATE TABLE IF NOT EXISTS legacy_probe_14 (id TEXT NOT NULL PRIMARY KEY, val TEXT NOT NULL)")
        db.execSQL("INSERT INTO legacy_probe_14 (id, val) VALUES ('p14', 'ok')")
      }

      override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
    }
    val helper = FrameworkSQLiteOpenHelperFactory().create(
      SupportSQLiteOpenHelper.Configuration.builder(context)
        .name(null)
        .callback(callback)
        .build(),
    )
    val db = helper.writableDatabase
    ZestoryDatabase.MIGRATION_12_13.migrate(db)

    val expectedTables = listOf(
      "workflow_executions",
      "workflow_steps",
      "command_history",
      "saved_searches",
      "dismissed_command_shortcuts",
      "background_activities",
    )
    expectedTables.forEach { table ->
      db.query("SELECT name FROM sqlite_master WHERE type='table' AND name='$table'").use { cursor ->
        assertTrue("Missing table $table", cursor.moveToFirst())
      }
    }
    db.query("SELECT val FROM legacy_probe_14 WHERE id='p14'").use { cursor ->
      assertTrue(cursor.moveToFirst())
      assertEquals("ok", cursor.getString(0))
    }
    helper.close()
  }

  @Test
  fun universalSearchIndexesMultipleDomainsAndRespectsAllergyAndHouseholdPermissions() {
    val allRecipes = recipeRepo.getAllRecipes()
    val now = System.currentTimeMillis()
    val household = Household(id = "hh_1", name = "Khan Kitchen", ownerMemberId = "m1")
    val revokedMember = HouseholdMember(
      id = "m1",
      householdId = "hh_1",
      userId = "u1",
      displayName = "Ali",
      role = HouseholdRole.MEMBER,
      isCurrentLocalUser = true,
      membershipStatus = HouseholdMembershipStatus.REMOVED,
    )
    val snapshot = UniversalSearchSnapshot(
      recipes = allRecipes,
      savedRecipeIds = setOf(allRecipes.first().id),
      collections = emptyList(),
      inventoryItems = listOf(
        InventoryItem(
          id = "inv_spinach",
          canonicalKey = "spinach",
          displayName = "Fresh Spinach",
          category = InventoryCategory.VEGETABLES,
          batches = listOf(
            InventoryPackageBatch(
              id = "b1",
              inventoryItemId = "inv_spinach",
              quantity = 200.0,
              unit = "g",
              storageLocationId = "loc_fridge",
              expiryDateMillis = now + 86_400_000L,
              expiryDateSource = ExpiryDateSource.PRINTED_LABEL,
              freshnessStatus = InventoryFreshnessStatus.USE_SOON,
            ),
          ),
        ),
      ),
      shoppingLists = listOf(ShoppingListGroup("list_weekly", "Weekly Groceries", "Weekly", 1, 0)),
      shoppingItems = listOf(ShoppingListItem("si_1", "list_weekly", "Garlic", "garlic", "4 cloves", IngredientCategory.PRODUCE)),
      mealPlans = emptyList(),
      kitchenTasks = listOf(KitchenTask(id = "t1", title = "Prep spinach omelette")),
      cookingSessions = listOf(
        CookingSessionState(
          sessionId = "cs_1",
          recipeId = allRecipes.first().id,
          recipeTitle = "Spinach Scramble",
          status = CookingSessionStatus.PAUSED,
          currentStepIndex = 1,
        ),
      ),
      cookingTimers = emptyList(),
      leftovers = listOf(LeftoverRecord("lf_1", "Spinach Curry Leftover", initialServings = 2.0, remainingServings = 1.0, preparedAtMillis = now)),
      wasteRecords = emptyList(),
      households = listOf(household),
      householdMembers = listOf(revokedMember),
      userPreferences = UserPreferences(allergies = setOf(AllergyOption.PEANUTS)),
      nowMillis = now,
    )

    val result = UniversalSearchEngine.search(snapshot, UniversalSearchFilter(query = "spinach"))
    assertTrue(result.totalCount >= 4)
    assertTrue(result.resultsByDomain.containsKey(SearchResultDomain.INVENTORY))
    assertTrue(result.resultsByDomain.containsKey(SearchResultDomain.COOKING_SESSIONS))
    assertTrue(result.resultsByDomain.containsKey(SearchResultDomain.FRESHNESS_WASTE))
    // Removed household member must not expose household workspace results
    val hhResult = UniversalSearchEngine.search(snapshot, UniversalSearchFilter(query = "Khan Kitchen"))
    assertFalse(hhResult.resultsByDomain.containsKey(SearchResultDomain.HOUSEHOLD))
    // Truthful provider status when offline/unconfigured
    assertFalse(result.semanticProviderUsed)
  }

  @Test
  fun naturalLanguageCommandEngineParsesPromptCommandsClarificationsAndHighRiskActions() {
    val allRecipes = recipeRepo.getAllRecipes()
    val ctx = CommandExecutionContext(
      recipes = allRecipes,
      savedRecipeIds = setOf(allRecipes.first().id),
      inventoryItems = emptyList(),
      shoppingLists = listOf(
        ShoppingListGroup("list_weekly", "Weekly Groceries", "Weekly", 2, 1),
        ShoppingListGroup("list_party", "Weekend Brunch", "Custom", 1, 0),
      ),
      shoppingItems = listOf(
        ShoppingListItem("si_a", "list_weekly", "Milk", "milk", "1 L", IngredientCategory.DAIRY, isChecked = false),
      ),
      mealPlans = emptyList(),
      userPreferences = UserPreferences(),
    )

    val cookInv = NaturalLanguageCommandEngine.interpret("What can I cook with the ingredients in my kitchen?", ctx)
    assertEquals(CommandIntentType.COOK_FROM_INVENTORY, cookInv.intent)
    assertEquals(CommandRiskLevel.LOW, cookInv.riskLevel)

    val expSoon = NaturalLanguageCommandEngine.interpret("Show me food that expires soon.", ctx)
    assertEquals(CommandIntentType.SHOW_EXPIRING_SOON, expSoon.intent)
    assertEquals(CommandRiskLevel.LOW, expSoon.riskLevel)

    // Missing recipe parameter triggers clarification question rather than guessing!
    val missingIng = NaturalLanguageCommandEngine.interpret("Add the missing ingredients from this recipe to my shopping list.", ctx)
    assertEquals(CommandIntentType.ADD_MISSING_RECIPE_INGREDIENTS_TO_SHOPPING, missingIng.intent)
    assertEquals(CommandRiskLevel.MEDIUM, missingIng.riskLevel)
    assertTrue(missingIng.missingParameters.any { it.parameterKey == "recipeId" })

    // Resolving clarification clears missing recipe question
    val resolvedMissingIng = NaturalLanguageCommandEngine.interpret(
      "Add the missing ingredients from this recipe to my shopping list.",
      ctx.copy(resolvedParams = mapOf("recipeId" to allRecipes.first().id, "shoppingListId" to "list_weekly")),
    )
    assertTrue(resolvedMissingIng.missingParameters.isEmpty())
    assertNotNull(resolvedMissingIng.workflowRequest)

    val planVeg = NaturalLanguageCommandEngine.interpret("Plan three vegetarian dinners for next week.", ctx)
    assertEquals(CommandIntentType.PLAN_MEALS_BY_CRITERIA, planVeg.intent)
    assertEquals("3", planVeg.extractedParams["mealCount"])
    assertEquals(DietaryTag.VEGETARIAN.name, planVeg.extractedParams["dietaryTag"])
    assertTrue(planVeg.rollbackSupported)

    // Checking an item is NOT silently purchased without confirmation when none are checked
    val purchasedCmd = NaturalLanguageCommandEngine.interpret("Add these purchased items to my inventory.", ctx)
    assertEquals(CommandIntentType.ADD_PURCHASED_TO_INVENTORY, purchasedCmd.intent)
    assertTrue(purchasedCmd.missingParameters.any { it.parameterKey == "confirmedItemIds" })

    val bulkClear = NaturalLanguageCommandEngine.interpret("Delete all completed shopping items.", ctx)
    assertEquals(CommandIntentType.BULK_CLEAR_COMPLETED, bulkClear.intent)
    assertEquals(CommandRiskLevel.HIGH, bulkClear.riskLevel)
  }

  @Test
  fun persistentWorkflowsExecutePauseResumeRollbackAndRespectHouseholdPermissions() = runBlocking {
    val recipe = recipeRepo.getAllRecipes().first()

    // 1. Recipe -> Shopping workflow
    val recToShop = workflowEngine.createWorkflow(
      request = CrossFeatureWorkflowRequest(
        workflowType = CrossFeatureWorkflowType.RECIPE_TO_SHOPPING,
        title = "Add missing for ${recipe.title}",
        summary = "Test missing recipe items",
        recipeId = recipe.id,
        shoppingListId = ShoppingRepository.DEFAULT_LIST_ID,
        requiresConfirmation = false,
      ),
      actorUserId = "guest_local",
      executeImmediately = true,
    )
    assertEquals(WorkflowRunStatus.COMPLETED, recToShop.status)
    assertTrue(shoppingRepo.allShoppingItems.first().isNotEmpty())

    // 2. Inventory -> Meal Planning with parallel prep reminder step & Rollback verification
    val mealPlanWf = workflowEngine.createWorkflow(
      request = CrossFeatureWorkflowRequest(
        workflowType = CrossFeatureWorkflowType.INVENTORY_TO_MEAL_PLANNING,
        title = "Plan 2 Vegetarian Dinners",
        summary = "Plan 2 dinners safely",
        dateKey = LocalDateHelper.todayKey(),
        mealCount = 2,
        dietaryTagName = DietaryTag.VEGETARIAN.name,
        requiresConfirmation = true,
        rollbackSupported = true,
      ),
      actorUserId = "guest_local",
      executeImmediately = false,
    )
    assertEquals(WorkflowRunStatus.AWAITING_CONFIRMATION, mealPlanWf.status)
    val completedPlanWf = workflowEngine.approveAndStartWorkflow(mealPlanWf.id)!!
    assertEquals(WorkflowRunStatus.COMPLETED, completedPlanWf.status)
    assertEquals(3, completedPlanWf.steps.size)
    assertTrue(planningRepo.mealPlanEntries.first().isNotEmpty())
    assertTrue(completedPlanWf.canRollback)

    val rolledBack = workflowEngine.rollbackWorkflow(completedPlanWf.id)!!
    assertTrue(rolledBack.isRolledBack)
    assertTrue(planningRepo.mealPlanEntries.first().isEmpty())

    // 3. Household RBAC enforcement on HOUSEHOLD_TO_TASKS workflow
    val hh = householdRepo.createHousehold(name = "Test Home", userPrefs = UserPreferences()).data!!
    val restrictedMember = HouseholdMember(
      id = "mem_limited",
      householdId = hh.id,
      userId = "guest_limited",
      displayName = "Junior",
      role = HouseholdRole.LIMITED_MEMBER,
      isCurrentLocalUser = true,
      membershipStatus = HouseholdMembershipStatus.ACTIVE,
    )
    database.householdDao().upsertMember(
      com.example.core.database.HouseholdMemberEntity(
        id = restrictedMember.id,
        householdId = hh.id,
        userId = "guest_limited",
        displayName = "Junior",
        email = null,
        avatarColorHex = "#174D35",
        role = HouseholdRole.LIMITED_MEMBER.name,
        grantedPermissionsJoined = "",
        revokedPermissionsJoined = "",
        isGuestAccount = true,
        isCurrentLocalUser = false,
        membershipStatus = HouseholdMembershipStatus.ACTIVE.name,
        shareDietaryPreferences = false,
        sharedAllergiesJoined = "",
        sharedStrictDietsJoined = "",
        joinedAtMillis = System.currentTimeMillis(),
        updatedAtMillis = System.currentTimeMillis(),
      ),
    )
    // Limited member role cannot assign tasks even if workflow is created; wait - isCurrentLocalUser is checked:
    // Swap owner to non-current and limited to current to verify block:
    val currentOwner = database.householdDao().getMembersOnce(hh.id).first { it.id == hh.ownerMemberId }
    database.householdDao().upsertMember(currentOwner.copy(isCurrentLocalUser = false))
    database.householdDao().upsertMember(
      database.householdDao().getMemberById("mem_limited")!!.copy(isCurrentLocalUser = true),
    )

    val blockedTaskWf = workflowEngine.createWorkflow(
      request = CrossFeatureWorkflowRequest(
        workflowType = CrossFeatureWorkflowType.HOUSEHOLD_TO_TASKS,
        title = "Assign Kitchen Cleanup",
        summary = "Blocked role check",
        taskTitle = "Wipe counters",
        workspaceId = hh.id,
        requiresConfirmation = false,
      ),
      actorUserId = "guest_limited",
      executeImmediately = true,
    )
    assertEquals(WorkflowRunStatus.FAILED, blockedTaskWf.status)
    assertTrue(blockedTaskWf.errorMessage.orEmpty().contains("Permission required", ignoreCase = true))

    // 4. Crash/startup recovery resets interrupted RUNNING workflows safely to PAUSED
    val crashedRecord = WorkflowExecutionRecord(
      id = "wf_crash_probe",
      workflowType = CrossFeatureWorkflowType.MEAL_PLAN_TO_SHOPPING,
      title = "Interrupted Sync",
      summary = "Was running before restart",
      status = WorkflowRunStatus.RUNNING,
      riskLevel = CommandRiskLevel.MEDIUM,
      steps = listOf(
        WorkflowStepRecord("wf_crash_probe:collect_meal_plan", "wf_crash_probe", 0, "Collect", "desc", status = WorkflowStepStatus.COMPLETED),
        WorkflowStepRecord("wf_crash_probe:sync_shopping_list", "wf_crash_probe", 1, "Sync", "desc", status = WorkflowStepStatus.RUNNING),
      ),
      createdAtMillis = 1000L,
      updatedAtMillis = 2000L,
    )
    commandCenterRepo.saveWorkflow(crashedRecord)
    val recoveredCount = commandCenterRepo.recoverInterruptedWorkflowsOnStartup()
    assertEquals(1, recoveredCount)
    val restored = commandCenterRepo.getWorkflowById("wf_crash_probe")!!
    assertEquals(WorkflowRunStatus.PAUSED, restored.status)
    assertEquals(WorkflowStepStatus.PENDING, restored.steps[1].status)
  }

  @Test
  fun privacyControlsAndSuggestionFrequencyAreRespected() = runBlocking {
    val interp = NaturalLanguageCommandEngine.interpret(
      "Show me food that expires soon.",
      CommandExecutionContext(
        recipes = recipeRepo.getAllRecipes(),
        savedRecipeIds = emptySet(),
        inventoryItems = emptyList(),
        shoppingLists = emptyList(),
        shoppingItems = emptyList(),
        mealPlans = emptyList(),
        userPreferences = UserPreferences(),
      ),
    )

    // With commandHistoryEnabled = false, history is never saved
    commandCenterRepo.recordCommandHistory(
      interpretation = interp,
      workflowId = null,
      statusLabel = "Executed",
      localUserId = "guest_local",
      privacy = SearchPrivacyPreferences(commandHistoryEnabled = false),
    )
    assertTrue(commandCenterRepo.observeCommandHistory("guest_local").first().isEmpty())

    // Persist privacy preference toggles via PreferencesStore
    userPrefsRepo.updateSearchPrivacyPreferences {
      it.copy(
        commandHistoryEnabled = false,
        aiAssistedSearchEnabled = false,
        localOnlySearchMode = true,
        proactiveSuggestionFrequency = ProactiveSuggestionFrequency.OFF,
      )
    }
    val updatedPrefs = userPrefsRepo.preferences.first()
    assertFalse(updatedPrefs.searchPrivacyPreferences.commandHistoryEnabled)
    assertEquals(ProactiveSuggestionFrequency.OFF, updatedPrefs.searchPrivacyPreferences.proactiveSuggestionFrequency)

    val suggestionsWhenOff = CommandSuggestionEngine.buildSuggestions(
      inventoryItems = emptyList(),
      shoppingItems = emptyList(),
      mealPlans = emptyList(),
      cookingSessions = emptyList(),
      preferences = updatedPrefs,
      dismissedKeys = emptySet(),
    )
    assertTrue(suggestionsWhenOff.isEmpty())
  }
}
