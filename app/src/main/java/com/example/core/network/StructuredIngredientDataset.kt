package com.example.core.network

import com.example.core.model.IngredientCategory

data class StructuredIngredientEntry(
  val displayName: String,
  val normalizedKey: String,
  val category: IngredientCategory,
  val aliases: List<String> = emptyList(),
)

/**
 * Local offline structured ingredient dataset for fast manual search,
 * category assignment, and duplicate prevention without requiring connectivity.
 */
object StructuredIngredientDataset {
  val entries: List<StructuredIngredientEntry> = listOf(
    StructuredIngredientEntry("Tomato", "tomato", IngredientCategory.PRODUCE, listOf("heirloom tomato", "roma", "cherry tomato")),
    StructuredIngredientEntry("Avocado", "avocado", IngredientCategory.PRODUCE, listOf("hass avocado")),
    StructuredIngredientEntry("Lemon", "lemon", IngredientCategory.PRODUCE, listOf("citrus", "lemon juice")),
    StructuredIngredientEntry("Garlic", "garlic", IngredientCategory.PRODUCE, listOf("garlic clove")),
    StructuredIngredientEntry("Fresh Basil", "basil", IngredientCategory.PRODUCE, listOf("sweet basil")),
    StructuredIngredientEntry("Asparagus", "asparagus", IngredientCategory.PRODUCE),
    StructuredIngredientEntry("Cucumber", "cucumber", IngredientCategory.PRODUCE),
    StructuredIngredientEntry("Fresh Parsley", "parsley", IngredientCategory.PRODUCE, listOf("flat-leaf parsley")),
    StructuredIngredientEntry("Fresh Mint", "mint", IngredientCategory.PRODUCE),
    StructuredIngredientEntry("Spinach", "spinach", IngredientCategory.PRODUCE, listOf("baby spinach")),
    StructuredIngredientEntry("Bell Pepper", "bell pepper", IngredientCategory.PRODUCE, listOf("capsicum")),
    StructuredIngredientEntry("Red Onion", "onion", IngredientCategory.PRODUCE, listOf("yellow onion", "shallot")),
    StructuredIngredientEntry("Mixed Berries", "mixed berries", IngredientCategory.PRODUCE, listOf("blueberries", "raspberries", "strawberries")),
    StructuredIngredientEntry("Potato", "potato", IngredientCategory.PRODUCE, listOf("potatoes", "aloo")),
    StructuredIngredientEntry("Green Onion", "green onion", IngredientCategory.PRODUCE, listOf("scallion", "spring onion")),
    StructuredIngredientEntry("Carrot", "carrot", IngredientCategory.PRODUCE, listOf("carrots", "gajar")),
    StructuredIngredientEntry("Broccoli", "broccoli", IngredientCategory.PRODUCE),
    StructuredIngredientEntry("Ginger", "ginger", IngredientCategory.PRODUCE, listOf("adrak")),
    StructuredIngredientEntry("Cilantro", "cilantro", IngredientCategory.PRODUCE, listOf("coriander leaves", "dhania")),
    StructuredIngredientEntry("Salmon Fillet", "salmon", IngredientCategory.MEAT_SEAFOOD, listOf("atlantic salmon")),
    StructuredIngredientEntry("Chicken Breast", "chicken", IngredientCategory.MEAT_SEAFOOD, listOf("murghi")),
    StructuredIngredientEntry("Eggs", "egg", IngredientCategory.MEAT_SEAFOOD, listOf("anda")),
    StructuredIngredientEntry("Shrimp", "shrimp", IngredientCategory.MEAT_SEAFOOD, listOf("prawns")),
    StructuredIngredientEntry("Tofu", "tofu", IngredientCategory.MEAT_SEAFOOD, listOf("firm tofu")),
    StructuredIngredientEntry("Butter", "butter", IngredientCategory.DAIRY, listOf("unsalted butter")),
    StructuredIngredientEntry("Parmesan", "parmesan", IngredientCategory.DAIRY, listOf("parmigiano")),
    StructuredIngredientEntry("Feta Cheese", "feta", IngredientCategory.DAIRY),
    StructuredIngredientEntry("Greek Yogurt", "yogurt", IngredientCategory.DAIRY),
    StructuredIngredientEntry("Milk", "milk", IngredientCategory.DAIRY),
    StructuredIngredientEntry("Olive Oil", "olive oil", IngredientCategory.PANTRY, listOf("evoo")),
    StructuredIngredientEntry("Chickpeas", "chickpeas", IngredientCategory.PANTRY, listOf("garbanzo beans")),
    StructuredIngredientEntry("Quinoa", "quinoa", IngredientCategory.PANTRY),
    StructuredIngredientEntry("Tahini", "tahini", IngredientCategory.PANTRY, listOf("sesame paste")),
    StructuredIngredientEntry("Pasta", "pasta", IngredientCategory.PANTRY, listOf("spaghetti", "penne")),
    StructuredIngredientEntry("Jasmine Rice", "rice", IngredientCategory.PANTRY, listOf("basmati rice")),
    StructuredIngredientEntry("Sugar", "sugar", IngredientCategory.PANTRY),
    StructuredIngredientEntry("Honey", "honey", IngredientCategory.PANTRY),
    StructuredIngredientEntry("Soy Sauce", "soy sauce", IngredientCategory.PANTRY, listOf("tamari")),
    StructuredIngredientEntry("Sourdough Bread", "sourdough", IngredientCategory.BAKERY, listOf("bread")),
    StructuredIngredientEntry("Pie Crust", "pie crust", IngredientCategory.BAKERY, listOf("pastry dough")),
    StructuredIngredientEntry("Sparkling Water", "sparkling water", IngredientCategory.BEVERAGES),
  )

  private val culinaryPairings: Map<String, List<String>> = mapOf(
    "tomato" to listOf("onion", "garlic", "basil", "olive oil", "cilantro", "bell pepper", "spinach", "pasta"),
    "egg" to listOf("onion", "tomato", "spinach", "butter", "feta", "sourdough", "milk", "bell pepper"),
    "onion" to listOf("garlic", "tomato", "ginger", "potato", "cilantro", "olive oil", "chicken", "egg"),
    "garlic" to listOf("onion", "olive oil", "tomato", "ginger", "butter", "lemon", "basil", "spinach"),
    "chicken" to listOf("garlic", "ginger", "onion", "tomato", "lemon", "olive oil", "rice", "yogurt"),
    "potato" to listOf("onion", "garlic", "tomato", "ginger", "cilantro", "butter", "egg", "spinach"),
    "spinach" to listOf("egg", "garlic", "feta", "onion", "tomato", "olive oil", "chickpeas", "lemon"),
    "salmon" to listOf("lemon", "garlic", "asparagus", "butter", "parsley", "olive oil", "rice"),
    "pasta" to listOf("tomato", "garlic", "basil", "olive oil", "parmesan", "spinach", "onion"),
    "rice" to listOf("chicken", "garlic", "ginger", "onion", "soy sauce", "egg", "carrot", "broccoli"),
    "avocado" to listOf("tomato", "lemon", "egg", "sourdough", "onion", "cilantro", "cucumber"),
    "chickpeas" to listOf("spinach", "tomato", "garlic", "lemon", "tahini", "quinoa", "onion", "olive oil"),
    "tofu" to listOf("soy sauce", "garlic", "ginger", "broccoli", "rice", "green onion", "carrot"),
    "mixed berries" to listOf("yogurt", "honey", "milk", "butter", "pie crust", "sugar"),
    "sourdough" to listOf("egg", "butter", "avocado", "tomato", "feta", "garlic"),
    "bread" to listOf("egg", "butter", "avocado", "tomato", "feta", "garlic"),
    "milk" to listOf("honey", "mixed berries", "egg", "butter", "sugar"),
    "yogurt" to listOf("cucumber", "mint", "garlic", "lemon", "honey", "mixed berries"),
    "cucumber" to listOf("tomato", "feta", "lemon", "olive oil", "onion", "yogurt", "mint"),
    "bell pepper" to listOf("onion", "garlic", "tomato", "chicken", "rice", "olive oil", "egg"),
    "carrot" to listOf("onion", "garlic", "ginger", "potato", "chicken", "rice", "broccoli"),
    "broccoli" to listOf("garlic", "olive oil", "chicken", "soy sauce", "parmesan", "rice"),
    "lemon" to listOf("garlic", "olive oil", "salmon", "chicken", "parsley", "honey"),
    "ginger" to listOf("garlic", "onion", "chicken", "soy sauce", "rice", "carrot"),
  )

  fun search(query: String): List<StructuredIngredientEntry> {
    val clean = query.trim().lowercase()
    if (clean.isEmpty()) return entries.take(18)
    return entries.filter { entry ->
      entry.displayName.lowercase().contains(clean) ||
        entry.normalizedKey.contains(clean) ||
        entry.category.displayName.lowercase().contains(clean) ||
        entry.aliases.any { it.contains(clean) }
    }
  }

  fun suggestRelatedIngredients(
    detectedKeys: Collection<String>,
    excludeKeys: Set<String> = emptySet(),
    limit: Int = 8,
  ): List<StructuredIngredientEntry> {
    val normalizedExcluded = (detectedKeys + excludeKeys).map { it.trim().lowercase() }.toSet()
    val entryByKey = entries.associateBy { it.normalizedKey }
    val scoreMap = LinkedHashMap<String, Int>()

    detectedKeys.forEach { rawKey ->
      val key = rawKey.trim().lowercase()
      val matchedPairings = culinaryPairings[key]
        ?: culinaryPairings.entries.firstOrNull { (k, _) -> key.contains(k) || k.contains(key) }?.value
        ?: emptyList()
      matchedPairings.forEachIndexed { idx, targetKey ->
        if (targetKey !in normalizedExcluded && targetKey in entryByKey) {
          scoreMap[targetKey] = (scoreMap[targetKey] ?: 0) + (10 - idx.coerceAtMost(7))
        }
      }
    }

    val ranked = scoreMap.entries
      .sortedByDescending { it.value }
      .mapNotNull { entryByKey[it.key] }

    val fallbackEssentials = listOf(
      "garlic", "onion", "tomato", "olive oil", "egg", "lemon", "butter", "spinach", "rice", "cilantro",
    ).mapNotNull { entryByKey[it] }
      .filter { it.normalizedKey !in normalizedExcluded }

    return (ranked + fallbackEssentials)
      .distinctBy { it.normalizedKey }
      .take(limit)
  }
}
