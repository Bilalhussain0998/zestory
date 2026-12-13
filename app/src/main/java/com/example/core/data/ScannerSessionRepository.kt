package com.example.core.data

import com.example.core.database.ScannerSessionDao
import com.example.core.database.ScannerSessionItemEntity
import com.example.core.database.ScannerSuppressedKeyEntity
import com.example.core.model.BoundingBox
import com.example.core.model.ConfidenceTier
import com.example.core.model.DetectedIngredient
import com.example.core.model.DetectionSource
import com.example.core.model.FreshnessObservation
import com.example.core.model.IngredientCategory
import com.example.core.model.PackagedFoodInfo
import com.example.core.network.DemoScannerSampleCatalog
import com.example.core.network.IngredientIdentityResolver
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Manages the active Scanner & Ingredient Review session:
 * - Persists recovery state locally via Room (when DAO is provided)
 * - Tracks removed items separately and suppresses auto-reappearance in the same session
 * - Enforces duplicate prevention by normalized ingredient identity
 * - Preserves selection state across navigation and activity recreation
 */
class ScannerSessionRepository(
  private val scannerSessionDao: ScannerSessionDao? = null,
) {
  private val ioExceptionHandler = CoroutineExceptionHandler { _, throwable ->
    if (throwable is CancellationException) throw throwable
  }
  private val persistenceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO + ioExceptionHandler)

  private val _ingredients = MutableStateFlow<List<DetectedIngredient>>(emptyList())
  val ingredients: StateFlow<List<DetectedIngredient>> = _ingredients.asStateFlow()

  private val _recentlyRemoved = MutableStateFlow<List<DetectedIngredient>>(emptyList())
  val recentlyRemoved: StateFlow<List<DetectedIngredient>> = _recentlyRemoved.asStateFlow()

  private val _suppressedKeys = MutableStateFlow<Set<String>>(emptySet())
  val suppressedKeys: StateFlow<Set<String>> = _suppressedKeys.asStateFlow()

  private val _demoModeActive = MutableStateFlow(false)
  val demoModeActive: StateFlow<Boolean> = _demoModeActive.asStateFlow()

  init {
    if (scannerSessionDao != null) {
      launchSafePersistence {
        val persistedItems = scannerSessionDao.getAllSessionItems()
        val suppressed = scannerSessionDao.getAllSuppressedKeys().toSet()
        if (persistedItems.isNotEmpty() || suppressed.isNotEmpty()) {
          val active = persistedItems.filter { !it.isRecentlyRemoved }.map { it.toDomain() }
          val removed = persistedItems.filter { it.isRecentlyRemoved }.map { it.toDomain() }
          _ingredients.value = active
          _recentlyRemoved.value = removed
          _suppressedKeys.value = suppressed
          _demoModeActive.value = active.any { it.source == DetectionSource.DEMO_SAMPLE }
        }
      }
    }
  }

  fun close() {
    persistenceScope.cancel()
  }

  private fun launchSafePersistence(block: suspend () -> Unit) {
    persistenceScope.launch {
      try {
        block()
      } catch (ce: CancellationException) {
        throw ce
      } catch (_: IllegalStateException) {
        // Guard against SQLite connection pool closure during account wipe or test teardown
      }
    }
  }

  fun addManualIngredient(
    rawName: String,
    quantity: String = "",
    unit: String = "",
    explicitCategory: IngredientCategory? = null,
  ) {
    val clean = rawName.trim()
    if (clean.isBlank()) return
    val key = IngredientIdentityResolver.normalizeKey(clean)
    val existing = _ingredients.value.firstOrNull { it.normalizedKey == key }
    if (existing != null) {
      val updated = existing.copy(isSelected = true)
      _ingredients.update { list -> list.map { if (it.id == existing.id) updated else it } }
      persistItem(updated, isRecentlyRemoved = false)
      return
    }
    val item = DetectedIngredient(
      id = "manual_${key}_${System.currentTimeMillis()}",
      normalizedKey = key,
      displayName = clean.replaceFirstChar { it.uppercase() },
      category = explicitCategory ?: IngredientIdentityResolver.inferCategory(clean),
      confidence = 1.0f,
      confidenceTier = ConfidenceTier.HIGH,
      freshness = FreshnessObservation.UNABLE_TO_ASSESS,
      source = DetectionSource.MANUAL_ENTRY,
      isSelected = true,
      quantity = quantity.trim(),
      unit = unit.trim(),
    )
    _suppressedKeys.update { it - key }
    _recentlyRemoved.update { list -> list.filterNot { it.normalizedKey == key } }
    _ingredients.update { it + item }
    persistItem(item, isRecentlyRemoved = false)
    deletePersistedSuppression(key)
  }

  fun toggleDemoMode(enable: Boolean) {
    _demoModeActive.value = enable
    if (enable) {
      val samples = DemoScannerSampleCatalog.createSampleDetections()
        .filterNot { _suppressedKeys.value.contains(it.normalizedKey) }
      mergeDetections(samples)
    } else {
      val removedDemoIds = _ingredients.value
        .filter { it.source == DetectionSource.DEMO_SAMPLE }
        .map { it.id }
      _ingredients.update { list -> list.filterNot { it.source == DetectionSource.DEMO_SAMPLE } }
      removedDemoIds.forEach { deletePersistedItem(it) }
    }
  }

  fun mergeDetections(incoming: List<DetectedIngredient>) {
    val currentKeys = _ingredients.value.map { it.normalizedKey }.toSet()
    val currentIds = _ingredients.value.map { it.id }.toSet()
    val suppressed = _suppressedKeys.value
    val toAdd = incoming.filter { det ->
      det.id !in currentIds && det.normalizedKey !in currentKeys && det.normalizedKey !in suppressed
    }
    if (toAdd.isNotEmpty()) {
      _ingredients.update { it + toAdd }
      toAdd.forEach { persistItem(it, isRecentlyRemoved = false) }
    }
  }

  fun toggleSelection(id: String) {
    var updatedItem: DetectedIngredient? = null
    _ingredients.update { list ->
      list.map { item ->
        if (item.id == id) {
          item.copy(isSelected = !item.isSelected).also { updatedItem = it }
        } else {
          item
        }
      }
    }
    updatedItem?.let { persistItem(it, isRecentlyRemoved = false) }
  }

  fun confirmPossibleMatch(id: String, chosenName: String) {
    val key = IngredientIdentityResolver.normalizeKey(chosenName)
    var updatedItem: DetectedIngredient? = null
    val duplicateIds = _ingredients.value.filter { it.id != id && it.normalizedKey == key }.map { it.id }
    _ingredients.update { list ->
      val withoutDuplicate = list.filterNot { it.id != id && it.normalizedKey == key }
      withoutDuplicate.map { item ->
        if (item.id == id) {
          item.copy(
            displayName = chosenName,
            normalizedKey = key,
            category = IngredientIdentityResolver.inferCategory(chosenName),
            confidence = 0.92f,
            confidenceTier = ConfidenceTier.HIGH,
            isSelected = true,
          ).also { updatedItem = it }
        } else {
          item
        }
      }
    }
    duplicateIds.forEach { deletePersistedItem(it) }
    updatedItem?.let { persistItem(it, isRecentlyRemoved = false) }
  }

  fun dismissUncertainDetection(id: String) {
    removeIngredient(id)
  }

  fun updateIngredientDetails(id: String, newName: String, newQuantity: String, newUnit: String) {
    val clean = newName.trim()
    if (clean.isBlank()) return
    val newKey = IngredientIdentityResolver.normalizeKey(clean)
    var updatedItem: DetectedIngredient? = null
    _ingredients.update { list ->
      list.map { item ->
        if (item.id == id) {
          item.copy(
            displayName = clean,
            normalizedKey = newKey,
            category = IngredientIdentityResolver.inferCategory(clean),
            quantity = newQuantity.trim(),
            unit = newUnit.trim(),
          ).also { updatedItem = it }
        } else {
          item
        }
      }
    }
    updatedItem?.let { persistItem(it, isRecentlyRemoved = false) }
  }

  fun removeIngredient(id: String) {
    val target = _ingredients.value.firstOrNull { it.id == id } ?: return
    _ingredients.update { list -> list.filterNot { it.id == id } }
    _suppressedKeys.update { it + target.normalizedKey }
    _recentlyRemoved.update { list ->
      (listOf(target) + list.filterNot { it.normalizedKey == target.normalizedKey }).take(10)
    }
    persistItem(target, isRecentlyRemoved = true)
    persistSuppression(target.normalizedKey)
  }

  fun restoreRemovedIngredient(id: String) {
    val target = _recentlyRemoved.value.firstOrNull { it.id == id } ?: return
    _recentlyRemoved.update { list -> list.filterNot { it.id == id } }
    _suppressedKeys.update { it - target.normalizedKey }
    if (_ingredients.value.none { it.normalizedKey == target.normalizedKey }) {
      val restored = target.copy(isSelected = true)
      _ingredients.update { it + restored }
      persistItem(restored, isRecentlyRemoved = false)
    } else {
      deletePersistedItem(target.id)
    }
    deletePersistedSuppression(target.normalizedKey)
  }

  fun clearSelectionOnly() {
    val deselected = _ingredients.value.map { it.copy(isSelected = false) }
    _ingredients.value = deselected
    deselected.forEach { persistItem(it, isRecentlyRemoved = false) }
  }

  fun clearSession() {
    _ingredients.value = emptyList()
    _recentlyRemoved.value = emptyList()
    _suppressedKeys.value = emptySet()
    _demoModeActive.value = false
    if (scannerSessionDao != null) {
      launchSafePersistence {
        scannerSessionDao.clearSessionItems()
        scannerSessionDao.clearSuppressedKeys()
      }
    }
  }

  private fun persistItem(item: DetectedIngredient, isRecentlyRemoved: Boolean) {
    val dao = scannerSessionDao ?: return
    launchSafePersistence {
      dao.upsertSessionItem(item.toEntity(isRecentlyRemoved))
    }
  }

  private fun deletePersistedItem(id: String) {
    val dao = scannerSessionDao ?: return
    launchSafePersistence { dao.deleteSessionItem(id) }
  }

  private fun persistSuppression(key: String) {
    val dao = scannerSessionDao ?: return
    launchSafePersistence { dao.insertSuppressedKey(ScannerSuppressedKeyEntity(key)) }
  }

  private fun deletePersistedSuppression(key: String) {
    val dao = scannerSessionDao ?: return
    launchSafePersistence { dao.deleteSuppressedKey(key) }
  }

  private fun DetectedIngredient.toEntity(isRecentlyRemoved: Boolean) = ScannerSessionItemEntity(
    id = id,
    normalizedKey = normalizedKey,
    displayName = displayName,
    category = category.name,
    confidence = confidence,
    confidenceTier = confidenceTier.name,
    possibleMatchesJoined = possibleMatches.joinToString("|"),
    freshness = freshness.name,
    source = source.name,
    isSelected = isSelected,
    isRecentlyRemoved = isRecentlyRemoved,
    quantity = quantity,
    unit = unit,
    bboxLeft = boundingBoxNormalized?.left,
    bboxTop = boundingBoxNormalized?.top,
    bboxRight = boundingBoxNormalized?.right,
    bboxBottom = boundingBoxNormalized?.bottom,
    packagedProductName = packagedFoodInfo?.productName,
    packagedIngredientsJoined = packagedFoodInfo?.extractedIngredients?.joinToString("|"),
    packagedConfidence = packagedFoodInfo?.extractionConfidence,
    packagedReadable = packagedFoodInfo?.isReadable,
  )

  private fun ScannerSessionItemEntity.toDomain(): DetectedIngredient {
    val bbox = if (bboxLeft != null && bboxTop != null && bboxRight != null && bboxBottom != null) {
      BoundingBox(bboxLeft, bboxTop, bboxRight, bboxBottom)
    } else null
    val pkg = if (packagedIngredientsJoined != null && packagedConfidence != null && packagedReadable != null) {
      PackagedFoodInfo(
        productName = packagedProductName,
        extractedIngredients = packagedIngredientsJoined.split("|").filter { it.isNotBlank() },
        extractionConfidence = packagedConfidence,
        isReadable = packagedReadable,
      )
    } else null
    return DetectedIngredient(
      id = id,
      normalizedKey = normalizedKey,
      displayName = displayName,
      category = runCatching { IngredientCategory.valueOf(category) }.getOrDefault(IngredientCategory.OTHER),
      confidence = confidence,
      confidenceTier = runCatching { ConfidenceTier.valueOf(confidenceTier) }.getOrDefault(ConfidenceTier.HIGH),
      possibleMatches = possibleMatchesJoined.split("|").filter { it.isNotBlank() },
      freshness = runCatching { FreshnessObservation.valueOf(freshness) }.getOrDefault(FreshnessObservation.UNABLE_TO_ASSESS),
      source = runCatching { DetectionSource.valueOf(source) }.getOrDefault(DetectionSource.MANUAL_ENTRY),
      isSelected = isSelected,
      quantity = quantity,
      unit = unit,
      boundingBoxNormalized = bbox,
      packagedFoodInfo = pkg,
    )
  }
}
