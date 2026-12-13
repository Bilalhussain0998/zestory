package com.example.core.cooking

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.RingtoneManager
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import java.util.concurrent.ConcurrentHashMap

object CookingNotificationHelper {
  private const val DEDUP_WINDOW_MS = 8_000L
  private val recentlyNotifiedTimerIds = ConcurrentHashMap<String, Long>()

  const val CHANNEL_ID = "zestory_cooking_timers"
  private const val CHANNEL_NAME = "Cooking Timers"
  const val EXTRA_TIMER_ID = "extra_timer_id"
  const val EXTRA_TIMER_LABEL = "extra_timer_label"
  const val EXTRA_STEP_NUMBER = "extra_step_number"
  const val EXTRA_RECIPE_TITLE = "extra_recipe_title"
  const val EXTRA_SOUND_ENABLED = "extra_sound_enabled"
  const val EXTRA_VIBRATION_ENABLED = "extra_vibration_enabled"
  const val EXTRA_HIDE_LOCKSCREEN_DETAILS = "extra_hide_lockscreen_details"

  fun ensureChannel(context: Context) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      val mgr = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
      if (mgr.getNotificationChannel(CHANNEL_ID) == null) {
        val channel = NotificationChannel(
          CHANNEL_ID,
          CHANNEL_NAME,
          NotificationManager.IMPORTANCE_HIGH,
        ).apply {
          description = "Alerts when a Zestory cooking timer finishes."
          enableVibration(true)
        }
        mgr.createNotificationChannel(channel)
      }
    }
  }

  fun hasNotificationPermission(context: Context): Boolean {
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
      ContextCompat.checkSelfPermission(
        context,
        android.Manifest.permission.POST_NOTIFICATIONS,
      ) == PackageManager.PERMISSION_GRANTED
    } else {
      true
    }
  }

  fun scheduleTimerAlarm(
    context: Context,
    timerId: String,
    label: String,
    stepNumber: Int?,
    recipeTitle: String,
    triggerAtEpochMs: Long,
    soundEnabled: Boolean,
    vibrationEnabled: Boolean,
    hideSensitiveDetailsOnLockScreen: Boolean = true,
  ) {
    runCatching {
      val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
      val pending = buildTimerPendingIntent(
        context = context,
        timerId = timerId,
        label = label,
        stepNumber = stepNumber,
        recipeTitle = recipeTitle,
        soundEnabled = soundEnabled,
        vibrationEnabled = vibrationEnabled,
        hideSensitiveDetailsOnLockScreen = hideSensitiveDetailsOnLockScreen,
      )
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        if (alarmManager.canScheduleExactAlarms()) {
          alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtEpochMs, pending)
        } else {
          alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtEpochMs, pending)
        }
      } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
        alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtEpochMs, pending)
      } else {
        alarmManager.setExact(AlarmManager.RTC_WAKEUP, triggerAtEpochMs, pending)
      }
    }
  }

  fun cancelTimerAlarm(context: Context, timerId: String) {
    runCatching {
      val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
      val intent = Intent(context, CookingTimerBroadcastReceiver::class.java)
      val pending = PendingIntent.getBroadcast(
        context,
        timerId.hashCode(),
        intent,
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
      )
      alarmManager.cancel(pending)
    }
  }

  fun postTimerFinishedNotification(
    context: Context,
    timerId: String,
    label: String,
    stepNumber: Int?,
    recipeTitle: String,
    soundEnabled: Boolean,
    vibrationEnabled: Boolean,
    hideSensitiveDetailsOnLockScreen: Boolean = true,
  ): Boolean {
    val nowMs = System.currentTimeMillis()
    val prevMs = recentlyNotifiedTimerIds[timerId]
    if (prevMs != null && (nowMs - prevMs) < DEDUP_WINDOW_MS) {
      return false
    }
    recentlyNotifiedTimerIds[timerId] = nowMs
    // Prune stale dedup entries to keep memory bounded
    if (recentlyNotifiedTimerIds.size > 32) {
      recentlyNotifiedTimerIds.entries.removeIf { (nowMs - it.value) > DEDUP_WINDOW_MS * 4 }
    }
    ensureChannel(context)
    if (vibrationEnabled) {
      triggerTimerVibration(context)
    }
    if (!hasNotificationPermission(context)) {
      return false
    }
    return runCatching {
      val stepSuffix = stepNumber?.let { " (Step $it)" }.orEmpty()
      val builder = NotificationCompat.Builder(context, CHANNEL_ID)
        .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
        .setContentTitle("Timer Done: $label$stepSuffix")
        .setContentText("Your cooking timer for $recipeTitle has finished.")
        .setPriority(NotificationCompat.PRIORITY_HIGH)
        .setAutoCancel(true)

      if (hideSensitiveDetailsOnLockScreen) {
        val publicNotif = NotificationCompat.Builder(context, CHANNEL_ID)
          .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
          .setContentTitle("Zestory Kitchen Timer")
          .setContentText("A cooking timer has finished.")
          .setPriority(NotificationCompat.PRIORITY_HIGH)
          .build()
        builder
          .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
          .setPublicVersion(publicNotif)
      } else {
        builder.setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
      }

      if (soundEnabled) {
        val alarmSound = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
          ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
        builder.setSound(alarmSound)
      } else {
        builder.setSilent(true)
      }

      NotificationManagerCompat.from(context).notify(timerId.hashCode(), builder.build())
      true
    }.getOrDefault(false)
  }

  fun triggerTimerVibration(context: Context) {
    runCatching {
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        val vm = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
        vm?.defaultVibrator?.vibrate(VibrationEffect.createOneShot(450, VibrationEffect.DEFAULT_AMPLITUDE))
      } else {
        @Suppress("DEPRECATION")
        val v = context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
          v?.vibrate(VibrationEffect.createOneShot(450, VibrationEffect.DEFAULT_AMPLITUDE))
        }
      }
    }
  }

  private fun buildTimerPendingIntent(
    context: Context,
    timerId: String,
    label: String,
    stepNumber: Int?,
    recipeTitle: String,
    soundEnabled: Boolean,
    vibrationEnabled: Boolean,
    hideSensitiveDetailsOnLockScreen: Boolean = true,
  ): PendingIntent {
    val intent = Intent(context, CookingTimerBroadcastReceiver::class.java).apply {
      putExtra(EXTRA_TIMER_ID, timerId)
      putExtra(EXTRA_TIMER_LABEL, label)
      putExtra(EXTRA_STEP_NUMBER, stepNumber ?: -1)
      putExtra(EXTRA_RECIPE_TITLE, recipeTitle)
      putExtra(EXTRA_SOUND_ENABLED, soundEnabled)
      putExtra(EXTRA_VIBRATION_ENABLED, vibrationEnabled)
      putExtra(EXTRA_HIDE_LOCKSCREEN_DETAILS, hideSensitiveDetailsOnLockScreen)
    }
    return PendingIntent.getBroadcast(
      context,
      timerId.hashCode(),
      intent,
      PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )
  }
}

class CookingTimerBroadcastReceiver : BroadcastReceiver() {
  override fun onReceive(context: Context, intent: Intent) {
    val timerId = intent.getStringExtra(CookingNotificationHelper.EXTRA_TIMER_ID) ?: return
    val label = intent.getStringExtra(CookingNotificationHelper.EXTRA_TIMER_LABEL) ?: "Cooking Timer"
    val stepNumRaw = intent.getIntExtra(CookingNotificationHelper.EXTRA_STEP_NUMBER, -1)
    val stepNumber = if (stepNumRaw > 0) stepNumRaw else null
    val recipeTitle = intent.getStringExtra(CookingNotificationHelper.EXTRA_RECIPE_TITLE) ?: "Zestory Recipe"
    val sound = intent.getBooleanExtra(CookingNotificationHelper.EXTRA_SOUND_ENABLED, true)
    val vibration = intent.getBooleanExtra(CookingNotificationHelper.EXTRA_VIBRATION_ENABLED, true)
    val hideLockscreen = intent.getBooleanExtra(CookingNotificationHelper.EXTRA_HIDE_LOCKSCREEN_DETAILS, true)

    CookingNotificationHelper.postTimerFinishedNotification(
      context = context,
      timerId = timerId,
      label = label,
      stepNumber = stepNumber,
      recipeTitle = recipeTitle,
      soundEnabled = sound,
      vibrationEnabled = vibration,
      hideSensitiveDetailsOnLockScreen = hideLockscreen,
    )
  }
}
