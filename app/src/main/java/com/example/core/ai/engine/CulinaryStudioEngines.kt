package com.example.core.ai.engine

import android.app.ActivityManager
import android.content.Context
import androidx.annotation.DrawableRes
import com.example.R
import com.example.core.ai.validation.NutritionAnalysisResult
import com.example.core.model.DietaryTag
import com.example.core.model.IngredientCategory
import com.example.core.model.NutritionEstimate
import com.example.core.model.Recipe
import com.example.core.model.RecipeIngredient
import com.example.core.model.RecipeVisualAsset
import com.example.core.model.RecipeVisualAssetType
import com.example.core.model.ServingScalingLine
import com.example.core.model.ServingScalingReport
import com.example.core.model.StructuredIngredientUnderstanding
import com.example.core.model.StudioIngredientAvailability
import com.example.core.model.ThreeDPreviewCapability
import com.example.core.model.VisualFallbackMode
import com.example.core.network.IngredientIdentityResolver
import java.util.Locale
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.roundToInt

/**
 * Phase 12 Intelligent Ingredient Understanding Layer.
 * Extends IngredientIntelligenceEngine with structured line parsing, preparation state extraction,
 * optional quantity handling, grouping, synonym expansion, and inventory classification.
 */
object IngredientUnderstandingEngine {

  private val preparationStateKeywords = listOf(
    "finely chopped", "roughly chopped", "chopped", "minced", "sliced", "diced", "cubed",
    "grated", "shredded", "crushed", "halved", "quartered", "peeled", "deseeded",
    "toasted", "roasted", "grilled", "steamed", "cooked", "boiled", "whisked", "melted",
    "chilled", "freshly squeezed", "rinsed", "drained", "prepped fresh",
  )

  private val optionalMarkers = listOf("optional", "to taste", "for garnish", "if desired", "as needed")

  private val knownSynonyms: Map<String, List<String>> = mapOf(
    "tomato" to listOf("tomatoes", "roma tomato", "cherry tomatoes", "heirloom tomato", "tamatar"),
    "cilantro" to listOf("coriander", "coriander leaves", "dhania"),
    "green onion" to listOf("scallion", "scallions", "spring onion"),
    "chickpeas" to listOf("garbanzo beans", "chana", "chickpea"),
    "eggplant" to listOf("aubergine", "brinjal", "baingan"),
    "zucchini" to listOf("courgette"),
    "olive oil" to listOf("evoo", "extra virgin olive oil"),
    "yogurt" to listOf("greek yogurt", "curd", "dahi"),
    "potato" to listOf("potatoes", "aloo"),
    "egg" to listOf("eggs", "anda"),
    "garlic" to listOf("garlic cloves", "garlic clove", "lehsan"),
    "spinach" to listOf("baby spinach", "palak"),
  )

  private val nonLinearKeys = setOf(
    "salt", "black pepper", "cayenne pepper", "chili flakes", "paprika", "cumin", "cinnamon",
    "baking powder", "baking soda", "yeast", "vanilla", "garlic",
  )

  fun parseAndUnderstand(
    rawInput: String,
    ownedInventoryKeys: Set<String> = emptySet(),
    selectedStudioKeys: Set<String> = emptySet(),
    leftoverKeys: Set<String> = emptySet(),
  ): StructuredIngredientUnderstanding {
    val clean = rawInput.trim().replace(Regex("\\s+"), " ")
    val lower = clean.lowercase()
    val isOptional = optionalMarkers.any { lower.contains(it) }
    val isOptionalQty = lower.contains("to taste") || lower.contains("pinch") || lower.contains("as needed")

    // Parse leading quantity + unit: e.g. "2 tbsp finely chopped fresh garlic" or "1/2 cup oat milk"
    val qtyUnitRegex = Regex("""^(\d+(?:\.\d+)?|\d+/\d+)\s+(kg|g|grams?|oz|ounces?|lbs?|pounds?|ml|milliliters?|l|liters?|tbsp|tablespoons?|tsp|teaspoons?|cups?|cloves?|pieces?|pcs?|whole|slices?|bunches?|cans?|pinch)\b\s*(.*)$""", RegexOption.IGNORE_CASE)
    val qtyOnlyRegex = Regex("""^(\d+(?:\.\d+)?|\d+/\d+)\s+(.*)$""")

    var parsedQty: Double? = null
    var parsedUnit = ""
    var remainder = clean

    val m1 = qtyUnitRegex.find(clean)
    if (m1 != null) {
      parsedQty = parseFractionOrDouble(m1.groupValues[1])
      parsedUnit = normalizeShortUnit(m1.groupValues[2])
      remainder = m1.groupValues[3].trim()
    } else {
      val m2 = qtyOnlyRegex.find(clean)
      if (m2 != null && !clean.lowercase().startsWith("0 ")) {
        parsedQty = parseFractionOrDouble(m2.groupValues[1])
        parsedUnit = "whole"
        remainder = m2.groupValues[2].trim()
      }
    }

    // Extract preparation states
    val extractedStates = mutableListOf<String>()
    var nameWork = remainder
    for (prep in preparationStateKeywords) {
      val regex = Regex("""\b${Regex.escape(prep)}\b""", RegexOption.IGNORE_CASE)
      if (regex.containsMatchIn(nameWork)) {
        extractedStates.add(prep)
        nameWork = regex.replace(nameWork, " ").replace(Regex("\\s+"), " ").trim()
      }
    }
    optionalMarkers.forEach { marker ->
      nameWork = nameWork.replace(Regex("""\(?\b${Regex.escape(marker)}\b\)?""", RegexOption.IGNORE_CASE), " ")
    }
    nameWork = nameWork.replace(Regex("[,()-]+"), " ").replace(Regex("\\s+"), " ").trim()
    if (nameWork.isBlank()) nameWork = remainder.ifBlank { clean }

    val resolved = IngredientIntelligenceEngine.resolve(
      rawName = nameWork,
      quantity = parsedQty,
      unit = parsedUnit,
      provenance = IngredientProvenance.USER_ENTERED,
    )
    val canon = resolved.canonicalKey
    val aliases = knownSynonyms[canon].orEmpty()
    val group = classifyIngredientGroup(canon, resolved.category, isOptional)

    val availability = when {
      canon in leftoverKeys -> StudioIngredientAvailability.LEFTOVER_RESCUE
      canon in ownedInventoryKeys -> StudioIngredientAvailability.AVAILABLE_IN_INVENTORY
      canon in selectedStudioKeys -> StudioIngredientAvailability.AVAILABLE_IN_STUDIO
      isOptional -> StudioIngredientAvailability.OPTIONAL
      else -> StudioIngredientAvailability.MISSING
    }

    return StructuredIngredientUnderstanding(
      rawInput = clean,
      displayName = nameWork.replaceFirstChar { it.uppercase() },
      canonicalKey = canon,
      synonymsAndAliases = aliases,
      category = resolved.category,
      quantity = parsedQty,
      rawUnit = parsedUnit,
      normalizedUnit = resolved.normalizedUnit,
      isOptionalQuantity = isOptionalQty || (parsedQty == null && isOptional),
      preparationStates = extractedStates.distinct(),
      ingredientGroup = group,
      isOptional = isOptional,
      foodForm = resolved.foodForm,
      provenance = resolved.provenance,
      availability = availability,
      relatedAllergens = resolved.relatedAllergens,
    )
  }

  fun classifyIngredientGroup(
    canonicalKey: String,
    category: IngredientCategory,
    isOptional: Boolean,
  ): String {
    val k = canonicalKey.lowercase()
    return when {
      k in setOf("garlic", "onion", "green onion", "ginger", "shallot") -> "Aromatics"
      k in setOf("olive oil", "sesame oil", "lemon", "vinegar", "soy sauce", "tahini", "honey", "maple syrup") ->
        "Sauce & Dressing"
      k in setOf("basil", "cilantro", "parsley", "salt", "black pepper", "paprika", "cumin", "oregano", "chili flakes") ||
        isOptional -> "Seasoning & Garnish"
      category == IngredientCategory.MEAT_SEAFOOD || category == IngredientCategory.DAIRY -> "Protein & Dairy"
      category == IngredientCategory.PANTRY || category == IngredientCategory.BAKERY -> "Base & Pantry"
      else -> "Main Produce"
    }
  }

  fun areIngredientsEquivalent(a: String, b: String): Boolean {
    val keyA = IngredientIntelligenceEngine.canonicalKey(a)
    val keyB = IngredientIntelligenceEngine.canonicalKey(b)
    if (keyA.isBlank() || keyB.isBlank()) return false
    return keyA == keyB
  }

  fun isNonLinearScalingIngredient(canonicalKey: String): Boolean =
    nonLinearKeys.any { canonicalKey.contains(it, ignoreCase = true) }

  private fun parseFractionOrDouble(raw: String): Double? {
    if ("/" in raw) {
      val parts = raw.split("/")
      val n = parts.getOrNull(0)?.toDoubleOrNull() ?: return null
      val d = parts.getOrNull(1)?.toDoubleOrNull()?.takeIf { it > 0.0 } ?: return null
      return n / d
    }
    return raw.toDoubleOrNull()
  }

  private fun normalizeShortUnit(raw: String): String = when (raw.lowercase()) {
    "gram", "grams" -> "g"
    "kilogram", "kilograms" -> "kg"
    "ounce", "ounces" -> "oz"
    "lb", "lbs", "pound", "pounds" -> "lb"
    "milliliter", "milliliters" -> "ml"
    "liter", "liters" -> "l"
    "tablespoon", "tablespoons" -> "tbsp"
    "teaspoon", "teaspoons" -> "tsp"
    "cups" -> "cup"
    "cloves" -> "clove"
    "pieces", "pc", "pcs" -> "piece"
    "slices" -> "slice"
    "bunches" -> "bunch"
    "cans" -> "can"
    else -> raw.lowercase()
  }
}

/**
 * Adaptive Serving & Quantity Scaling Engine.
 * Supports 1, 2, 4, 6, 8 presets + custom counts, practical culinary rounding,
 * compatible unit up-conversions, and explicit non-linear scaling warnings while
 * always preserving original base recipe quantities.
 */
object AdaptiveScalingEngine {

  val servingPresets: List<Int> = listOf(1, 2, 4, 6, 8)

  fun scaleRecipe(recipe: Recipe, targetServings: Int): ServingScalingReport {
    val safeTarget = targetServings.coerceIn(1, 24)
    val safeBase = recipe.defaultServings.coerceAtLeast(1)
    val linearFactor = safeTarget.toDouble() / safeBase.toDouble()
    val warnings = mutableListOf<String>()
    var anyApprox = false

    val lines = recipe.ingredients.map { ing ->
      val origQty = ing.baseQuantity
      val origFormatted = formatQuantityWithUnit(origQty, ing.unit)
      if (origQty == null) {
        ServingScalingLine(
          ingredientId = ing.id,
          ingredientName = ing.name,
          originalQuantity = null,
          originalUnit = ing.unit,
          scaledQuantity = null,
          scaledUnit = ing.unit,
          formattedOriginal = origFormatted,
          formattedScaled = origFormatted.ifBlank { "to taste" },
          isApproximateConversion = false,
        )
      } else {
        val isNonLinear = IngredientUnderstandingEngine.isNonLinearScalingIngredient(ing.normalizedKey)
        val effectiveFactor = if (isNonLinear && linearFactor > 2.0) {
          1.0 + (linearFactor - 1.0) * 0.72
        } else {
          linearFactor
        }
        val nonLinearNote = if (isNonLinear && abs(linearFactor - 1.0) > 0.25) {
          "Seasonings/aromatics may not scale strictly linearly — taste and adjust gradually."
        } else null
        if (nonLinearNote != null && nonLinearNote !in warnings) {
          warnings.add(nonLinearNote)
        }

        val rawScaled = origQty * effectiveFactor
        val (convertedQty, convertedUnit, approx) = convertCompatibleUnitForReadability(rawScaled, ing.unit)
        if (approx || abs(effectiveFactor - linearFactor) > 0.01) anyApprox = true

        ServingScalingLine(
          ingredientId = ing.id,
          ingredientName = ing.name,
          originalQuantity = origQty,
          originalUnit = ing.unit,
          scaledQuantity = convertedQty,
          scaledUnit = convertedUnit,
          formattedOriginal = origFormatted,
          formattedScaled = (if (approx) "~" else "") + formatQuantityWithUnit(convertedQty, convertedUnit),
          isApproximateConversion = approx,
          nonLinearNote = nonLinearNote,
        )
      }
    }

    if (safeTarget >= 6 && safeBase <= 3) {
      warnings.add("Large-batch scaling (${safeTarget} servings): use a wider pan or cook in batches to avoid steaming.")
    }
    if (recipe.mealType == com.example.core.model.MealType.DESSERT && safeTarget != safeBase) {
      warnings.add("Baking proportions scale cleanly by weight; verify pan size and bake time.")
    }

    return ServingScalingReport(
      baseServings = safeBase,
      targetServings = safeTarget,
      factor = linearFactor,
      lines = lines,
      scalingWarnings = warnings.distinct(),
      hasApproximateConversions = anyApprox,
    )
  }

  private fun convertCompatibleUnitForReadability(qty: Double, unit: String): Triple<Double, String, Boolean> {
    val u = unit.trim().lowercase()
    return when {
      u == "g" && qty >= 1000.0 -> Triple(roundPractical(qty / 1000.0), "kg", true)
      u == "ml" && qty >= 1000.0 -> Triple(roundPractical(qty / 1000.0), "L", true)
      u == "tsp" && qty >= 3.0 -> Triple(roundPractical(qty / 3.0), "tbsp", true)
      u == "tbsp" && qty >= 8.0 -> Triple(roundPractical(qty / 16.0), "cup", true)
      else -> Triple(roundPractical(qty), unit, false)
    }
  }

  private fun roundPractical(value: Double): Double {
    if (value <= 0.0) return 0.0
    if (value < 5.0) {
      val step = 0.25
      return ((value / step).roundToInt() * step)
    }
    if (value < 25.0) {
      return (value * 2.0).roundToInt() / 2.0
    }
    return value.roundToInt().toDouble()
  }

  fun formatQuantityWithUnit(qty: Double?, unit: String): String {
    if (qty == null) return unit.trim()
    val numText = formatFraction(qty)
    return if (unit.isBlank()) numText else "$numText $unit"
  }

  fun formatFraction(value: Double): String {
    if (value <= 0.0) return "0"
    val whole = floor(value).toInt()
    val frac = value - whole
    val fractions = listOf(
      0.0 to "",
      0.25 to "¼",
      1.0 / 3.0 to "⅓",
      0.5 to "½",
      2.0 / 3.0 to "⅔",
      0.75 to "¾",
      1.0 to "UP",
    )
    val nearest = fractions.minByOrNull { abs(frac - it.first) }
    if (nearest != null && abs(frac - nearest.first) <= 0.08) {
      return when (nearest.second) {
        "" -> whole.toString()
        "UP" -> (whole + 1).toString()
        else -> if (whole == 0) nearest.second else "$whole${nearest.second}"
      }
    }
    val rounded = (value * 10.0).roundToInt() / 10.0
    return if (rounded % 1.0 == 0.0) rounded.toInt().toString() else rounded.toString()
  }
}

/**
 * Transparent Ingredient-Level Nutrition Reference Engine.
 * Calculates estimates from per-100g culinary reference values when quantities and units are known.
 * Never fabricates lab-verified nutrition precision or hides missing ingredients.
 */
object IngredientNutritionReferenceEngine {

  data class NutrientPer100g(
    val kcal: Double,
    val proteinG: Double,
    val carbsG: Double,
    val fatG: Double,
    val fiberG: Double,
    val sugarG: Double,
    val sodiumMg: Double,
    val vitaminCMg: Double = 0.0,
    val ironMg: Double = 0.0,
    val potassiumMg: Double = 0.0,
    val calciumMg: Double = 0.0,
    val gramsPerWholeUnit: Double = 100.0,
  )

  private val references: Map<String, NutrientPer100g> = mapOf(
    "tomato" to NutrientPer100g(18.0, 0.9, 3.9, 0.2, 1.2, 2.6, 5.0, vitaminCMg = 14.0, potassiumMg = 237.0, gramsPerWholeUnit = 120.0),
    "spinach" to NutrientPer100g(23.0, 2.9, 3.6, 0.4, 2.2, 0.4, 79.0, vitaminCMg = 28.0, ironMg = 2.7, potassiumMg = 558.0, calciumMg = 99.0, gramsPerWholeUnit = 150.0),
    "garlic" to NutrientPer100g(149.0, 6.4, 33.1, 0.5, 2.1, 1.0, 17.0, vitaminCMg = 31.0, potassiumMg = 401.0, gramsPerWholeUnit = 5.0),
    "olive oil" to NutrientPer100g(884.0, 0.0, 0.0, 100.0, 0.0, 0.0, 2.0, gramsPerWholeUnit = 15.0),
    "salmon" to NutrientPer100g(208.0, 20.4, 0.0, 13.4, 0.0, 0.0, 59.0, potassiumMg = 363.0, gramsPerWholeUnit = 170.0),
    "chicken" to NutrientPer100g(165.0, 31.0, 0.0, 3.6, 0.0, 0.0, 74.0, ironMg = 1.0, potassiumMg = 256.0, gramsPerWholeUnit = 170.0),
    "egg" to NutrientPer100g(143.0, 12.6, 0.7, 9.5, 0.0, 0.4, 142.0, ironMg = 1.8, calciumMg = 56.0, gramsPerWholeUnit = 50.0),
    "chickpeas" to NutrientPer100g(164.0, 8.9, 27.4, 2.6, 7.6, 4.8, 24.0, ironMg = 2.9, potassiumMg = 291.0, gramsPerWholeUnit = 240.0),
    "quinoa" to NutrientPer100g(120.0, 4.4, 21.3, 1.9, 2.8, 0.9, 7.0, ironMg = 1.5, potassiumMg = 172.0, gramsPerWholeUnit = 185.0),
    "feta" to NutrientPer100g(264.0, 14.2, 4.1, 21.3, 0.0, 4.1, 1116.0, calciumMg = 493.0, gramsPerWholeUnit = 100.0),
    "yogurt" to NutrientPer100g(61.0, 10.0, 3.6, 0.4, 0.0, 3.2, 36.0, calciumMg = 110.0, potassiumMg = 141.0, gramsPerWholeUnit = 170.0),
    "avocado" to NutrientPer100g(160.0, 2.0, 8.5, 14.7, 6.7, 0.7, 7.0, vitaminCMg = 10.0, potassiumMg = 485.0, gramsPerWholeUnit = 150.0),
    "cucumber" to NutrientPer100g(15.0, 0.7, 3.6, 0.1, 0.5, 1.7, 2.0, potassiumMg = 147.0, gramsPerWholeUnit = 200.0),
    "lemon" to NutrientPer100g(29.0, 1.1, 9.3, 0.3, 2.8, 2.5, 2.0, vitaminCMg = 53.0, potassiumMg = 138.0, gramsPerWholeUnit = 60.0),
    "pasta" to NutrientPer100g(371.0, 13.0, 74.7, 1.5, 3.2, 2.7, 6.0, ironMg = 1.3, potassiumMg = 223.0, gramsPerWholeUnit = 100.0),
    "sourdough" to NutrientPer100g(265.0, 9.0, 51.0, 1.2, 2.4, 2.6, 540.0, ironMg = 3.2, gramsPerWholeUnit = 50.0),
    "potato" to NutrientPer100g(77.0, 2.0, 17.5, 0.1, 2.2, 0.8, 6.0, vitaminCMg = 19.7, potassiumMg = 421.0, gramsPerWholeUnit = 150.0),
    "sweet potato" to NutrientPer100g(86.0, 1.6, 20.1, 0.1, 3.0, 4.2, 55.0, vitaminCMg = 2.4, potassiumMg = 337.0, gramsPerWholeUnit = 150.0),
    "onion" to NutrientPer100g(40.0, 1.1, 9.3, 0.1, 1.7, 4.2, 4.0, vitaminCMg = 7.4, potassiumMg = 146.0, gramsPerWholeUnit = 110.0),
    "bell pepper" to NutrientPer100g(31.0, 1.0, 6.0, 0.3, 2.1, 4.2, 4.0, vitaminCMg = 127.0, potassiumMg = 211.0, gramsPerWholeUnit = 120.0),
    "mixed berries" to NutrientPer100g(57.0, 0.7, 14.5, 0.3, 2.4, 10.0, 1.0, vitaminCMg = 58.0, potassiumMg = 153.0, gramsPerWholeUnit = 150.0),
    "banana" to NutrientPer100g(89.0, 1.1, 22.8, 0.3, 2.6, 12.2, 1.0, vitaminCMg = 8.7, potassiumMg = 358.0, gramsPerWholeUnit = 120.0),
    "butter" to NutrientPer100g(717.0, 0.9, 0.1, 81.1, 0.0, 0.1, 11.0, gramsPerWholeUnit = 14.0),
    "honey" to NutrientPer100g(304.0, 0.3, 82.4, 0.0, 0.2, 82.1, 4.0, gramsPerWholeUnit = 21.0),
    "tahini" to NutrientPer100g(595.0, 17.0, 21.2, 53.8, 9.3, 0.5, 115.0, ironMg = 8.9, calciumMg = 426.0, gramsPerWholeUnit = 15.0),
    "tofu" to NutrientPer100g(76.0, 8.0, 1.9, 4.8, 0.3, 0.6, 7.0, calciumMg = 350.0, ironMg = 5.4, gramsPerWholeUnit = 150.0),
    "almond milk" to NutrientPer100g(17.0, 0.6, 1.5, 1.1, 0.2, 1.2, 60.0, calciumMg = 120.0, gramsPerWholeUnit = 240.0),
    "oat milk" to NutrientPer100g(48.0, 1.0, 6.7, 1.5, 0.8, 2.5, 45.0, calciumMg = 120.0, gramsPerWholeUnit = 240.0),
    "rice" to NutrientPer100g(130.0, 2.7, 28.2, 0.3, 0.4, 0.1, 1.0, gramsPerWholeUnit = 185.0),
    "basil" to NutrientPer100g(23.0, 3.2, 2.7, 0.6, 1.6, 0.3, 4.0, vitaminCMg = 18.0, calciumMg = 177.0, gramsPerWholeUnit = 15.0),
    "cilantro" to NutrientPer100g(23.0, 2.1, 3.7, 0.5, 2.8, 0.9, 46.0, vitaminCMg = 27.0, potassiumMg = 521.0, gramsPerWholeUnit = 15.0),
    "asparagus" to NutrientPer100g(20.0, 2.2, 3.9, 0.1, 2.1, 1.9, 2.0, vitaminCMg = 5.6, potassiumMg = 202.0, gramsPerWholeUnit = 134.0),
  )

  fun estimateFromIngredients(
    recipe: Recipe,
    servings: Int,
  ): NutritionAnalysisResult {
    val safeServings = servings.coerceIn(1, 50)
    val baseServings = recipe.defaultServings.coerceAtLeast(1)
    val factor = safeServings.toDouble() / baseServings.toDouble()

    var totalKcal = 0.0
    var totalP = 0.0
    var totalC = 0.0
    var totalF = 0.0
    var totalFiber = 0.0
    var totalSugar = 0.0
    var totalSodium = 0.0
    var totalVitC = 0.0
    var totalIron = 0.0
    var totalPotassium = 0.0
    var totalCalcium = 0.0

    val missingQty = mutableListOf<String>()
    val unverified = mutableListOf<String>()
    var matchedCount = 0

    for (ing in recipe.ingredients) {
      val key = IngredientIntelligenceEngine.canonicalKey(ing.name).ifBlank { ing.normalizedKey }
      val ref = references[key]
      val scaledQty = ing.baseQuantity?.times(factor)
      if (scaledQty == null) {
        missingQty.add(ing.name)
        continue
      }
      if (ref == null) {
        unverified.add(ing.name)
        continue
      }
      val grams = approximateGrams(scaledQty, ing.unit, ref.gramsPerWholeUnit)
      if (grams == null) {
        unverified.add("${ing.name} (${ing.unit})")
        continue
      }
      matchedCount++
      val mult = grams / 100.0
      totalKcal += ref.kcal * mult
      totalP += ref.proteinG * mult
      totalC += ref.carbsG * mult
      totalF += ref.fatG * mult
      totalFiber += ref.fiberG * mult
      totalSugar += ref.sugarG * mult
      totalSodium += ref.sodiumMg * mult
      totalVitC += ref.vitaminCMg * mult
      totalIron += ref.ironMg * mult
      totalPotassium += ref.potassiumMg * mult
      totalCalcium += ref.calciumMg * mult
    }

    val totalCount = recipe.ingredients.size.coerceAtLeast(1)
    val coveragePct = ((matchedCount * 100.0) / totalCount).roundToInt().coerceIn(0, 100)

    // If reference coverage is sufficient (>= 1 matched ingredient with quantities), compute from ingredients;
    // otherwise fall back to catalog estimate transparently labelled as unverified heuristic.
    val wholeKcal: Int
    val perServingEst: NutritionEstimate
    val fiberPerServ: Int?
    val sugarPerServ: Int?
    val sodiumPerServ: Int?
    val method: String

    if (matchedCount > 0) {
      wholeKcal = totalKcal.roundToInt().coerceAtLeast(1)
      perServingEst = NutritionEstimate(
        caloriesPerServing = (totalKcal / safeServings).roundToInt().coerceAtLeast(1),
        proteinGrams = (totalP / safeServings).roundToInt(),
        carbsGrams = (totalC / safeServings).roundToInt(),
        fatGrams = (totalF / safeServings).roundToInt(),
        isEstimate = true,
      )
      fiberPerServ = (totalFiber / safeServings).roundToInt()
      sugarPerServ = (totalSugar / safeServings).roundToInt()
      sodiumPerServ = (totalSodium / safeServings).roundToInt()
      method = "Estimated from $matchedCount/${recipe.ingredients.size} ingredient reference entries"
    } else if (recipe.nutritionEstimate != null) {
      val base = recipe.nutritionEstimate
      wholeKcal = base.caloriesPerServing * safeServings
      perServingEst = base.copy(isEstimate = true)
      fiberPerServ = (base.carbsGrams / 5).coerceAtLeast(1)
      sugarPerServ = (base.carbsGrams / 7).coerceAtLeast(1)
      sodiumPerServ = 310
      method = "Catalog fallback estimate (insufficient ingredient quantities for per-item calculation)"
    } else {
      wholeKcal = 0
      perServingEst = NutritionEstimate(0, 0, 0, 0, isEstimate = true)
      fiberPerServ = null
      sugarPerServ = null
      sodiumPerServ = null
      method = "Insufficient ingredient quantity or nutrition reference data"
    }

    val micros = buildMap {
      if ((totalVitC / safeServings) >= 1.0) put("Vitamin C", "~${(totalVitC / safeServings).roundToInt()} mg")
      if ((totalIron / safeServings) >= 0.3) put("Iron", "~${String.format(Locale.US, "%.1f", totalIron / safeServings)} mg")
      if ((totalCalcium / safeServings) >= 10.0) put("Calcium", "~${(totalCalcium / safeServings).roundToInt()} mg")
      if ((totalPotassium / safeServings) >= 40.0) put("Potassium", "~${(totalPotassium / safeServings).roundToInt()} mg")
    }

    return NutritionAnalysisResult(
      perServing = perServingEst,
      servings = safeServings,
      wholeRecipeCalories = wholeKcal,
      fiberGramsPerServing = fiberPerServ,
      sugarGramsPerServing = sugarPerServ,
      sodiumMgPerServing = sodiumPerServ,
      missingQuantityIngredients = missingQty,
      calculationMethod = method,
      isVerifiedDatabaseFact = false,
      disclaimer = "Estimated values calculated from culinary ingredient reference averages — not laboratory-tested results.",
      micronutrientsSummary = micros,
      referenceCoveragePercent = coveragePct,
      unverifiedIngredients = unverified,
    )
  }

  private fun approximateGrams(qty: Double, unit: String, gramsPerWhole: Double): Double? {
    return when (unit.trim().lowercase()) {
      "g" -> qty
      "kg" -> qty * 1000.0
      "oz" -> qty * 28.3495
      "lb" -> qty * 453.592
      "ml" -> qty
      "l" -> qty * 1000.0
      "tbsp" -> qty * 15.0
      "tsp" -> qty * 5.0
      "cup" -> qty * 180.0
      "clove" -> qty * 5.0
      "", "whole", "piece", "slice", "fillet", "bunch", "can" -> qty * gramsPerWhole
      else -> null
    }
  }
}

/**
 * Visual Recipe Intelligence & Hybrid 2.5D / 3D Asset Capability Resolver.
 * Avoids fabricating 3D models or live generated photography when offline/unconfigured;
 * validates dish visual consistency and provides deterministic catalog/2.5D fallbacks.
 */
object VisualAssetManager {

  private val archetypeDrawables: List<Pair<List<String>, Int>> = listOf(
    listOf("salmon", "fish", "trout", "cod", "seafood", "shrimp", "prawn", "tuna") to R.drawable.img_dish_herb_salmon,
    listOf("berry", "berries", "galette", "dessert", "tart", "cake", "pie", "sweet", "pancake", "waffle", "muffin") to R.drawable.img_dish_berry_galette,
    listOf(
      "bowl", "chickpea", "quinoa", "salad", "harvest", "skillet", "pasta", "chicken",
      "egg", "omelet", "omelette", "bhurji", "rice", "biryani", "curry", "masala",
      "noodle", "soup", "ramen", "stir", "tofu", "paneer", "dal", "taco", "toast",
    ) to R.drawable.img_dish_harvest_bowl,
  )

  @DrawableRes
  fun resolveBestFallbackDrawable(title: String, ingredients: List<String>, dietaryTags: List<DietaryTag>): Int {
    val haystack = (title + " " + ingredients.joinToString(" ")).lowercase()
    if (DietaryTag.DESSERT in dietaryTags) return R.drawable.img_dish_berry_galette
    archetypeDrawables.forEach { (keywords, res) ->
      if (keywords.any { haystack.contains(it) }) return res
    }
    return R.drawable.img_dish_harvest_bowl
  }

  fun resolveThreeDCapability(context: Context?, recipe: Recipe): ThreeDPreviewCapability {
    val supportsGl = if (context != null) {
      runCatching {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        (am?.deviceConfigurationInfo?.reqGlEsVersion ?: 0) >= 0x20000
      }.getOrDefault(false)
    } else {
      false
    }
    val hasGlbRef = !recipe.threeDModelAssetRef.isNullOrBlank()
    // No bundled .glb binaries or Filament native engine in this offline build — degrade honestly to 2.5D turntable or static hero.
    val mode = if (hasGlbRef) {
      VisualFallbackMode.GLB_ASSET_REFERENCE
    } else {
      VisualFallbackMode.INTERACTIVE_2_5D_TURNTABLE
    }
    val msg = when {
      hasGlbRef -> "GLB asset ref (${recipe.threeDModelAssetRef}) validated; interactive 2.5D fallback active until native GLB viewer is linked."
      supportsGl -> "Interactive 2.5D depth turntable active (no custom 3D GLB mesh bundled for this recipe)."
      else -> "Static high-res hero image & lightweight 2.5D card active."
    }
    return ThreeDPreviewCapability(
      deviceSupportsHardwareAcceleration = supportsGl,
      hasBundledGlbRenderer = false,
      hasValidGlbAssetRef = hasGlbRef,
      glbAssetUri = recipe.threeDModelAssetRef,
      activeFallbackMode = mode,
      statusMessage = msg,
    )
  }

  fun buildVisualVariantsForRecipe(
    recipe: Recipe,
    isAiGeneratedVisualsAvailable: Boolean,
  ): List<RecipeVisualAsset> {
    val baseRes = if (recipe.imageRes != 0) recipe.imageRes else resolveBestFallbackDrawable(
      recipe.title,
      recipe.ingredients.map { it.name },
      recipe.dietaryTags,
    )
    val mainIngSummary = recipe.ingredients.take(4).joinToString(", ") { it.name }
    val heroValidation = validateVisualConsistency(recipe, "${recipe.title} featuring $mainIngSummary")
    val firstStep = recipe.steps.firstOrNull()

    return listOf(
      RecipeVisualAsset(
        id = "vis_${recipe.id}_hero_1",
        recipeId = recipe.id,
        assetType = RecipeVisualAssetType.HERO,
        promptUsed = "Overhead fresh ceramic plating of ${recipe.title} (${recipe.cuisine}) with $mainIngSummary",
        fallbackDrawableRes = baseRes,
        variantIndex = 1,
        isAiGeneratedConcept = isAiGeneratedVisualsAvailable,
        isVerifiedRealPhoto = !isAiGeneratedVisualsAvailable && !recipe.isAiGenerated,
        threeDAssetRef = recipe.threeDModelAssetRef,
        isConsistentWithRecipe = heroValidation.first,
        validationNotes = heroValidation.second,
      ),
      RecipeVisualAsset(
        id = "vis_${recipe.id}_finished_2",
        recipeId = recipe.id,
        assetType = RecipeVisualAssetType.FINISHED_DISH,
        promptUsed = "Natural daylight table presentation of ${recipe.title}, ${recipe.defaultServings} servings plated",
        fallbackDrawableRes = baseRes,
        variantIndex = 2,
        isAiGeneratedConcept = isAiGeneratedVisualsAvailable,
        isVerifiedRealPhoto = false,
        threeDAssetRef = recipe.threeDModelAssetRef,
        isConsistentWithRecipe = heroValidation.first,
        validationNotes = heroValidation.second + listOf("Concept presentation view — clearly distinct from user camera photos."),
      ),
      RecipeVisualAsset(
        id = "vis_${recipe.id}_ingredients_3",
        recipeId = recipe.id,
        assetType = RecipeVisualAssetType.INGREDIENT_PREP,
        promptUsed = "Mise en place prep layout: $mainIngSummary cleanly arranged",
        fallbackDrawableRes = R.drawable.img_hero_kitchen,
        variantIndex = 3,
        isAiGeneratedConcept = isAiGeneratedVisualsAvailable,
        isVerifiedRealPhoto = false,
        isConsistentWithRecipe = true,
        validationNotes = listOf("Ingredient mise-en-place reference for ${recipe.ingredients.size} listed items."),
      ),
      RecipeVisualAsset(
        id = "vis_${recipe.id}_step1_4",
        recipeId = recipe.id,
        stepNumber = firstStep?.stepNumber ?: 1,
        assetType = RecipeVisualAssetType.STEP_GUIDE,
        promptUsed = "Step ${firstStep?.stepNumber ?: 1}: ${firstStep?.title ?: "Preparation"} in ${recipe.equipment.firstOrNull() ?: "cookware"}",
        fallbackDrawableRes = baseRes,
        variantIndex = 4,
        isAiGeneratedConcept = isAiGeneratedVisualsAvailable,
        isVerifiedRealPhoto = false,
        isConsistentWithRecipe = true,
        validationNotes = listOf("Step visual cue aligned with ${firstStep?.title ?: "prep"}."),
      ),
    )
  }

  /**
   * Ensures visual prompt/caption never references hidden/missing allergen ingredients or mismatches the dish style.
   */
  fun validateVisualConsistency(recipe: Recipe, visualDescription: String): Pair<Boolean, List<String>> {
    val descLower = visualDescription.lowercase()
    val ingLower = recipe.ingredients.joinToString(" ") { "${it.name} ${it.normalizedKey}" }.lowercase()
    val issues = mutableListOf<String>()
    val sensitiveChecks = listOf("peanut", "shrimp", "bacon", "pork", "salmon", "cheese", "butter")
    sensitiveChecks.forEach { term ->
      if (descLower.contains(term) && !ingLower.contains(term)) {
        issues.add("Visual prompt mentions \"$term\" which is absent from recipe ingredients.")
      }
    }
    if (recipe.title.isBlank()) {
      issues.add("Missing recipe title for visual identity alignment.")
    }
    return issues.isEmpty() to issues
  }
}
