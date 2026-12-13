package com.example.core.ai.engine

import com.example.core.model.AllergyOption
import com.example.core.model.DietaryTag
import com.example.core.model.PackagedFoodInfo
import com.example.core.model.Recipe
import com.example.core.model.RecipeIngredient

enum class SafetyVerdict(val label: String) {
  PASSED_DETERMINISTIC_CHECKS("Passed local safety checks (verify labels)"),
  UNCERTAIN_REVIEW_REQUIRED("Needs manual verification"),
  BLOCKED("Blocked by Allergy / Strict Diet Rule"),
}

data class SafetyFinding(
  val severity: String, // "BLOCKER", "WARNING", "NOTICE"
  val reason: String,
  val affectedIngredient: String? = null,
)

data class SafetyValidationReport(
  val verdict: SafetyVerdict,
  val allergyConflicts: List<String>,
  val strictDietViolations: List<String>,
  val flexibleDietNotices: List<String>,
  val uncertaintyReasons: List<String>,
  val findings: List<SafetyFinding>,
  val safetyDisclaimer: String =
    "Zestory cannot guarantee any recipe or packaged food is completely allergen-free. Always inspect ingredient labels and prevent cross-contact.",
) {
  val isApproved: Boolean
    get() = verdict == SafetyVerdict.PASSED_DETERMINISTIC_CHECKS
}

/**
 * Deterministic Allergy & Dietary Safety Engine.
 * Runs independently of AI prompts and remains active even when AI providers are disabled/unconfigured.
 */
object SafetyValidationEngine {

  private val meatOrPoultryKeywords = setOf(
    "chicken", "beef", "pork", "lamb", "turkey", "bacon", "sausage", "ham", "duck", "gelatin", "lard",
  )
  private val seafoodKeywords = setOf(
    "salmon", "tuna", "cod", "shrimp", "prawn", "crab", "lobster", "fish", "anchovy", "fish sauce",
  )
  private val animalByproductKeywords = setOf(
    "egg", "eggs", "milk", "butter", "cheese", "feta", "parmesan", "yogurt", "cream", "whey", "casein", "honey",
  )
  private val glutenKeywords = setOf(
    "wheat", "flour", "barley", "rye", "bread", "sourdough", "pasta", "spaghetti", "penne", "couscous", "pie crust", "soy sauce",
  )
  private val nonHalalKeywords = setOf("pork", "bacon", "ham", "lard", "wine", "beer", "alcohol", "rum")
  private val dairyFreeKeywords = setOf("milk", "cheese", "feta", "parmesan", "mozzarella", "butter", "cream", "yogurt", "whey", "casein", "ghee")
  private val highCarbKeywords = setOf("sugar", "honey", "pasta", "rice", "bread", "sourdough", "flour", "pie crust", "quinoa")

  private val unknownIngredientTokens = setOf("unknown", "unidentified", "unspecified", "mystery", "ambiguous", "other", "mix")

  fun validateRecipe(
    recipe: Recipe,
    allergies: Set<AllergyOption>,
    strictDietaryTags: Set<DietaryTag> = emptySet(),
    flexibleDietaryTags: Set<DietaryTag> = emptySet(),
    packagedInfos: List<PackagedFoodInfo> = emptyList(),
  ): SafetyValidationReport {
    val allergyConflicts = mutableListOf<String>()
    val strictViolations = mutableListOf<String>()
    val flexibleNotices = mutableListOf<String>()
    val uncertaintyReasons = mutableListOf<String>()
    val findings = mutableListOf<SafetyFinding>()

    // 1. Check unknown/ambiguous ingredients — never declare unknown ingredients safe.
    for (ingredient in recipe.ingredients) {
      val lower = ingredient.name.lowercase()
      val key = IngredientIntelligenceEngine.canonicalKey(ingredient.name)
      if (lower.isBlank() || unknownIngredientTokens.any { token -> lower == token || lower.contains("unknown") }) {
        val msg = "Unknown ingredient \"${ingredient.name}\" cannot be declared safe."
        uncertaintyReasons.add(msg)
        findings.add(SafetyFinding("WARNING", msg, ingredient.name))
      }

      // 2. Allergies always have highest priority.
      val linkedAllergens = IngredientIntelligenceEngine.inferRelatedAllergens(ingredient.name, ingredient.allergenTags)
      for (allergy in allergies) {
        if (allergy in linkedAllergens || allergy.derivatives.any { lower.contains(it) || key.contains(it) }) {
          val conflict = "Allergy risk (${allergy.label}): ${ingredient.name}"
          if (conflict !in allergyConflicts) {
            allergyConflicts.add(conflict)
            findings.add(SafetyFinding("BLOCKER", conflict, ingredient.name))
          }
        }
      }
    }

    // 3. Check packaged label readability.
    packagedInfos.forEach { info ->
      if (!info.isReadable) {
        val msg = "Packaged item \"${info.productName ?: "Unknown product"}\" has an unreadable label — allergen status uncertain."
        uncertaintyReasons.add(msg)
        findings.add(SafetyFinding("WARNING", msg, info.productName))
      }
      if (info.extractedIngredients.isNotEmpty() && allergies.isNotEmpty()) {
        val joined = info.extractedIngredients.joinToString(" ").lowercase()
        allergies.forEach { allergy ->
          if (allergy.derivatives.any { joined.contains(it) }) {
            val conflict = "Packaged label allergy risk (${allergy.label}) in ${info.productName ?: "packaged item"}"
            if (conflict !in allergyConflicts) {
              allergyConflicts.add(conflict)
              findings.add(SafetyFinding("BLOCKER", conflict, info.productName))
            }
          }
        }
      }
    }

    // 4. Check strict dietary rules (must block approval if violated).
    for (tag in strictDietaryTags) {
      val violation = checkDietaryViolations(recipe.ingredients, tag)
      if (violation != null) {
        strictViolations.add(violation)
        findings.add(SafetyFinding("BLOCKER", violation))
      } else if (tag.requiresVerificationNotice) {
        val notice = "${tag.label}: Verify brand certifications and cross-contact notices."
        uncertaintyReasons.add(notice)
        findings.add(SafetyFinding("NOTICE", notice))
      }
    }

    // 5. Flexible dietary preferences produce labelled notices without hard blocking unless allergy applies.
    for (tag in flexibleDietaryTags) {
      val mismatch = checkDietaryViolations(recipe.ingredients, tag)
      if (mismatch != null) {
        val notice = "Flexible preference note ($tag): $mismatch"
        flexibleNotices.add(notice)
        findings.add(SafetyFinding("NOTICE", notice))
      }
    }

    val verdict = when {
      allergyConflicts.isNotEmpty() || strictViolations.isNotEmpty() -> SafetyVerdict.BLOCKED
      uncertaintyReasons.isNotEmpty() -> SafetyVerdict.UNCERTAIN_REVIEW_REQUIRED
      else -> SafetyVerdict.PASSED_DETERMINISTIC_CHECKS
    }

    return SafetyValidationReport(
      verdict = verdict,
      allergyConflicts = allergyConflicts,
      strictDietViolations = strictViolations,
      flexibleDietNotices = flexibleNotices,
      uncertaintyReasons = uncertaintyReasons,
      findings = findings,
    )
  }

  fun validateCandidateIngredient(
    ingredientName: String,
    allergies: Set<AllergyOption>,
    strictDietaryTags: Set<DietaryTag> = emptySet(),
  ): SafetyValidationReport {
    val synthetic = RecipeIngredient(
      id = "candidate",
      name = ingredientName,
      normalizedKey = IngredientIntelligenceEngine.canonicalKey(ingredientName),
      baseQuantity = null,
      unit = "",
      category = com.example.core.network.IngredientIdentityResolver.inferCategory(ingredientName),
    )
    val dummyRecipe = Recipe(
      id = "candidate_check",
      title = ingredientName,
      subtitle = "",
      cuisine = "",
      mealType = com.example.core.model.MealType.DINNER,
      cookMinutes = 0,
      prepMinutes = 0,
      defaultServings = 1,
      difficulty = com.example.core.model.RecipeDifficulty.EASY,
      dietaryTags = emptyList(),
      imageRes = 0,
      ingredients = listOf(synthetic),
      steps = emptyList(),
    )
    return validateRecipe(dummyRecipe, allergies, strictDietaryTags)
  }

  private fun checkDietaryViolations(ingredients: List<RecipeIngredient>, tag: DietaryTag): String? {
    val names = ingredients.map { it.name.lowercase() }
    val keys = ingredients.map { IngredientIntelligenceEngine.canonicalKey(it.name) }
    val allTerms = names + keys

    return when (tag) {
      DietaryTag.VEGETARIAN -> {
        val offending = ingredients.firstOrNull { ing ->
          val t = "${ing.name.lowercase()} ${IngredientIntelligenceEngine.canonicalKey(ing.name)}"
          (meatOrPoultryKeywords + seafoodKeywords).any { t.contains(it) }
        }
        offending?.let { "Vegetarian conflict: contains ${it.name}" }
      }
      DietaryTag.VEGAN -> {
        val offending = ingredients.firstOrNull { ing ->
          val t = "${ing.name.lowercase()} ${IngredientIntelligenceEngine.canonicalKey(ing.name)}"
          (meatOrPoultryKeywords + seafoodKeywords + animalByproductKeywords).any { t.contains(it) }
        }
        offending?.let { "Vegan conflict: contains ${it.name}" }
      }
      DietaryTag.PESCATARIAN -> {
        val offending = ingredients.firstOrNull { ing ->
          val t = "${ing.name.lowercase()} ${IngredientIntelligenceEngine.canonicalKey(ing.name)}"
          meatOrPoultryKeywords.any { t.contains(it) }
        }
        offending?.let { "Pescatarian conflict: contains ${it.name}" }
      }
      DietaryTag.GLUTEN_FREE -> {
        val offending = ingredients.firstOrNull { ing ->
          val t = "${ing.name.lowercase()} ${IngredientIntelligenceEngine.canonicalKey(ing.name)}"
          glutenKeywords.any { t.contains(it) }
        }
        offending?.let { "Gluten-Free conflict: contains ${it.name}" }
      }
      DietaryTag.HALAL -> {
        val offending = ingredients.firstOrNull { ing ->
          val t = "${ing.name.lowercase()} ${IngredientIntelligenceEngine.canonicalKey(ing.name)}"
          nonHalalKeywords.any { t.contains(it) }
        }
        offending?.let { "Halal conflict: contains ${it.name}" }
      }
      DietaryTag.KETO -> {
        val offending = ingredients.firstOrNull { ing ->
          val t = "${ing.name.lowercase()} ${IngredientIntelligenceEngine.canonicalKey(ing.name)}"
          highCarbKeywords.any { t.contains(it) }
        }
        offending?.let { "Keto conflict: contains ${it.name}" }
      }
      DietaryTag.DAIRY_FREE -> {
        val offending = ingredients.firstOrNull { ing ->
          val t = "${ing.name.lowercase()} ${IngredientIntelligenceEngine.canonicalKey(ing.name)}"
          dairyFreeKeywords.any { t.contains(it) }
        }
        offending?.let { "Dairy-Free conflict: contains ${it.name}" }
      }
      else -> {
        if (allTerms.isEmpty()) "Missing ingredient information for ${tag.label} check." else null
      }
    }
  }
}
