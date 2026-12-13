package com.example.core.intelligence

import com.example.core.ai.engine.IngredientIntelligenceEngine
import com.example.core.ai.engine.SafetyValidationEngine
import com.example.core.ai.engine.SafetyVerdict
import com.example.core.ai.validation.SemanticSearchQueryPlan
import com.example.core.household.HouseholdPermissionEngine
import com.example.core.inventory.FreshnessIntelligence
import com.example.core.inventory.InventoryUnitAggregator
import com.example.core.model.CommandRiskLevel
import com.example.core.model.ContextualActionType
import com.example.core.model.CookingSessionState
import com.example.core.model.CookingSessionStatus
import com.example.core.model.CookingTimer
import com.example.core.model.FoodWasteRecord
import com.example.core.model.Household
import com.example.core.model.HouseholdMember
import com.example.core.model.HouseholdMembershipStatus
import com.example.core.model.InventoryFreshnessStatus
import com.example.core.model.InventoryItem
import com.example.core.model.KitchenPermission
import com.example.core.model.KitchenTask
import com.example.core.model.LeftoverRecord
import com.example.core.model.MealPlanEntry
import com.example.core.model.PersonalizationContext
import com.example.core.model.Recipe
import com.example.core.model.RecipeCollection
import com.example.core.model.RecipeFilter
import com.example.core.model.RecipeProvenanceType
import com.example.core.model.SearchContextualAction
import com.example.core.model.SearchResultDomain
import com.example.core.model.SearchSortOption
import com.example.core.model.ShoppingListGroup
import com.example.core.model.ShoppingListItem
import com.example.core.model.UniversalSearchFilter
import com.example.core.model.UniversalSearchItem
import com.example.core.model.UniversalSearchSort
import com.example.core.model.UniversalSearchWorkspaceResult
import com.example.core.model.UserPreferences
import com.example.core.navigation.ZestoryRoutes
import com.example.core.network.IngredientIdentityResolver

data class UniversalSearchSnapshot(
  val recipes: List<Recipe>,
  val savedRecipeIds: Set<String>,
  val collections: List<RecipeCollection>,
  val inventoryItems: List<InventoryItem>,
  val shoppingLists: List<ShoppingListGroup>,
  val shoppingItems: List<ShoppingListItem>,
  val mealPlans: List<MealPlanEntry>,
  val kitchenTasks: List<KitchenTask>,
  val cookingSessions: List<CookingSessionState>,
  val cookingTimers: List<CookingTimer>,
  val leftovers: List<LeftoverRecord>,
  val wasteRecords: List<FoodWasteRecord>,
  val households: List<Household>,
  val householdMembers: List<HouseholdMember>,
  val userPreferences: UserPreferences,
  val personalizationContext: PersonalizationContext? = null,
  val activeWorkspaceId: String? = null,
  val currentMember: HouseholdMember? = null,
  val activeHousehold: Household? = null,
  val nowMillis: Long = System.currentTimeMillis(),
  val aiSearchPlan: SemanticSearchQueryPlan? = null,
  val semanticProviderConnected: Boolean = false,
)

/**
 * Unified local indexed search across all Zestory domains.
 * Reuses LocalRecipeSearchEngine, GlobalLanguageEngine, SafetyValidationEngine, and HouseholdPermissionEngine
 * without duplicating recipe ranking or dietary safety rules.
 */
object UniversalSearchEngine {

  fun search(
    snapshot: UniversalSearchSnapshot,
    filter: UniversalSearchFilter,
    savedRecipesOnly: Boolean = false,
    unfinishedCookingOnly: Boolean = false,
  ): UniversalSearchWorkspaceResult {
    val rawQuery = filter.query.trim()
    val intent = LocalRecipeSearchEngine.parseNaturalLanguageQuery(
      rawQuery = rawQuery,
      userPreferences = snapshot.userPreferences,
      aiPlan = snapshot.aiSearchPlan,
    )
    val ownedKeys = snapshot.inventoryItems
      .filter { !it.isArchived && it.activeBatches.isNotEmpty() }
      .map { IngredientIntelligenceEngine.canonicalKey(it.canonicalKey) }
      .toSet()

    val urgentKeys = snapshot.inventoryItems
      .filter { !it.isArchived }
      .filter { item ->
        item.activeBatches.any { batch ->
          val st = FreshnessIntelligence.evaluateBatchStatus(batch, snapshot.nowMillis)
          st == InventoryFreshnessStatus.USE_SOON || st == InventoryFreshnessStatus.EXPIRED || st == InventoryFreshnessStatus.MAY_BE_AGING
        }
      }
      .map { IngredientIntelligenceEngine.canonicalKey(it.canonicalKey) }
      .toSet()

    val expandedTokens = linkedSetOf<String>().apply {
      if (rawQuery.isNotBlank()) {
        add(rawQuery.lowercase())
        intent.normalizedTokens.forEach { tok ->
          add(tok)
          addAll(LocalRecipeSearchEngine.expandTermWithSynonyms(tok))
          addAll(GlobalLanguageEngine.expandSearchQueryTerms(tok))
        }
      }
    }

    val activeDomains = if (filter.selectedDomains.isEmpty()) {
      SearchResultDomain.entries.toSet()
    } else {
      filter.selectedDomains
    }

    val allItems = mutableListOf<UniversalSearchItem>()

    // 1. Catalog & AI/Studio Recipes
    if (SearchResultDomain.RECIPES in activeDomains || SearchResultDomain.AI_RECIPES in activeDomains) {
      val candidateRecipes = if (savedRecipesOnly) {
        snapshot.recipes.filter { it.id in snapshot.savedRecipeIds }
      } else {
        snapshot.recipes
      }
      val recipeFilter = RecipeFilter(
        searchQuery = rawQuery,
        dietaryTag = filter.dietaryTag,
        maxCookMinutes = filter.maxCookMinutes,
      )
      val richMatches = LocalRecipeSearchEngine.search(
        recipes = candidateRecipes,
        intent = intent,
        filter = recipeFilter,
        sortOption = SearchSortOption.RELEVANCE,
        ownedIngredientKeys = ownedKeys,
        urgentInventoryKeys = urgentKeys,
        userPreferences = snapshot.userPreferences,
        personalizationContext = snapshot.personalizationContext,
      )

      richMatches.forEach { rich ->
        val recipe = rich.matchResult.recipe
        val isStudioOrAi = recipe.isAiGenerated ||
          recipe.provenanceType == RecipeProvenanceType.AI_GENERATED ||
          recipe.provenanceType == RecipeProvenanceType.USER_CREATED
        val domain = if (isStudioOrAi) SearchResultDomain.AI_RECIPES else SearchResultDomain.RECIPES
        if (domain !in activeDomains) return@forEach

        if (filter.allergySafeOnly) {
          val report = SafetyValidationEngine.validateRecipe(
            recipe = recipe,
            allergies = snapshot.userPreferences.allergies,
            strictDietaryTags = snapshot.userPreferences.strictDietaryTags,
            flexibleDietaryTags = snapshot.userPreferences.flexibleDietaryTags,
          )
          if (report.verdict == SafetyVerdict.BLOCKED) return@forEach
        }

        val urgentCount = recipe.ingredients.count { ing ->
          IngredientIntelligenceEngine.canonicalKey(ing.normalizedKey) in urgentKeys
        }
        val missingRequired = rich.matchResult.missingIngredients.count { !it.isOptional }
        val isSaved = recipe.id in snapshot.savedRecipeIds

        val actions = buildList {
          add(
            SearchContextualAction(
              id = "act_open_${recipe.id}",
              label = "View Recipe",
              actionType = ContextualActionType.OPEN_ROUTE,
              riskLevel = CommandRiskLevel.LOW,
              targetRoute = ZestoryRoutes.recipeDetail(recipe.id),
              targetEntityId = recipe.id,
            ),
          )
          if (!isSaved) {
            add(
              SearchContextualAction(
                id = "act_save_${recipe.id}",
                label = "Save",
                actionType = ContextualActionType.SAVE_RECIPE,
                riskLevel = CommandRiskLevel.LOW,
                targetEntityId = recipe.id,
              ),
            )
          }
          if (missingRequired > 0) {
            add(
              SearchContextualAction(
                id = "act_shop_${recipe.id}",
                label = "Add $missingRequired Missing",
                actionType = ContextualActionType.ADD_MISSING_TO_SHOPPING,
                riskLevel = CommandRiskLevel.MEDIUM,
                targetEntityId = recipe.id,
                confirmationNote = "Adds missing ingredients from '${recipe.title}' after subtracting kitchen inventory.",
              ),
            )
          }
          add(
            SearchContextualAction(
              id = "act_plan_${recipe.id}",
              label = "Plan Meal",
              actionType = ContextualActionType.SCHEDULE_MEAL_PLAN,
              riskLevel = CommandRiskLevel.MEDIUM,
              targetEntityId = recipe.id,
              confirmationNote = "Schedules '${recipe.title}' on today's meal plan.",
            ),
          )
        }

        allItems.add(
          UniversalSearchItem(
            id = "rec_${recipe.id}",
            domain = domain,
            title = recipe.title,
            subtitle = "${recipe.cuisine} • ${recipe.totalMinutes} min • ${rich.matchResult.availabilityPercent}% stock match",
            badgeLabel = if (isStudioOrAi) recipe.provenanceType.label else recipe.mealType.label,
            targetRoute = ZestoryRoutes.recipeDetail(recipe.id),
            relevanceScore = rich.relevanceScore + (if (isSaved && savedRecipesOnly) 20.0 else 0.0),
            urgencyScore = urgentCount * 35.0,
            estimatedMinutes = recipe.totalMinutes,
            updatedAtMillis = recipe.lastModifiedAtMillis,
            matchReasons = rich.matchExplanations.ifEmpty {
              listOf(
                "${rich.matchResult.availableRequiredCount}/${rich.matchResult.requiredCount} required ingredients ready",
              )
            },
            truthLabel = if (isStudioOrAi) recipe.sourceAttribution else "Local Catalog • Nutrition Estimate",
            contextualActions = actions,
            recipeId = recipe.id,
          ),
        )
      }
    }

    // 2. Saved Collections & Saved Recipes
    if (SearchResultDomain.SAVED_COLLECTIONS in activeDomains) {
      snapshot.collections.forEach { col ->
        val score = scoreTextMatch(
          haystack = "${col.name} ${col.description}",
          rawQuery = rawQuery,
          expandedTokens = expandedTokens,
        )
        if (score > 0.0 || rawQuery.isBlank()) {
          allItems.add(
            UniversalSearchItem(
              id = "col_${col.id}",
              domain = SearchResultDomain.SAVED_COLLECTIONS,
              title = col.name,
              subtitle = "${col.recipeIds.size} saved recipe(s)${if (col.isSharedWithHousehold) " • Household shared" else ""}",
              badgeLabel = if (col.isDefault) "All Saved" else "Collection",
              targetRoute = ZestoryRoutes.SAVED,
              relevanceScore = score + 10.0,
              updatedAtMillis = col.updatedAtMillis,
              matchReasons = listOfNotNull(
                "Collection (${col.recipeIds.size} items)",
                if (rawQuery.isNotBlank()) "Matches '$rawQuery'" else null,
              ),
              truthLabel = "Verified Local Collection",
              contextualActions = listOf(
                SearchContextualAction(
                  id = "act_col_${col.id}",
                  label = "Open Saved",
                  actionType = ContextualActionType.OPEN_ROUTE,
                  riskLevel = CommandRiskLevel.LOW,
                  targetRoute = ZestoryRoutes.SAVED,
                  targetEntityId = col.id,
                ),
              ),
            ),
          )
        }
      }
    }

    // 3. Kitchen Inventory
    if (SearchResultDomain.INVENTORY in activeDomains) {
      snapshot.inventoryItems
        .filter { !it.isArchived }
        .filter {
          HouseholdPermissionEngine.isResourceVisibleInWorkspace(
            resourceWorkspaceId = it.workspaceId,
            isPrivatePersonal = false,
            activeWorkspaceId = snapshot.activeWorkspaceId,
          )
        }
        .forEach { item ->
          val agg = InventoryUnitAggregator.aggregateItemStock(item)
          val urgentCount = item.activeBatches.count { b ->
            FreshnessIntelligence.evaluateBatchStatus(b, snapshot.nowMillis) != InventoryFreshnessStatus.FRESH_LOOKING
          }
          if (filter.expiringOnly && urgentCount == 0) return@forEach

          val score = scoreTextMatch(
            haystack = "${item.displayName} ${item.canonicalKey} ${item.category.label} ${item.subCategory} ${item.notes} ${item.tags.joinToString(" ")}",
            rawQuery = rawQuery,
            expandedTokens = expandedTokens,
          )
          if (score > 0.0 || (rawQuery.isBlank() && (filter.expiringOnly || urgentCount > 0))) {
            val reasons = buildList {
              if (rawQuery.isNotBlank()) add("Inventory item match")
              if (urgentCount > 0) add("$urgentCount batch(es) need attention / expiry check")
              add("Stock: ${agg.displaySummary}")
            }
            allItems.add(
              UniversalSearchItem(
                id = "inv_${item.id}",
                domain = SearchResultDomain.INVENTORY,
                title = item.displayName,
                subtitle = "${item.category.label} • ${agg.displaySummary} • ${item.activeBatches.size} batch(es)",
                badgeLabel = if (urgentCount > 0) "Use Soon" else "In Stock",
                targetRoute = ZestoryRoutes.inventoryDetail(item.id),
                relevanceScore = score + (urgentCount * 12.0),
                urgencyScore = urgentCount * 50.0,
                updatedAtMillis = item.updatedAtMillis,
                matchReasons = reasons,
                truthLabel = "Verified Kitchen Inventory",
                contextualActions = listOf(
                  SearchContextualAction(
                    id = "act_inv_open_${item.id}",
                    label = "Inspect Item",
                    actionType = ContextualActionType.OPEN_ROUTE,
                    riskLevel = CommandRiskLevel.LOW,
                    targetRoute = ZestoryRoutes.inventoryDetail(item.id),
                    targetEntityId = item.id,
                  ),
                  SearchContextualAction(
                    id = "act_inv_cook_${item.id}",
                    label = "Cook With This",
                    actionType = ContextualActionType.RUN_WORKFLOW,
                    riskLevel = CommandRiskLevel.LOW,
                    targetEntityId = item.id,
                    secondaryEntityId = item.displayName,
                  ),
                ),
                inventoryItemId = item.id,
              ),
            )
          }
        }
    }

    // 4. Shopping Lists & Items
    if (SearchResultDomain.SHOPPING in activeDomains) {
      snapshot.shoppingLists.filter { !it.isArchived }.forEach { list ->
        val score = scoreTextMatch("${list.name} ${list.notes}", rawQuery, expandedTokens)
        if (score > 0.0) {
          allItems.add(
            UniversalSearchItem(
              id = "slist_${list.id}",
              domain = SearchResultDomain.SHOPPING,
              title = list.name,
              subtitle = "${list.itemCount - list.completedCount} remaining • ${list.completedCount} checked",
              badgeLabel = "Shopping List",
              targetRoute = ZestoryRoutes.planningWorkspace("SHOPPING"),
              relevanceScore = score + 10.0,
              updatedAtMillis = list.updatedAtMillis,
              matchReasons = listOf("Matches shopping list name"),
              truthLabel = "Verified Local Shopping List",
              shoppingListId = list.id,
              contextualActions = listOf(
                SearchContextualAction(
                  id = "act_slist_${list.id}",
                  label = "Open List",
                  actionType = ContextualActionType.OPEN_ROUTE,
                  riskLevel = CommandRiskLevel.LOW,
                  targetRoute = ZestoryRoutes.planningWorkspace("SHOPPING"),
                  targetEntityId = list.id,
                ),
              ),
            ),
          )
        }
      }

      snapshot.shoppingItems.forEach { item ->
        val score = scoreTextMatch(
          "${item.name} ${item.normalizedKey} ${item.category.displayName} ${item.sourceRecipeTitle.orEmpty()} ${item.notes}",
          rawQuery,
          expandedTokens,
        )
        if (score > 0.0) {
          allItems.add(
            UniversalSearchItem(
              id = "sitem_${item.id}",
              domain = SearchResultDomain.SHOPPING,
              title = item.name,
              subtitle = buildString {
                if (item.quantity.isNotBlank()) append(item.quantity).append(" • ")
                append(if (item.isChecked) "Checked (not yet added to inventory)" else "To buy")
                item.sourceRecipeTitle?.let { append(" • From: ").append(it) }
              },
              badgeLabel = if (item.isChecked) "Checked" else "To Buy",
              targetRoute = ZestoryRoutes.planningWorkspace("SHOPPING"),
              relevanceScore = score + if (!item.isChecked) 6.0 else 0.0,
              updatedAtMillis = item.updatedAtMillis,
              matchReasons = listOf("Shopping item • Checked ≠ Purchased until confirmed"),
              truthLabel = "Verified Shopping Item",
              shoppingListId = item.listId,
              contextualActions = listOf(
                SearchContextualAction(
                  id = "act_toggle_shop_${item.id}",
                  label = if (item.isChecked) "Uncheck" else "Check Item",
                  actionType = ContextualActionType.TOGGLE_SHOPPING_CHECK,
                  riskLevel = CommandRiskLevel.LOW,
                  targetEntityId = item.id,
                ),
              ),
            ),
          )
        }
      }
    }

    // 5. Meal Plans
    if (SearchResultDomain.MEAL_PLANS in activeDomains) {
      val recipesById = snapshot.recipes.associateBy { it.id }
      snapshot.mealPlans
        .filter {
          HouseholdPermissionEngine.isResourceVisibleInWorkspace(
            resourceWorkspaceId = it.workspaceId,
            isPrivatePersonal = it.isPrivatePersonal,
            activeWorkspaceId = snapshot.activeWorkspaceId,
          )
        }
        .forEach { entry ->
          val recipeTitle = entry.recipeId?.let { recipesById[it]?.title } ?: entry.customMealTitle ?: "Planned Meal"
          val haystack = "$recipeTitle ${entry.slotDisplayName} ${entry.localDateKey} ${entry.notes}"
          val score = scoreTextMatch(haystack, rawQuery, expandedTokens)
          if (score > 0.0) {
            allItems.add(
              UniversalSearchItem(
                id = "mp_${entry.id}",
                domain = SearchResultDomain.MEAL_PLANS,
                title = recipeTitle,
                subtitle = "${entry.localDateKey} • ${entry.slotDisplayName} • ${entry.servings} servings (${entry.status.label})",
                badgeLabel = entry.status.label,
                targetRoute = ZestoryRoutes.planningWorkspace("MEAL_PLAN"),
                relevanceScore = score + 8.0,
                estimatedMinutes = (entry.estimatedPrepMinutes ?: 0) + (entry.estimatedCookMinutes ?: 0),
                updatedAtMillis = entry.updatedAtMillis,
                matchReasons = listOf("Scheduled meal plan (${entry.localDateKey})"),
                truthLabel = "Verified Meal Plan Entry",
                recipeId = entry.recipeId,
              ),
            )
          }
        }
    }

    // 6. Calendar & Kitchen Tasks
    if (SearchResultDomain.CALENDAR_TASKS in activeDomains) {
      snapshot.kitchenTasks
        .filter { it.workspaceId == snapshot.activeWorkspaceId }
        .filter { !unfinishedCookingOnly || !it.isCompleted }
        .forEach { task ->
          val haystack = "${task.title} ${task.notes} ${task.type.label} ${task.localDateKey} ${task.assignedMemberName.orEmpty()}"
          val score = if (unfinishedCookingOnly && rawQuery.isBlank()) {
            20.0
          } else {
            scoreTextMatch(haystack, rawQuery, expandedTokens)
          }
          if (score > 0.0) {
            allItems.add(
              UniversalSearchItem(
                id = "task_${task.id}",
                domain = SearchResultDomain.CALENDAR_TASKS,
                title = task.title,
                subtitle = "${task.type.label} • ${task.localDateKey}${task.assignedMemberName?.let { " • Assigned: $it" } ?: ""}",
                badgeLabel = if (task.isCompleted) "Completed" else task.priority.label,
                targetRoute = ZestoryRoutes.planningWorkspace("CALENDAR"),
                relevanceScore = score + if (!task.isCompleted) 10.0 else 0.0,
                urgencyScore = if (!task.isCompleted) task.priority.rank * 20.0 else 0.0,
                updatedAtMillis = task.updatedAtMillis,
                matchReasons = listOf(if (task.isCompleted) "Completed task" else "Pending kitchen task"),
                truthLabel = "Verified Local Task",
              ),
            )
          }
        }
    }

    // 7. Cooking Sessions & Active Timers (Unfinished cooking tasks)
    if (SearchResultDomain.COOKING_SESSIONS in activeDomains) {
      snapshot.cookingSessions
        .filter {
          !unfinishedCookingOnly || it.status == CookingSessionStatus.ACTIVE ||
            it.status == CookingSessionStatus.PAUSED || it.status == CookingSessionStatus.PREPARING
        }
        .forEach { sess ->
          val score = if (unfinishedCookingOnly) {
            35.0
          } else {
            scoreTextMatch("${sess.recipeTitle} ${sess.status.label}", rawQuery, expandedTokens)
          }
          if (score > 0.0) {
            allItems.add(
              UniversalSearchItem(
                id = "cook_${sess.sessionId}",
                domain = SearchResultDomain.COOKING_SESSIONS,
                title = "Cooking: ${sess.recipeTitle}",
                subtitle = "Step ${sess.currentStepIndex + 1} • ${sess.status.label} • ${sess.servings} servings",
                badgeLabel = sess.status.label,
                targetRoute = ZestoryRoutes.guidedCooking(sess.recipeId),
                relevanceScore = score + 15.0,
                urgencyScore = if (sess.status == CookingSessionStatus.ACTIVE || sess.status == CookingSessionStatus.PAUSED) 70.0 else 10.0,
                updatedAtMillis = sess.lastActiveAtMillis,
                matchReasons = listOf("Active / recoverable guided cooking session"),
                truthLabel = "Verified Cooking Session",
                recipeId = sess.recipeId,
                contextualActions = listOf(
                  SearchContextualAction(
                    id = "act_resume_cook_${sess.sessionId}",
                    label = "Resume Cooking",
                    actionType = ContextualActionType.OPEN_ROUTE,
                    riskLevel = CommandRiskLevel.LOW,
                    targetRoute = ZestoryRoutes.guidedCooking(sess.recipeId),
                    targetEntityId = sess.sessionId,
                  ),
                ),
              ),
            )
          }
        }

      snapshot.cookingTimers.filter { !it.isCompleted }.forEach { timer ->
        val score = if (unfinishedCookingOnly) 30.0 else scoreTextMatch("${timer.label} ${timer.stepTitle.orEmpty()}", rawQuery, expandedTokens)
        if (score > 0.0) {
          val mins = (timer.remainingSeconds + 59) / 60
          allItems.add(
            UniversalSearchItem(
              id = "timer_${timer.id}",
              domain = SearchResultDomain.COOKING_SESSIONS,
              title = "Timer: ${timer.label}",
              subtitle = "$mins min remaining • ${if (timer.isRunning) "Running" else "Paused"}",
              badgeLabel = if (timer.isRunning) "Running" else "Paused",
              targetRoute = ZestoryRoutes.HOME,
              relevanceScore = score,
              urgencyScore = 80.0,
              estimatedMinutes = mins,
              updatedAtMillis = timer.createdAtMillis,
              matchReasons = listOf("Unfinished cooking timer"),
              truthLabel = "Verified Timer State",
            ),
          )
        }
      }
    }

    // 8. Freshness, Leftovers & Waste Alerts
    if (SearchResultDomain.FRESHNESS_WASTE in activeDomains) {
      snapshot.inventoryItems
        .filter { !it.isArchived }
        .forEach { item ->
          item.activeBatches.forEach { batch ->
            val assessed = FreshnessIntelligence.evaluateBatchStatus(batch, snapshot.nowMillis)
            val daysLeft = FreshnessIntelligence.daysUntilExpiry(batch, snapshot.nowMillis)
            val isAttention = assessed != InventoryFreshnessStatus.FRESH_LOOKING
            if (isAttention || filter.expiringOnly) {
              val score = if (filter.expiringOnly && rawQuery.isBlank()) {
                40.0 - (daysLeft ?: 5).toDouble()
              } else {
                scoreTextMatch("${item.displayName} ${assessed.label} ${batch.batchLabel}", rawQuery, expandedTokens)
              }
              if (score > 0.0 || (filter.expiringOnly && isAttention)) {
                val daysText = when {
                  daysLeft == null -> FreshnessIntelligence.provenanceBadgeText(batch)
                  daysLeft < 0 -> "${-daysLeft} day(s) past recorded date"
                  daysLeft == 0 -> "Expires today"
                  else -> "Expires in $daysLeft day(s)"
                }
                allItems.add(
                  UniversalSearchItem(
                    id = "fresh_${batch.id}",
                    domain = SearchResultDomain.FRESHNESS_WASTE,
                    title = "${item.displayName} — ${assessed.label}",
                    subtitle = "$daysText • ${FreshnessIntelligence.provenanceBadgeText(batch)}",
                    badgeLabel = assessed.label,
                    targetRoute = ZestoryRoutes.foodSafetyWorkspace("OVERVIEW"),
                    relevanceScore = score + 18.0,
                    urgencyScore = 100.0 - (daysLeft ?: 3).coerceIn(-5, 30),
                    updatedAtMillis = batch.updatedAtMillis,
                    matchReasons = listOf("Freshness / expiry attention", FreshnessIntelligence.provenanceBadgeText(batch)),
                    truthLabel = FreshnessIntelligence.provenanceBadgeText(batch),
                    inventoryItemId = item.id,
                    contextualActions = listOf(
                      SearchContextualAction(
                        id = "act_use_first_${batch.id}",
                        label = "Use-First Workflow",
                        actionType = ContextualActionType.RUN_WORKFLOW,
                        riskLevel = CommandRiskLevel.MEDIUM,
                        targetEntityId = item.id,
                        secondaryEntityId = item.displayName,
                        confirmationNote = "Finds safe recipes using '${item.displayName}' and schedules a Use-First reminder.",
                      ),
                    ),
                  ),
                )
              }
            }
          }
        }

      snapshot.leftovers.filter { it.isActive }.forEach { leftover ->
        val score = if (filter.expiringOnly && rawQuery.isBlank()) 25.0 else scoreTextMatch("${leftover.title} leftover", rawQuery, expandedTokens)
        if (score > 0.0) {
          allItems.add(
            UniversalSearchItem(
              id = "left_${leftover.id}",
              domain = SearchResultDomain.FRESHNESS_WASTE,
              title = "Leftover: ${leftover.title}",
              subtitle = "${leftover.remainingServings} ${leftover.unit} • ${leftover.storageMethod.label}",
              badgeLabel = "Leftover",
              targetRoute = ZestoryRoutes.foodSafetyWorkspace("LEFTOVERS"),
              relevanceScore = score + 10.0,
              urgencyScore = 60.0,
              updatedAtMillis = leftover.updatedAtMillis,
              matchReasons = listOf("Active leftover tracking"),
              truthLabel = "Verified Leftover Record",
            ),
          )
        }
      }
    }

    // 9. Household Workspace (strict RBAC permission verification)
    if (SearchResultDomain.HOUSEHOLD in activeDomains && rawQuery.isNotBlank()) {
      snapshot.households
        .filter { !it.isDeleted }
        .forEach { hh ->
          val member = snapshot.householdMembers.firstOrNull {
            it.householdId == hh.id && it.isCurrentLocalUser && it.membershipStatus == HouseholdMembershipStatus.ACTIVE
          }
          val perm = HouseholdPermissionEngine.checkPermission(member, hh, KitchenPermission.VIEW_ACTIVITY)
          if (perm.allowed) {
            val score = scoreTextMatch("${hh.name} ${hh.description} household family", rawQuery, expandedTokens)
            if (score > 0.0) {
              allItems.add(
                UniversalSearchItem(
                  id = "hh_${hh.id}",
                  domain = SearchResultDomain.HOUSEHOLD,
                  title = "${hh.avatarEmoji} ${hh.name}",
                  subtitle = "${hh.defaultServings} default servings • Role: ${member?.role?.label}",
                  badgeLabel = "Household",
                  targetRoute = ZestoryRoutes.householdWorkspace("OVERVIEW"),
                  relevanceScore = score + 8.0,
                  updatedAtMillis = hh.updatedAtMillis,
                  matchReasons = listOf("Permission verified (${member?.role?.label})"),
                  truthLabel = "Authorized Household Workspace",
                  householdId = hh.id,
                ),
              )
            }
          }
        }
    }

    // 10. Ingredients Index (from catalog & inventory)
    if (SearchResultDomain.INGREDIENTS in activeDomains && rawQuery.isNotBlank()) {
      val knownIngredients = linkedMapOf<String, String>()
      snapshot.inventoryItems.filter { !it.isArchived }.forEach {
        knownIngredients[IngredientIntelligenceEngine.canonicalKey(it.canonicalKey)] = it.displayName
      }
      snapshot.recipes.flatMap { it.ingredients }.forEach {
        val k = IngredientIntelligenceEngine.canonicalKey(it.normalizedKey)
        knownIngredients.putIfAbsent(k, it.name)
      }
      knownIngredients.entries.forEach { (key, display) ->
        val score = scoreTextMatch("$display $key", rawQuery, expandedTokens)
        if (score > 0.0) {
          val inStock = key in ownedKeys
          allItems.add(
            UniversalSearchItem(
              id = "ing_$key",
              domain = SearchResultDomain.INGREDIENTS,
              title = display,
              subtitle = if (inStock) "Available in kitchen inventory" else "Catalog ingredient • Tap to explore recipes",
              badgeLabel = if (inStock) "In Kitchen" else "Ingredient",
              targetRoute = ZestoryRoutes.INGREDIENT_DISCOVERY,
              relevanceScore = score + if (inStock) 8.0 else 0.0,
              urgencyScore = if (key in urgentKeys) 45.0 else 0.0,
              matchReasons = listOfNotNull(
                "Ingredient index",
                if (inStock) "Currently in inventory" else null,
              ),
              truthLabel = if (inStock) "Verified Kitchen Stock" else "Recipe Ingredient Index",
            ),
          )
        }
      }
    }

    val sorted = allItems.sortedWith(
      when (filter.sortOption) {
        UniversalSearchSort.RELEVANCE -> compareByDescending<UniversalSearchItem> { it.relevanceScore }
          .thenByDescending { it.urgencyScore }
        UniversalSearchSort.URGENCY -> compareByDescending<UniversalSearchItem> { it.urgencyScore }
          .thenByDescending { it.relevanceScore }
        UniversalSearchSort.TIME -> compareBy<UniversalSearchItem> { it.estimatedMinutes ?: Int.MAX_VALUE }
          .thenByDescending { it.relevanceScore }
        UniversalSearchSort.RECENT -> compareByDescending<UniversalSearchItem> { it.updatedAtMillis }
          .thenByDescending { it.relevanceScore }
        UniversalSearchSort.ALPHABETICAL -> compareBy<UniversalSearchItem> { it.title.lowercase() }
      },
    )

    val grouped = sorted.groupBy { it.domain }
      .toList()
      .sortedBy { it.first.sortOrder }
      .toMap()

    val providerNote = when {
      snapshot.userPreferences.searchPrivacyPreferences.localOnlySearchMode ->
        "Local-only search mode active — indexed directly from Room & catalog repositories."
      snapshot.aiSearchPlan != null && snapshot.semanticProviderConnected ->
        "AI-assisted query interpretation combined with verified local repository indexing."
      else ->
        "Cloud semantic search provider is not configured — running fast offline multi-domain indexing."
    }

    return UniversalSearchWorkspaceResult(
      query = rawQuery,
      filter = filter,
      resultsByDomain = grouped,
      flatRankedResults = sorted,
      totalCount = sorted.size,
      explanationSummary = intent.explanationSummary,
      semanticProviderUsed = snapshot.aiSearchPlan != null && snapshot.semanticProviderConnected,
      providerStatusNote = providerNote,
    )
  }

  private fun scoreTextMatch(
    haystack: String,
    rawQuery: String,
    expandedTokens: Set<String>,
  ): Double {
    if (rawQuery.isBlank()) return 1.0
    val lower = haystack.lowercase()
    val cleanQuery = rawQuery.lowercase()
    var score = 0.0
    if (lower.contains(cleanQuery)) {
      score += 45.0
    }
    var hits = 0
    expandedTokens.forEach { tok ->
      if (tok.length >= 2 && lower.contains(tok)) {
        score += 18.0
        hits++
      }
    }
    if (hits == 0 && cleanQuery.length >= 4) {
      val words = lower.split(Regex("[\\s,.;:/-]+")).filter { it.length >= 3 }
      val queryWords = cleanQuery.split(Regex("\\s+")).filter { it.length >= 4 }
      if (queryWords.any { qw -> words.any { w -> levenshtein(qw, w) <= 1 } }) {
        score += 12.0
      }
    }
    return score
  }

  private fun levenshtein(a: String, b: String): Int {
    if (kotlin.math.abs(a.length - b.length) > 2) return 99
    val dp = IntArray(b.length + 1) { it }
    for (i in 1..a.length) {
      var prev = dp[0]
      dp[0] = i
      for (j in 1..b.length) {
        val temp = dp[j]
        dp[j] = if (a[i - 1] == b[j - 1]) prev else 1 + minOf(prev, dp[j], dp[j - 1])
        prev = temp
      }
    }
    return dp[b.length]
  }
}
