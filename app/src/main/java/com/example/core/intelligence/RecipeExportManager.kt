package com.example.core.intelligence

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.pdf.PdfDocument
import androidx.core.content.FileProvider
import com.example.core.ai.engine.AdaptiveScalingEngine
import com.example.core.ai.validation.NutritionAnalysisResult
import com.example.core.model.Recipe
import com.example.core.model.RecipeExportFormat
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Phase 12 Recipe Sharing & Export Engine.
 * Supports formatted text, structured PNG recipe card generation, PDF export, and multi-recipe export
 * via Android Share Sheet & FileProvider while preserving quantities, units, provenance, and estimate labels.
 */
object RecipeExportManager {

  fun formatRecipeText(
    recipe: Recipe,
    servings: Int = recipe.defaultServings,
    nutrition: NutritionAnalysisResult? = null,
  ): String {
    val scaling = AdaptiveScalingEngine.scaleRecipe(recipe, servings)
    return buildString {
      appendLine(recipe.title)
      if (recipe.subtitle.isNotBlank()) appendLine(recipe.subtitle)
      appendLine()
      appendLine("Cuisine: ${recipe.cuisine} • Meal: ${recipe.mealType.label} • Difficulty: ${recipe.difficulty.label}")
      appendLine("Servings: ${scaling.targetServings} (Original: ${scaling.baseServings}) • Prep: ${recipe.prepMinutes}m • Cook: ${recipe.cookMinutes}m • Total: ${recipe.totalMinutes}m")
      appendLine("Source / Provenance: ${recipe.provenanceType.label} — ${recipe.sourceAttribution}")
      if (recipe.isAiGenerated) {
        appendLine("Note: AI-generated draft — not physically kitchen-tested. Verify temperatures & allergens.")
      }
      if (recipe.equipment.isNotEmpty()) {
        appendLine("Equipment: ${recipe.equipment.joinToString(", ")}")
      }
      appendLine()
      appendLine("Ingredients (${scaling.targetServings} servings):")
      scaling.lines.forEachIndexed { idx, line ->
        val ing = recipe.ingredients.getOrNull(idx)
        val prep = ing?.preparationNote?.takeIf { it.isNotBlank() }?.let { " ($it)" }.orEmpty()
        val opt = if (ing?.isOptional == true) " [optional]" else ""
        appendLine("• ${line.formattedScaled} ${line.ingredientName}$prep$opt")
      }
      if (scaling.scalingWarnings.isNotEmpty()) {
        appendLine()
        appendLine("Scaling Notes:")
        scaling.scalingWarnings.forEach { appendLine("- $it") }
      }
      appendLine()
      appendLine("Instructions:")
      recipe.steps.forEach { step ->
        val timerText = step.estimatedMinutes?.let { " (~${it}m)" }.orEmpty()
        appendLine("${step.stepNumber}. ${step.title}$timerText: ${step.instruction}")
        step.techniqueNote?.takeIf { it.isNotBlank() }?.let { appendLine("   Tip: $it") }
      }
      if (recipe.servingSuggestions.isNotEmpty()) {
        appendLine()
        appendLine("Serving Suggestions:")
        recipe.servingSuggestions.forEach { appendLine("• $it") }
      }
      recipe.storageGuidance?.takeIf { it.isNotBlank() }?.let {
        appendLine()
        appendLine("Storage Guidance: $it")
      }
      val nut = nutrition?.perServing ?: recipe.nutritionEstimate
      if (nut != null) {
        appendLine()
        appendLine("Estimated Nutrition (Per Serving): ~${nut.caloriesPerServing} kcal • Protein ${nut.proteinGrams}g • Carbs ${nut.carbsGrams}g • Fat ${nut.fatGrams}g")
        if (nutrition != null) {
          appendLine("Whole Recipe (${nutrition.servings} servings): ~${nutrition.wholeRecipeCalories} kcal")
        }
        appendLine(nutrition?.disclaimer ?: "Estimated values only — not laboratory verified.")
      }
    }
  }

  fun formatMultipleRecipesText(recipes: List<Recipe>): String = buildString {
    appendLine("Zestory Recipe Collection Export (${recipes.size} recipe(s))")
    appendLine("Exported: ${SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(Date())}")
    appendLine("==================================================")
    recipes.forEachIndexed { idx, r ->
      appendLine()
      appendLine("[${idx + 1}/${recipes.size}]")
      appendLine(formatRecipeText(r, r.defaultServings))
      appendLine("--------------------------------------------------")
    }
  }

  fun writeRecipeExportFile(
    context: Context,
    recipes: List<Recipe>,
    servingsForSingle: Int? = null,
    nutritionForSingle: NutritionAnalysisResult? = null,
    format: RecipeExportFormat,
  ): File {
    val exportDir = File(context.cacheDir, "exports").apply { mkdirs() }
    val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
    val slug = recipes.firstOrNull()?.title?.lowercase()?.replace(Regex("[^a-z0-9]+"), "_")?.take(24) ?: "recipes"
    val file = File(exportDir, "zestory_${slug}_$stamp.${format.extension}")
    when (format) {
      RecipeExportFormat.FORMATTED_TEXT -> {
        val text = if (recipes.size == 1 && recipes.firstOrNull() != null) {
          val r = recipes.first()
          formatRecipeText(r, servingsForSingle ?: r.defaultServings, nutritionForSingle)
        } else {
          formatMultipleRecipesText(recipes)
        }
        file.writeText(text, Charsets.UTF_8)
      }
      RecipeExportFormat.PDF_DOCUMENT -> {
        writeRecipesPdf(file, recipes, servingsForSingle, nutritionForSingle)
      }
      RecipeExportFormat.RECIPE_CARD_IMAGE -> {
        val target = recipes.first()
        writeRecipeCardPng(file, target, servingsForSingle ?: target.defaultServings, nutritionForSingle)
      }
    }
    return file
  }

  fun launchShareSheet(
    context: Context,
    recipes: List<Recipe>,
    servingsForSingle: Int? = null,
    nutritionForSingle: NutritionAnalysisResult? = null,
    format: RecipeExportFormat,
  ): Boolean {
    if (recipes.isEmpty()) return false
    return runCatching {
      if (format == RecipeExportFormat.FORMATTED_TEXT) {
        val text = if (recipes.size == 1) {
          val r = recipes.first()
          formatRecipeText(r, servingsForSingle ?: r.defaultServings, nutritionForSingle)
        } else {
          formatMultipleRecipesText(recipes)
        }
        val intent = Intent(Intent.ACTION_SEND).apply {
          type = "text/plain"
          putExtra(Intent.EXTRA_SUBJECT, recipes.first().title)
          putExtra(Intent.EXTRA_TEXT, text)
          addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(Intent.createChooser(intent, "Share Recipe").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        true
      } else {
        val file = writeRecipeExportFile(context, recipes, servingsForSingle, nutritionForSingle, format)
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val intent = Intent(Intent.ACTION_SEND).apply {
          type = format.mimeType
          putExtra(Intent.EXTRA_SUBJECT, recipes.first().title)
          putExtra(Intent.EXTRA_STREAM, uri)
          addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(Intent.createChooser(intent, "Share ${format.label}").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        true
      }
    }.getOrDefault(false)
  }

  private fun writeRecipesPdf(
    file: File,
    recipes: List<Recipe>,
    servingsForSingle: Int?,
    nutritionForSingle: NutritionAnalysisResult?,
  ) {
    val doc = PdfDocument()
    val pageWidth = 595
    val pageHeight = 842
    var pageNum = 1
    var page = doc.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNum).create())
    var canvas = page.canvas

    val titlePaint = Paint().apply { textSize = 18f; isFakeBoldText = true; color = 0xFF174D35.toInt() }
    val headingPaint = Paint().apply { textSize = 13f; isFakeBoldText = true; color = 0xFF202820.toInt() }
    val bodyPaint = Paint().apply { textSize = 10.5f; color = 0xFF202820.toInt() }
    val mutedPaint = Paint().apply { textSize = 9.5f; color = 0xFF5A655A.toInt() }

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

    recipes.forEachIndexed { idx, recipe ->
      if (idx > 0) {
        ensureSpace(60f)
        y += 14f
      }
      val text = formatRecipeText(
        recipe = recipe,
        servings = if (recipes.size == 1) (servingsForSingle ?: recipe.defaultServings) else recipe.defaultServings,
        nutrition = if (recipes.size == 1) nutritionForSingle else null,
      )
      text.lines().forEachIndexed { lineIdx, line ->
        ensureSpace(18f)
        when {
          lineIdx == 0 -> canvas.drawText(line.take(56), 36f, y, titlePaint)
          line.startsWith("Ingredients") || line.startsWith("Instructions") || line.startsWith("Serving") || line.startsWith("Storage") ->
            canvas.drawText(line.take(78), 36f, y, headingPaint)
          line.startsWith("Note:") || line.startsWith("Source") || line.startsWith("Estimated") ->
            canvas.drawText(line.take(88), 36f, y, mutedPaint)
          else -> wrapLine(line, 86).forEach { part ->
            ensureSpace(15f)
            canvas.drawText(part, 40f, y, bodyPaint)
            y += 14f
          }
        }
        if (lineIdx == 0 || line.startsWith("Ingredients") || line.startsWith("Instructions") || line.startsWith("Serving") || line.startsWith("Storage") || line.startsWith("Note:") || line.startsWith("Source") || line.startsWith("Estimated")) {
          y += 17f
        }
      }
    }
    doc.finishPage(page)
    FileOutputStream(file).use { doc.writeTo(it) }
    doc.close()
  }

  private fun writeRecipeCardPng(
    file: File,
    recipe: Recipe,
    servings: Int,
    nutrition: NutritionAnalysisResult?,
  ) {
    val width = 1080
    val height = 1440
    val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bmp)
    canvas.drawColor(0xFFF6F8F4.toInt())

    val headerPaint = Paint().apply { color = 0xFF174D35.toInt() }
    val cardPaint = Paint().apply { color = 0xFFFFFFFF.toInt() }
    val titlePaint = Paint().apply { textSize = 44f; isFakeBoldText = true; color = 0xFFFFFFFF.toInt() }
    val subPaint = Paint().apply { textSize = 24f; color = 0xFFE6EFE8.toInt() }
    val secPaint = Paint().apply { textSize = 30f; isFakeBoldText = true; color = 0xFF174D35.toInt() }
    val bodyPaint = Paint().apply { textSize = 24f; color = 0xFF202820.toInt() }
    val mutedPaint = Paint().apply { textSize = 20f; color = 0xFF5A655A.toInt() }

    canvas.drawRoundRect(RectF(40f, 40f, width - 40f, 250f), 28f, 28f, headerPaint)
    canvas.drawText(recipe.title.take(36), 72f, 120f, titlePaint)
    canvas.drawText("${recipe.cuisine} • ${recipe.totalMinutes}m • $servings servings • ${recipe.difficulty.label}", 72f, 175f, subPaint)
    canvas.drawText(recipe.provenanceType.label + " — " + recipe.sourceAttribution.take(44), 72f, 218f, subPaint)

    canvas.drawRoundRect(RectF(40f, 276f, width - 40f, height - 40f), 28f, 28f, cardPaint)
    var y = 336f
    canvas.drawText("Ingredients ($servings servings)", 72f, y, secPaint)
    y += 40f
    val scaling = AdaptiveScalingEngine.scaleRecipe(recipe, servings)
    scaling.lines.take(10).forEach { line ->
      canvas.drawText("• ${line.formattedScaled} ${line.ingredientName}".take(58), 80f, y, bodyPaint)
      y += 34f
    }
    y += 22f
    canvas.drawText("Instructions", 72f, y, secPaint)
    y += 40f
    recipe.steps.take(5).forEach { st ->
      val line = "${st.stepNumber}. ${st.title}: ${st.instruction}"
      wrapLine(line, 58).take(2).forEach { part ->
        if (y < height - 160f) {
          canvas.drawText(part, 80f, y, bodyPaint)
          y += 32f
        }
      }
      y += 8f
    }
    val nut = nutrition?.perServing ?: recipe.nutritionEstimate
    if (nut != null) {
      canvas.drawText(
        "Nutrition Estimate / serving: ~${nut.caloriesPerServing} kcal (P ${nut.proteinGrams}g • C ${nut.carbsGrams}g • F ${nut.fatGrams}g) — Not lab-tested.",
        72f,
        height - 76f,
        mutedPaint,
      )
    }

    FileOutputStream(file).use { bmp.compress(Bitmap.CompressFormat.PNG, 95, it) }
    bmp.recycle()
  }

  private fun wrapLine(text: String, maxChars: Int): List<String> {
    if (text.length <= maxChars) return listOf(text)
    val words = text.split(" ")
    val out = mutableListOf<String>()
    var cur = StringBuilder()
    for (w in words) {
      if (cur.length + w.length + 1 > maxChars) {
        if (cur.isNotEmpty()) out.add(cur.toString())
        cur = StringBuilder(w)
      } else {
        if (cur.isNotEmpty()) cur.append(' ')
        cur.append(w)
      }
    }
    if (cur.isNotEmpty()) out.add(cur.toString())
    return out
  }
}
