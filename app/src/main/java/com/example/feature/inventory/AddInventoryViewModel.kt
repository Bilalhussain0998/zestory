package com.example.feature.inventory

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.core.ai.engine.IngredientIntelligenceEngine
import com.example.core.data.InventoryRepository
import com.example.core.data.ShoppingRepository
import com.example.core.data.UserPreferencesRepository
import com.example.core.inventory.BarcodeLookupResult
import com.example.core.inventory.LabelExtractionResult
import com.example.core.inventory.MultiSourceInventoryAdapters
import com.example.core.inventory.StagedInventoryCandidate
import com.example.core.model.ExpiryDateSource
import com.example.core.model.InventoryCategory
import com.example.core.model.InventoryFreshnessStatus
import com.example.core.model.InventoryInputSource
import com.example.core.model.InventoryItem
import com.example.core.model.InventoryVerificationStatus
import com.example.core.model.PurchaseRecord
import com.example.core.model.StorageLocation
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

enum class AddInventoryMode(val label: String) {
  MANUAL("Manual"),
  BULK("Bulk"),
  LIVE_CAMERA("Camera"),
  GALLERY("Photo"),
  BARCODE("Barcode"),
  LABEL("Label"),
  RECEIPT("Receipt"),
  SHOPPING("Shopping"),
  PURCHASE_HISTORY("History"),
}

data class DuplicateCandidateMatch(
  val candidateTempId: String,
  val existingItem: InventoryItem,
)

data class AddInventoryUiState(
  val mode: AddInventoryMode = AddInventoryMode.MANUAL,
  val storageLocations: List<StorageLocation> = emptyList(),
  val purchaseRecords: List<PurchaseRecord> = emptyList(),
  val stagedCandidates: List<StagedInventoryCandidate> = emptyList(),
  val duplicateMatches: Map<String, InventoryItem> = emptyMap(),
  val mergeAsNewBatchUnderExisting: Boolean = true,
  val barcodeResult: BarcodeLookupResult? = null,
  val labelResult: LabelExtractionResult? = null,
  val retainScannerImages: Boolean = false,
  val isProcessing: Boolean = false,
  val statusMessage: String? = null,
  val savedComplete: Boolean = false,
)

class AddInventoryViewModel(
  private val inventoryRepository: InventoryRepository,
  private val shoppingRepository: ShoppingRepository,
  private val userPreferencesRepository: UserPreferencesRepository,
  private val adapters: MultiSourceInventoryAdapters,
) : ViewModel() {

  private val _mode = MutableStateFlow(AddInventoryMode.MANUAL)
  private val _stagedCandidates = MutableStateFlow<List<StagedInventoryCandidate>>(emptyList())
  private val _duplicateMatches = MutableStateFlow<Map<String, InventoryItem>>(emptyMap())
  private val _mergeAsNewBatch = MutableStateFlow(true)
  private val _barcodeResult = MutableStateFlow<BarcodeLookupResult?>(null)
  private val _labelResult = MutableStateFlow<LabelExtractionResult?>(null)
  private val _isProcessing = MutableStateFlow(false)
  private val _statusMessage = MutableStateFlow<String?>(null)
  private val _savedComplete = MutableStateFlow(false)

  val uiState: StateFlow<AddInventoryUiState> = combine(
    combine(_mode, inventoryRepository.storageLocations, inventoryRepository.purchaseRecords, userPreferencesRepository.preferences) { m, locs, pur, prefs ->
      CoreTuple(m, locs, pur, prefs.retainScannerImages)
    },
    combine(_stagedCandidates, _duplicateMatches, _mergeAsNewBatch) { c, d, m -> Triple(c, d, m) },
    combine(_barcodeResult, _labelResult, _isProcessing, _statusMessage, _savedComplete) { b, l, p, s, done ->
      AddExtraTuple(b, l, p, s, done)
    },
  ) { core, stagedTriple, extra ->
    AddInventoryUiState(
      mode = core.mode,
      storageLocations = core.locations,
      purchaseRecords = core.purchases,
      stagedCandidates = stagedTriple.first,
      duplicateMatches = stagedTriple.second,
      mergeAsNewBatchUnderExisting = stagedTriple.third,
      barcodeResult = extra.barcode,
      labelResult = extra.label,
      retainScannerImages = core.retainScannerImages,
      isProcessing = extra.processing,
      statusMessage = extra.status,
      savedComplete = extra.done,
    )
  }.stateIn(
    scope = viewModelScope,
    started = SharingStarted.WhileSubscribed(5000),
    initialValue = AddInventoryUiState(),
  )

  init {
    viewModelScope.launch { inventoryRepository.ensureDefaultsInitialized() }
  }

  fun selectMode(mode: AddInventoryMode) {
    _mode.value = mode
    _statusMessage.value = null
  }

  fun setMergeAsNewBatch(merge: Boolean) {
    _mergeAsNewBatch.value = merge
  }

  fun setRetainScannerImages(retain: Boolean) {
    viewModelScope.launch {
      userPreferencesRepository.setRetainScannerImages(retain)
    }
  }

  fun stageManualCandidate(
    name: String,
    category: InventoryCategory,
    subCategory: String,
    qtyText: String,
    unit: String,
    storageId: String,
    expiryDaysText: String,
    isOpened: Boolean,
    batchLabel: String,
    dateType: String = "BEST_BEFORE",
    packageConditionNote: String = "",
  ) {
    val cleanName = name.trim()
    if (cleanName.isBlank()) {
      _statusMessage.value = "Enter an ingredient or product name."
      return
    }
    val now = System.currentTimeMillis()
    val expDays = expiryDaysText.toIntOrNull()?.takeIf { it >= 0 }
    val expMillis = expDays?.let { now + it * 86_400_000L }
    val baseCand = adapters.fromManualEntry(
      name = cleanName,
      category = category,
      subCategory = subCategory,
      quantity = qtyText.toDoubleOrNull(),
      unit = unit,
      storageLocationId = storageId,
      purchaseDateMillis = now,
      openingDateMillis = if (isOpened) now else null,
      expiryDateMillis = if (dateType == "ESTIMATED_WINDOW") null else expMillis,
      isOpened = isOpened,
      batchLabel = batchLabel,
    ) ?: return

    val cand = when (dateType) {
      "USE_BY" -> baseCand.copy(
        useByDateMillis = expMillis,
        useByDateSource = if (expMillis != null) ExpiryDateSource.USER_ENTERED else ExpiryDateSource.NONE_PROVIDED,
        expiryDateMillis = expMillis,
        expiryDateSource = if (expMillis != null) ExpiryDateSource.USER_ENTERED else ExpiryDateSource.NONE_PROVIDED,
        packageConditionNote = packageConditionNote.trim(),
        storageDateMillis = now,
      )
      "ESTIMATED_WINDOW" -> baseCand.copy(
        expiryDateMillis = null,
        bestBeforeDateMillis = null,
        useByDateMillis = null,
        expiryDateSource = if (expDays != null) ExpiryDateSource.ESTIMATED_GUIDANCE else ExpiryDateSource.NONE_PROVIDED,
        estimatedFreshnessWindowDays = expDays,
        packageConditionNote = packageConditionNote.trim(),
        storageDateMillis = now,
      )
      else -> baseCand.copy(
        bestBeforeDateMillis = expMillis,
        bestBeforeDateSource = if (expMillis != null) ExpiryDateSource.USER_ENTERED else ExpiryDateSource.NONE_PROVIDED,
        expiryDateMillis = expMillis,
        expiryDateSource = if (expMillis != null) ExpiryDateSource.USER_ENTERED else ExpiryDateSource.NONE_PROVIDED,
        packageConditionNote = packageConditionNote.trim(),
        storageDateMillis = now,
      )
    }
    appendStagedCandidates(listOf(cand))
  }

  fun parseBulkLines(rawText: String, defaultStorageId: String) {
    val parsed = adapters.fromBulkLines(rawText, defaultStorageId)
    if (parsed.isEmpty()) {
      _statusMessage.value = "Enter one item per line (e.g., \"Whole Milk 1 L\")."
    } else {
      appendStagedCandidates(parsed)
      _statusMessage.value = "Staged ${parsed.size} item(s) for review."
    }
  }

  fun runLiveCameraRecognition(imageBytes: ByteArray, widthPx: Int = 1024, heightPx: Int = 1024) {
    viewModelScope.launch {
      _isProcessing.value = true
      val locale = userPreferencesRepository.preferences.first().languageCode
      val (staged, msg) = adapters.fromLiveCameraFrame(imageBytes, widthPx, heightPx, 115.0, true, locale)
      _isProcessing.value = false
      if (staged.isNotEmpty()) appendStagedCandidates(staged)
      _statusMessage.value = msg
    }
  }

  fun runGalleryImageRecognition(imageBytes: ByteArray, manualHint: String) {
    viewModelScope.launch {
      _isProcessing.value = true
      val locale = userPreferencesRepository.preferences.first().languageCode
      val (staged, msg) = adapters.fromGalleryImage(manualHint, imageBytes, locale)
      _isProcessing.value = false
      if (staged.isNotEmpty()) appendStagedCandidates(staged)
      _statusMessage.value = msg
    }
  }

  fun lookupBarcode(barcode: String) {
    val clean = barcode.trim()
    if (clean.isBlank()) {
      _statusMessage.value = "Enter or scan a barcode."
      return
    }
    viewModelScope.launch {
      _isProcessing.value = true
      val region = userPreferencesRepository.preferences.first().regionCode
      val localExisting = inventoryRepository.findProductByBarcode(clean)
      if (localExisting != null) {
        _isProcessing.value = false
        val key = IngredientIntelligenceEngine.canonicalKey(localExisting.productName)
        appendStagedCandidates(
          listOf(
            StagedInventoryCandidate(
              tempId = "bc_local_${System.currentTimeMillis()}",
              displayName = localExisting.productName,
              canonicalKey = key,
              category = InventoryCategory.PACKAGED_FOOD,
              quantity = null,
              barcode = clean,
              productIdentity = localExisting,
              extractedAllergens = localExisting.allergenTags,
              extractedIngredients = localExisting.ingredientsList,
              nutritionSummary = localExisting.nutritionSummary,
              source = InventoryInputSource.BARCODE_SCAN,
              verificationStatus = InventoryVerificationStatus.BARCODE_VERIFIED,
              confidenceNote = "Matched local product catalog (${localExisting.brand ?: "saved product"}).",
            ),
          ),
        )
        _statusMessage.value = "Matched previously verified local product for $clean."
        return@launch
      }

      val res = adapters.fromBarcode(clean, region)
      _barcodeResult.value = res
      _isProcessing.value = false
      when (res) {
        is BarcodeLookupResult.Matched -> {
          val key = IngredientIntelligenceEngine.canonicalKey(res.product.productName)
          appendStagedCandidates(
            listOf(
              StagedInventoryCandidate(
                tempId = "bc_${System.currentTimeMillis()}",
                displayName = res.product.productName,
                canonicalKey = key,
                category = res.suggestedCategory,
                quantity = null,
                barcode = clean,
                productIdentity = res.product,
                extractedAllergens = res.product.allergenTags,
                extractedIngredients = res.product.ingredientsList,
                nutritionSummary = res.product.nutritionSummary,
                source = InventoryInputSource.BARCODE_SCAN,
                verificationStatus = res.product.verificationStatus,
                confidenceNote = "${res.product.dataSource} (${res.product.packageSizeLabel.orEmpty()})",
              ),
            ),
          )
          _statusMessage.value = "Barcode matched (${res.product.dataSource}). Review before saving."
        }
        is BarcodeLookupResult.NoMatch -> _statusMessage.value = res.reason
        is BarcodeLookupResult.NotConfigured -> _statusMessage.value = res.message
      }
    }
  }

  fun stageManualBarcodeProduct(barcode: String, name: String, brand: String, category: InventoryCategory) {
    val cleanName = name.trim()
    if (cleanName.isBlank()) return
    val key = IngredientIntelligenceEngine.canonicalKey(cleanName)
    val prod = com.example.core.model.ProductIdentity(
      productId = "prod_user_${barcode.trim()}_${System.currentTimeMillis()}",
      barcode = barcode.trim().ifBlank { null },
      brand = brand.trim().ifBlank { null },
      productName = cleanName,
      dataSource = "User Entered",
      verificationStatus = InventoryVerificationStatus.USER_CONFIRMED,
    )
    appendStagedCandidates(
      listOf(
        StagedInventoryCandidate(
          tempId = "bc_manual_${System.currentTimeMillis()}",
          displayName = cleanName,
          canonicalKey = key,
          category = category,
          quantity = null,
          barcode = barcode.trim().ifBlank { null },
          productIdentity = prod,
          source = InventoryInputSource.BARCODE_SCAN,
          verificationStatus = InventoryVerificationStatus.USER_CONFIRMED,
        ),
      ),
    )
  }

  fun parsePackagedLabel(rawLabelText: String, imageBytes: ByteArray? = null) {
    viewModelScope.launch {
      _isProcessing.value = true
      val prefs = userPreferencesRepository.preferences.first()
      val res = adapters.fromPackagedLabel(rawLabelText, imageBytes, prefs.languageCode)
      _labelResult.value = res
      _isProcessing.value = false
      if (res == null) {
        _statusMessage.value = "Enter packaged label text or attach a label photo."
        return@launch
      }
      val name = res.productName.value
      if (!name.isNullOrBlank()) {
        val key = IngredientIntelligenceEngine.canonicalKey(name)
        val combinedStorage = listOfNotNull(
          res.storageInstructions?.takeIf { it.isNotBlank() },
          res.openAfterInstructions?.takeIf { it.isNotBlank() }?.let { "After opening: $it" },
          res.freezingInstructions?.takeIf { it.isNotBlank() }?.let { "Freezing: $it" },
        ).joinToString(" • ").ifBlank { null }
        val effectiveExpiry = res.useByDateMillis ?: res.bestBeforeDateMillis ?: res.expiryOrBestBeforeDateMillis
        val dateSource = if (effectiveExpiry != null) ExpiryDateSource.PRINTED_LABEL else ExpiryDateSource.NONE_PROVIDED
        appendStagedCandidates(
          listOf(
            StagedInventoryCandidate(
              tempId = "lbl_${System.currentTimeMillis()}",
              displayName = name,
              canonicalKey = key,
              category = InventoryCategory.PACKAGED_FOOD,
              quantity = res.netQuantity,
              unit = res.netUnit,
              expiryDateMillis = effectiveExpiry,
              useByDateMillis = res.useByDateMillis,
              bestBeforeDateMillis = res.bestBeforeDateMillis,
              expiryDateSource = dateSource,
              useByDateSource = if (res.useByDateMillis != null) ExpiryDateSource.PRINTED_LABEL else ExpiryDateSource.NONE_PROVIDED,
              bestBeforeDateSource = if (res.bestBeforeDateMillis != null) ExpiryDateSource.PRINTED_LABEL else ExpiryDateSource.NONE_PROVIDED,
              extractedIngredients = res.ingredients,
              extractedAllergens = res.allergens,
              nutritionSummary = res.nutritionSummary.value,
              storageGuidanceNote = combinedStorage,
              packageConditionNote = res.packageConditionObservation.orEmpty(),
              retainAttachedPhotos = prefs.retainScannerImages,
              source = InventoryInputSource.PACKAGED_LABEL,
              verificationStatus = if (res.unreadableSections.isEmpty()) InventoryVerificationStatus.PARTIALLY_VERIFIED else InventoryVerificationStatus.AI_ESTIMATE_UNCONFIRMED,
              confidenceNote = res.unreadableSections.joinToString(" • ").ifBlank { null },
              safetyNote = res.safetyDisclaimer,
            ),
          ),
        )
      }
      _statusMessage.value = "Review label extraction and verify allergens & dates physically."
    }
  }

  fun parseReceiptLines(rawReceipt: String) {
    viewModelScope.launch {
      val currency = userPreferencesRepository.preferences.first().currencySymbol
      val parsed = adapters.fromReceiptText(rawReceipt, currency)
      if (parsed == null || parsed.lineItems.isEmpty()) {
        _statusMessage.value = "No line items found in receipt text."
      } else {
        val staged = parsed.lineItems.mapIndexed { idx, line ->
          StagedInventoryCandidate(
            tempId = "rcpt_${idx}_${System.currentTimeMillis()}",
            displayName = line.displayName,
            canonicalKey = line.canonicalKey,
            category = line.category,
            quantity = line.receivedQuantity,
            unit = line.unit,
            purchaseDateMillis = parsed.purchaseDateMillis,
            source = InventoryInputSource.RECEIPT_SCAN,
            verificationStatus = InventoryVerificationStatus.PARTIALLY_VERIFIED,
            confidenceNote = "Receipt line (${parsed.storeName}) — confirm quantity & expiry.",
          )
        }
        appendStagedCandidates(staged)
        _statusMessage.value = parsed.statusMessage
      }
    }
  }

  fun loadFromShoppingList() {
    viewModelScope.launch {
      val items = shoppingRepository.observeItems(ShoppingRepository.DEFAULT_LIST_ID).first()
      if (items.isEmpty()) {
        _statusMessage.value = "Weekly Groceries list has no items."
        return@launch
      }
      val lines = adapters.fromShoppingItems(items)
      val staged = lines.mapIndexed { idx, line ->
        StagedInventoryCandidate(
          tempId = "shop_${idx}_${System.currentTimeMillis()}",
          displayName = line.displayName,
          canonicalKey = line.canonicalKey,
          category = line.category,
          quantity = line.expectedQuantity,
          unit = line.unit,
          source = InventoryInputSource.SHOPPING_RECEIPT,
          verificationStatus = InventoryVerificationStatus.PARTIALLY_VERIFIED,
          confidenceNote = "From Weekly Groceries — confirm received stock.",
        )
      }
      appendStagedCandidates(staged)
    }
  }

  fun loadFromPurchaseRecord(record: PurchaseRecord) {
    val staged = adapters.fromPurchaseRecord(record)
    if (staged.isEmpty()) {
      _statusMessage.value = "Purchase record had no line items."
    } else {
      appendStagedCandidates(staged)
      _statusMessage.value = "Staged ${staged.size} item(s) from ${record.storeName}."
    }
  }

  fun toggleCandidateSelection(tempId: String) {
    _stagedCandidates.value = _stagedCandidates.value.map {
      if (it.tempId == tempId) it.copy(isSelectedForSave = !it.isSelectedForSave) else it
    }
  }

  fun updateStagedCandidate(
    tempId: String,
    name: String? = null,
    qtyText: String? = null,
    unit: String? = null,
    storageId: String? = null,
    category: InventoryCategory? = null,
    batchLabel: String? = null,
    expiryDaysFromNow: Int? = null,
    isOpened: Boolean? = null,
  ) {
    _stagedCandidates.value = _stagedCandidates.value.map { cand ->
      if (cand.tempId != tempId) return@map cand
      val updatedName = name?.trim() ?: cand.displayName
      val updatedExp = if (expiryDaysFromNow != null) {
        System.currentTimeMillis() + expiryDaysFromNow * 86_400_000L
      } else cand.expiryDateMillis
      cand.copy(
        displayName = updatedName,
        canonicalKey = IngredientIntelligenceEngine.canonicalKey(updatedName),
        quantity = if (qtyText != null) qtyText.toDoubleOrNull() else cand.quantity,
        unit = unit ?: cand.unit,
        storageLocationId = storageId ?: cand.storageLocationId,
        category = category ?: cand.category,
        batchLabel = batchLabel ?: cand.batchLabel,
        expiryDateMillis = updatedExp,
        expiryDateSource = if (expiryDaysFromNow != null) ExpiryDateSource.USER_ENTERED else cand.expiryDateSource,
        isOpened = isOpened ?: cand.isOpened,
        freshnessStatus = if (isOpened == true) InventoryFreshnessStatus.USE_SOON else cand.freshnessStatus,
      )
    }
  }

  fun removeStagedCandidate(tempId: String) {
    _stagedCandidates.value = _stagedCandidates.value.filterNot { it.tempId == tempId }
  }

  fun confirmAndSaveAllStaged() {
    val selected = _stagedCandidates.value.filter { it.isSelectedForSave && it.displayName.isNotBlank() }
    if (selected.isEmpty()) {
      _statusMessage.value = "Select at least one staged item to save."
      return
    }
    viewModelScope.launch {
      val prefs = userPreferencesRepository.preferences.first()
      val confirmed = selected.map {
        it.copy(
          verificationStatus = if (it.verificationStatus == InventoryVerificationStatus.AI_ESTIMATE_UNCONFIRMED) {
            InventoryVerificationStatus.USER_CONFIRMED
          } else it.verificationStatus,
          requiresConfirmation = false,
          retainAttachedPhotos = prefs.retainScannerImages,
        )
      }
      val savedIds = inventoryRepository.saveStagedCandidates(
        candidates = confirmed,
        mergeUnderSameCanonicalItem = _mergeAsNewBatch.value,
      )
      inventoryRepository.refreshAlertsAndRunLowRiskAutomation(prefs.inventoryNotificationPreferences)
      _stagedCandidates.value = emptyList()
      _duplicateMatches.value = emptyMap()
      _statusMessage.value = "Saved ${savedIds.size} item(s) to Kitchen Inventory."
      _savedComplete.value = true
    }
  }

  fun dismissStatus() {
    _statusMessage.value = null
  }

  private fun appendStagedCandidates(newItems: List<StagedInventoryCandidate>) {
    val combined = _stagedCandidates.value + newItems
    _stagedCandidates.value = combined
    viewModelScope.launch {
      val dupMap = _duplicateMatches.value.toMutableMap()
      for (cand in newItems) {
        val existing = inventoryRepository.findPotentialDuplicate(cand.displayName)
        if (existing != null) {
          dupMap[cand.tempId] = existing
        }
      }
      _duplicateMatches.value = dupMap
    }
  }

  private data class CoreTuple(
    val mode: AddInventoryMode,
    val locations: List<StorageLocation>,
    val purchases: List<PurchaseRecord>,
    val retainScannerImages: Boolean,
  )

  private data class AddExtraTuple(
    val barcode: BarcodeLookupResult?,
    val label: LabelExtractionResult?,
    val processing: Boolean,
    val status: String?,
    val done: Boolean,
  )

  class Factory(
    private val inventoryRepository: InventoryRepository,
    private val shoppingRepository: ShoppingRepository,
    private val userPreferencesRepository: UserPreferencesRepository,
    private val adapters: MultiSourceInventoryAdapters,
  ) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T =
      AddInventoryViewModel(inventoryRepository, shoppingRepository, userPreferencesRepository, adapters) as T
  }
}
