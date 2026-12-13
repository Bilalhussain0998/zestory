package com.example.core.intelligence

import com.example.core.model.AnalyticsFilter
import com.example.core.model.AnalyticsTimeRangePreset
import com.example.core.model.LocalDateHelper
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone
import kotlin.math.max
import kotlin.math.roundToInt

data class ResolvedDateRange(
  val startMillis: Long,
  val endMillis: Long,
  val startDateKey: String,
  val endDateKey: String,
  val dayCount: Int,
  val displayLabel: String,
  val buckets: List<DateBucket>,
)

data class DateBucket(
  val label: String,
  val startMillis: Long,
  val endMillis: Long,
)

object DateRangeResolver {
  private const val ONE_DAY_MS = 86_400_000L

  fun resolve(
    filter: AnalyticsFilter,
    nowMs: Long = System.currentTimeMillis(),
    timeZone: TimeZone = TimeZone.getDefault(),
  ): ResolvedDateRange {
    val todayCal = Calendar.getInstance(timeZone).apply { timeInMillis = nowMs }
    val endTodayMs = endOfDayMillis(todayCal.get(Calendar.YEAR), todayCal.get(Calendar.MONTH), todayCal.get(Calendar.DAY_OF_MONTH), timeZone)
    val startTodayMs = startOfDayMillis(todayCal.get(Calendar.YEAR), todayCal.get(Calendar.MONTH), todayCal.get(Calendar.DAY_OF_MONTH), timeZone)

    val (rawStartMs, rawEndMs, baseLabel) = when (filter.timeRangePreset) {
      AnalyticsTimeRangePreset.TODAY -> Triple(startTodayMs, endTodayMs, "Today")
      AnalyticsTimeRangePreset.LAST_7_DAYS -> {
        val c = Calendar.getInstance(timeZone).apply {
          timeInMillis = startTodayMs
          add(Calendar.DAY_OF_YEAR, -6)
        }
        Triple(c.timeInMillis, endTodayMs, "Last 7 Days")
      }
      AnalyticsTimeRangePreset.LAST_30_DAYS -> {
        val c = Calendar.getInstance(timeZone).apply {
          timeInMillis = startTodayMs
          add(Calendar.DAY_OF_YEAR, -29)
        }
        Triple(c.timeInMillis, endTodayMs, "Last 30 Days")
      }
      AnalyticsTimeRangePreset.LAST_90_DAYS -> {
        val c = Calendar.getInstance(timeZone).apply {
          timeInMillis = startTodayMs
          add(Calendar.DAY_OF_YEAR, -89)
        }
        Triple(c.timeInMillis, endTodayMs, "Last 90 Days")
      }
      AnalyticsTimeRangePreset.THIS_MONTH -> {
        val c = Calendar.getInstance(timeZone).apply {
          timeInMillis = startTodayMs
          set(Calendar.DAY_OF_MONTH, 1)
        }
        Triple(c.timeInMillis, endTodayMs, "This Month")
      }
      AnalyticsTimeRangePreset.PREVIOUS_MONTH -> {
        val startCal = Calendar.getInstance(timeZone).apply {
          timeInMillis = startTodayMs
          add(Calendar.MONTH, -1)
          set(Calendar.DAY_OF_MONTH, 1)
        }
        val maxDay = startCal.getActualMaximum(Calendar.DAY_OF_MONTH)
        val endMs = endOfDayMillis(startCal.get(Calendar.YEAR), startCal.get(Calendar.MONTH), maxDay, timeZone)
        val monthName = SimpleDateFormat("MMM yyyy", Locale.getDefault()).apply { this.timeZone = timeZone }.format(startCal.timeInMillis)
        Triple(startCal.timeInMillis, endMs, monthName)
      }
      AnalyticsTimeRangePreset.CUSTOM -> {
        val sKey = filter.customStartDateKey
        val eKey = filter.customEndDateKey
        val sMs = parseDateKeyToStart(sKey, timeZone) ?: (startTodayMs - 6 * ONE_DAY_MS)
        val eMs = parseDateKeyToEnd(eKey, timeZone) ?: endTodayMs
        val orderedStart = minOf(sMs, eMs)
        val orderedEnd = maxOf(sMs, eMs)
        Triple(orderedStart, orderedEnd, "${keyFromMillis(orderedStart, timeZone)} to ${keyFromMillis(orderedEnd, timeZone)}")
      }
    }

    val startKey = keyFromMillis(rawStartMs, timeZone)
    val endKey = keyFromMillis(rawEndMs, timeZone)
    val days = max(1, (((rawEndMs - rawStartMs + 1L) / ONE_DAY_MS.toDouble())).roundToInt())
    val buckets = buildBuckets(rawStartMs, rawEndMs, days, timeZone)
    val labelWithSpan = if (filter.timeRangePreset == AnalyticsTimeRangePreset.CUSTOM) {
      "$baseLabel ($days day${if (days == 1) "" else "s"})"
    } else {
      "$baseLabel ($startKey to $endKey)"
    }

    return ResolvedDateRange(
      startMillis = rawStartMs,
      endMillis = rawEndMs,
      startDateKey = startKey,
      endDateKey = endKey,
      dayCount = days,
      displayLabel = labelWithSpan,
      buckets = buckets,
    )
  }

  fun previousPeriodComparisonNote(
    current: ResolvedDateRange,
    previousPeriodDayCount: Int? = null,
    timeZone: TimeZone = TimeZone.getDefault(),
  ): String {
    val prevDays = previousPeriodDayCount ?: run {
      val prevEnd = current.startMillis - 1L
      val prevStart = current.startMillis - current.dayCount.toLong() * ONE_DAY_MS
      max(1, (((prevEnd - prevStart) / ONE_DAY_MS) + 1).toInt())
    }
    return if (prevDays != current.dayCount) {
      "Comparison notice: selected window (${current.dayCount}d) differs in length from comparison period (${prevDays}d); totals are not normalized per day (${timeZone.id})."
    } else {
      "Local timezone (${timeZone.id}), ${current.dayCount}-day equal-length window."
    }
  }

  private fun buildBuckets(
    startMillis: Long,
    endMillis: Long,
    totalDays: Int,
    timeZone: TimeZone,
  ): List<DateBucket> {
    val bucketCount = when {
      totalDays <= 1 -> 1
      totalDays <= 10 -> totalDays
      totalDays <= 42 -> 6
      else -> 6
    }
    val span = (endMillis - startMillis).coerceAtLeast(1L)
    val step = span / bucketCount
    val fmt = SimpleDateFormat(if (totalDays <= 10) "EEE" else "M/d", Locale.getDefault()).apply {
      this.timeZone = timeZone
    }
    return (0 until bucketCount).map { idx ->
      val bStart = startMillis + idx * step
      val bEnd = if (idx == bucketCount - 1) endMillis else (startMillis + (idx + 1) * step - 1L)
      val label = if (totalDays <= 1) "Today" else fmt.format(bStart)
      DateBucket(label = label, startMillis = bStart, endMillis = bEnd)
    }
  }

  private fun startOfDayMillis(year: Int, month: Int, day: Int, timeZone: TimeZone): Long =
    Calendar.getInstance(timeZone).apply {
      set(year, month, day, 0, 0, 0)
      set(Calendar.MILLISECOND, 0)
    }.timeInMillis

  private fun endOfDayMillis(year: Int, month: Int, day: Int, timeZone: TimeZone): Long =
    Calendar.getInstance(timeZone).apply {
      set(year, month, day, 23, 59, 59)
      set(Calendar.MILLISECOND, 999)
    }.timeInMillis

  private fun parseDateKeyToStart(dateKey: String?, timeZone: TimeZone): Long? {
    if (dateKey.isNullOrBlank()) return null
    val parts = dateKey.trim().split("-")
    if (parts.size != 3) return null
    val y = parts[0].toIntOrNull() ?: return null
    val m = (parts[1].toIntOrNull() ?: return null) - 1
    val d = parts[2].toIntOrNull() ?: return null
    return startOfDayMillis(y, m, d, timeZone)
  }

  private fun parseDateKeyToEnd(dateKey: String?, timeZone: TimeZone): Long? {
    if (dateKey.isNullOrBlank()) return null
    val parts = dateKey.trim().split("-")
    if (parts.size != 3) return null
    val y = parts[0].toIntOrNull() ?: return null
    val m = (parts[1].toIntOrNull() ?: return null) - 1
    val d = parts[2].toIntOrNull() ?: return null
    return endOfDayMillis(y, m, d, timeZone)
  }

  private fun keyFromMillis(ms: Long, timeZone: TimeZone): String {
    val c = Calendar.getInstance(timeZone).apply { timeInMillis = ms }
    return String.format(
      Locale.US,
      "%04d-%02d-%02d",
      c.get(Calendar.YEAR),
      c.get(Calendar.MONTH) + 1,
      c.get(Calendar.DAY_OF_MONTH),
    )
  }
}
