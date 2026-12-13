package com.example.core.intelligence

import com.example.core.model.DateFormatPreference
import com.example.core.model.MeasurementSystem
import com.example.core.model.TemperatureUnit
import com.example.core.model.TimeFormatPreference
import java.util.Calendar

enum class Hemisphere { NORTHERN, SOUTHERN }

data class RegionProfile(
  val countryCode: String,
  val displayName: String,
  val currencyCode: String,
  val currencySymbol: String,
  val defaultMeasurementSystem: MeasurementSystem,
  val defaultTemperatureUnit: TemperatureUnit,
  val defaultTimeFormat: TimeFormatPreference,
  val defaultDateFormat: DateFormatPreference,
  val regionalCuisines: List<String>,
  val hemisphere: Hemisphere = Hemisphere.NORTHERN,
  val terminologyMap: Map<String, String> = emptyMap(),
)

object RegionalCookingIntelligence {

  val supportedRegions: List<RegionProfile> = listOf(
    RegionProfile(
      countryCode = "US",
      displayName = "United States",
      currencyCode = "USD",
      currencySymbol = "$",
      defaultMeasurementSystem = MeasurementSystem.US_CUSTOMARY,
      defaultTemperatureUnit = TemperatureUnit.FAHRENHEIT,
      defaultTimeFormat = TimeFormatPreference.H12,
      defaultDateFormat = DateFormatPreference.MDY,
      regionalCuisines = listOf("American", "Mexican", "Italian", "Mediterranean"),
      hemisphere = Hemisphere.NORTHERN,
      terminologyMap = mapOf("coriander" to "cilantro", "aubergine" to "eggplant", "courgette" to "zucchini", "rocket" to "arugula"),
    ),
    RegionProfile(
      countryCode = "GB",
      displayName = "United Kingdom",
      currencyCode = "GBP",
      currencySymbol = "£",
      defaultMeasurementSystem = MeasurementSystem.METRIC,
      defaultTemperatureUnit = TemperatureUnit.CELSIUS,
      defaultTimeFormat = TimeFormatPreference.H24,
      defaultDateFormat = DateFormatPreference.DMY,
      regionalCuisines = listOf("British", "Mediterranean", "Indian", "Italian"),
      hemisphere = Hemisphere.NORTHERN,
      terminologyMap = mapOf("cilantro" to "coriander", "eggplant" to "aubergine", "zucchini" to "courgette", "arugula" to "rocket", "scallion" to "spring onion"),
    ),
    RegionProfile(
      countryCode = "CA",
      displayName = "Canada",
      currencyCode = "CAD",
      currencySymbol = "C$",
      defaultMeasurementSystem = MeasurementSystem.METRIC,
      defaultTemperatureUnit = TemperatureUnit.CELSIUS,
      defaultTimeFormat = TimeFormatPreference.H12,
      defaultDateFormat = DateFormatPreference.YMD,
      regionalCuisines = listOf("American", "French", "Asian", "Mediterranean"),
      hemisphere = Hemisphere.NORTHERN,
    ),
    RegionProfile(
      countryCode = "FR",
      displayName = "France",
      currencyCode = "EUR",
      currencySymbol = "€",
      defaultMeasurementSystem = MeasurementSystem.METRIC,
      defaultTemperatureUnit = TemperatureUnit.CELSIUS,
      defaultTimeFormat = TimeFormatPreference.H24,
      defaultDateFormat = DateFormatPreference.DMY,
      regionalCuisines = listOf("French", "Mediterranean", "Italian"),
      hemisphere = Hemisphere.NORTHERN,
      terminologyMap = mapOf("zucchini" to "courgette", "eggplant" to "aubergine"),
    ),
    RegionProfile(
      countryCode = "IT",
      displayName = "Italy",
      currencyCode = "EUR",
      currencySymbol = "€",
      defaultMeasurementSystem = MeasurementSystem.METRIC,
      defaultTemperatureUnit = TemperatureUnit.CELSIUS,
      defaultTimeFormat = TimeFormatPreference.H24,
      defaultDateFormat = DateFormatPreference.DMY,
      regionalCuisines = listOf("Italian", "Mediterranean"),
      hemisphere = Hemisphere.NORTHERN,
    ),
    RegionProfile(
      countryCode = "ES",
      displayName = "Spain",
      currencyCode = "EUR",
      currencySymbol = "€",
      defaultMeasurementSystem = MeasurementSystem.METRIC,
      defaultTemperatureUnit = TemperatureUnit.CELSIUS,
      defaultTimeFormat = TimeFormatPreference.H24,
      defaultDateFormat = DateFormatPreference.DMY,
      regionalCuisines = listOf("Mediterranean", "Spanish", "Italian"),
      hemisphere = Hemisphere.NORTHERN,
    ),
    RegionProfile(
      countryCode = "DE",
      displayName = "Germany",
      currencyCode = "EUR",
      currencySymbol = "€",
      defaultMeasurementSystem = MeasurementSystem.METRIC,
      defaultTemperatureUnit = TemperatureUnit.CELSIUS,
      defaultTimeFormat = TimeFormatPreference.H24,
      defaultDateFormat = DateFormatPreference.DMY,
      regionalCuisines = listOf("European", "Italian", "Mediterranean"),
      hemisphere = Hemisphere.NORTHERN,
    ),
    RegionProfile(
      countryCode = "PK",
      displayName = "Pakistan",
      currencyCode = "PKR",
      currencySymbol = "₨",
      defaultMeasurementSystem = MeasurementSystem.METRIC,
      defaultTemperatureUnit = TemperatureUnit.CELSIUS,
      defaultTimeFormat = TimeFormatPreference.H12,
      defaultDateFormat = DateFormatPreference.DMY,
      regionalCuisines = listOf("South Asian", "Middle Eastern", "Mediterranean"),
      hemisphere = Hemisphere.NORTHERN,
      terminologyMap = mapOf("cilantro" to "coriander"),
    ),
    RegionProfile(
      countryCode = "IN",
      displayName = "India",
      currencyCode = "INR",
      currencySymbol = "₹",
      defaultMeasurementSystem = MeasurementSystem.METRIC,
      defaultTemperatureUnit = TemperatureUnit.CELSIUS,
      defaultTimeFormat = TimeFormatPreference.H12,
      defaultDateFormat = DateFormatPreference.DMY,
      regionalCuisines = listOf("Indian", "South Asian", "Asian"),
      hemisphere = Hemisphere.NORTHERN,
      terminologyMap = mapOf("cilantro" to "coriander", "eggplant" to "brinjal"),
    ),
    RegionProfile(
      countryCode = "AE",
      displayName = "United Arab Emirates",
      currencyCode = "AED",
      currencySymbol = "د.إ",
      defaultMeasurementSystem = MeasurementSystem.METRIC,
      defaultTemperatureUnit = TemperatureUnit.CELSIUS,
      defaultTimeFormat = TimeFormatPreference.H12,
      defaultDateFormat = DateFormatPreference.DMY,
      regionalCuisines = listOf("Middle Eastern", "Mediterranean", "South Asian"),
      hemisphere = Hemisphere.NORTHERN,
    ),
    RegionProfile(
      countryCode = "JP",
      displayName = "Japan",
      currencyCode = "JPY",
      currencySymbol = "¥",
      defaultMeasurementSystem = MeasurementSystem.METRIC,
      defaultTemperatureUnit = TemperatureUnit.CELSIUS,
      defaultTimeFormat = TimeFormatPreference.H24,
      defaultDateFormat = DateFormatPreference.YMD,
      regionalCuisines = listOf("Japanese", "Asian"),
      hemisphere = Hemisphere.NORTHERN,
    ),
    RegionProfile(
      countryCode = "AU",
      displayName = "Australia",
      currencyCode = "AUD",
      currencySymbol = "A$",
      defaultMeasurementSystem = MeasurementSystem.METRIC,
      defaultTemperatureUnit = TemperatureUnit.CELSIUS,
      defaultTimeFormat = TimeFormatPreference.H12,
      defaultDateFormat = DateFormatPreference.DMY,
      regionalCuisines = listOf("Mediterranean", "Asian", "Italian"),
      hemisphere = Hemisphere.SOUTHERN,
      terminologyMap = mapOf("cilantro" to "coriander", "zucchini" to "zucchini", "arugula" to "rocket"),
    ),
  )

  fun regionForCode(countryCode: String): RegionProfile =
    supportedRegions.firstOrNull { it.countryCode.equals(countryCode, ignoreCase = true) }
      ?: supportedRegions.first()

  fun localizeRegionalIngredientTerm(ingredientName: String, countryCode: String): String {
    val profile = regionForCode(countryCode)
    val lower = ingredientName.lowercase()
    profile.terminologyMap.forEach { (sourceTerm, regionalTerm) ->
      if (lower.contains(sourceTerm) && !lower.contains(regionalTerm)) {
        return "$ingredientName ($regionalTerm)"
      }
    }
    return ingredientName
  }

  fun seasonalIngredientsForMonth(countryCode: String, monthZeroBased: Int = Calendar.getInstance().get(Calendar.MONTH)): List<String> {
    val profile = regionForCode(countryCode)
    val effectiveMonth = if (profile.hemisphere == Hemisphere.SOUTHERN) (monthZeroBased + 6) % 12 else monthZeroBased
    return when (effectiveMonth) {
      in 2..4 -> listOf("spinach", "asparagus", "peas", "lemon", "strawberry", "herbs")
      in 5..7 -> listOf("tomato", "basil", "zucchini", "bell pepper", "cucumber", "peach", "berry")
      in 8..10 -> listOf("squash", "pumpkin", "apple", "sweet potato", "mushroom", "broccoli")
      else -> listOf("citrus", "kale", "carrot", "potato", "garlic", "onion", "lentil")
    }
  }

  fun currentSeasonLabel(countryCode: String, monthZeroBased: Int = Calendar.getInstance().get(Calendar.MONTH)): String {
    val profile = regionForCode(countryCode)
    val effectiveMonth = if (profile.hemisphere == Hemisphere.SOUTHERN) (monthZeroBased + 6) % 12 else monthZeroBased
    return when (effectiveMonth) {
      in 2..4 -> "Spring"
      in 5..7 -> "Summer"
      in 8..10 -> "Autumn"
      else -> "Winter"
    }
  }
}
