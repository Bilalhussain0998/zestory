package com.example.core.navigation

object ZestoryRoutes {
  const val ONBOARDING = "onboarding"
  const val HOME = "home"
  const val DISCOVER = "discover"
  const val SCAN = "scan"
  const val SAVED = "saved"
  const val PROFILE = "profile"
  const val INGREDIENT_REVIEW = "ingredient_review"
  const val INGREDIENT_DISCOVERY = "ingredient_discovery"
  const val RECIPE_DETAIL = "recipe_detail/{recipeId}"
  const val GUIDED_COOKING = "guided_cooking/{recipeId}"
  const val INVENTORY_WORKSPACE = "inventory_workspace"
  const val INVENTORY_ADD = "inventory_add"
  const val INVENTORY_DETAIL = "inventory_detail/{itemId}"
  const val PLANNING_WORKSPACE = "planning_workspace/{tab}"
  const val HOUSEHOLD_WORKSPACE = "household_workspace/{tab}"
  const val FOOD_SAFETY_WORKSPACE = "food_safety_workspace/{tab}"
  const val KITCHEN_ANALYTICS = "kitchen_analytics"
  const val DASHBOARD_CUSTOMIZE = "dashboard_customize"
  const val KITCHEN_ASSISTANT = "kitchen_assistant"
  const val PERSONALIZATION_HUB = "personalization_hub"
  const val COOKING_PREFERENCES = "cooking_preferences"
  const val LANGUAGE_REGION_UNITS = "language_region_units"
  const val ACCESSIBILITY_SETTINGS = "accessibility_settings"
  const val NOTIFICATION_CENTER = "notification_center"
  const val RECIPE_STUDIO = "recipe_studio"
  const val RECIPE_EDITOR = "recipe_editor/{recipeId}"
  const val SYNC_AND_DATA = "sync_and_data"
  const val ACCOUNT_MANAGEMENT = "account_management"
  const val BACKUP_AND_RESTORE = "backup_and_restore"
  const val DATA_EXPORT_IMPORT = "data_export_import"
  const val COMMAND_CENTER = "command_center"
  const val WORKFLOW_MONITOR = "workflow_monitor"
  const val BACKGROUND_ACTIVITY = "background_activity"
  const val PRIVACY_DASHBOARD = "privacy_dashboard"
  const val CONSENT_MANAGEMENT = "consent_management"
  const val SECURITY_CENTER = "security_center"

  fun recipeDetail(recipeId: String): String = "recipe_detail/$recipeId"
  fun recipeEditor(recipeId: String): String = "recipe_editor/$recipeId"
  fun guidedCooking(recipeId: String): String = "guided_cooking/$recipeId"
  fun inventoryDetail(itemId: String): String = "inventory_detail/$itemId"
  fun planningWorkspace(tab: String = "MEAL_PLAN"): String = "planning_workspace/$tab"
  fun householdWorkspace(tab: String = "OVERVIEW"): String = "household_workspace/$tab"
  fun foodSafetyWorkspace(tab: String = "OVERVIEW"): String = "food_safety_workspace/$tab"
}

enum class ZestoryTopLevelDestination(
  val route: String,
  val label: String,
  val isProminentScan: Boolean = false,
) {
  HOME(ZestoryRoutes.HOME, "Home"),
  DISCOVER(ZestoryRoutes.DISCOVER, "Discover"),
  SCAN(ZestoryRoutes.SCAN, "Scan", isProminentScan = true),
  SAVED(ZestoryRoutes.SAVED, "Saved"),
  PROFILE(ZestoryRoutes.PROFILE, "Profile"),
}
