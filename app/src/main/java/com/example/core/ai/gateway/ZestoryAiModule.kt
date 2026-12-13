package com.example.core.ai.gateway

import com.example.core.ai.config.AiOperatingMode
import com.example.core.ai.config.AiProviderRegistry
import com.example.core.ai.providers.BackendGatewayClientFactory
import com.example.core.ai.providers.ConnectedCookingAssistantAdapter
import com.example.core.ai.providers.ConnectedRecipeEditAdapter
import com.example.core.ai.providers.ConnectedRecipeGenAdapter
import com.example.core.ai.providers.ConnectedSubstitutionAdapter
import com.example.core.ai.providers.ConnectedTranslationAdapter
import com.example.core.ai.providers.ConnectedVisionAdapter
import com.example.core.ai.providers.DemoAssistantAdapter
import com.example.core.ai.providers.DemoFoodUnderstandingAdapter
import com.example.core.ai.providers.DemoObjectDetectorAdapter
import com.example.core.ai.providers.DemoRecipeEditingAdapter
import com.example.core.ai.providers.DemoRecipeGenerationAdapter
import com.example.core.ai.providers.DemoSubstitutionAdapter
import com.example.core.ai.providers.DemoTranslationAdapter
import com.example.core.ai.providers.DemoVisionAdapter
import com.example.core.ai.providers.LocalFallbackAssistantAdapter
import com.example.core.ai.providers.LocalFallbackNutritionAdapter
import com.example.core.ai.providers.LocalFallbackSearchIntelligenceAdapter
import com.example.core.ai.providers.UnconfiguredFoodUnderstandingAdapter
import com.example.core.ai.providers.UnconfiguredObjectDetectorAdapter
import com.example.core.ai.providers.UnconfiguredRecipeEditAdapter
import com.example.core.ai.providers.UnconfiguredRecipeGenAdapter
import com.example.core.ai.providers.UnconfiguredSubstitutionAdapter
import com.example.core.ai.providers.UnconfiguredTranslationAdapter
import com.example.core.ai.providers.UnconfiguredVisionAdapter
import com.example.core.ai.providers.UnconfiguredVisualGuidanceAdapter

object ZestoryAiModule {
  fun createDefaultGateway(
    registry: AiProviderRegistry = AiProviderRegistry(),
    accessTokenProvider: (() -> String?)? = null,
    onRefreshToken: (() -> String?)? = null,
  ): AiGateway {
    val backendFactory = BackendGatewayClientFactory(
      accessTokenProvider = accessTokenProvider,
      onRefreshToken = onRefreshToken,
    )
    val apiProvider = { backendFactory.createOrNull() }

    val unconfiguredVision = UnconfiguredVisionAdapter()
    val demoVision = DemoVisionAdapter()
    val connectedVision = ConnectedVisionAdapter(apiProvider)

    val unconfiguredDetector = UnconfiguredObjectDetectorAdapter()
    val demoDetector = DemoObjectDetectorAdapter()

    val unconfiguredGen = UnconfiguredRecipeGenAdapter()
    val demoGen = DemoRecipeGenerationAdapter()
    val connectedGen = ConnectedRecipeGenAdapter(apiProvider)

    val unconfiguredEdit = UnconfiguredRecipeEditAdapter()
    val demoEdit = DemoRecipeEditingAdapter()
    val connectedEdit = ConnectedRecipeEditAdapter(apiProvider)

    val unconfiguredSub = UnconfiguredSubstitutionAdapter()
    val demoSub = DemoSubstitutionAdapter()
    val connectedSub = ConnectedSubstitutionAdapter(apiProvider)

    val unconfiguredTrans = UnconfiguredTranslationAdapter()
    val demoTrans = DemoTranslationAdapter()
    val connectedTrans = ConnectedTranslationAdapter(apiProvider)

    val nutrition = LocalFallbackNutritionAdapter()

    val unconfiguredFood = UnconfiguredFoodUnderstandingAdapter()
    val demoFood = DemoFoodUnderstandingAdapter()

    val search = LocalFallbackSearchIntelligenceAdapter()

    val localAssistant = LocalFallbackAssistantAdapter()
    val demoAssistant = DemoAssistantAdapter()
    val connectedAssistant = ConnectedCookingAssistantAdapter(apiProvider)

    val visualGuidance = UnconfiguredVisualGuidanceAdapter()

    return AiGateway(
      registry = registry,
      visionSelector = { mode ->
        when (mode) {
          AiOperatingMode.CONNECTED -> connectedVision
          AiOperatingMode.DEMO_SIMULATED -> demoVision
          AiOperatingMode.UNCONFIGURED -> unconfiguredVision
        }
      },
      objectDetectorSelector = { mode ->
        when (mode) {
          AiOperatingMode.DEMO_SIMULATED -> demoDetector
          else -> unconfiguredDetector
        }
      },
      recipeGenSelector = { mode ->
        when (mode) {
          AiOperatingMode.CONNECTED -> connectedGen
          AiOperatingMode.DEMO_SIMULATED -> demoGen
          AiOperatingMode.UNCONFIGURED -> unconfiguredGen
        }
      },
      recipeEditSelector = { mode ->
        when (mode) {
          AiOperatingMode.CONNECTED -> connectedEdit
          AiOperatingMode.DEMO_SIMULATED -> demoEdit
          AiOperatingMode.UNCONFIGURED -> unconfiguredEdit
        }
      },
      substitutionSelector = { mode ->
        when (mode) {
          AiOperatingMode.CONNECTED -> connectedSub
          AiOperatingMode.DEMO_SIMULATED -> demoSub
          AiOperatingMode.UNCONFIGURED -> unconfiguredSub
        }
      },
      translationSelector = { mode ->
        when (mode) {
          AiOperatingMode.CONNECTED -> connectedTrans
          AiOperatingMode.DEMO_SIMULATED -> demoTrans
          AiOperatingMode.UNCONFIGURED -> unconfiguredTrans
        }
      },
      nutritionSelector = { nutrition },
      foodUnderstandingSelector = { mode ->
        when (mode) {
          AiOperatingMode.DEMO_SIMULATED -> demoFood
          else -> unconfiguredFood
        }
      },
      searchSelector = { search },
      assistantSelector = { mode ->
        when (mode) {
          AiOperatingMode.CONNECTED -> connectedAssistant
          AiOperatingMode.DEMO_SIMULATED -> demoAssistant
          AiOperatingMode.UNCONFIGURED -> localAssistant
        }
      },
      visualGuidanceSelector = { visualGuidance },
    )
  }
}
