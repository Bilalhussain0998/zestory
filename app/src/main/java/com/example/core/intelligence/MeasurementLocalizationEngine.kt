package com.example.core.intelligence

import com.example.core.model.ConvertedMeasurement
import com.example.core.model.DateFormatPreference
import com.example.core.model.LocalizationPreferences
import com.example.core.model.MeasurementSystem
import com.example.core.model.TemperatureUnit
import com.example.core.model.TimeFormatPreference
import java.util.Locale
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.roundToInt

object MeasurementLocalizationEngine {

  private enum class Dimension { MASS, VOLUME, COUNT_OR_UNKNOWN }

  // Approximate grams per 1 US cup (240 ml) for common culinary ingredients
  private val densityGramsPerCup: Map<String, Double> = mapOf(
    "flour" to 120.0,
    "all-purpose flour" to 120.0,
    "sugar" to 200.0,
    "brown sugar" to 215.0,
    "butter" to 227.0,
    "olive oil" to 216.0,
    "oil" to 216.0,
    "milk" to 245.0,
    "cream" to 240.0,
    "yogurt" to 245.0,
    "honey" to 340.0,
    "rice" to 185.0,
    "oats" to 90.0,
    "parmesan" to 100.0,
    "cheese" to 113.0,
    "cocoa" to 85.0,
    "quinoa" to 170.0,
  )

  private fun normalizeUnitToken(rawUnit: String): String {
    val clean = rawUnit.trim().lowercase()
    return when (clean) {
      "g", "gram", "grams" -> "g"
      "kg", "kilogram", "kilograms" -> "kg"
      "oz", "ounce", "ounces" -> "oz"
      "lb", "lbs", "pound", "pounds" -> "lb"
      "ml", "milliliter", "milliliters" -> "ml"
      "l", "liter", "liters", "litre", "litres" -> "l"
      "tsp", "teaspoon", "teaspoons" -> "tsp"
      "tbsp", "tablespoon", "tablespoons" -> "tbsp"
      "cup", "cups" -> "cup"
      "fl oz", "fl_oz", "fluid ounce", "fluid ounces" -> "fl oz"
      "pt", "pint", "pints" -> "pt"
      else -> clean
    }
  }

  private fun dimensionOf(normUnit: String): Dimension = when (normUnit) {
    "g", "kg", "oz", "lb" -> Dimension.MASS
    "ml", "l", "tsp", "tbsp", "cup", "fl oz", "pt" -> Dimension.VOLUME
    else -> Dimension.COUNT_OR_UNKNOWN
  }

  private fun findDensityGramsPerCup(ingredientName: String): Double? {
    val lower = ingredientName.lowercase()
    return densityGramsPerCup.entries
      .sortedByDescending { it.key.length }
      .firstOrNull { lower.contains(it.key) }
      ?.value
  }

  fun convertIngredientQuantity(
    quantity: Double?,
    unit: String,
    ingredientName: String,
    targetSystem: MeasurementSystem,
  ): ConvertedMeasurement {
    val origFormatted = formatQuantityWithUnit(quantity, unit)
    if (quantity == null || quantity <= 0.0 || unit.isBlank()) {
      return ConvertedMeasurement(
        originalQuantity = quantity,
        originalUnit = unit,
        convertedQuantity = quantity,
        convertedUnit = unit,
        formattedConverted = origFormatted,
        formattedOriginal = origFormatted,
        isApproximate = false,
        conversionNote = null,
        wasConverted = false,
      )
    }

    val normUnit = normalizeUnitToken(unit)
    val dim = dimensionOf(normUnit)
    if (dim == Dimension.COUNT_OR_UNKNOWN) {
      // Never convert incompatible / count units like cloves, pcs, bunch silently
      return ConvertedMeasurement(
        originalQuantity = quantity,
        originalUnit = unit,
        convertedQuantity = quantity,
        convertedUnit = unit,
        formattedConverted = origFormatted,
        formattedOriginal = origFormatted,
        isApproximate = false,
        conversionNote = null,
        wasConverted = false,
      )
    }

    if (dim == Dimension.MASS) {
      val grams = when (normUnit) {
        "g" -> quantity
        "kg" -> quantity * 1000.0
        "oz" -> quantity * 28.3495
        "lb" -> quantity * 453.592
        else -> quantity
      }
      return when (targetSystem) {
        MeasurementSystem.METRIC -> {
          val (valOut, unitOut) = if (grams >= 1000.0) grams / 1000.0 to "kg" else grams to "g"
          val approx = normUnit in setOf("oz", "lb")
          ConvertedMeasurement(
            originalQuantity = quantity,
            originalUnit = unit,
            convertedQuantity = roundSmart(valOut),
            convertedUnit = unitOut,
            formattedConverted = formatQuantityWithUnit(valOut, unitOut),
            formattedOriginal = origFormatted,
            isApproximate = approx,
            conversionNote = if (approx) "Converted from weight ($origFormatted)" else null,
            wasConverted = normUnit != unitOut,
          )
        }
        MeasurementSystem.IMPERIAL, MeasurementSystem.US_CUSTOMARY -> {
          val ounces = grams / 28.3495
          val (valOut, unitOut) = if (ounces >= 16.0) ounces / 16.0 to "lb" else ounces to "oz"
          val approx = normUnit in setOf("g", "kg")
          ConvertedMeasurement(
            originalQuantity = quantity,
            originalUnit = unit,
            convertedQuantity = roundSmart(valOut),
            convertedUnit = unitOut,
            formattedConverted = formatQuantityWithUnit(valOut, unitOut),
            formattedOriginal = origFormatted,
            isApproximate = approx,
            conversionNote = if (approx) "Converted from metric ($origFormatted)" else null,
            wasConverted = normUnit != unitOut,
          )
        }
      }
    }

    // VOLUME handling (including ingredient-specific density volume -> mass when targeting Metric for solids)
    val ml = when (normUnit) {
      "ml" -> quantity
      "l" -> quantity * 1000.0
      "tsp" -> quantity * 4.92892
      "tbsp" -> quantity * 14.7868
      "cup" -> quantity * 236.588
      "fl oz" -> quantity * 29.5735
      "pt" -> quantity * 568.261
      else -> quantity
    }

    if (targetSystem == MeasurementSystem.METRIC) {
      val density = findDensityGramsPerCup(ingredientName)
      // For cup/tbsp measurements of dry/solid ingredients with known density, express in grams with explicit approximation!
      if (density != null && normUnit in setOf("cup", "tbsp") && !isLiquidIngredient(ingredientName)) {
        val cups = ml / 236.588
        val grams = cups * density
        val (valOut, unitOut) = if (grams >= 1000.0) grams / 1000.0 to "kg" else grams to "g"
        return ConvertedMeasurement(
          originalQuantity = quantity,
          originalUnit = unit,
          convertedQuantity = roundSmart(valOut),
          convertedUnit = unitOut,
          formattedConverted = "~${formatQuantityWithUnit(valOut, unitOut)}",
          formattedOriginal = origFormatted,
          isApproximate = true,
          conversionNote = "Approx. weight using culinary density for $ingredientName",
          wasConverted = true,
        )
      }
      val (valOut, unitOut) = when {
        normUnit in setOf("tsp", "tbsp") && ml < 30.0 -> ml to "ml"
        ml >= 1000.0 -> ml / 1000.0 to "L"
        else -> ml to "ml"
      }
      val converted = normUnit !in setOf("ml", "l")
      return ConvertedMeasurement(
        originalQuantity = quantity,
        originalUnit = unit,
        convertedQuantity = roundSmart(valOut),
        convertedUnit = unitOut,
        formattedConverted = formatQuantityWithUnit(valOut, unitOut),
        formattedOriginal = origFormatted,
        isApproximate = converted,
        conversionNote = if (converted) "Converted from $origFormatted" else null,
        wasConverted = converted,
      )
    }

    // US_CUSTOMARY or IMPERIAL volume
    return if (targetSystem == MeasurementSystem.US_CUSTOMARY) {
      val (valOut, unitOut) = when {
        ml < 14.5 -> (ml / 4.92892) to "tsp"
        ml < 59.0 -> (ml / 14.7868) to "tbsp"
        else -> (ml / 236.588) to "cup"
      }
      val converted = normUnit != unitOut
      ConvertedMeasurement(
        originalQuantity = quantity,
        originalUnit = unit,
        convertedQuantity = roundSmart(valOut),
        convertedUnit = unitOut,
        formattedConverted = formatQuantityWithUnit(valOut, unitOut),
        formattedOriginal = origFormatted,
        isApproximate = converted,
        conversionNote = if (converted) "US customary equiv. of $origFormatted" else null,
        wasConverted = converted,
      )
    } else {
      val (valOut, unitOut) = when {
        ml < 14.5 -> (ml / 4.92892) to "tsp"
        ml < 59.0 -> (ml / 14.7868) to "tbsp"
        ml >= 450.0 -> (ml / 568.261) to "pt"
        else -> (ml / 28.4131) to "fl oz"
      }
      val converted = normUnit != unitOut
      ConvertedMeasurement(
        originalQuantity = quantity,
        originalUnit = unit,
        convertedQuantity = roundSmart(valOut),
        convertedUnit = unitOut,
        formattedConverted = formatQuantityWithUnit(valOut, unitOut),
        formattedOriginal = origFormatted,
        isApproximate = converted,
        conversionNote = if (converted) "Imperial equiv. of $origFormatted" else null,
        wasConverted = converted,
      )
    }
  }

  private fun isLiquidIngredient(name: String): Boolean {
    val l = name.lowercase()
    return listOf("milk", "oil", "water", "broth", "stock", "vinegar", "juice", "cream", "sauce").any { l.contains(it) }
  }

  fun convertTemperature(value: Double, from: TemperatureUnit, to: TemperatureUnit): Double {
    if (from == to) return value
    return when {
      from == TemperatureUnit.CELSIUS && to == TemperatureUnit.FAHRENHEIT -> (value * 9.0 / 5.0) + 32.0
      else -> (value - 32.0) * 5.0 / 9.0
    }
  }

  fun localizeTemperaturesInText(text: String, targetUnit: TemperatureUnit): String {
    val regex = Regex("""(\d{2,3}(?:\.\d+)?)\s*°?\s*([CF])\b""")
    return regex.replace(text) { match ->
      val num = match.groupValues[1].toDoubleOrNull() ?: return@replace match.value
      val srcUnit = if (match.groupValues[2].equals("C", ignoreCase = true)) TemperatureUnit.CELSIUS else TemperatureUnit.FAHRENHEIT
      if (srcUnit == targetUnit) {
        "${num.roundToInt()}${targetUnit.symbol}"
      } else {
        val converted = convertTemperature(num, srcUnit, targetUnit).roundToInt()
        "$converted${targetUnit.symbol} (${match.value})"
      }
    }
  }

  fun formatCurrency(amount: Double, prefs: LocalizationPreferences): String =
    String.format(Locale.US, "%s%.2f", prefs.currencySymbol, amount)

  fun formatTime(hourOfDay: Int, minute: Int, format: TimeFormatPreference): String {
    val safeH = hourOfDay.coerceIn(0, 23)
    val safeM = minute.coerceIn(0, 59)
    return if (format == TimeFormatPreference.H24) {
      String.format(Locale.US, "%02d:%02d", safeH, safeM)
    } else {
      val period = if (safeH < 12) "AM" else "PM"
      val h12 = when {
        safeH == 0 -> 12
        safeH > 12 -> safeH - 12
        else -> safeH
      }
      String.format(Locale.US, "%d:%02d %s", h12, safeM, period)
    }
  }

  fun formatDateKey(dateKey: String, format: DateFormatPreference): String {
    val parts = dateKey.split("-")
    if (parts.size != 3) return dateKey
    val (y, m, d) = parts
    return when (format) {
      DateFormatPreference.YMD -> "$y-$m-$d"
      DateFormatPreference.DMY -> "$d/$m/$y"
      DateFormatPreference.MDY -> "$m/$d/$y"
    }
  }

  fun formatQuantityWithUnit(quantity: Double?, unit: String): String {
    if (quantity == null) return unit
    val numText = formatReadableNumber(quantity)
    return if (unit.isBlank()) numText else "$numText $unit"
  }

  private fun formatReadableNumber(value: Double): String {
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
      1.0 to "WHOLE_UP",
    )
    val nearest = fractions.minByOrNull { abs(frac - it.first) }
    if (nearest != null && abs(frac - nearest.first) <= 0.06 && whole < 10) {
      return when (nearest.second) {
        "" -> whole.toString()
        "WHOLE_UP" -> (whole + 1).toString()
        else -> if (whole == 0) nearest.second else "$whole${nearest.second}"
      }
    }
    val rounded = roundSmart(value)
    return if (rounded % 1.0 == 0.0) rounded.toInt().toString() else rounded.toString()
  }

  private fun roundSmart(v: Double): Double =
    if (v >= 20.0) v.roundToInt().toDouble() else (v * 10.0).roundToInt() / 10.0
}
