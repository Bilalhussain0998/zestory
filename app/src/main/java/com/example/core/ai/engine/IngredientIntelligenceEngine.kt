package com.example.core.ai.engine

import com.example.core.model.AllergyOption
import com.example.core.model.DetectedIngredient
import com.example.core.model.DetectionSource
import com.example.core.model.IngredientCategory
import com.example.core.network.IngredientIdentityResolver

enum class FoodForm(val label: String) {
  RAW("Raw"),
  COOKED("Cooked"),
  FRESH("Fresh"),
  PACKAGED("Packaged"),
  UNKNOWN("Unspecified"),
}

enum class IngredientProvenance(val label: String, val isVerifiedFact: Boolean) {
  CAMERA_DETECTED("Camera Detected (Unverified)", false),
  USER_ENTERED("User Entered", true),
  LABEL_EXTRACTED("Packaged Label Extracted", false),
  BARCODE_MATCHED("Barcode Matched", true),
  AI_SUGGESTED("AI Suggested (Needs Confirmation)", false),
  USER_CONFIRMED("User Confirmed", true),
  VERIFIED_EXTERNAL_SOURCE("Verified External Source", true),
}

data class NormalizedUnitValue(
  val quantity: Double,
  val canonicalUnit: String,
  val family: String, // "mass", "volume", "count", or "raw"
)

data class CanonicalIngredientRecord(
  val canonicalKey: String,
  val displayName: String,
  val category: IngredientCategory,
  val foodForm: FoodForm,
  val isPackaged: Boolean,
  val brandOrProduct: String? = null,
  val provenance: IngredientProvenance,
  val relatedAllergens: Set<AllergyOption> = emptySet(),
  val normalizedUnit: NormalizedUnitValue? = null,
)

/**
 * Ingredient Intelligence Engine:
 * - Resolves canonical identities and synonyms while preserving distinct foods
 * - Tracks raw/cooked and fresh/packaged forms
 * - Normalizes compatible measurement units
 * - Preserves provenance (verified user/external facts vs AI suggestions)
 */
object IngredientIntelligenceEngine {

  private val distinctProtectedPhrases = setOf(
    "almond milk",
    "oat milk",
    "soy milk",
    "coconut milk",
    "apple cider vinegar",
    "peanut butter",
    "almond butter",
    "sunflower seed butter",
    "sesame oil",
    "olive oil",
    "rice vinegar",
    "sweet potato",
    "green onion",
    "bell pepper",
    "black pepper",
    "cayenne pepper",
    "pie crust",
    "mixed berries",
  )

  private val formKeywords = mapOf(
    "canned" to FoodForm.PACKAGED,
    "jarred" to FoodForm.PACKAGED,
    "packaged" to FoodForm.PACKAGED,
    "bottled" to FoodForm.PACKAGED,
    "frozen" to FoodForm.PACKAGED,
    "roasted" to FoodForm.COOKED,
    "grilled" to FoodForm.COOKED,
    "boiled" to FoodForm.COOKED,
    "steamed" to FoodForm.COOKED,
    "baked" to FoodForm.COOKED,
    "cooked" to FoodForm.COOKED,
    "fresh" to FoodForm.FRESH,
    "raw" to FoodForm.RAW,
  )

  private val synonymMap = mapOf(
    "roma tomato" to "tomato",
    "cherry tomatoes" to "tomato",
    "cherry tomato" to "tomato",
    "heirloom tomato" to "tomato",
    "tomatoes" to "tomato",
    "tamatar" to "tomato",
    "scallion" to "green onion",
    "scallions" to "green onion",
    "spring onion" to "green onion",
    "spring onions" to "green onion",
    "red onion" to "onion",
    "yellow onion" to "onion",
    "white onion" to "onion",
    "onions" to "onion",
    "pyaz" to "onion",
    "garlic clove" to "garlic",
    "garlic cloves" to "garlic",
    "lehsan" to "garlic",
    "extra virgin olive oil" to "olive oil",
    "evoo" to "olive oil",
    "lemons" to "lemon",
    "nimbu" to "lemon",
    "avocados" to "avocado",
    "eggs" to "egg",
    "anda" to "egg",
    "potatoes" to "potato",
    "aloo" to "potato",
    "baby spinach" to "spinach",
    "palak" to "spinach",
    "salmon fillet" to "salmon",
    "salmon fillets" to "salmon",
    "atlantic salmon" to "salmon",
    "chicken breast" to "chicken",
    "chicken breasts" to "chicken",
    "murghi" to "chicken",
    "garbanzo beans" to "chickpeas",
    "chickpea" to "chickpeas",
    "greek yogurt" to "yogurt",
    "dahi" to "yogurt",
    "bell peppers" to "bell pepper",
    "coriander leaves" to "cilantro",
    "coriander" to "cilantro",
    "dhania" to "cilantro",
    "prawns" to "shrimp",
    "spaghetti" to "pasta",
    "penne" to "pasta",
    "basmati rice" to "rice",
    "jasmine rice" to "rice",
  )

  fun canonicalKey(rawName: String): String {
    val cleaned = rawName.trim().lowercase().replace(Regex("\\s+"), " ")
    if (cleaned.isBlank()) return ""
    // Never strip distinct multi-word identities into a base food (e.g. almond milk != milk).
    distinctProtectedPhrases.firstOrNull { cleaned == it || cleaned.startsWith("$it ") }?.let { return it }
    synonymMap[cleaned]?.let { return it }

    // Strip leading state modifiers ONLY if what remains is not empty and isn't a protected phrase.
    val tokens = cleaned.split(" ").toMutableList()
    if (tokens.size > 1 && tokens.first() in formKeywords.keys) {
      val stripped = tokens.drop(1).joinToString(" ")
      if (stripped in distinctProtectedPhrases) return stripped
      return synonymMap[stripped] ?: IngredientIdentityResolver.normalizeKey(stripped)
    }
    return IngredientIdentityResolver.normalizeKey(cleaned)
  }

  private fun singularizeSafe(word: String): String {
    if (word.length > 3 && word.endsWith("s") && !word.endsWith("ss") &&
      word != "chickpeas" && word != "couscous" && word != "asparagus"
    ) {
      return word.removeSuffix("s")
    }
    return word
  }

  fun inferFoodForm(rawName: String, isPackagedHint: Boolean = false): FoodForm {
    if (isPackagedHint) return FoodForm.PACKAGED
    val lower = rawName.trim().lowercase()
    formKeywords.entries.firstOrNull { (k, _) -> lower.contains(k) }?.let { return it.value }
    return if (lower in listOf("tomato", "avocado", "lemon", "basil", "spinach", "cucumber")) {
      FoodForm.FRESH
    } else {
      FoodForm.UNKNOWN
    }
  }

  fun inferRelatedAllergens(rawName: String, allergenTags: List<String> = emptyList()): Set<AllergyOption> {
    val lower = rawName.trim().lowercase()
    val key = canonicalKey(rawName)
    return AllergyOption.entries.filter { option ->
      allergenTags.any { it.equals(option.name, ignoreCase = true) } ||
        option.derivatives.any { deriv -> lower.contains(deriv) || key.contains(deriv) }
    }.toSet()
  }

  fun normalizeUnit(quantity: Double?, unit: String): NormalizedUnitValue? {
    if (quantity == null) return null
    val u = unit.trim().lowercase()
    return when (u) {
      "g", "gram", "grams" -> NormalizedUnitValue(quantity, "g", "mass")
      "kg", "kilogram", "kilograms" -> NormalizedUnitValue(quantity * 1000.0, "g", "mass")
      "oz", "ounce", "ounces" -> NormalizedUnitValue(quantity * 28.3495, "g", "mass")
      "lb", "lbs", "pound", "pounds" -> NormalizedUnitValue(quantity * 453.592, "g", "mass")
      "ml", "milliliter", "milliliters" -> NormalizedUnitValue(quantity, "ml", "volume")
      "l", "liter", "liters" -> NormalizedUnitValue(quantity * 1000.0, "ml", "volume")
      "tsp", "teaspoon", "teaspoons" -> NormalizedUnitValue(quantity * 5.0, "ml", "volume")
      "tbsp", "tablespoon", "tablespoons" -> NormalizedUnitValue(quantity * 15.0, "ml", "volume")
      "cup", "cups" -> NormalizedUnitValue(quantity * 240.0, "ml", "volume")
      "", "whole", "piece", "pieces", "pc", "pcs", "clove", "cloves" ->
        NormalizedUnitValue(quantity, if (u.isBlank()) "whole" else u, "count")
      else -> NormalizedUnitValue(quantity, u, "raw")
    }
  }

  fun resolve(
    rawName: String,
    quantity: Double? = null,
    unit: String = "",
    provenance: IngredientProvenance = IngredientProvenance.USER_ENTERED,
    brandOrProduct: String? = null,
    isPackaged: Boolean = false,
  ): CanonicalIngredientRecord {
    val key = canonicalKey(rawName)
    val category = IngredientIdentityResolver.inferCategory(key.ifBlank { rawName })
    val form = inferFoodForm(rawName, isPackaged || !brandOrProduct.isNullOrBlank())
    return CanonicalIngredientRecord(
      canonicalKey = key,
      displayName = rawName.trim().replaceFirstChar { it.uppercase() },
      category = category,
      foodForm = form,
      isPackaged = form == FoodForm.PACKAGED || isPackaged,
      brandOrProduct = brandOrProduct,
      provenance = provenance,
      relatedAllergens = inferRelatedAllergens(rawName),
      normalizedUnit = normalizeUnit(quantity, unit),
    )
  }

  fun deduplicateDetectedIngredients(items: List<DetectedIngredient>): List<DetectedIngredient> {
    val seenKeys = mutableSetOf<String>()
    val result = mutableListOf<DetectedIngredient>()
    for (item in items) {
      val key = canonicalKey(item.displayName).ifBlank { item.normalizedKey }
      // Never auto-merge overlapping/different-ID unconfirmed camera objects; deduplicate confirmed/manual keys cleanly.
      val isDistinctCameraObject = item.source == DetectionSource.CAMERA_VISION && !item.isSelected
      if (isDistinctCameraObject || seenKeys.add(key)) {
        result.add(item.copy(normalizedKey = key))
      }
    }
    return result
  }
}
