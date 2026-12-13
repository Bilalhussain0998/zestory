package com.example.core.intelligence

import com.example.core.model.NotificationDispatchDecision
import com.example.core.model.NotificationPriorityLevel
import com.example.core.model.UnifiedNotificationPreferences
import com.example.core.model.UnifiedNotificationRequest
import java.util.Calendar

object UnifiedNotificationEngine {

  fun isWithinQuietHours(prefs: UnifiedNotificationPreferences, hourOfDay: Int): Boolean {
    if (!prefs.quietHoursEnabled) return false
    val start = prefs.quietStartHour.coerceIn(0, 23)
    val end = prefs.quietEndHour.coerceIn(0, 23)
    return if (start == end) {
      false
    } else if (start < end) {
      hourOfDay in start until end
    } else {
      // Overnight quiet hours e.g. 22:00 .. 07:00
      hourOfDay >= start || hourOfDay < end
    }
  }

  fun evaluateDispatch(
    request: UnifiedNotificationRequest,
    prefs: UnifiedNotificationPreferences,
    deliveredCountToday: Int = 0,
    nowMs: Long = System.currentTimeMillis(),
  ): NotificationDispatchDecision {
    val hour = request.currentHourOfDay ?: Calendar.getInstance().get(Calendar.HOUR_OF_DAY)

    // 1. Category toggle check
    val categoryEnabled = when (request.category.uppercase()) {
      "EXPIRY", "FRESHNESS" -> prefs.expiryRemindersEnabled
      "LOW_STOCK" -> prefs.lowStockRemindersEnabled
      "MEAL_PREP" -> prefs.mealPrepRemindersEnabled
      "CALENDAR", "TASK" -> prefs.calendarTaskRemindersEnabled
      "SHOPPING" -> prefs.shoppingListRemindersEnabled
      "HOUSEHOLD" -> prefs.householdUpdatesEnabled
      "RECIPE_SUGGESTION" -> prefs.recipeSuggestionAlertsEnabled
      "INSIGHT" -> prefs.kitchenInsightAlertsEnabled
      else -> true
    }
    if (!categoryEnabled) {
      return NotificationDispatchDecision(false, "Category '${request.category}' disabled in preferences")
    }

    // 2. Per-household mute check
    if (request.householdId != null && request.householdId in prefs.householdMutedIds) {
      return NotificationDispatchDecision(false, "Notifications muted for household ${request.householdId}")
    }

    // 3. Category snooze check
    val snoozedUntil = prefs.snoozedCategoriesUntilMillis[request.category.uppercase()]
    if (snoozedUntil != null && snoozedUntil > nowMs) {
      return NotificationDispatchDecision(false, "Category '${request.category}' snoozed")
    }

    // 4. Priority threshold filter
    val priorityOk = when (prefs.priorityFilter) {
      NotificationPriorityLevel.ALL -> true
      NotificationPriorityLevel.IMPORTANT_AND_URGENT ->
        request.priority == NotificationPriorityLevel.IMPORTANT_AND_URGENT ||
          request.priority == NotificationPriorityLevel.URGENT_ONLY
      NotificationPriorityLevel.URGENT_ONLY ->
        request.priority == NotificationPriorityLevel.URGENT_ONLY
    }
    if (!priorityOk) {
      return NotificationDispatchDecision(false, "Filtered out by priority setting (${prefs.priorityFilter.label})")
    }

    // 5. Quiet hours (allow critical urgent-only expiry warnings only if user didn't mute; quiet hours suppress non-urgent alerts)
    if (isWithinQuietHours(prefs, hour) && request.priority != NotificationPriorityLevel.URGENT_ONLY) {
      return NotificationDispatchDecision(false, "Suppressed during quiet hours (${prefs.quietStartHour}:00–${prefs.quietEndHour}:00)")
    }

    // 6. Daily frequency cap
    if (deliveredCountToday >= prefs.maxNotificationsPerDay) {
      return NotificationDispatchDecision(false, "Daily notification limit (${prefs.maxNotificationsPerDay}) reached")
    }

    return NotificationDispatchDecision(shouldDeliver = true)
  }
}
