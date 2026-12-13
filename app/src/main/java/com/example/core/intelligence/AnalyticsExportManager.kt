package com.example.core.intelligence

import android.content.Context
import android.content.Intent
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import androidx.core.content.FileProvider
import com.example.core.household.HouseholdPermissionEngine
import com.example.core.model.AnalyticsReportScope
import com.example.core.model.DataCompletenessLevel
import com.example.core.model.ExportedReportPayload
import com.example.core.model.Household
import com.example.core.model.HouseholdMember
import com.example.core.model.KitchenPermission
import com.example.core.model.ReportSection
import com.example.core.model.TransparentMetric
import com.example.core.model.UnifiedKitchenAnalyticsSnapshot
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class ReportExportFormat(val label: String, val mimeType: String, val extension: String) {
  CSV("CSV Spreadsheet", "text/csv", "csv"),
  PDF("PDF Summary Report", "application/pdf", "pdf"),
  SUMMARY_TEXT("Formatted Text Summary", "text/plain", "txt"),
}

/**
 * Generates permission-filtered, transparent analytics exports (CSV, native PdfDocument, and Share Sheet intents).
 * Clearly flags incomplete records, excluded units, and non-verified predictions/estimates.
 */
object AnalyticsExportManager {

  fun buildPayload(
    scope: AnalyticsReportScope,
    snapshot: UnifiedKitchenAnalyticsSnapshot,
    activeHousehold: Household?,
    currentMember: HouseholdMember?,
    nowMs: Long = System.currentTimeMillis(),
  ): ExportedReportPayload {
    val isHousehold = activeHousehold != null
    val canExport = !isHousehold || HouseholdPermissionEngine.checkPermission(currentMember, activeHousehold, KitchenPermission.EXPORT_DATA).allowed
    val canViewInventory = !isHousehold || HouseholdPermissionEngine.checkPermission(currentMember, activeHousehold, KitchenPermission.VIEW_INVENTORY).allowed
    val canViewShopping = !isHousehold || HouseholdPermissionEngine.checkPermission(currentMember, activeHousehold, KitchenPermission.VIEW_SHOPPING).allowed
    val canViewMealPlan = !isHousehold || HouseholdPermissionEngine.checkPermission(currentMember, activeHousehold, KitchenPermission.VIEW_MEAL_PLAN).allowed
    val canViewTasks = !isHousehold || HouseholdPermissionEngine.checkPermission(currentMember, activeHousehold, KitchenPermission.VIEW_TASKS).allowed

    val unauthorizedNotes = mutableListOf<String>()
    val warnings = mutableListOf<String>()
    val sections = mutableListOf<ReportSection>()

    if (isHousehold && !canExport) {
      unauthorizedNotes.add("Household data export requires Administrator/Owner or granted EXPORT_DATA permission.")
    }

    fun collectWarnings(metric: TransparentMetric<*>) {
      if (metric.completeness != DataCompletenessLevel.COMPLETE) {
        val detail = "${metric.label}: ${metric.completeness.label}" +
          if (metric.excludedRecordCount > 0) " (${metric.excludedRecordCount} excluded)" else ""
        if (detail !in warnings) warnings.add(detail)
      }
    }

    val includeAll = scope == AnalyticsReportScope.EXECUTIVE_SUMMARY || scope == AnalyticsReportScope.DATE_RANGE_FULL

    if (canExport && canViewInventory && (includeAll || scope == AnalyticsReportScope.INVENTORY_SUMMARY)) {
      val inv = snapshot.inventory
      val fresh = snapshot.freshness
      listOf(
        inv.totalActiveItems,
        inv.totalActiveBatches,
        inv.utilizationRatePercent,
        inv.lowStockItemsCount,
        fresh.approachingRecordedDateCount,
        fresh.inspectionOrReviewNeededCount,
      ).forEach(::collectWarnings)

      sections.add(
        ReportSection(
          heading = "Inventory & Freshness",
          rows = listOf(
            inv.totalActiveItems.label to "${inv.totalActiveItems.displayValue} (${inv.totalActiveItems.nature.badgeText})",
            inv.totalActiveBatches.label to inv.totalActiveBatches.displayValue,
            inv.utilizationRatePercent.label to inv.utilizationRatePercent.displayValue,
            inv.lowStockItemsCount.label to inv.lowStockItemsCount.displayValue,
            fresh.approachingRecordedDateCount.label to fresh.approachingRecordedDateCount.displayValue,
            fresh.inspectionOrReviewNeededCount.label to fresh.inspectionOrReviewNeededCount.displayValue,
          ),
        ),
      )
      if (inv.unmeasuredOrIncompatibleNote != null) warnings.add(inv.unmeasuredOrIncompatibleNote)
    } else if (!canViewInventory) {
      unauthorizedNotes.add("Inventory section excluded (missing VIEW_INVENTORY permission).")
    }

    if (canExport && canViewShopping && (includeAll || scope == AnalyticsReportScope.SHOPPING_SUMMARY)) {
      val shop = snapshot.shopping
      listOf(
        shop.purchaseCount,
        shop.activeShoppingCompletionPercent,
        shop.plannedVsPurchasedRatePercent,
        shop.recordedSpendingTotal,
      ).forEach(::collectWarnings)

      sections.add(
        ReportSection(
          heading = "Shopping & Spending",
          rows = listOf(
            shop.purchaseCount.label to shop.purchaseCount.displayValue,
            shop.activeShoppingCompletionPercent.label to shop.activeShoppingCompletionPercent.displayValue,
            shop.plannedVsPurchasedRatePercent.label to shop.plannedVsPurchasedRatePercent.displayValue,
            shop.recordedSpendingTotal.label to "${shop.recordedSpendingTotal.displayValue} (${shop.recordedSpendingTotal.nature.badgeText})",
          ),
        ),
      )
    } else if (!canViewShopping && (includeAll || scope == AnalyticsReportScope.SHOPPING_SUMMARY)) {
      unauthorizedNotes.add("Shopping section excluded (missing VIEW_SHOPPING permission).")
    }

    if (canExport && canViewMealPlan && includeAll) {
      val mp = snapshot.mealPlanning
      val rec = snapshot.recipes
      listOf(mp.plannedMealsCount, mp.completedMealsCount, mp.planningConsistencyPercent, rec.recipesCookedCount).forEach(::collectWarnings)
      sections.add(
        ReportSection(
          heading = "Recipes & Meal Planning",
          rows = listOf(
            rec.recipesCookedCount.label to rec.recipesCookedCount.displayValue,
            rec.averageCookTimeMinutes.label to rec.averageCookTimeMinutes.displayValue,
            mp.plannedMealsCount.label to mp.plannedMealsCount.displayValue,
            mp.completedMealsCount.label to mp.completedMealsCount.displayValue,
            mp.planningConsistencyPercent.label to mp.planningConsistencyPercent.displayValue,
            mp.leftoverUtilizationPercent.label to mp.leftoverUtilizationPercent.displayValue,
          ),
        ),
      )
    }

    if (canExport && canViewInventory && (includeAll || scope == AnalyticsReportScope.FOOD_WASTE_REPORT)) {
      val fw = snapshot.foodWaste
      listOf(fw.confirmedWasteRecordsCount, fw.avoidableWasteCount, fw.measuredFinancialLoss).forEach(::collectWarnings)
      val rows = mutableListOf(
        fw.confirmedWasteRecordsCount.label to fw.confirmedWasteRecordsCount.displayValue,
        fw.avoidableWasteCount.label to fw.avoidableWasteCount.displayValue,
        fw.wastePreventedActionsCount.label to fw.wastePreventedActionsCount.displayValue,
        fw.measuredFinancialLoss.label to "${fw.measuredFinancialLoss.displayValue} (${fw.measuredFinancialLoss.nature.badgeText})",
      )
      if (fw.wasteQuantitiesByUnitSummary.isNotEmpty()) {
        rows.add("Disposed Qty by Compatible Unit" to fw.wasteQuantitiesByUnitSummary.joinToString("; "))
      }
      sections.add(ReportSection("Food Waste & Prevention", rows))
    }

    if (canExport && (includeAll || scope == AnalyticsReportScope.HOUSEHOLD_REPORT)) {
      val hh = snapshot.household
      if (hh.isHouseholdActive && hh.isAuthorizedToView) {
        sections.add(
          ReportSection(
            heading = "Household Collaboration",
            rows = listOf(
              hh.sharedShoppingCompletionRate.label to hh.sharedShoppingCompletionRate.displayValue,
              hh.tasksCompletedCount.label to hh.tasksCompletedCount.displayValue,
              hh.inventoryContributionsCount.label to hh.inventoryContributionsCount.displayValue,
              hh.mealPlanParticipationCount.label to hh.mealPlanParticipationCount.displayValue,
            ),
          ),
        )
      } else if (scope == AnalyticsReportScope.HOUSEHOLD_REPORT) {
        unauthorizedNotes.add(hh.permissionNotice ?: "No active authorized household workspace.")
      }
    }

    if (snapshot.predictions.isNotEmpty() && scope == AnalyticsReportScope.DATE_RANGE_FULL && canExport) {
      warnings.add("Predictions included below are deterministic trend estimates — not guaranteed outcomes.")
      sections.add(
        ReportSection(
          heading = "Predictive Estimates",
          rows = snapshot.predictions.map { p -> p.title to "${p.forecastHorizonLabel} (${p.kind.label})" },
        ),
      )
    }

    val csv = buildString {
      appendLine("Section,Metric,Value,Workspace,DateRange")
      sections.forEach { sec ->
        sec.rows.forEach { (k, v) ->
          appendLine(
            listOf(sec.heading, k, v, snapshot.activeWorkspaceName, snapshot.dateRangeLabel)
              .joinToString(",") { cell -> "\"${cell.replace("\"", "\"\"")}\"" },
          )
        }
      }
      if (warnings.isNotEmpty()) {
        warnings.forEach { w ->
          appendLine("\"DataQualityWarning\",\"Warning\",\"${w.replace("\"", "\"\"")}\",\"${snapshot.activeWorkspaceName}\",\"${snapshot.dateRangeLabel}\"")
        }
      }
      if (unauthorizedNotes.isNotEmpty()) {
        unauthorizedNotes.forEach { n ->
          appendLine("\"PermissionNotice\",\"Excluded\",\"${n.replace("\"", "\"\"")}\",\"${snapshot.activeWorkspaceName}\",\"${snapshot.dateRangeLabel}\"")
        }
      }
    }

    val summaryText = buildString {
      appendLine("Zestory Kitchen Intelligence — ${scope.label}")
      appendLine("Workspace: ${snapshot.activeWorkspaceName}")
      appendLine("Window: ${snapshot.dateRangeLabel}")
      appendLine("Generated: ${SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(Date(nowMs))}")
      appendLine()
      sections.forEach { sec ->
        appendLine("=== ${sec.heading} ===")
        sec.rows.forEach { (k, v) -> appendLine("• $k: $v") }
        appendLine()
      }
      if (warnings.isNotEmpty()) {
        appendLine("Data Quality & Estimate Notes:")
        warnings.forEach { appendLine("- $it") }
      }
      if (unauthorizedNotes.isNotEmpty()) {
        appendLine("Permission Boundaries:")
        unauthorizedNotes.forEach { appendLine("- $it") }
      }
    }

    return ExportedReportPayload(
      scope = scope,
      workspaceLabel = snapshot.activeWorkspaceName,
      dateRangeLabel = snapshot.dateRangeLabel,
      generatedAtMillis = nowMs,
      title = "Zestory ${scope.label} — ${snapshot.activeWorkspaceName}",
      summaryText = summaryText,
      csvContent = csv,
      sections = sections,
      incompleteDataWarnings = warnings,
      excludedUnauthorizedNotes = unauthorizedNotes,
    )
  }

  fun writeExportFile(
    context: Context,
    payload: ExportedReportPayload,
    format: ReportExportFormat,
  ): File {
    val exportDir = File(context.cacheDir, "exports").apply { mkdirs() }
    val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date(payload.generatedAtMillis))
    val file = File(exportDir, "zestory_${payload.scope.name.lowercase()}_$stamp.${format.extension}")
    when (format) {
      ReportExportFormat.CSV -> file.writeText(payload.csvContent, Charsets.UTF_8)
      ReportExportFormat.SUMMARY_TEXT -> file.writeText(payload.summaryText, Charsets.UTF_8)
      ReportExportFormat.PDF -> writePdfReport(file, payload)
    }
    return file
  }

  fun launchShareSheet(
    context: Context,
    payload: ExportedReportPayload,
    format: ReportExportFormat,
  ): Boolean {
    return runCatching {
      if (format == ReportExportFormat.SUMMARY_TEXT) {
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
          type = "text/plain"
          putExtra(Intent.EXTRA_SUBJECT, payload.title)
          putExtra(Intent.EXTRA_TEXT, payload.summaryText)
          addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(Intent.createChooser(sendIntent, "Share Kitchen Report").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        true
      } else {
        val file = writeExportFile(context, payload, format)
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
          type = format.mimeType
          putExtra(Intent.EXTRA_SUBJECT, payload.title)
          putExtra(Intent.EXTRA_STREAM, uri)
          addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(Intent.createChooser(sendIntent, "Share ${format.label}").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        true
      }
    }.getOrDefault(false)
  }

  private fun writePdfReport(file: File, payload: ExportedReportPayload) {
    val doc = PdfDocument()
    val pageWidth = 595
    val pageHeight = 842
    var pageNum = 1
    var page = doc.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNum).create())
    var canvas = page.canvas

    val titlePaint = Paint().apply {
      textSize = 18f
      isFakeBoldText = true
      color = 0xFF174D35.toInt()
    }
    val headingPaint = Paint().apply {
      textSize = 13f
      isFakeBoldText = true
      color = 0xFF202820.toInt()
    }
    val bodyPaint = Paint().apply {
      textSize = 10.5f
      color = 0xFF202820.toInt()
    }
    val mutedPaint = Paint().apply {
      textSize = 9.5f
      color = 0xFF5A655A.toInt()
    }

    var y = 44f
    fun ensureSpace(needed: Float) {
      if (y + needed > pageHeight - 40f) {
        doc.finishPage(page)
        pageNum++
        page = doc.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNum).create())
        canvas = page.canvas
        y = 44f
      }
    }

    canvas.drawText(payload.title, 36f, y, titlePaint)
    y += 20f
    canvas.drawText("Window: ${payload.dateRangeLabel}", 36f, y, mutedPaint)
    y += 22f

    payload.sections.forEach { sec ->
      ensureSpace(36f)
      canvas.drawText(sec.heading, 36f, y, headingPaint)
      y += 16f
      sec.rows.forEach { (k, v) ->
        ensureSpace(16f)
        val line = "• $k: $v"
        canvas.drawText(line.take(92), 44f, y, bodyPaint)
        y += 15f
      }
      y += 8f
    }

    if (payload.incompleteDataWarnings.isNotEmpty()) {
      ensureSpace(28f)
      canvas.drawText("Data Quality & Estimate Warnings", 36f, y, headingPaint)
      y += 15f
      payload.incompleteDataWarnings.forEach { w ->
        ensureSpace(16f)
        canvas.drawText("- ${w.take(90)}", 44f, y, mutedPaint)
        y += 14f
      }
    }
    if (payload.excludedUnauthorizedNotes.isNotEmpty()) {
      ensureSpace(28f)
      canvas.drawText("Permission Boundaries", 36f, y, headingPaint)
      y += 15f
      payload.excludedUnauthorizedNotes.forEach { n ->
        ensureSpace(16f)
        canvas.drawText("- ${n.take(90)}", 44f, y, mutedPaint)
        y += 14f
      }
    }

    doc.finishPage(page)
    FileOutputStream(file).use { out ->
      doc.writeTo(out)
    }
    doc.close()
  }
}
