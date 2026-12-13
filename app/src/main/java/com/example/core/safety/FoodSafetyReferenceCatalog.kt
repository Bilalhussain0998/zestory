package com.example.core.safety

import com.example.core.model.FoodSafetyReferenceEntry
import com.example.core.model.InventoryCategory
import com.example.core.model.StorageZoneType

/**
 * Bundled educational food safety & storage reference catalog.
 * Sources are explicitly attributed and labeled as static bundled excerpts (never falsely claiming live regulatory sync).
 */
object FoodSafetyReferenceCatalog {

  val lastCatalogReviewedLabel: String = "2026-01 (Static Bundled Excerpts)"

  val entries: List<FoodSafetyReferenceEntry> = listOf(
    FoodSafetyReferenceEntry(
      id = "ref_raw_meat_poultry_seafood",
      title = "Raw Meat, Poultry & Seafood Cold-Chain",
      categories = listOf(InventoryCategory.MEAT, InventoryCategory.SEAFOOD),
      recommendedZone = StorageZoneType.FRIDGE_RAW_BOTTOM,
      unopenedGuidance = "Keep refrigerated promptly (<= 4 C / 40 F) on the lowest shelf or in a leak-proof tray below ready-to-eat foods, or freeze for longer storage.",
      openedGuidance = "Once opened or thawed in the refrigerator, re-wrap tightly or seal in a clean container and use promptly within printed Use-By guidance.",
      containerRecommendation = "Original sealed vacuum tray on a drip plate, or clean airtight glass/BPA-free container.",
      crossContaminationNote = "Store strictly below fresh produce, herbs, dairy, and ready-to-eat leftovers so raw juices never drip onto ready foods.",
      sourceAttribution = "USDA FSIS / FoodSafety.gov Consumer Cold Storage Reference",
      lastReviewedDate = "2026-01",
    ),
    FoodSafetyReferenceEntry(
      id = "ref_dairy_eggs",
      title = "Dairy & Shell Eggs Temperature Control",
      categories = listOf(InventoryCategory.DAIRY, InventoryCategory.EGGS),
      recommendedZone = StorageZoneType.REFRIGERATOR,
      unopenedGuidance = "Store on interior middle/upper refrigerator shelves rather than the warmer refrigerator door.",
      openedGuidance = "Reseal caps/lids tightly immediately after pouring and wipe rims clean; track opening date separately from printed date.",
      containerRecommendation = "Original closed carton or airtight cheese wrap/container to limit moisture loss and odor absorption.",
      crossContaminationNote = "Keep away from strong-smelling cut onions or raw meats; wash hands after handling raw shell eggs.",
      sourceAttribution = "US FDA Safe Food Handling Consumer Reference",
      lastReviewedDate = "2026-01",
    ),
    FoodSafetyReferenceEntry(
      id = "ref_leafy_produce_herbs",
      title = "Leafy Greens, Vegetables & Fresh Herbs",
      categories = listOf(InventoryCategory.VEGETABLES, InventoryCategory.HERBS),
      recommendedZone = StorageZoneType.FRIDGE_CRISPER,
      unopenedGuidance = "Keep crisp produce in a high-humidity crisper drawer; avoid washing berries or tender leaves until just before prep unless dried thoroughly.",
      openedGuidance = "Wrap cut stems or washed greens loosely in dry paper towel inside a vented or airtight container to slow wilting.",
      containerRecommendation = "Crisper bin or container lined with clean dry towel; woody herbs can be kept loosely covered.",
      crossContaminationNote = "Wash whole produce under running water before slicing and use separate cutting boards from raw meat/seafood.",
      sourceAttribution = "USDA FoodKeeper & FDA Produce Handling Guidance",
      lastReviewedDate = "2026-01",
    ),
    FoodSafetyReferenceEntry(
      id = "ref_fruits_counter_fridge",
      title = "Whole & Cut Fruits",
      categories = listOf(InventoryCategory.FRUITS),
      recommendedZone = StorageZoneType.ROOM_TEMPERATURE,
      unopenedGuidance = "Unripe stone fruit, tomatoes, bananas, and avocados can ripen at cool room temperature; refrigerate ripe berries and cut fruit promptly.",
      openedGuidance = "Once sliced or peeled, refrigerate covered in an airtight container and inspect texture before serving.",
      containerRecommendation = "Airtight container for cut fruit; open breathable bowl at room temperature away from direct sun for whole ripening fruit.",
      crossContaminationNote = "Store ethylene-producing fruits (apples, bananas) separately from leafy greens to avoid premature yellowing.",
      sourceAttribution = "FDA Produce Safety & FoodKeeper Guidance",
      lastReviewedDate = "2026-01",
    ),
    FoodSafetyReferenceEntry(
      id = "ref_leftovers_cooked",
      title = "Cooked Leftovers & Meal Prep Portions",
      categories = listOf(InventoryCategory.LEFTOVERS),
      recommendedZone = StorageZoneType.REFRIGERATOR,
      unopenedGuidance = "Divide hot batches into shallow clean containers to cool quickly, cover cleanly, and refrigerate or freeze promptly.",
      openedGuidance = "When reheating a portion, reheat only what you plan to serve and return remaining sealed portions straight to cold storage.",
      containerRecommendation = "Shallow airtight glass or food-grade containers labeled with preparation date.",
      crossContaminationNote = "Never place hot food directly next to raw meats or let perishables sit warm at room temperature.",
      sourceAttribution = "USDA Leftovers & Food Safety / EFSA Cold Chain Consumer Notes",
      lastReviewedDate = "2026-01",
    ),
    FoodSafetyReferenceEntry(
      id = "ref_pantry_grains_spices",
      title = "Dry Grains, Canned Pantry, Bakery & Spices",
      categories = listOf(InventoryCategory.PANTRY, InventoryCategory.GRAINS, InventoryCategory.SPICES, InventoryCategory.BAKERY, InventoryCategory.PACKAGED_FOOD, InventoryCategory.BEVERAGES),
      recommendedZone = StorageZoneType.PANTRY_COOL_DARK,
      unopenedGuidance = "Store dry goods, oils, and canned items in a cool, dark cupboard away from stove heat, steam, and moisture.",
      openedGuidance = "Transfer opened bags of flour, grains, nuts, or crackers into airtight jars; check printed 'refrigerate after opening' lines on jars/milks.",
      containerRecommendation = "Tightly sealed glass jars or pest-proof pantry canisters; freeze extra bread loaves sliced for easier portioning.",
      crossContaminationNote = "Keep allergen-containing nuts/flours clearly labeled and sealed apart from allergen-free pantry staples.",
      sourceAttribution = "USDA FoodKeeper Consumer Storage Guide",
      lastReviewedDate = "2026-01",
    ),
    FoodSafetyReferenceEntry(
      id = "ref_frozen_foods",
      title = "Frozen Ingredients & Batch Freezer Storage",
      categories = listOf(InventoryCategory.FROZEN_FOOD),
      recommendedZone = StorageZoneType.FREEZER,
      unopenedGuidance = "Keep freezer at or below -18 C / 0 F; freezing pauses spoilage growth while maintaining quality best in air-excluded packaging.",
      openedGuidance = "Press air out of freezer bags or reseal tightly with date labels; thaw safely inside the refrigerator rather than on the counter.",
      containerRecommendation = "Heavy-duty freezer bags or freezer-safe airtight tubs leaving small headroom for liquids.",
      crossContaminationNote = "Separate raw frozen proteins from frozen berries/breads and thaw raw meats in a drip bowl on the bottom fridge shelf.",
      sourceAttribution = "USDA FSIS Freezing & Food Safety Consumer Guide",
      lastReviewedDate = "2026-01",
    ),
  )

  fun referenceForCategory(category: InventoryCategory): FoodSafetyReferenceEntry =
    entries.firstOrNull { category in it.categories } ?: entries.first { it.id == "ref_pantry_grains_spices" }

  fun isRoomTempSensitivePerishable(category: InventoryCategory): Boolean =
    category in setOf(
      InventoryCategory.MEAT,
      InventoryCategory.SEAFOOD,
      InventoryCategory.DAIRY,
      InventoryCategory.EGGS,
      InventoryCategory.LEFTOVERS,
    )

  fun isFreezableForWastePrevention(category: InventoryCategory, itemName: String): Boolean {
    val lower = itemName.lowercase()
    return category in setOf(
      InventoryCategory.MEAT,
      InventoryCategory.SEAFOOD,
      InventoryCategory.BAKERY,
      InventoryCategory.BERRIES_HINT,
      InventoryCategory.LEFTOVERS,
      InventoryCategory.FRUITS,
      InventoryCategory.VEGETABLES,
      InventoryCategory.HERBS,
    ) || listOf("bread", "berry", "berries", "spinach", "chicken", "salmon", "shrimp", "soup", "broth", "stock").any { it in lower }
  }

  private val InventoryCategory.Companion.BERRIES_HINT: InventoryCategory
    get() = InventoryCategory.FRUITS

  fun regionGuidanceNote(regionCode: String): String = when (regionCode.uppercase()) {
    "GB", "UK" -> "Region note (UK): Food Standards Agency distinguishes safety 'Use by' dates from quality 'Best before' dates."
    "DE", "FR", "ES", "IT", "EU" -> "Region note (EU): EFSA guidance separates safety 'Use by' dates from sensory 'Best before' quality dates."
    "AU", "NZ" -> "Region note (AU/NZ): FSANZ separates safety 'Use by' markings from quality 'Best before' dates."
    else -> "Region note (${regionCode.uppercase()}): Consumer agencies distinguish safety-critical Use-By dates from quality Best-Before dates; check local manufacturer guidance."
  }

  data class VerifiedTempGuidance(
    val foodGroup: String,
    val celsius: Int,
    val fahrenheit: Int,
    val sourceAttribution: String,
    val notes: String,
  )

  fun verifiedCookingTemperatureFor(ingredientOrStepText: String): VerifiedTempGuidance? {
    val lower = ingredientOrStepText.lowercase()
    return when {
      listOf("chicken", "turkey", "poultry", "duck").any { it in lower } -> VerifiedTempGuidance(
        foodGroup = "Poultry (Chicken / Turkey)",
        celsius = 74,
        fahrenheit = 165,
        sourceAttribution = "USDA FSIS Safe Minimum Internal Temperature Chart",
        notes = "Measure in the thickest part with a calibrated food thermometer, away from bone.",
      )
      listOf("ground beef", "ground pork", "ground lamb", "burger", "meatball").any { it in lower } -> VerifiedTempGuidance(
        foodGroup = "Ground Meats (Beef / Pork / Lamb)",
        celsius = 71,
        fahrenheit = 160,
        sourceAttribution = "USDA FSIS Safe Minimum Internal Temperature Chart",
        notes = "Ground meats require 71°C / 160°F uniformly through the center.",
      )
      listOf("salmon", "cod", "tuna", "fish", "shrimp", "seafood", "prawns").any { it in lower } -> VerifiedTempGuidance(
        foodGroup = "Fish & Shellfish",
        celsius = 63,
        fahrenheit = 145,
        sourceAttribution = "FDA & USDA Safe Minimum Internal Temperature Chart",
        notes = "Cook to 63°C / 145°F or until flesh is opaque and flakes easily with a fork.",
      )
      listOf("pork chop", "pork tenderloin", "steak", "beef roast", "lamb chop").any { it in lower } -> VerifiedTempGuidance(
        foodGroup = "Whole Cuts (Beef / Pork / Lamb)",
        celsius = 63,
        fahrenheit = 145,
        sourceAttribution = "USDA FSIS Safe Minimum Internal Temperature Chart",
        notes = "Minimum 63°C / 145°F plus a 3-minute rest before slicing.",
      )
      listOf("reheat", "leftover").any { it in lower } -> VerifiedTempGuidance(
        foodGroup = "Reheating Cooked Leftovers",
        celsius = 74,
        fahrenheit = 165,
        sourceAttribution = "USDA FSIS Leftovers & Food Safety Guide",
        notes = "Reheat leftovers thoroughly until steaming hot (74°C / 165°F) throughout.",
      )
      else -> null
    }
  }
}
