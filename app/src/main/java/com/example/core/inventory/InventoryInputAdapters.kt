package com.example.core.inventory

import com.example.core.ai.config.AiOperatingMode
import com.example.core.ai.engine.IngredientIntelligenceEngine
import com.example.core.ai.gateway.AiGateway
import com.example.core.ai.validation.AiResult
import com.example.core.model.ExpiryDateSource
import com.example.core.model.InventoryCategory
import com.example.core.model.InventoryFreshnessStatus
import com.example.core.model.InventoryInputSource
import com.example.core.model.InventoryVerificationStatus
import com.example.core.model.ProductIdentity
import com.example.core.model.PurchaseLineItem
import com.example.core.model.PurchaseRecord
import com.example.core.model.ShoppingListItem

/**
 * Every external/AI/scan/import input produces staged candidates that MUST pass through
 * the Review workflow before changing actual confirmed inventory stock.
 */
data class StagedInventoryCandidate(
  val tempId: String,
  val displayName: String,
  val canonicalKey: String,
  val category: InventoryCategory,
  val subCategory: String = "",
  val quantity: Double?,
  val unit: String = "",
  val storageLocationId: String = "loc_pantry",
  val purchaseDateMillis: Long? = null,
  val openingDateMillis: Long? = null,
  val expiryDateMillis: Long? = null,
  val bestBeforeDateMillis: Long? = null,
  val expiryDateSource: ExpiryDateSource = ExpiryDateSource.NONE_PROVIDED,
  val isOpened: Boolean = false,
  val freshnessStatus: InventoryFreshnessStatus = InventoryFreshnessStatus.UNABLE_TO_ASSESS,
  val batchLabel: String = "",
  val barcode: String? = null,
  val productIdentity: ProductIdentity? = null,
  val extractedAllergens: List<String> = emptyList(),
  val extractedIngredients: List<String> = emptyList(),
  val nutritionSummary: String? = null,
  val storageGuidanceNote: String? = null,
  val source: InventoryInputSource,
  val verificationStatus: InventoryVerificationStatus,
  val confidenceNote: String? = null,
  val requiresConfirmation: Boolean = true,
  val isSelectedForSave: Boolean = true,
  val safetyNote: String? = null,
  val storageDateMillis: Long? = null,
  val useByDateMillis: Long? = null,
  val useByDateSource: ExpiryDateSource = ExpiryDateSource.NONE_PROVIDED,
  val bestBeforeDateSource: ExpiryDateSource = ExpiryDateSource.NONE_PROVIDED,
  val packageConditionNote: String = "",
  val storageConditionNote: String = "",
  val estimatedFreshnessWindowDays: Int? = null,
  val retainAttachedPhotos: Boolean = true,
)

// --- 1. Barcode Product Lookup Provider Interface ---

sealed interface BarcodeLookupResult {
  data class Matched(
    val product: ProductIdentity,
    val suggestedCategory: InventoryCategory,
    val isSimulatedDemo: Boolean = false,
  ) : BarcodeLookupResult

  data class NoMatch(
    val barcode: String,
    val reason: String,
  ) : BarcodeLookupResult

  data class NotConfigured(
    val barcode: String,
    val message: String,
  ) : BarcodeLookupResult
}

interface BarcodeLookupProvider {
  val providerName: String
  suspend fun lookupBarcode(barcode: String, regionCode: String): BarcodeLookupResult
}

class UnconfiguredBarcodeLookupProvider : BarcodeLookupProvider {
  override val providerName: String = "External Barcode Database (Not Configured)"
  override suspend fun lookupBarcode(barcode: String, regionCode: String): BarcodeLookupResult =
    BarcodeLookupResult.NotConfigured(
      barcode = barcode,
      message = "External barcode database (OpenFoodFacts / GS1) awaits configuration. Enter product details manually — Zestory never invents unknown barcode products.",
    )
}

class DemoSimulatedBarcodeLookupProvider : BarcodeLookupProvider {
  override val providerName: String = "Demo Barcode Catalog (Simulated)"
  override suspend fun lookupBarcode(barcode: String, regionCode: String): BarcodeLookupResult {
    val clean = barcode.trim()
    return when (clean) {
      "004119601012" -> BarcodeLookupResult.Matched(
        product = ProductIdentity(
          productId = "prod_demo_004119601012",
          barcode = clean,
          brand = "Demo Creamery",
          productName = "Organic Whole Milk (Demo)",
          packageSizeLabel = "1 L carton",
          ingredientsList = listOf("Grade A Organic Whole Milk", "Vitamin D3"),
          allergenTags = listOf("DAIRY"),
          nutritionSummary = "150 kcal / 240 ml • 8g protein (Demo)",
          regionCode = regionCode,
          dataSource = "Simulated Demo Catalog",
          verificationStatus = InventoryVerificationStatus.AI_ESTIMATE_UNCONFIRMED,
        ),
        suggestedCategory = InventoryCategory.DAIRY,
        isSimulatedDemo = true,
      )
      "007047000300" -> BarcodeLookupResult.Matched(
        product = ProductIdentity(
          productId = "prod_demo_007047000300",
          barcode = clean,
          brand = "Demo Pantry",
          productName = "Garbanzo Chickpeas (Demo)",
          packageSizeLabel = "400 g can",
          ingredientsList = listOf("Organic Chickpeas", "Water", "Sea Salt"),
          allergenTags = emptyList(),
          nutritionSummary = "120 kcal / 130g • 6g protein (Demo)",
          regionCode = regionCode,
          dataSource = "Simulated Demo Catalog",
          verificationStatus = InventoryVerificationStatus.AI_ESTIMATE_UNCONFIRMED,
        ),
        suggestedCategory = InventoryCategory.PANTRY,
        isSimulatedDemo = true,
      )
      else -> BarcodeLookupResult.NoMatch(
        barcode = clean,
        reason = "No product match found for barcode \"$clean\". Enter product details manually.",
      )
    }
  }
}

// --- 2. Packaged Label Extraction Interface ---

data class ExtractedLabelField(
  val label: String,
  val value: String?,
  val isReadable: Boolean,
  val requiresConfirmation: Boolean,
)

data class LabelExtractionResult(
  val productName: ExtractedLabelField,
  val brand: ExtractedLabelField,
  val ingredients: List<String>,
  val allergens: List<String>,
  val nutritionSummary: ExtractedLabelField,
  val netQuantity: Double?,
  val netUnit: String,
  val manufacturingDateText: String?,
  val expiryOrBestBeforeDateMillis: Long?,
  val expiryDateReadable: Boolean,
  val storageInstructions: String?,
  val unreadableSections: List<String>,
  val isSimulatedDemo: Boolean,
  val safetyDisclaimer: String =
    "Scanning a label does not guarantee packaged food is allergen-free. Always inspect physical packaging directly.",
  val useByDateText: String? = null,
  val bestBeforeDateText: String? = null,
  val useByDateMillis: Long? = null,
  val bestBeforeDateMillis: Long? = null,
  val openAfterInstructions: String? = null,
  val refrigerationInstructions: String? = null,
  val freezingInstructions: String? = null,
  val packageConditionObservation: String? = null,
  val retainOriginalImageByUserSetting: Boolean = false,
)

interface LabelExtractionProvider {
  suspend fun extractFromLabelTextOrImage(
    rawLabelHint: String,
    imageBytes: ByteArray?,
    localeCode: String,
  ): LabelExtractionResult?
}

class DefaultLabelExtractionAdapter : LabelExtractionProvider {
  override suspend fun extractFromLabelTextOrImage(
    rawLabelHint: String,
    imageBytes: ByteArray?,
    localeCode: String,
  ): LabelExtractionResult? {
    val lines = rawLabelHint.lines().map { it.trim() }.filter { it.isNotBlank() }
    if (lines.isEmpty() && imageBytes == null) return null
    if (lines.isEmpty()) {
      return LabelExtractionResult(
        productName = ExtractedLabelField("Product Name", null, isReadable = false, requiresConfirmation = true),
        brand = ExtractedLabelField("Brand", null, isReadable = false, requiresConfirmation = true),
        ingredients = emptyList(),
        allergens = emptyList(),
        nutritionSummary = ExtractedLabelField("Nutrition", null, isReadable = false, requiresConfirmation = true),
        netQuantity = null,
        netUnit = "",
        manufacturingDateText = null,
        expiryOrBestBeforeDateMillis = null,
        expiryDateReadable = false,
        storageInstructions = null,
        unreadableSections = listOf("Packaged label OCR awaits configured vision credentials — enter fields manually."),
        isSimulatedDemo = false,
      )
    }

    val productLine = lines.firstOrNull { !it.contains(":") } ?: lines.firstOrNull { it.startsWith("Product:", true) }?.substringAfter(":")?.trim()
    val brand = lines.firstOrNull { it.startsWith("Brand:", true) }?.substringAfter(":")?.trim()
    val ingLine = lines.firstOrNull { it.startsWith("Ingredients:", true) }?.substringAfter(":")?.trim()
    val allergenLine = lines.firstOrNull { it.startsWith("Contains:", true) || it.startsWith("Allergens:", true) }?.substringAfter(":")?.trim()
    val netLine = lines.firstOrNull { it.startsWith("Net:", true) }?.substringAfter(":")?.trim()
    val storageLine = lines.firstOrNull { it.startsWith("Storage:", true) }?.substringAfter(":")?.trim()
    val mfgLine = lines.firstOrNull { it.startsWith("Mfg:", true) }?.substringAfter(":")?.trim()
    val useByLine = lines.firstOrNull { it.startsWith("Use By:", true) || it.startsWith("Use-By:", true) }?.substringAfter(":")?.trim()
    val bestBeforeLine = lines.firstOrNull { it.startsWith("Best Before:", true) || it.startsWith("Best-Before:", true) }?.substringAfter(":")?.trim()
    val openAfterLine = lines.firstOrNull {
      it.startsWith("Open:", true) || it.contains("after opening", ignoreCase = true) || it.contains("once opened", ignoreCase = true)
    }?.substringAfter(":", "")?.ifBlank { lines.firstOrNull { it.contains("after opening", true) || it.contains("once opened", true) } }
    val fridgeLine = lines.firstOrNull { it.contains("refrigerat", true) || it.contains("keep chilled", true) }
    val freezeLine = lines.firstOrNull { it.contains("freez", true) }
    val conditionLine = lines.firstOrNull { it.startsWith("Condition:", true) || it.startsWith("Package:", true) }?.substringAfter(":")?.trim()

    val parsedUseBy = useByLine?.let { parseIsoDateToMillis(it) }
    val parsedBestBefore = bestBeforeLine?.let { parseIsoDateToMillis(it) }
    val parsedNet = netLine?.let { parseQtyAndUnit(it) }
    val unreadable = mutableListOf<String>()
    if (productLine.isNullOrBlank()) unreadable.add("Product name unreadable")
    if (ingLine.isNullOrBlank()) unreadable.add("Ingredients list not detected")
    if (parsedUseBy == null && parsedBestBefore == null) {
      unreadable.add("Use-By / Best-Before date missing or unreadable — verify printed date physically")
    }

    return LabelExtractionResult(
      productName = ExtractedLabelField("Product Name", productLine, !productLine.isNullOrBlank(), true),
      brand = ExtractedLabelField("Brand", brand, !brand.isNullOrBlank(), true),
      ingredients = ingLine?.split(",")?.map { it.trim() }?.filter { it.isNotBlank() }.orEmpty(),
      allergens = allergenLine?.split(",")?.map { it.trim() }?.filter { it.isNotBlank() }.orEmpty(),
      nutritionSummary = ExtractedLabelField("Nutrition", lines.firstOrNull { it.startsWith("Nutrition:", true) }?.substringAfter(":")?.trim(), lines.any { it.startsWith("Nutrition:", true) }, true),
      netQuantity = parsedNet?.first,
      netUnit = parsedNet?.second.orEmpty(),
      manufacturingDateText = mfgLine,
      expiryOrBestBeforeDateMillis = parsedUseBy ?: parsedBestBefore,
      expiryDateReadable = (parsedUseBy != null || parsedBestBefore != null),
      storageInstructions = storageLine ?: fridgeLine,
      unreadableSections = unreadable,
      isSimulatedDemo = false,
      useByDateText = useByLine,
      bestBeforeDateText = bestBeforeLine,
      useByDateMillis = parsedUseBy,
      bestBeforeDateMillis = parsedBestBefore,
      openAfterInstructions = openAfterLine,
      refrigerationInstructions = fridgeLine,
      freezingInstructions = freezeLine,
      packageConditionObservation = conditionLine,
    )
  }

  private fun parseIsoDateToMillis(raw: String): Long? {
    val m = Regex("""(\d{4})-(\d{1,2})-(\d{1,2})""").find(raw) ?: return null
    val y = m.groupValues[1].toIntOrNull() ?: return null
    val mo = (m.groupValues[2].toIntOrNull() ?: return null) - 1
    val d = m.groupValues[3].toIntOrNull() ?: return null
    val cal = java.util.Calendar.getInstance()
    cal.set(y, mo, d, 12, 0, 0)
    cal.set(java.util.Calendar.MILLISECOND, 0)
    return cal.timeInMillis
  }
}

// --- 3. Receipt Extraction Interface ---

data class ReceiptExtractionResult(
  val storeName: String,
  val purchaseDateMillis: Long,
  val currencySymbol: String,
  val totalPaid: Double?,
  val lineItems: List<PurchaseLineItem>,
  val isSimulatedDemo: Boolean,
  val statusMessage: String,
)

interface ReceiptExtractionProvider {
  suspend fun parseReceipt(rawReceiptText: String, currencySymbol: String): ReceiptExtractionResult?
}

class DefaultReceiptParserAdapter : ReceiptExtractionProvider {
  override suspend fun parseReceipt(rawReceiptText: String, currencySymbol: String): ReceiptExtractionResult? {
    val lines = rawReceiptText.lines().map { it.trim() }.filter { it.isNotBlank() }
    if (lines.isEmpty()) return null
    val store = lines.firstOrNull { !it.any(Char::isDigit) } ?: "Local Grocery Store"
    val items = lines.mapIndexedNotNull { idx, line ->
      val priceMatch = Regex("""([0-9]+(?:\.[0-9]{1,2})?)\s*$""").find(line)
      val price = priceMatch?.groupValues?.getOrNull(1)?.toDoubleOrNull()
      val namePart = (priceMatch?.let { line.removeRange(it.range) } ?: line)
        .replace(Regex("""^[0-9]+x\s*""", RegexOption.IGNORE_CASE), "")
        .trim()
      if (namePart.isBlank() || namePart.equals(store, ignoreCase = true) || namePart.contains("TOTAL", ignoreCase = true)) {
        return@mapIndexedNotNull null
      }
      val key = IngredientIntelligenceEngine.canonicalKey(namePart)
      val cat = InventoryCategory.fromIngredientCategory(
        com.example.core.network.IngredientIdentityResolver.inferCategory(key),
        key,
      )
      PurchaseLineItem(
        id = "rcpt_item_$idx",
        canonicalKey = key,
        displayName = namePart.replaceFirstChar { it.uppercase() },
        category = cat,
        expectedQuantity = null, // Do not invent unit counts unless explicitly present on receipt
        receivedQuantity = null,
        unit = "",
        unitPrice = price,
        isConfirmedReceived = false,
        discrepancyNote = "Confirm received quantity before adding to inventory.",
      )
    }
    return ReceiptExtractionResult(
      storeName = store,
      purchaseDateMillis = System.currentTimeMillis(),
      currencySymbol = currencySymbol,
      totalPaid = items.mapNotNull { it.unitPrice }.takeIf { it.isNotEmpty() }?.sum(),
      lineItems = items,
      isSimulatedDemo = false,
      statusMessage = "Extracted ${items.size} line item(s) — confirm received quantities before saving.",
    )
  }
}

// --- 4. Multi-Source Adapters (9 Sources) ---

class MultiSourceInventoryAdapters(
  private val aiGateway: AiGateway,
  private val barcodeProviderForMode: (AiOperatingMode) -> BarcodeLookupProvider = { mode ->
    if (mode == AiOperatingMode.DEMO_SIMULATED) DemoSimulatedBarcodeLookupProvider()
    else UnconfiguredBarcodeLookupProvider()
  },
  private val labelProvider: LabelExtractionProvider = DefaultLabelExtractionAdapter(),
  private val receiptProvider: ReceiptExtractionProvider = DefaultReceiptParserAdapter(),
) {
  /** 1. Live Camera Adapter */
  suspend fun fromLiveCameraFrame(
    imageBytes: ByteArray,
    widthPx: Int,
    heightPx: Int,
    averageLuma: Double,
    isOnline: Boolean,
    localeCode: String,
  ): Pair<List<StagedInventoryCandidate>, String> {
    return when (val res = aiGateway.recognizeFood(imageBytes, widthPx, heightPx, averageLuma, isOnline, localeCode)) {
      is AiResult.Success -> {
        val staged = res.data.items.mapIndexed { idx, item ->
          val key = item.normalizedIdentity.ifBlank { IngredientIntelligenceEngine.canonicalKey(item.candidateFoodNames.first()) }
          StagedInventoryCandidate(
            tempId = "cam_stage_${idx}_${item.detectionId}",
            displayName = item.candidateFoodNames.first(),
            canonicalKey = key,
            category = InventoryCategory.fromIngredientCategory(item.category, key),
            quantity = null, // Never invent quantities from camera frame
            unit = "",
            source = InventoryInputSource.LIVE_CAMERA,
            verificationStatus = InventoryVerificationStatus.AI_ESTIMATE_UNCONFIRMED,
            confidenceNote = "${res.provenance.label}: ${item.recognitionExplanation}",
            requiresConfirmation = true,
          )
        }
        staged to res.data.disclaimer
      }
      is AiResult.Failure -> emptyList<StagedInventoryCandidate>() to res.failure.message
    }
  }

  /** 2. Gallery Image Adapter (Photo Picker URI/bytes) */
  suspend fun fromGalleryImage(
    imageLabelHint: String,
    imageBytes: ByteArray,
    localeCode: String,
  ): Pair<List<StagedInventoryCandidate>, String> {
    return when (val res = aiGateway.recognizeFood(imageBytes, 1024, 1024, 110.0, true, localeCode)) {
      is AiResult.Success -> {
        val staged = res.data.items.mapIndexed { idx, item ->
          val key = item.normalizedIdentity
          StagedInventoryCandidate(
            tempId = "gal_stage_${idx}_${item.detectionId}",
            displayName = item.candidateFoodNames.first(),
            canonicalKey = key,
            category = InventoryCategory.fromIngredientCategory(item.category, key),
            quantity = null,
            source = InventoryInputSource.GALLERY_IMAGE,
            verificationStatus = InventoryVerificationStatus.AI_ESTIMATE_UNCONFIRMED,
            confidenceNote = "Gallery Photo (${res.provenance.label}): ${item.recognitionExplanation}",
          )
        }
        staged to "Review photo detections before adding to inventory (${res.provenance.label})."
      }
      is AiResult.Failure -> {
        if (imageLabelHint.isNotBlank()) {
          val key = IngredientIntelligenceEngine.canonicalKey(imageLabelHint)
          val cat = InventoryCategory.fromIngredientCategory(
            com.example.core.network.IngredientIdentityResolver.inferCategory(key),
            key,
          )
          listOf(
            StagedInventoryCandidate(
              tempId = "gal_manual_${System.currentTimeMillis()}",
              displayName = imageLabelHint.trim().replaceFirstChar { it.uppercase() },
              canonicalKey = key,
              category = cat,
              quantity = null,
              source = InventoryInputSource.GALLERY_IMAGE,
              verificationStatus = InventoryVerificationStatus.USER_CONFIRMED,
              confidenceNote = "Photo attached; details entered manually because AI vision awaits backend.",
            ),
          ) to res.failure.message
        } else {
          emptyList<StagedInventoryCandidate>() to "${res.failure.message} You can still enter the item manually."
        }
      }
    }
  }

  /** 3. Barcode Lookup Adapter */
  suspend fun fromBarcode(barcode: String, regionCode: String): BarcodeLookupResult =
    barcodeProviderForMode(aiGateway.currentMode).lookupBarcode(barcode, regionCode)

  /** 4. Packaged Label Scanning Adapter */
  suspend fun fromPackagedLabel(
    rawLabelText: String,
    imageBytes: ByteArray?,
    localeCode: String,
  ): LabelExtractionResult? =
    labelProvider.extractFromLabelTextOrImage(rawLabelText, imageBytes, localeCode)

  /** 5. Receipt Scanning Adapter */
  suspend fun fromReceiptText(rawReceiptText: String, currencySymbol: String): ReceiptExtractionResult? =
    receiptProvider.parseReceipt(rawReceiptText, currencySymbol)

  /** 6. Manual Entry Adapter */
  fun fromManualEntry(
    name: String,
    category: InventoryCategory,
    subCategory: String = "",
    quantity: Double?,
    unit: String,
    storageLocationId: String,
    purchaseDateMillis: Long? = null,
    openingDateMillis: Long? = null,
    expiryDateMillis: Long? = null,
    isOpened: Boolean = false,
    batchLabel: String = "",
  ): StagedInventoryCandidate? {
    val clean = name.trim()
    if (clean.isBlank()) return null
    val key = IngredientIntelligenceEngine.canonicalKey(clean)
    return StagedInventoryCandidate(
      tempId = "manual_${System.currentTimeMillis()}",
      displayName = clean.replaceFirstChar { it.uppercase() },
      canonicalKey = key,
      category = category,
      subCategory = subCategory,
      quantity = quantity?.takeIf { it > 0.0 },
      unit = unit.trim(),
      storageLocationId = storageLocationId,
      purchaseDateMillis = purchaseDateMillis,
      openingDateMillis = openingDateMillis,
      expiryDateMillis = expiryDateMillis,
      expiryDateSource = if (expiryDateMillis != null) ExpiryDateSource.USER_ENTERED else ExpiryDateSource.NONE_PROVIDED,
      isOpened = isOpened,
      freshnessStatus = if (expiryDateMillis != null && expiryDateMillis < System.currentTimeMillis()) {
        InventoryFreshnessStatus.EXPIRED
      } else if (isOpened) {
        InventoryFreshnessStatus.USE_SOON
      } else {
        InventoryFreshnessStatus.FRESH_LOOKING
      },
      batchLabel = batchLabel.trim(),
      source = InventoryInputSource.MANUAL_ENTRY,
      verificationStatus = InventoryVerificationStatus.USER_CONFIRMED,
      requiresConfirmation = false,
    )
  }

  /** 7. Bulk Entry Adapter (lines formatted as "Milk 2 L" or "Spinach, 250 g") */
  fun fromBulkLines(bulkText: String, defaultStorageId: String): List<StagedInventoryCandidate> =
    bulkText.lines().mapIndexedNotNull { idx, raw ->
      val line = raw.trim()
      if (line.isBlank()) return@mapIndexedNotNull null
      val qtyMatch = Regex("""([0-9]+(?:\.[0-9]+)?)\s*([a-zA-Z]*)\s*$""").find(line)
      val qty = qtyMatch?.groupValues?.getOrNull(1)?.toDoubleOrNull()
      val unit = qtyMatch?.groupValues?.getOrNull(2).orEmpty()
      val namePart = (qtyMatch?.let { line.removeRange(it.range) } ?: line).trim().trimEnd(',', '-')
      if (namePart.isBlank()) return@mapIndexedNotNull null
      val key = IngredientIntelligenceEngine.canonicalKey(namePart)
      val cat = InventoryCategory.fromIngredientCategory(
        com.example.core.network.IngredientIdentityResolver.inferCategory(key),
        key,
      )
      StagedInventoryCandidate(
        tempId = "bulk_${idx}_${System.currentTimeMillis()}",
        displayName = namePart.replaceFirstChar { it.uppercase() },
        canonicalKey = key,
        category = cat,
        quantity = qty,
        unit = unit,
        storageLocationId = defaultStorageId,
        source = InventoryInputSource.BULK_ENTRY,
        verificationStatus = InventoryVerificationStatus.USER_CONFIRMED,
        requiresConfirmation = true,
      )
    }

  /** 8. Shopping List Receiving Adapter */
  fun fromShoppingItems(items: List<ShoppingListItem>, defaultStorageId: String = "loc_pantry"): List<PurchaseLineItem> =
    items.map { item ->
      val parsed = parseQtyAndUnit(item.quantity)
      PurchaseLineItem(
        id = "shop_rcv_${item.id}",
        canonicalKey = item.normalizedKey,
        displayName = item.name,
        category = InventoryCategory.fromIngredientCategory(item.category, item.normalizedKey),
        expectedQuantity = parsed?.first,
        receivedQuantity = parsed?.first,
        unit = parsed?.second.orEmpty(),
        unitPrice = item.estimatedPrice,
        storageLocationId = defaultStorageId,
        isConfirmedReceived = false,
      )
    }

  /** 9. Purchase History Import Adapter */
  fun fromPurchaseRecord(record: PurchaseRecord): List<StagedInventoryCandidate> =
    record.lineItems.mapIndexed { idx, line ->
      StagedInventoryCandidate(
        tempId = "hist_${record.id}_$idx",
        displayName = line.displayName,
        canonicalKey = line.canonicalKey,
        category = line.category,
        quantity = line.receivedQuantity ?: line.expectedQuantity,
        unit = line.unit,
        storageLocationId = line.storageLocationId,
        purchaseDateMillis = record.purchaseDateMillis,
        expiryDateMillis = line.expiryDateMillis,
        expiryDateSource = if (line.expiryDateMillis != null) ExpiryDateSource.USER_ENTERED else ExpiryDateSource.NONE_PROVIDED,
        batchLabel = line.batchLabel,
        barcode = line.barcode,
        source = InventoryInputSource.PURCHASE_HISTORY_IMPORT,
        verificationStatus = InventoryVerificationStatus.PARTIALLY_VERIFIED,
        requiresConfirmation = true,
      )
    }
}

fun parseQtyAndUnit(text: String): Pair<Double, String>? {
  val match = Regex("""^([0-9]+(?:\.[0-9]+)?)\s*(.*)$""").find(text.trim()) ?: return null
  val num = match.groupValues[1].toDoubleOrNull() ?: return null
  val unit = match.groupValues[2].trim()
  return num to unit
}
