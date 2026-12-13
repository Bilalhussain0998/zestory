package com.example.core.intelligence

import com.example.core.model.BehavioralSignalRecord
import com.example.core.model.InferredPreference
import com.example.core.model.PersonalizationConflictRecord
import com.example.core.model.PersonalizedPreferenceExport
import com.example.core.model.SyncConflictStrategy
import com.example.core.model.UserPreferences

data class HouseholdSharedPreferenceView(
  val memberUserId: String,
  val memberDisplayName: String,
  val sharedAllergies: Set<com.example.core.model.AllergyOption>,
  val sharedStrictDiets: Set<com.example.core.model.DietaryTag>,
  val sharedFavoriteCuisines: Set<String>,
  val sharedNotice: String,
)

object PersonalizationExportAndConflictEngine {

  /**
   * Resolves multi-device preference updates safely.
   * Under PRESERVE_STRICTEST_SAFETY_AND_LATEST:
   * - Safety constraints (allergies & strict diets) union conservatively so an offline device never silently erases an allergy!
   * - Other fields use the newest verified modified timestamp.
   */
  fun resolveConflict(
    local: UserPreferences,
    remote: UserPreferences,
    strategy: SyncConflictStrategy = local.privacyAndLearningSettings.conflictStrategy,
    nowMs: Long = System.currentTimeMillis(),
  ): Pair<UserPreferences, List<PersonalizationConflictRecord>> {
    val conflicts = mutableListOf<PersonalizationConflictRecord>()
    val winnerByTime = if (remote.lastModifiedEpochMs > local.lastModifiedEpochMs) remote else local

    val resolved: UserPreferences = when (strategy) {
      SyncConflictStrategy.PREFER_LOCAL -> {
        if (local.allergies != remote.allergies || local.favoriteCuisines != remote.favoriteCuisines) {
          conflicts.add(
            PersonalizationConflictRecord(
              id = "conf_local_$nowMs",
              fieldPath = "user_preferences",
              localSummary = "Local v${local.preferenceVersion}",
              remoteSummary = "Remote v${remote.preferenceVersion}",
              resolvedSummary = "Kept local device preferences",
              strategyApplied = strategy,
              resolvedAtMillis = nowMs,
            ),
          )
        }
        local
      }
      SyncConflictStrategy.PREFER_REMOTE -> {
        if (local.allergies != remote.allergies || local.favoriteCuisines != remote.favoriteCuisines) {
          conflicts.add(
            PersonalizationConflictRecord(
              id = "conf_remote_$nowMs",
              fieldPath = "user_preferences",
              localSummary = "Local v${local.preferenceVersion}",
              remoteSummary = "Remote v${remote.preferenceVersion}",
              resolvedSummary = "Applied remote snapshot",
              strategyApplied = strategy,
              resolvedAtMillis = nowMs,
            ),
          )
        }
        remote
      }
      SyncConflictStrategy.PRESERVE_STRICTEST_SAFETY_AND_LATEST -> {
        val mergedAllergies = local.allergies + remote.allergies
        val mergedStrict = local.strictDietaryTags + remote.strictDietaryTags
        if (local.allergies != remote.allergies) {
          conflicts.add(
            PersonalizationConflictRecord(
              id = "conf_allergy_$nowMs",
              fieldPath = "allergies",
              localSummary = local.allergies.joinToString { it.label }.ifBlank { "None" },
              remoteSummary = remote.allergies.joinToString { it.label }.ifBlank { "None" },
              resolvedSummary = "Merged safely: ${mergedAllergies.joinToString { it.label }.ifBlank { "None" }}",
              strategyApplied = strategy,
              resolvedAtMillis = nowMs,
            ),
          )
        }
        if (local.strictDietaryTags != remote.strictDietaryTags) {
          conflicts.add(
            PersonalizationConflictRecord(
              id = "conf_diet_$nowMs",
              fieldPath = "strictDietaryTags",
              localSummary = local.strictDietaryTags.joinToString { it.label }.ifBlank { "None" },
              remoteSummary = remote.strictDietaryTags.joinToString { it.label }.ifBlank { "None" },
              resolvedSummary = "Merged safely: ${mergedStrict.joinToString { it.label }.ifBlank { "None" }}",
              strategyApplied = strategy,
              resolvedAtMillis = nowMs,
            ),
          )
        }
        if (local.languagePreferences.languageCode != remote.languagePreferences.languageCode) {
          conflicts.add(
            PersonalizationConflictRecord(
              id = "conf_lang_$nowMs",
              fieldPath = "languageCode",
              localSummary = local.languagePreferences.languageCode,
              remoteSummary = remote.languagePreferences.languageCode,
              resolvedSummary = "Latest timestamp (${winnerByTime.languagePreferences.languageCode})",
              strategyApplied = strategy,
              resolvedAtMillis = nowMs,
            ),
          )
        }
        winnerByTime.copy(
          allergies = mergedAllergies,
          strictDietaryTags = mergedStrict,
          preferenceVersion = maxOf(local.preferenceVersion, remote.preferenceVersion) + 1L,
          lastModifiedEpochMs = nowMs,
        )
      }
    }

    return resolved to conflicts
  }

  /**
   * Enforces explicit consent before sharing any personal allergy or cuisine preferences into a household workspace.
   * Budgets, stores, excluded brands, behavioral history, and private cooking notes are NEVER exposed to household members.
   */
  fun filterSharedPreferencesForHousehold(prefs: UserPreferences): HouseholdSharedPreferenceView {
    val priv = prefs.privacyAndLearningSettings
    val allergies = if (priv.shareAllergiesWithHousehold) prefs.allergies else emptySet()
    val strict = if (priv.shareAllergiesWithHousehold) prefs.strictDietaryTags else emptySet()
    val cuisines = if (priv.shareFlexiblePreferencesWithHousehold) prefs.favoriteCuisines else emptySet()
    val notice = when {
      priv.shareAllergiesWithHousehold && priv.shareFlexiblePreferencesWithHousehold ->
        "Sharing allergy safety rules & cuisine preferences with household."
      priv.shareAllergiesWithHousehold ->
        "Sharing allergy & strict dietary rules only; personal preferences remain private."
      else ->
        "All personal preferences & dietary profiles remain private on this device."
    }
    return HouseholdSharedPreferenceView(
      memberUserId = prefs.localUserId,
      memberDisplayName = prefs.preferredName,
      sharedAllergies = allergies,
      sharedStrictDiets = strict,
      sharedFavoriteCuisines = cuisines,
      sharedNotice = notice,
    )
  }

  fun exportPreferences(
    prefs: UserPreferences,
    signals: List<BehavioralSignalRecord>,
    inferred: List<InferredPreference>,
    nowMs: Long = System.currentTimeMillis(),
  ): PersonalizedPreferenceExport {
    val storageMode = if (prefs.privacyAndLearningSettings.localOnlyStorageMode) {
      "Local-First On-Device Storage"
    } else {
      "Cloud Sync Ready (No Live Backend Configured)"
    }
    fun esc(v: String): String = v.replace("\\", "\\\\").replace("\"", "\\\"")

    val json = buildString {
      appendLine("{")
      appendLine("  \"schemaVersion\": 10,")
      appendLine("  \"exportedAtMillis\": $nowMs,")
      appendLine("  \"storageMode\": \"${esc(storageMode)}\",")
      appendLine("  \"preferredName\": \"${esc(prefs.preferredName)}\",")
      appendLine("  \"languageCode\": \"${esc(prefs.languagePreferences.languageCode)}\",")
      appendLine("  \"regionCode\": \"${esc(prefs.regionalPreferences.countryCode)}\",")
      appendLine("  \"measurementSystem\": \"${prefs.localizationPreferences.measurementSystem.name}\",")
      appendLine("  \"temperatureUnit\": \"${prefs.localizationPreferences.temperatureUnit.name}\",")
      appendLine("  \"allergies\": [${prefs.allergies.joinToString(",") { "\"${it.name}\"" }}],")
      appendLine("  \"strictDietaryTags\": [${prefs.strictDietaryTags.joinToString(",") { "\"${it.name}\"" }}],")
      appendLine("  \"flexibleDietaryTags\": [${prefs.flexibleDietaryTags.joinToString(",") { "\"${it.name}\"" }}],")
      appendLine("  \"favoriteCuisines\": [${prefs.favoriteCuisines.joinToString(",") { "\"${esc(it)}\"" }}],")
      appendLine("  \"behavioralLearningEnabled\": ${prefs.privacyAndLearningSettings.behavioralLearningEnabled},")
      appendLine("  \"recordedSignalsCount\": ${signals.size},")
      appendLine("  \"inferredPreferencesCount\": ${inferred.size}")
      append("}")
    }

    val summary = buildString {
      appendLine("Zestory Personalization Summary")
      appendLine("Profile: ${prefs.preferredName} (${if (prefs.isRegisteredAccount) "Local Member Profile" else "Guest Mode"})")
      appendLine("Storage Mode: $storageMode")
      appendLine("Allergies (${prefs.allergies.size}): ${prefs.allergies.joinToString { it.label }.ifBlank { "None" }}")
      appendLine("Strict Diets (${prefs.strictDietaryTags.size}): ${prefs.strictDietaryTags.joinToString { it.label }.ifBlank { "None" }}")
      appendLine("Language & Region: ${prefs.languagePreferences.languageCode.uppercase()} / ${prefs.regionalPreferences.regionDisplayName}")
      appendLine("Units: ${prefs.localizationPreferences.measurementSystem.label}, ${prefs.localizationPreferences.temperatureUnit.symbol}")
      appendLine("Cooking Level: ${prefs.cookingPreferences.skillLevel.label}, Detail: ${prefs.adaptiveCookingPreferences.instructionDetailLevel.label}")
      appendLine("Accessibility: Scale ${(prefs.accessibilityPreferences.textScaleFactor * 100).toInt()}%, High Contrast=${prefs.accessibilityPreferences.highContrastEnabled}, Reduced Motion=${prefs.accessibilityPreferences.reducedMotionEnabled}")
      appendLine("Recorded Learning Signals: ${signals.size} • Active Inferred Tags: ${inferred.count { !it.isSuppressedByUser }}")
    }

    return PersonalizedPreferenceExport(
      exportedAtMillis = nowMs,
      schemaVersion = 10,
      storageModeLabel = storageMode,
      jsonPayload = json,
      humanReadableSummary = summary,
    )
  }
}
