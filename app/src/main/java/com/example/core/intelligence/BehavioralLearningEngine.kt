package com.example.core.intelligence

import com.example.core.model.BehavioralSignalRecord
import com.example.core.model.BehavioralSignalType
import com.example.core.model.InferredPreference
import com.example.core.model.PrivacyAndLearningSettings
import kotlin.math.exp

/**
 * Interprets allowed behavioral interactions into inspectable, user-editable inferred preferences.
 * Strict rule: behavioral inferences NEVER represent or override allergies or strict dietary restrictions.
 */
object BehavioralLearningEngine {

  private const val ONE_DAY_MS = 86_400_000.0

  fun deriveInferredPreferences(
    signals: List<BehavioralSignalRecord>,
    existingInferred: List<InferredPreference> = emptyList(),
    settings: PrivacyAndLearningSettings = PrivacyAndLearningSettings(),
    nowMs: Long = System.currentTimeMillis(),
  ): List<InferredPreference> {
    if (!settings.behavioralLearningEnabled) {
      // Respect user disable toggle immediately — return only pinned items if any
      return existingInferred.filter { it.isPinnedByUser && !it.isSuppressedByUser }
    }

    val existingById = existingInferred.associateBy { it.id }
    val accScore = mutableMapOf<String, Double>()
    val accSupport = mutableMapOf<String, Int>()
    val labelMap = mutableMapOf<String, Triple<String, String, String>>() // id -> (domain, key, displayLabel)

    signals.forEach { signal ->
      val ageDays = ((nowMs - signal.recordedAtMillis).coerceAtLeast(0L) / ONE_DAY_MS)
      val decay = exp(-ageDays / 21.0) // smooth 3-week half-style decay
      val effectiveWeight = signal.weight * decay

      // Cuisine affinity inference
      signal.cuisine?.trim()?.takeIf { it.isNotBlank() }?.let { cuisine ->
        val key = cuisine.lowercase()
        val id = "inf_cuisine_$key"
        accScore[id] = (accScore[id] ?: 0.0) + effectiveWeight
        accSupport[id] = (accSupport[id] ?: 0) + 1
        labelMap[id] = Triple("cuisine", cuisine, cuisine)
      }

      // Meal type affinity inference
      signal.mealType?.let { meal ->
        val id = "inf_meal_${meal.name.lowercase()}"
        accScore[id] = (accScore[id] ?: 0.0) + effectiveWeight * 0.85
        accSupport[id] = (accSupport[id] ?: 0) + 1
        labelMap[id] = Triple("meal_type", meal.name, meal.label)
      }

      // Ingredient affinity inference
      if (signal.signalType == BehavioralSignalType.INGREDIENT_USED || signal.signalType == BehavioralSignalType.SEARCH_QUERY) {
        val cleanKey = signal.targetKey.trim().lowercase()
        if (cleanKey.isNotBlank()) {
          val id = "inf_ingredient_$cleanKey"
          accScore[id] = (accScore[id] ?: 0.0) + effectiveWeight * 0.75
          accSupport[id] = (accSupport[id] ?: 0) + 1
          labelMap[id] = Triple("ingredient", cleanKey, signal.targetLabel.ifBlank { cleanKey })
        }
      }

      // Quick-cooking preference inference
      signal.durationMinutes?.let { mins ->
        if (mins <= 25 && signal.weight > 0) {
          val id = "inf_duration_quick25"
          accScore[id] = (accScore[id] ?: 0.0) + effectiveWeight * 0.65
          accSupport[id] = (accSupport[id] ?: 0) + 1
          labelMap[id] = Triple("duration", "25", "Under 25 min meals")
        }
      }
    }

    val derived = accScore.entries.mapNotNull { (id, score) ->
      val meta = labelMap[id] ?: return@mapNotNull null
      val prev = existingById[id]
      if (prev?.isSuppressedByUser == true) return@mapNotNull prev
      val roundedScore = kotlin.math.round(score * 100.0) / 100.0
      if (roundedScore <= 0.25 && prev?.isPinnedByUser != true) return@mapNotNull null
      InferredPreference(
        id = id,
        domain = meta.first,
        key = meta.second,
        displayLabel = meta.third,
        score = roundedScore,
        supportCount = accSupport[id] ?: 1,
        isSuppressedByUser = prev?.isSuppressedByUser ?: false,
        isPinnedByUser = prev?.isPinnedByUser ?: false,
        updatedAtMillis = nowMs,
      )
    }

    val pinnedUnmatched = existingInferred.filter { old ->
      old.isPinnedByUser && !old.isSuppressedByUser && derived.none { it.id == old.id }
    }

    return (derived + pinnedUnmatched)
      .sortedWith(compareByDescending<InferredPreference> { it.isPinnedByUser }.thenByDescending { it.score })
  }
}
