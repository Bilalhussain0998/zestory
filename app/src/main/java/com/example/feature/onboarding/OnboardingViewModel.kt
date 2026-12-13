package com.example.feature.onboarding

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.core.data.UserPreferencesRepository
import com.example.core.model.DietaryTag
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class OnboardingViewModel(
  private val userPreferencesRepository: UserPreferencesRepository,
) : ViewModel() {

  private val _selectedQuickPreferences = MutableStateFlow<Set<DietaryTag>>(emptySet())
  val selectedQuickPreferences: StateFlow<Set<DietaryTag>> = _selectedQuickPreferences.asStateFlow()

  fun togglePreference(tag: DietaryTag) {
    val current = _selectedQuickPreferences.value
    _selectedQuickPreferences.value = if (tag in current) current - tag else current + tag
  }

  fun finishOnboarding(onFinished: () -> Unit) {
    viewModelScope.launch {
      _selectedQuickPreferences.value.forEach { tag ->
        userPreferencesRepository.toggleStrictDietary(tag)
      }
      userPreferencesRepository.completeOnboarding()
      onFinished()
    }
  }

  fun skipOnboarding(onFinished: () -> Unit) {
    viewModelScope.launch {
      userPreferencesRepository.completeOnboarding()
      onFinished()
    }
  }

  class Factory(
    private val userPreferencesRepository: UserPreferencesRepository,
  ) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T =
      OnboardingViewModel(userPreferencesRepository) as T
  }
}
