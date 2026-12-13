package com.example.core.intelligence

import com.example.core.ai.validation.TranslatedRecipeResult
import com.example.core.model.Recipe
import com.example.core.model.RecipeIngredient
import com.example.core.model.RecipeStep

data class SupportedLanguage(
  val code: String,
  val nativeName: String,
  val englishName: String,
  val isRtl: Boolean = false,
  val defaultRegionCode: String = "US",
)

object GlobalLanguageEngine {

  val supportedLanguages: List<SupportedLanguage> = listOf(
    SupportedLanguage("en", "English", "English", isRtl = false, defaultRegionCode = "US"),
    SupportedLanguage("es", "Español", "Spanish", isRtl = false, defaultRegionCode = "ES"),
    SupportedLanguage("fr", "Français", "French", isRtl = false, defaultRegionCode = "FR"),
    SupportedLanguage("de", "Deutsch", "German", isRtl = false, defaultRegionCode = "DE"),
    SupportedLanguage("it", "Italiano", "Italian", isRtl = false, defaultRegionCode = "IT"),
    SupportedLanguage("ar", "العربية", "Arabic", isRtl = true, defaultRegionCode = "AE"),
    SupportedLanguage("ur", "اردو", "Urdu", isRtl = true, defaultRegionCode = "PK"),
    SupportedLanguage("hi", "हिन्दी", "Hindi", isRtl = false, defaultRegionCode = "IN"),
    SupportedLanguage("ja", "日本語", "Japanese", isRtl = false, defaultRegionCode = "JP"),
  )

  fun languageForCode(code: String): SupportedLanguage =
    supportedLanguages.firstOrNull { it.code.equals(code, ignoreCase = true) }
      ?: SupportedLanguage("en", "English", "English")

  private val uiStrings: Map<String, Map<String, String>> = mapOf(
    "en" to mapOf(
      "good_morning" to "Good morning",
      "good_afternoon" to "Good afternoon",
      "good_evening" to "Good evening",
      "discover_recipes" to "Discover Recipes",
      "recommended_for_you" to "Recommended For You",
      "quick_meals" to "Quick Meals",
      "healthy" to "Healthy",
      "ingredients" to "Ingredients",
      "instructions" to "Cooking Instructions",
      "start_cooking" to "Start Cooking",
      "scan_food" to "Scan Your Food",
      "add_manual" to "Add Ingredients Manually",
      "personalization_hub" to "Personalization & Preferences",
    ),
    "es" to mapOf(
      "good_morning" to "Buenos días",
      "good_afternoon" to "Buenas tardes",
      "good_evening" to "Buenas noches",
      "discover_recipes" to "Descubrir Recetas",
      "recommended_for_you" to "Recomendado Para Ti",
      "quick_meals" to "Comidas Rápidas",
      "healthy" to "Saludable",
      "ingredients" to "Ingredientes",
      "instructions" to "Instrucciones de Cocina",
      "start_cooking" to "Empezar a Cocinar",
      "scan_food" to "Escanear Ingredientes",
      "add_manual" to "Añadir Ingredientes",
      "personalization_hub" to "Personalización y Preferencias",
    ),
    "fr" to mapOf(
      "good_morning" to "Bonjour",
      "good_afternoon" to "Bon après-midi",
      "good_evening" to "Bonsoir",
      "discover_recipes" to "Découvrir des Recettes",
      "recommended_for_you" to "Recommandé Pour Vous",
      "quick_meals" to "Repas Rapides",
      "healthy" to "Équilibré",
      "ingredients" to "Ingrédients",
      "instructions" to "Instructions de Préparation",
      "start_cooking" to "Commencer à Cuisiner",
      "scan_food" to "Scanner vos Aliments",
      "add_manual" to "Ajouter Manuellement",
      "personalization_hub" to "Personnalisation et Préférences",
    ),
    "de" to mapOf(
      "good_morning" to "Guten Morgen",
      "good_afternoon" to "Guten Tag",
      "good_evening" to "Guten Abend",
      "discover_recipes" to "Rezepte Entdecken",
      "recommended_for_you" to "Für Dich Empfohlen",
      "quick_meals" to "Schnelle Gerichte",
      "healthy" to "Gesund",
      "ingredients" to "Zutaten",
      "instructions" to "Kochanleitung",
      "start_cooking" to "Jetzt Kochen",
      "scan_food" to "Zutaten Scannen",
      "add_manual" to "Zutaten Hinzufügen",
      "personalization_hub" to "Personalisierung & Einstellungen",
    ),
    "it" to mapOf(
      "good_morning" to "Buongiorno",
      "good_afternoon" to "Buon pomeriggio",
      "good_evening" to "Buonasera",
      "discover_recipes" to "Scopri Ricette",
      "recommended_for_you" to "Consigliati Per Te",
      "quick_meals" to "Piatti Veloci",
      "healthy" to "Salutare",
      "ingredients" to "Ingredienti",
      "instructions" to "Istruzioni di Cottura",
      "start_cooking" to "Inizia a Cucinare",
      "scan_food" to "Scansiona Alimenti",
      "add_manual" to "Aggiungi Ingredienti",
      "personalization_hub" to "Personalizzazione e Preferenze",
    ),
    "ar" to mapOf(
      "good_morning" to "صباح الخير",
      "good_afternoon" to "مساء الخير",
      "good_evening" to "مساء النور",
      "discover_recipes" to "اكتشف الوصفات",
      "recommended_for_you" to "مقترح لك",
      "quick_meals" to "وجبات سريعة",
      "healthy" to "صحي",
      "ingredients" to "المكونات",
      "instructions" to "خطوات التحضير",
      "start_cooking" to "ابدأ الطهي",
      "scan_food" to "امسح المكونات",
      "add_manual" to "أضف مكونات يدوياً",
      "personalization_hub" to "التخصيص والتفضيلات",
    ),
    "ur" to mapOf(
      "good_morning" to "صبح بخیر",
      "good_afternoon" to "دوپہر بخیر",
      "good_evening" to "شام بخیر",
      "discover_recipes" to "تراکیب دریافت کریں",
      "recommended_for_you" to "آپ کے لیے تجویز کردہ",
      "quick_meals" to "فوری پکوان",
      "healthy" to "صحت مند",
      "ingredients" to "اجزاء",
      "instructions" to "پکانے کی ہدایات",
      "start_cooking" to "پکانا شروع کریں",
      "scan_food" to "اجزاء اسکین کریں",
      "add_manual" to "دستی اجزاء شامل کریں",
      "personalization_hub" to "ذاتی ترجیحات",
    ),
    "hi" to mapOf(
      "good_morning" to "सुप्रभात",
      "good_afternoon" to "नमस्ते",
      "good_evening" to "शुभ संध्या",
      "discover_recipes" to "व्यंजन खोजें",
      "recommended_for_you" to "आपके लिए सुझाव",
      "quick_meals" to "झटपट व्यंजन",
      "healthy" to "स्वास्थ्यवर्धक",
      "ingredients" to "सामग्री",
      "instructions" to "बनाने की विधि",
      "start_cooking" to "पकाना शुरू करें",
      "scan_food" to "सामग्री स्कैन करें",
      "add_manual" to "सामग्री जोड़ें",
      "personalization_hub" to "वैयक्तिकरण और प्राथमिकताएँ",
    ),
    "ja" to mapOf(
      "good_morning" to "おはようございます",
      "good_afternoon" to "こんにちは",
      "good_evening" to "こんばんは",
      "discover_recipes" to "レシピを探す",
      "recommended_for_you" to "あなたへのおすすめ",
      "quick_meals" to "時短レシピ",
      "healthy" to "ヘルシー",
      "ingredients" to "材料",
      "instructions" to "作り方",
      "start_cooking" to "調理を始める",
      "scan_food" to "食材をスキャン",
      "add_manual" to "食材を手動で追加",
      "personalization_hub" to "パーソナライズ設定",
    ),
  )

  fun localizedUiString(key: String, languageCode: String): String {
    val norm = languageCode.lowercase().trim()
    return uiStrings[norm]?.get(key)
      ?: uiStrings["en"]?.get(key)
      ?: key
  }

  // Canonical English key -> localized equivalents (first entry is preferred display term)
  private val ingredientGlossary: Map<String, Map<String, List<String>>> = mapOf(
    "tomato" to mapOf(
      "es" to listOf("Tomate", "jitomate"),
      "fr" to listOf("Tomate"),
      "de" to listOf("Tomate"),
      "it" to listOf("Pomodoro"),
      "ar" to listOf("طماطم"),
      "ur" to listOf("ٹماٹر", "tamatar"),
      "hi" to listOf("टमाटर", "tamatar"),
      "ja" to listOf("トマト"),
    ),
    "garlic" to mapOf(
      "es" to listOf("Ajo"),
      "fr" to listOf("Ail"),
      "de" to listOf("Knoblauch"),
      "it" to listOf("Aglio"),
      "ar" to listOf("ثوم"),
      "ur" to listOf("لہسن", "lehsan"),
      "hi" to listOf("लहसुन", "lahsun"),
      "ja" to listOf("ニンニク"),
    ),
    "onion" to mapOf(
      "es" to listOf("Cebolla"),
      "fr" to listOf("Oignon"),
      "de" to listOf("Zwiebel"),
      "it" to listOf("Cipolla"),
      "ar" to listOf("بصل"),
      "ur" to listOf("پیاز", "pyaz"),
      "hi" to listOf("प्याज", "pyaz"),
      "ja" to listOf("玉ねぎ"),
    ),
    "olive oil" to mapOf(
      "es" to listOf("Aceite de oliva"),
      "fr" to listOf("Huile d'olive"),
      "de" to listOf("Olivenöl"),
      "it" to listOf("Olio d'oliva"),
      "ar" to listOf("زيت زيتون"),
      "ur" to listOf("زیتون کا تیل"),
      "hi" to listOf("जैतून का तेल"),
      "ja" to listOf("オリーブオイル"),
    ),
    "chicken" to mapOf(
      "es" to listOf("Pollo"),
      "fr" to listOf("Poulet"),
      "de" to listOf("Hähnchen"),
      "it" to listOf("Pollo"),
      "ar" to listOf("دجاج"),
      "ur" to listOf("چکن", "murghi"),
      "hi" to listOf("चिकन", "murgi"),
      "ja" to listOf("鶏肉"),
    ),
    "spinach" to mapOf(
      "es" to listOf("Espinacas"),
      "fr" to listOf("Épinards"),
      "de" to listOf("Spinat"),
      "it" to listOf("Spinaci"),
      "ar" to listOf("سبانخ"),
      "ur" to listOf("پالک", "palak"),
      "hi" to listOf("पालक", "palak"),
      "ja" to listOf("ほうれん草"),
    ),
    "milk" to mapOf(
      "es" to listOf("Leche"),
      "fr" to listOf("Lait"),
      "de" to listOf("Milch"),
      "it" to listOf("Latte"),
      "ar" to listOf("حليب"),
      "ur" to listOf("دودھ", "doodh"),
      "hi" to listOf("दूध", "doodh"),
      "ja" to listOf("牛乳"),
    ),
    "butter" to mapOf(
      "es" to listOf("Mantequilla"),
      "fr" to listOf("Beurre"),
      "de" to listOf("Butter"),
      "it" to listOf("Burro"),
      "ar" to listOf("زبدة"),
      "ur" to listOf("مکھن", "makkhan"),
      "hi" to listOf("मक्खन", "makkhan"),
      "ja" to listOf("バター"),
    ),
    "egg" to mapOf(
      "es" to listOf("Huevo"),
      "fr" to listOf("Œuf"),
      "de" to listOf("Ei"),
      "it" to listOf("Uovo"),
      "ar" to listOf("بيض"),
      "ur" to listOf("انڈا", "anda"),
      "hi" to listOf("अंडा", "anda"),
      "ja" to listOf("卵"),
    ),
    "pasta" to mapOf(
      "es" to listOf("Pasta"),
      "fr" to listOf("Pâtes"),
      "de" to listOf("Nudeln"),
      "it" to listOf("Pasta"),
      "ar" to listOf("معكرونة"),
      "ur" to listOf("پاستا"),
      "hi" to listOf("पास्ता"),
      "ja" to listOf("パスタ"),
    ),
    "lemon" to mapOf(
      "es" to listOf("Limón"),
      "fr" to listOf("Citron"),
      "de" to listOf("Zitrone"),
      "it" to listOf("Limone"),
      "ar" to listOf("ليمون"),
      "ur" to listOf("لیموں", "nimbu"),
      "hi" to listOf("नींबू", "nimbu"),
      "ja" to listOf("レモン"),
    ),
    "rice" to mapOf(
      "es" to listOf("Arroz"),
      "fr" to listOf("Riz"),
      "de" to listOf("Reis"),
      "it" to listOf("Riso"),
      "ar" to listOf("أرز"),
      "ur" to listOf("چاول", "chawal"),
      "hi" to listOf("चावल", "chawal"),
      "ja" to listOf("ご飯"),
    ),
  )

  fun expandSearchQueryTerms(query: String): List<String> {
    val clean = query.trim().lowercase()
    if (clean.isBlank()) return emptyList()
    val result = linkedSetOf(clean)
    val tokens = clean.split(Regex("\\s+")).filter { it.length >= 2 }
    result.addAll(tokens)
    ingredientGlossary.forEach { (englishKey, langMap) ->
      val allAliases = langMap.values.flatten().map { it.lowercase() } + englishKey
      if (tokens.any { tok -> allAliases.any { alias -> alias == tok || alias.contains(tok) } } ||
        allAliases.any { it == clean }
      ) {
        result.add(englishKey)
      }
    }
    return result.toList()
  }

  fun localizeIngredientName(
    originalName: String,
    targetLanguageCode: String,
    preserveOriginalTerm: Boolean = true,
  ): String {
    val normLang = targetLanguageCode.lowercase().trim()
    if (normLang == "en" || supportedLanguages.none { it.code == normLang }) return originalName
    val lower = originalName.lowercase()
    val matchedEntry = ingredientGlossary.entries.firstOrNull { (engKey, _) ->
      lower.contains(engKey)
    } ?: return originalName
    val translated = matchedEntry.value[normLang]?.firstOrNull() ?: return originalName
    if (translated.equals(originalName, ignoreCase = true)) return originalName
    return if (preserveOriginalTerm) "$translated ($originalName)" else translated
  }

  fun translateRecipeOffline(
    recipe: Recipe,
    targetLanguageCode: String,
    preserveOriginalTerm: Boolean = true,
  ): TranslatedRecipeResult {
    val normLang = targetLanguageCode.lowercase().trim()
    val isSupported = supportedLanguages.any { it.code == normLang }
    if (!isSupported || normLang == "en") {
      return TranslatedRecipeResult(
        sourceRecipeId = recipe.id,
        targetLanguageCode = if (isSupported) normLang else "en",
        translatedTitle = recipe.title,
        translatedSubtitle = recipe.subtitle,
        translatedIngredients = recipe.ingredients,
        translatedSteps = recipe.steps,
        substitutionGuidanceNotes = if (!isSupported) {
          listOf("Language '$targetLanguageCode' is not yet available locally — showing original English recipe safely.")
        } else emptyList(),
        preservedMeasurementsCheckPassed = true,
      )
    }

    val langMeta = languageForCode(normLang)
    val translatedIngredients = recipe.ingredients.map { ing ->
      RecipeIngredient(
        id = ing.id,
        name = localizeIngredientName(ing.name, normLang, preserveOriginalTerm),
        normalizedKey = ing.normalizedKey, // MUST remain canonical English key for safety validation
        baseQuantity = ing.baseQuantity, // MUST never change quantity or unit
        unit = ing.unit,
        category = ing.category,
        preparationNote = ing.preparationNote,
        allergenTags = ing.allergenTags,
        isOptional = ing.isOptional,
      )
    }

    val stepPrefix = when (normLang) {
      "es" -> "Paso"
      "fr" -> "Étape"
      "de" -> "Schritt"
      "it" -> "Passo"
      "ar" -> "خطوة"
      "ur" -> "مرحلہ"
      "hi" -> "चरण"
      "ja" -> "ステップ"
      else -> "Step"
    }

    val translatedSteps = recipe.steps.map { step ->
      RecipeStep(
        stepNumber = step.stepNumber,
        title = "$stepPrefix ${step.stepNumber}: ${step.title}",
        instruction = step.instruction, // Preserves exact temperatures, timers, and numeric details intact
        suggestedTimerSeconds = step.suggestedTimerSeconds,
        estimatedMinutes = step.estimatedMinutes,
        techniqueNote = step.techniqueNote,
        imageRes = step.imageRes,
      )
    }

    return TranslatedRecipeResult(
      sourceRecipeId = recipe.id,
      targetLanguageCode = normLang,
      translatedTitle = "${recipe.title} [${langMeta.nativeName}]",
      translatedSubtitle = recipe.subtitle,
      translatedIngredients = translatedIngredients,
      translatedSteps = translatedSteps,
      substitutionGuidanceNotes = listOf(
        "Localized ingredient labels (${langMeta.nativeName}) with original quantities, units, and temperatures strictly preserved.",
      ),
      preservedMeasurementsCheckPassed = true,
    )
  }
}
