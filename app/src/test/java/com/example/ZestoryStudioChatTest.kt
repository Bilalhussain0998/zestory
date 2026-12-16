package com.example

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.example.core.ai.engine.AdaptiveScalingEngine
import com.example.core.ai.engine.IngredientNutritionReferenceEngine
import com.example.core.ai.engine.SafetyValidationEngine
import com.example.core.ai.validation.AiProvenance
import com.example.core.ai.validation.GeneratedRecipeResult
import com.example.core.ai.validation.RecipeGenerationMode
import com.example.core.ai.validation.RecipeQualityValidator
import com.example.core.ai.validation.RecipeRegenerationGoal
import com.example.core.ai.validation.VisualGuidanceSpec
import com.example.core.designsystem.theme.ZestoryTheme
import com.example.core.model.AccessibilityPreferences
import com.example.core.model.IngredientCategory
import com.example.core.model.MealType
import com.example.core.model.Recipe
import com.example.core.model.RecipeDifficulty
import com.example.core.model.RecipeIngredient
import com.example.core.model.RecipeProvenanceType
import com.example.core.model.RecipeStep
import com.example.core.model.ThreeDPreviewCapability
import com.example.core.model.VisualFallbackMode
import com.example.feature.studio.ChefChatBubble
import com.example.feature.studio.StudioChatMessage
import com.example.feature.studio.StudioChatRole
import com.example.feature.studio.StudioChatStarterPrompt
import com.example.feature.studio.StudioUiState
import com.example.feature.studio.UserChatBubble
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h915dp-xxhdpi")
class ZestoryStudioChatTest {

  @get:Rule
  val composeRule = createComposeRule()

  @Test
  fun defaultStudioStateStartsWithClearWelcomeChefGuidance() {
    val state = StudioUiState()
    assertEquals(1, state.chatMessages.size)
    val welcome = state.chatMessages.first()
    assertEquals(StudioChatRole.CHEF, welcome.role)
    assertTrue(welcome.isWelcome)
  }

  @Test
  fun welcomeChefBubbleRendersHowToGuideAndTriggersStarterPromptClick() {
    var clickedStarter: StudioChatStarterPrompt? = null
    val starters = listOf(
      StudioChatStarterPrompt(
        id = "starter_fridge",
        label = "Cook with my kitchen (3)",
        promptText = "Create a tasty recipe using eggs, spinach, garlic",
        mode = RecipeGenerationMode.USE_WHAT_I_HAVE,
      ),
      StudioChatStarterPrompt(
        id = "starter_protein",
        label = "Healthy dinner",
        promptText = "Make a high-protein dinner bowl with bold flavors",
        mode = RecipeGenerationMode.DIETARY_SPECIFIC,
      ),
    )

    composeRule.setContent {
      ZestoryTheme(accessibilityPreferences = AccessibilityPreferences(reducedMotionEnabled = true)) {
        Column(modifier = Modifier.padding(12.dp)) {
          ChefChatBubble(
            message = StudioUiState().chatMessages.first(),
            isLatestRecipeMessage = false,
            isGenerating = false,
            starterPrompts = starters,
            inventoryIngredientNames = listOf("Eggs", "Spinach", "Garlic"),
            resolvedVisual = null,
            onSelectStarter = { clickedStarter = it },
            onSelectRefinementGoal = {},
            onRetry = {},
            onSelectServings = {},
            onRegenerateVisuals = {},
            onSaveRecipe = {},
            onEditRecipe = {},
            onStartCooking = {},
            onShopMissing = {},
            onScheduleToday = {},
            onShareRecipe = {},
            onOpenFullRecipe = {},
          )
        }
      }
    }
    composeRule.waitForIdle()

    composeRule.onNodeWithText("How to chat with Chef:").assertIsDisplayed()
    composeRule.onNodeWithTag("studio_starter_starter_fridge").performClick()
    composeRule.waitForIdle()

    assertEquals("starter_fridge", clickedStarter?.id)
  }

  @Test
  fun chefRecipeBubbleSwitchesTabsAndTriggersFollowUpRefinement() {
    val sampleRecipe = Recipe(
      id = "chat_recipe_1",
      title = "Garlic Spinach Egg Skillet",
      subtitle = "Fast one-pan savory breakfast",
      cuisine = "Mediterranean",
      mealType = MealType.DINNER,
      cookMinutes = 12,
      prepMinutes = 5,
      defaultServings = 2,
      difficulty = RecipeDifficulty.EASY,
      dietaryTags = emptyList(),
      imageRes = R.drawable.img_dish_harvest_bowl,
      ingredients = listOf(
        RecipeIngredient("i1", "Eggs", "egg", 3.0, "whole", IngredientCategory.DAIRY),
        RecipeIngredient("i2", "Spinach", "spinach", 2.0, "cup", IngredientCategory.PRODUCE),
      ),
      steps = listOf(
        RecipeStep(1, "Sauté spinach", "Cook garlic and spinach in skillet.", estimatedMinutes = 4),
        RecipeStep(2, "Add eggs", "Crack eggs and cook until set.", estimatedMinutes = 8),
      ),
      isAiGenerated = true,
      provenanceType = RecipeProvenanceType.AI_GENERATED,
      sourceAttribution = "OpenRouter AI",
    )
    val result = GeneratedRecipeResult(
      recipe = sampleRecipe,
      availableIngredientNames = listOf("Eggs", "Spinach"),
      missingIngredientNames = emptyList(),
      visualGuidance = VisualGuidanceSpec(heroPromptHint = sampleRecipe.title),
      safetyReport = SafetyValidationEngine.validateRecipe(sampleRecipe, emptySet(), emptySet(), emptySet()),
      promptId = "test_prompt",
      promptVersion = "1",
    )
    val breakdown = RecipeQualityValidator.validate(sampleRecipe, emptySet(), emptySet())
    val scaling = AdaptiveScalingEngine.scaleRecipe(sampleRecipe, 2)
    val nutrition = IngredientNutritionReferenceEngine.estimateFromIngredients(sampleRecipe, 2)
    val chefMsg = StudioChatMessage(
      id = "chef_1",
      role = StudioChatRole.CHEF,
      text = "Here is a 17-minute Mediterranean dish for 2 servings.",
      modeUsed = RecipeGenerationMode.QUICK,
      generatedResult = result,
      provenance = AiProvenance.REAL_PROVIDER,
      validationBreakdown = breakdown,
      scalingReport = scaling,
      nutritionAnalysis = nutrition,
      threeDCapability = ThreeDPreviewCapability(
        deviceSupportsHardwareAcceleration = true,
        hasBundledGlbRenderer = false,
        hasValidGlbAssetRef = false,
        activeFallbackMode = VisualFallbackMode.INTERACTIVE_2_5D_TURNTABLE,
        statusMessage = "Interactive 2.5D Dish Preview active.",
      ),
    )

    var selectedGoal: RecipeRegenerationGoal? = null
    composeRule.setContent {
      ZestoryTheme(accessibilityPreferences = AccessibilityPreferences(reducedMotionEnabled = true)) {
        Column(modifier = Modifier.padding(12.dp)) {
          UserChatBubble(
            message = StudioChatMessage(
              id = "u1",
              role = StudioChatRole.USER,
              text = "Quick dinner with eggs and spinach",
              contextSummary = "Quick • 2 kitchen items • 2 serv",
            ),
          )
          ChefChatBubble(
            message = chefMsg,
            isLatestRecipeMessage = true,
            isGenerating = false,
            starterPrompts = emptyList(),
            inventoryIngredientNames = listOf("Eggs", "Spinach"),
            resolvedVisual = null,
            onSelectStarter = {},
            onSelectRefinementGoal = { selectedGoal = it },
            onRetry = {},
            onSelectServings = {},
            onRegenerateVisuals = {},
            onSaveRecipe = {},
            onEditRecipe = {},
            onStartCooking = {},
            onShopMissing = {},
            onScheduleToday = {},
            onShareRecipe = {},
            onOpenFullRecipe = {},
          )
        }
      }
    }
    composeRule.waitForIdle()

    composeRule.onNodeWithText("Quick dinner with eggs and spinach").assertIsDisplayed()
    composeRule.onNodeWithTag("studio_generated_recipe_card").assertIsDisplayed()
    composeRule.onNodeWithText("Garlic Spinach Egg Skillet").assertIsDisplayed()

    composeRule.onNodeWithTag("studio_bubble_tab_nutrition").performClick()
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("adaptive_scaling_nutrition_card").assertIsDisplayed()

    composeRule.onNodeWithTag("studio_bubble_tab_visual_3d").performClick()
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("dish_25d_preview_card").assertIsDisplayed()

    composeRule.onNodeWithTag("studio_followup_make_quicker").performClick()
    composeRule.waitForIdle()
    assertEquals(RecipeRegenerationGoal.MAKE_QUICKER, selectedGoal)
  }

  @Test
  fun parserHandlesWrappedRecipeJsonZeroQuantitiesAndNonSequentialSteps() {
    val wrappedJson = """
      {
        "recipe": {
          "title": "Spicy Garlic Chickpea Bowl",
          "prepMinutes": "10 mins",
          "cookMinutes": 15,
          "servings": 3,
          "ingredients": [
            {"name": "Chickpeas", "quantity": "1.5", "unit": "cup"},
            {"name": "Salt", "quantity": 0, "unit": "to taste"},
            "1 tbsp olive oil"
          ],
          "steps": [
            {"stepNumber": 0, "title": "Prep", "instruction": "Drain chickpeas and mince garlic."},
            {"stepNumber": 5, "title": "Saute", "instruction": "Cook chickpeas with olive oil and spices."}
          ]
        }
      }
    """.trimIndent()

    val res = com.example.core.ai.validation.AiResponseParser.parseGeneratedRecipeJson(
      rawJson = wrappedJson,
      allergies = emptySet(),
      strictDietaryTags = emptySet(),
      provenanceId = "openrouter-test",
    )
    assertTrue(res is com.example.core.ai.validation.AiResult.Success)
    val recipe = (res as com.example.core.ai.validation.AiResult.Success).data.recipe
    assertEquals("Spicy Garlic Chickpea Bowl", recipe.title)
    assertEquals(3, recipe.defaultServings)
    assertEquals(3, recipe.ingredients.size)
    assertEquals(null, recipe.ingredients[1].baseQuantity)
    assertEquals(listOf(1, 2), recipe.steps.map { it.stepNumber })
  }

  @Test
  fun dockedComposerRemainsAnchoredBelowChatThreadWhenInputFocused() {
    val app = org.robolectric.RuntimeEnvironment.getApplication() as ZestoryApplication
    val container = app.container
    val vm = com.example.feature.studio.RecipeStudioViewModel(
      application = app,
      aiGateway = container.aiGateway,
      recipeRepository = container.recipeRepository,
      culinaryStudioRepository = container.culinaryStudioRepository,
      inventoryRepository = container.inventoryRepository,
      foodSafetyRepository = container.foodSafetyRepository,
      scannerSessionRepository = container.scannerSessionRepository,
      shoppingRepository = container.shoppingRepository,
      planningRepository = container.planningRepository,
      userPreferencesRepository = container.userPreferencesRepository,
      personalizationRepository = container.personalizationRepository,
      foodVisualizationProvider = container.foodVisualizationEngine,
    )

    composeRule.setContent {
      ZestoryTheme(accessibilityPreferences = AccessibilityPreferences(reducedMotionEnabled = true)) {
        com.example.feature.studio.RecipeCreationStudioScreen(
          viewModel = vm,
          onBack = {},
          onOpenRecipeDetail = {},
          onOpenRecipeEditor = {},
          onStartCooking = {},
          onOpenShopping = {},
        )
      }
    }
    composeRule.waitForIdle()

    val inputNode = composeRule.onNodeWithTag("studio_prompt_input")
    inputNode.assertIsDisplayed()
    inputNode.performClick()
    composeRule.waitForIdle()

    val threadBounds = composeRule.onNodeWithTag("recipe_creation_studio_screen").fetchSemanticsNode().boundsInRoot
    val composerBounds = composeRule.onNodeWithTag("studio_chat_composer_bar").fetchSemanticsNode().boundsInRoot
    assertTrue("Chat thread should end at or above docked composer", threadBounds.bottom <= composerBounds.top + 2f)
    assertTrue("Composer should span screen width at bottom", composerBounds.height > 0f && composerBounds.bottom > threadBounds.bottom)
  }

  @Test
  fun visualTabRendersFallback25DCardWhenMessageCapabilityIsNull() {
    val sampleRecipe = Recipe(
      id = "restored_egg_1",
      title = "Spiced Masala Omelette",
      subtitle = "Quick 10-minute breakfast",
      cuisine = "Indian",
      mealType = MealType.BREAKFAST,
      cookMinutes = 6,
      prepMinutes = 4,
      defaultServings = 2,
      difficulty = RecipeDifficulty.EASY,
      dietaryTags = emptyList(),
      imageRes = R.drawable.img_dish_harvest_bowl,
      ingredients = listOf(RecipeIngredient("i1", "Eggs", "egg", 3.0, "whole", IngredientCategory.DAIRY)),
      steps = listOf(RecipeStep(1, "Whisk & cook", "Whisk eggs with spices and cook until set.")),
      isAiGenerated = true,
      provenanceType = RecipeProvenanceType.AI_GENERATED,
      sourceAttribution = "OpenRouter AI",
    )
    val chefMsg = StudioChatMessage(
      id = "restored_chef_1",
      role = StudioChatRole.CHEF,
      text = "Restored recipe.",
      modeUsed = RecipeGenerationMode.QUICK,
      generatedResult = GeneratedRecipeResult(
        recipe = sampleRecipe,
        availableIngredientNames = listOf("Eggs"),
        missingIngredientNames = emptyList(),
        visualGuidance = VisualGuidanceSpec(heroPromptHint = sampleRecipe.title),
        safetyReport = SafetyValidationEngine.validateRecipe(sampleRecipe, emptySet(), emptySet(), emptySet()),
        promptId = "restored",
        promptVersion = "1",
      ),
      threeDCapability = null,
      visualVariants = emptyList(),
    )

    composeRule.setContent {
      ZestoryTheme(accessibilityPreferences = AccessibilityPreferences(reducedMotionEnabled = false)) {
        Column(modifier = Modifier.padding(12.dp)) {
          ChefChatBubble(
            message = chefMsg,
            isLatestRecipeMessage = false,
            isGenerating = false,
            starterPrompts = emptyList(),
            inventoryIngredientNames = listOf("Eggs"),
            resolvedVisual = null,
            onSelectStarter = {},
            onSelectRefinementGoal = {},
            onRetry = {},
            onSelectServings = {},
            onRegenerateVisuals = {},
            onSaveRecipe = {},
            onEditRecipe = {},
            onStartCooking = {},
            onShopMissing = {},
            onScheduleToday = {},
            onShareRecipe = {},
            onOpenFullRecipe = {},
          )
        }
      }
    }
    composeRule.waitForIdle()

    composeRule.onNodeWithTag("studio_bubble_tab_visual_3d").performClick()
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("dish_25d_preview_card").assertIsDisplayed()
    composeRule.onNodeWithText("Drag to tilt 2.5D").assertIsDisplayed()
  }

  @Test
  fun visualTabDisplaysLayered25DShowcaseForResolvedAiRecipe() {
    val context = org.robolectric.RuntimeEnvironment.getApplication()
    val am = context.getSystemService(android.content.Context.ACTIVITY_SERVICE) as? android.app.ActivityManager
    if (am != null) {
      org.robolectric.Shadows.shadowOf(am).setMemoryClass(256)
    }
    val monitor = com.example.core.common.DeviceCapabilityMonitor(context)
    val detector = com.example.core.visualization.AndroidVisualizationCapabilityDetector(context, monitor)
    val repo = com.example.core.visualization.CuratedFoodAssetRepository()
    val engine = com.example.core.visualization.FoodVisualizationEngine(context, detector, repo, null, monitor)
    val aiRecipe = Recipe(
      id = "ai_omelette_1",
      title = "Herb Cheese Omelette",
      subtitle = "Fluffy skillet breakfast",
      cuisine = "French",
      mealType = MealType.BREAKFAST,
      cookMinutes = 8,
      prepMinutes = 4,
      defaultServings = 1,
      difficulty = RecipeDifficulty.EASY,
      dietaryTags = emptyList(),
      imageRes = 0,
      ingredients = listOf(RecipeIngredient("i1", "Eggs", "egg", 2.0, "whole", IngredientCategory.DAIRY)),
      steps = listOf(RecipeStep(1, "Cook", "Cook eggs in buttered skillet.")),
      isAiGenerated = true,
      provenanceType = RecipeProvenanceType.AI_GENERATED,
      sourceAttribution = "OpenRouter AI",
    )
    val resolvedVisual = kotlinx.coroutines.runBlocking {
      engine.resolveDishVisual(
        recipe = aiRecipe,
        visualizationPreferences = com.example.core.visualization.VisualizationPreferences(
          modePreference = com.example.core.visualization.VisualizationModePreference.ALLOW_3D,
        ),
        accessibilityPreferences = AccessibilityPreferences(reducedMotionEnabled = false),
      )
    }
    // Never falsely claim INTERACTIVE_3D without a bundled/cached GLB binary, while still enabling 2.5D layers
    assertEquals(com.example.core.visualization.VisualizationTier.LAYERED_2_5D, resolvedVisual.selectedTier)
    assertTrue(resolvedVisual.layeredAsset?.hasValidatedSegmentation == true)

    val chefMsg = StudioChatMessage(
      id = "ai_chef_vis",
      role = StudioChatRole.CHEF,
      text = "Ready!",
      modeUsed = RecipeGenerationMode.QUICK,
      generatedResult = GeneratedRecipeResult(
        recipe = aiRecipe,
        availableIngredientNames = listOf("Eggs"),
        missingIngredientNames = emptyList(),
        visualGuidance = VisualGuidanceSpec(heroPromptHint = aiRecipe.title),
        safetyReport = SafetyValidationEngine.validateRecipe(aiRecipe, emptySet(), emptySet(), emptySet()),
        promptId = "ai",
        promptVersion = "1",
      ),
    )

    composeRule.setContent {
      ZestoryTheme(accessibilityPreferences = AccessibilityPreferences(reducedMotionEnabled = false)) {
        Column(modifier = Modifier.padding(12.dp)) {
          ChefChatBubble(
            message = chefMsg,
            isLatestRecipeMessage = true,
            isGenerating = false,
            starterPrompts = emptyList(),
            inventoryIngredientNames = listOf("Eggs"),
            resolvedVisual = resolvedVisual,
            onSelectStarter = {},
            onSelectRefinementGoal = {},
            onRetry = {},
            onSelectServings = {},
            onRegenerateVisuals = {},
            onSaveRecipe = {},
            onEditRecipe = {},
            onStartCooking = {},
            onShopMissing = {},
            onScheduleToday = {},
            onShareRecipe = {},
            onOpenFullRecipe = {},
          )
        }
      }
    }
    composeRule.waitForIdle()

    composeRule.onNodeWithTag("studio_bubble_tab_visual_3d").performClick()
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("dish_25d_preview_card").assertIsDisplayed()
    composeRule.onNodeWithTag("visual_tier_25d_chip").assertIsDisplayed().performClick()
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("dish_visual_showcase_layered_2_5d").assertIsDisplayed()
    composeRule.onNodeWithTag("dish_25d_layered_showcase").assertIsDisplayed()
    val boxBounds = composeRule.onNodeWithTag("dish_25d_layered_showcase").fetchSemanticsNode().boundsInRoot
    assertTrue("2.5D showcase should render with positive width and height", boxBounds.width > 50f && boxBounds.height > 50f)
  }
}
