package com.example.core.cooking

import android.content.Context
import com.example.core.model.CookingTimer
import com.example.core.model.TimerHistoryEvent
import com.example.core.model.TimerHistoryEventType
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Reliable wall-clock-backed Multi-Timer Controller.
 *
 * Uses targetEndEpochMs timestamps rather than relying solely on in-memory increments so
 * timers stay accurate across backgrounding, screen sleep, and Room restoration.
 */
class CookingTimerController(
  private val appContext: Context? = null,
  private val clockMs: () -> Long = { System.currentTimeMillis() },
  private val startBackgroundTicker: Boolean = true,
) {
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
  private val _timers = MutableStateFlow<List<CookingTimer>>(emptyList())
  val timers: StateFlow<List<CookingTimer>> = _timers.asStateFlow()

  private val _timerHistory = MutableStateFlow<List<TimerHistoryEvent>>(emptyList())
  val timerHistory: StateFlow<List<TimerHistoryEvent>> = _timerHistory.asStateFlow()

  private val _justCompletedTimer = MutableStateFlow<CookingTimer?>(null)
  val justCompletedTimer: StateFlow<CookingTimer?> = _justCompletedTimer.asStateFlow()

  private var activeSessionRecipeTitle: String = "Zestory Recipe"
  private var soundEnabled: Boolean = true
  private var vibrationEnabled: Boolean = true
  @Volatile
  var hideSensitiveDetailsOnLockScreen: Boolean = true
  private var tickerJob: Job? = null

  private var onTimersChangedListener: ((List<CookingTimer>) -> Unit)? = null

  init {
    if (startBackgroundTicker && _timers.value.any { it.isRunning && !it.isCompleted }) {
      ensureTickerRunning()
    }
  }

  fun attachPersistenceListener(listener: (List<CookingTimer>) -> Unit) {
    onTimersChangedListener = listener
  }

  fun updatePreferences(
    recipeTitle: String,
    sound: Boolean,
    vibration: Boolean,
    hideLockScreenDetails: Boolean = hideSensitiveDetailsOnLockScreen,
  ) {
    activeSessionRecipeTitle = recipeTitle.ifBlank { activeSessionRecipeTitle }
    soundEnabled = sound
    vibrationEnabled = vibration
    hideSensitiveDetailsOnLockScreen = hideLockScreenDetails
  }

  fun restoreTimers(restored: List<CookingTimer>) {
    val now = clockMs()
    val reconciled = restored.map { t ->
      if (t.isRunning && t.targetEndEpochMs != null) {
        val rem = ((t.targetEndEpochMs - now) / 1000L).toInt().coerceAtLeast(0)
        if (rem == 0) {
          t.copy(remainingSeconds = 0, isRunning = false, isCompleted = true, completedAtMillis = now)
        } else {
          t.copy(remainingSeconds = rem)
        }
      } else t
    }
    _timers.value = reconciled
    if (reconciled.any { it.isRunning }) {
      ensureTickerRunning()
    }
  }

  fun clearSessionTimers(sessionId: String? = null) {
    val toCancel = if (sessionId == null) _timers.value else _timers.value.filter { it.sessionId == sessionId }
    toCancel.forEach { t ->
      appContext?.let { CookingNotificationHelper.cancelTimerAlarm(it, t.id) }
    }
    _timers.update { list -> if (sessionId == null) emptyList() else list.filterNot { it.sessionId == sessionId } }
    notifyPersist()
  }

  fun hasActiveStepTimer(sessionId: String, stepNumber: Int): Boolean =
    _timers.value.any { it.sessionId == sessionId && it.stepNumber == stepNumber && !it.isCompleted }

  /**
   * Starts a timer with explicit user action. Prevents creating duplicate non-completed timers
   * for the same recipe step unless user chooses a distinct custom label.
   */
  fun startTimer(
    sessionId: String,
    label: String,
    durationSeconds: Int,
    stepNumber: Int? = null,
    stepTitle: String? = null,
    preventDuplicateForStep: Boolean = true,
  ): CookingTimer {
    val cleanDuration = durationSeconds.coerceIn(5, 24 * 3600)
    val cleanLabel = label.trim().ifBlank {
      stepNumber?.let { "Step $it Timer" } ?: "Custom Timer"
    }

    if (preventDuplicateForStep && stepNumber != null) {
      val existing = _timers.value.firstOrNull {
        it.sessionId == sessionId && it.stepNumber == stepNumber && !it.isCompleted
      }
      if (existing != null) {
        // Resume if paused rather than creating a duplicate
        return if (!existing.isRunning) {
          resumeTimer(existing.id) ?: existing
        } else {
          existing
        }
      }
    }

    val now = clockMs()
    val endEpoch = now + (cleanDuration * 1000L)
    val newTimer = CookingTimer(
      id = "tmr_${UUID.randomUUID().toString().take(8)}",
      sessionId = sessionId,
      label = cleanLabel,
      stepNumber = stepNumber,
      stepTitle = stepTitle,
      remainingSeconds = cleanDuration,
      totalSeconds = cleanDuration,
      isRunning = true,
      isCompleted = false,
      targetEndEpochMs = endEpoch,
      createdAtMillis = now,
    )

    _timers.update { it + newTimer }
    appendHistory(newTimer, TimerHistoryEventType.STARTED, "Started $cleanLabel (${formatClock(cleanDuration)})")
    scheduleSystemAlarm(newTimer)
    ensureTickerRunning()
    notifyPersist()
    return newTimer
  }

  fun pauseTimer(timerId: String): CookingTimer? {
    val now = clockMs()
    var updated: CookingTimer? = null
    _timers.update { list ->
      list.map { t ->
        if (t.id == timerId && t.isRunning && !t.isCompleted) {
          val rem = if (t.targetEndEpochMs != null) {
            ((t.targetEndEpochMs - now) / 1000L).toInt().coerceAtLeast(1)
          } else {
            t.remainingSeconds
          }
          t.copy(remainingSeconds = rem, isRunning = false, targetEndEpochMs = null).also { updated = it }
        } else t
      }
    }
    updated?.let { t ->
      appContext?.let { CookingNotificationHelper.cancelTimerAlarm(it, t.id) }
      appendHistory(t, TimerHistoryEventType.PAUSED, "Paused with ${formatClock(t.remainingSeconds)} left")
      notifyPersist()
    }
    return updated
  }

  fun resumeTimer(timerId: String): CookingTimer? {
    val now = clockMs()
    var updated: CookingTimer? = null
    _timers.update { list ->
      list.map { t ->
        if (t.id == timerId && !t.isRunning && !t.isCompleted && t.remainingSeconds > 0) {
          val endEpoch = now + (t.remainingSeconds * 1000L)
          t.copy(isRunning = true, targetEndEpochMs = endEpoch).also { updated = it }
        } else t
      }
    }
    updated?.let { t ->
      scheduleSystemAlarm(t)
      ensureTickerRunning()
      appendHistory(t, TimerHistoryEventType.RESUMED, "Resumed (${formatClock(t.remainingSeconds)} left)")
      notifyPersist()
    }
    return updated
  }

  fun toggleTimerRunning(timerId: String) {
    val target = _timers.value.firstOrNull { it.id == timerId } ?: return
    if (target.isRunning) pauseTimer(timerId) else resumeTimer(timerId)
  }

  fun adjustTimer(timerId: String, deltaSeconds: Int): CookingTimer? {
    val now = clockMs()
    var updated: CookingTimer? = null
    _timers.update { list ->
      list.map { t ->
        if (t.id == timerId) {
          val baseRem = if (t.isRunning && t.targetEndEpochMs != null) {
            ((t.targetEndEpochMs - now) / 1000L).toInt().coerceAtLeast(0)
          } else {
            t.remainingSeconds
          }
          val nextRem = (baseRem + deltaSeconds).coerceAtLeast(10)
          val nextEnd = if (t.isRunning) now + (nextRem * 1000L) else null
          t.copy(
            remainingSeconds = nextRem,
            totalSeconds = maxOf(t.totalSeconds, nextRem),
            isCompleted = false,
            targetEndEpochMs = nextEnd,
            completedAtMillis = null,
          ).also { updated = it }
        } else t
      }
    }
    updated?.let { t ->
      if (t.isRunning) {
        scheduleSystemAlarm(t)
        ensureTickerRunning()
      }
      val sign = if (deltaSeconds >= 0) "+" else ""
      appendHistory(t, TimerHistoryEventType.ADJUSTED, "Adjusted ${sign}${deltaSeconds}s (now ${formatClock(t.remainingSeconds)})")
      notifyPersist()
    }
    return updated
  }

  fun cancelTimer(timerId: String) {
    val target = _timers.value.firstOrNull { it.id == timerId } ?: return
    appContext?.let { CookingNotificationHelper.cancelTimerAlarm(it, timerId) }
    _timers.update { list -> list.filterNot { it.id == timerId } }
    appendHistory(target, TimerHistoryEventType.CANCELLED, "Cancelled ${target.label}")
    notifyPersist()
  }

  /**
   * Synchronizes all running timers against wall-clock time; called every second while timers run,
   * on foreground resume, or directly in deterministic JVM tests.
   */
  fun tickNow(nowMs: Long = clockMs()) {
    var newlyFinished: CookingTimer? = null
    var anyChanged = false
    _timers.update { list ->
      list.map { t ->
        if (t.isRunning && !t.isCompleted) {
          val target = t.targetEndEpochMs ?: (nowMs + t.remainingSeconds * 1000L)
          val rem = ((target - nowMs) / 1000L).toInt().coerceAtLeast(0)
          if (rem == 0) {
            val done = t.copy(remainingSeconds = 0, isRunning = false, isCompleted = true, completedAtMillis = nowMs)
            newlyFinished = done
            anyChanged = true
            done
          } else if (rem != t.remainingSeconds) {
            anyChanged = true
            t.copy(remainingSeconds = rem, targetEndEpochMs = target)
          } else t
        } else t
      }
    }
    newlyFinished?.let { finished ->
      _justCompletedTimer.value = finished
      appendHistory(finished, TimerHistoryEventType.COMPLETED, "${finished.label} completed")
      appContext?.let { ctx ->
        CookingNotificationHelper.postTimerFinishedNotification(
          context = ctx,
          timerId = finished.id,
          label = finished.label,
          stepNumber = finished.stepNumber,
          recipeTitle = activeSessionRecipeTitle,
          soundEnabled = soundEnabled,
          vibrationEnabled = vibrationEnabled,
          hideSensitiveDetailsOnLockScreen = hideSensitiveDetailsOnLockScreen,
        )
      }
      notifyPersist()
    } ?: run {
      if (anyChanged) notifyPersist()
    }
  }

  fun acknowledgeCompletedTimer() {
    _justCompletedTimer.value = null
  }

  private fun ensureTickerRunning() {
    if (!startBackgroundTicker) return
    if (tickerJob?.isActive == true) return
    if (_timers.value.none { it.isRunning && !it.isCompleted }) return
    tickerJob = scope.launch {
      while (_timers.value.any { it.isRunning && !it.isCompleted }) {
        delay(1000L)
        if (_timers.value.any { it.isRunning && !it.isCompleted }) {
          tickNow()
        }
      }
    }
  }

  private fun scheduleSystemAlarm(timer: CookingTimer) {
    val end = timer.targetEndEpochMs ?: return
    appContext?.let { ctx ->
      CookingNotificationHelper.scheduleTimerAlarm(
        context = ctx,
        timerId = timer.id,
        label = timer.label,
        stepNumber = timer.stepNumber,
        recipeTitle = activeSessionRecipeTitle,
        triggerAtEpochMs = end,
        soundEnabled = soundEnabled,
        vibrationEnabled = vibrationEnabled,
      )
    }
  }

  private fun appendHistory(timer: CookingTimer, type: TimerHistoryEventType, detail: String) {
    val event = TimerHistoryEvent(
      id = "the_${UUID.randomUUID().toString().take(8)}",
      timerId = timer.id,
      timerLabel = timer.label,
      stepNumber = timer.stepNumber,
      eventType = type,
      detail = detail,
      occurredAtMillis = clockMs(),
    )
    _timerHistory.update { (listOf(event) + it).take(50) }
  }

  private fun notifyPersist() {
    onTimersChangedListener?.invoke(_timers.value)
  }

  fun shutdown() {
    tickerJob?.cancel()
  }

  companion object {
    fun formatClock(totalSeconds: Int): String {
      val safe = totalSeconds.coerceAtLeast(0)
      val h = safe / 3600
      val m = (safe % 3600) / 60
      val s = safe % 60
      return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%02d:%02d".format(m, s)
    }
  }
}
