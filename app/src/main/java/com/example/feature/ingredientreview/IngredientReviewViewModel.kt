package com.example.feature.ingredientreview

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import com.example.core.data.ScannerSessionRepository
import com.example.core.model.DetectedIngredient
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import androidx.lifecycle.viewModelScope

data class IngredientReviewUiState(
  val selectedIngredients: List<DetectedIngredient> = emptyList(),
  val needsConfirmationItems: List<DetectedIngredient> = emptyList(),
  val packagedItems: List<DetectedIngredient> = emptyList(),
  val recentlyRemoved: List<DetectedIngredient> = emptyList(),
)

class IngredientReviewViewModel(
  private val sessionRepository: ScannerSessionRepository,
) : ViewModel() {

  val uiState: StateFlow<IngredientReviewUiState> = combine(
    sessionRepository.ingredients,
    sessionRepository.recentlyRemoved,
  ) { all, removed ->
    val selected = all.filter { it.isSelected }
    IngredientReviewUiState(
      selectedIngredients = selected,
      needsConfirmationItems = all.filter { it.possibleMatches.isNotEmpty() && !it.isSelected },
      packagedItems = all.filter { it.packagedFoodInfo != null },
      recentlyRemoved = removed,
    )
  }.stateIn(
    scope = viewModelScope,
    started = SharingStarted.WhileSubscribed(5000),
    initialValue = IngredientReviewUiState(),
  )

  fun addManual(name: String, quantity: String, unit: String) {
    sessionRepository.addManualIngredient(name, quantity, unit)
  }

  fun updateIngredient(id: String, name: String, quantity: String, unit: String) {
    sessionRepository.updateIngredientDetails(id, name, quantity, unit)
  }

  fun confirmMatch(id: String, chosenName: String) {
    sessionRepository.confirmPossibleMatch(id, chosenName)
  }

  fun dismissUncertainMatch(id: String) {
    sessionRepository.dismissUncertainDetection(id)
  }

  fun removeIngredient(id: String) {
    sessionRepository.removeIngredient(id)
  }

  fun restoreRemoved(id: String) {
    sessionRepository.restoreRemovedIngredient(id)
  }

  class Factory(
    private val sessionRepository: ScannerSessionRepository,
  ) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T =
      IngredientReviewViewModel(sessionRepository) as T
  }
}
