package com.example.core.backup

import android.content.Context
import android.content.Intent
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import android.net.Uri
import androidx.core.content.FileProvider
import androidx.room.withTransaction
import com.example.core.database.CreatedRecipeEntity
import com.example.core.database.InventoryEntryEntity
import com.example.core.database.PreferencesStore
import com.example.core.database.RecipeJsonCodec
import com.example.core.database.ShoppingListEntity
import com.example.core.database.ZestoryDatabase
import com.example.core.household.HouseholdPermissionEngine
import com.example.core.intelligence.PersonalizationExportAndConflictEngine
import com.example.core.model.DataExportCategory
import com.example.core.model.DataExportFormat
import com.example.core.model.Household
import com.example.core.model.HouseholdMember
import com.example.core.model.ImportApplyResult
import com.example.core.model.ImportValidationPreview
import com.example.core.model.KitchenPermission
import com.example.core.network.IngredientIdentityResolver
import com.squareup.moshi.Moshi
import com.squareup.moshi.Types
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.nio.charset.StandardCharsets
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.flow.first

data class GeneratedExportPackage(
  val format: DataExportFormat,
  val fileName: String,
  val textContent: String?,
  val binaryBytes: ByteArray,
  val categoriesIncluded: Set<DataExportCategory>,
  val permissionWarnings: List<String>,
)

/**
 * Unified Data Export & Import Manager supporting JSON, CSV, and PDF exports
 * across Inventory, Recipes, Shopping, Meal Plans, Waste, Analytics, and Preferences,
 * while strictly stripping any secrets/tokens and enforcing household RBAC permissions.
 */
class DataExportImportManager(
  private val context: Context?,
  private val database: ZestoryDatabase,
  private val preferencesStore: PreferencesStore,
) {
  private val moshi = Moshi.Builder().build()
  private val mapAdapter = moshi.adapter<Map<String, Any?>>(
    Types.newParameterizedType(Map::class.java, String::class.java, Any::class.java),
  )

  suspend fun buildExportPackage(
    categories: Set<DataExportCategory>,
    format: DataExportFormat,
    activeHousehold: Household?,
    currentMember: HouseholdMember?,
    nowMs: Long = System.currentTimeMillis(),
  ): GeneratedExportPackage {
    val warnings = mutableListOf<String>()
    val effectiveCategories = if (activeHousehold != null) {
      val canExport = HouseholdPermissionEngine.checkPermission(
        currentMember,
        activeHousehold,
        KitchenPermission.EXPORT_DATA,
      ).allowed
      if (!canExport) {
        warnings.add("Household workspace export requires Administrator/Owner role or EXPORT_DATA permission. Exporting personal/permitted summary only.")
        categories.filter { it == DataExportCategory.PREFERENCES }.toSet()
      } else {
        categories
      }
    } else {
      categories
    }

    val prefs = preferencesStore.preferencesFlow.first()
    val inv = if (DataExportCategory.INVENTORY in effectiveCategories) {
      database.inventoryV2Dao().getEntriesOnce().filter { !it.isArchived }
    } else {
      emptyList()
    }
    val recipes = if (DataExportCategory.RECIPES in effectiveCategories) {
      database.culinaryStudioDao().getCreatedRecipesOnce()
    } else {
      emptyList()
    }
    val shopping = if (DataExportCategory.SHOPPING in effectiveCategories) {
      database.shoppingDao().observeLists().first().filter { !it.isArchived }
    } else {
      emptyList()
    }
    val mealPlans = if (DataExportCategory.MEAL_PLANS in effectiveCategories) {
      database.planningDao().getMealPlanEntriesOnce()
    } else {
      emptyList()
    }
    val waste = if (DataExportCategory.WASTE in effectiveCategories) {
      database.foodSafetyDao().getWasteRecordsOnce()
    } else {
      emptyList()
    }

    val stamp = SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(Date(nowMs))
    val fileName = "zestory_export_$stamp.${format.extension}"

    return when (format) {
      DataExportFormat.JSON -> {
        val root = linkedMapOf<String, Any?>(
          "format" to EXPORT_FORMAT_MAGIC,
          "schemaVersion" to CURRENT_EXPORT_SCHEMA_VERSION,
          "exportedAtMillis" to nowMs,
          "includedCategories" to effectiveCategories.map { it.name },
          "warnings" to warnings,
        )
        if (DataExportCategory.INVENTORY in effectiveCategories) {
          root["inventory"] = inv.map {
            mapOf(
              "id" to it.id, "canonicalKey" to it.canonicalKey, "displayName" to it.displayName,
              "category" to it.category, "primaryStorageId" to it.primaryStorageId, "notes" to it.notes,
              "updatedAtMillis" to it.updatedAtMillis,
            )
          }
        }
        if (DataExportCategory.RECIPES in effectiveCategories) {
          root["recipes"] = recipes.map {
            mapOf(
              "id" to it.id, "title" to it.title, "provenanceType" to it.provenanceType,
              "recipeJson" to it.recipeJson, "updatedAtMillis" to it.updatedAtMillis,
            )
          }
        }
        if (DataExportCategory.SHOPPING in effectiveCategories) {
          root["shoppingLists"] = shopping.map {
            mapOf("id" to it.id, "name" to it.name, "templateType" to it.templateType, "updatedAtMillis" to it.updatedAtMillis)
          }
        }
        if (DataExportCategory.MEAL_PLANS in effectiveCategories) {
          root["mealPlans"] = mealPlans.map {
            mapOf("id" to it.id, "date" to it.localDateKey, "slot" to it.slotType, "title" to (it.customMealTitle ?: it.recipeId ?: "Meal"), "servings" to it.servings)
          }
        }
        if (DataExportCategory.WASTE in effectiveCategories) {
          root["waste"] = waste.map {
            mapOf("id" to it.id, "itemName" to it.itemName, "reason" to it.reason, "estimatedLoss" to it.estimatedFinancialLoss, "recordedAtMillis" to it.recordedAtMillis)
          }
        }
        if (DataExportCategory.ANALYTICS in effectiveCategories) {
          root["analyticsSummary"] = mapOf(
            "activeInventoryItems" to database.dataManagementDao().countActiveInventoryEntries(),
            "savedRecipes" to database.dataManagementDao().countSavedRecipes(),
            "createdRecipes" to database.dataManagementDao().countCreatedRecipes(),
            "cookingSessions" to database.dataManagementDao().countCookingSessions(),
            "wasteLogs" to database.dataManagementDao().countWasteRecords(),
          )
        }
        if (DataExportCategory.PREFERENCES in effectiveCategories) {
          root["preferencesSummary"] = mapOf(
            "preferredName" to prefs.preferredName,
            "allergies" to prefs.allergies.map { it.name },
            "strictDietary" to prefs.strictDietaryTags.map { it.name },
            "measurementSystem" to prefs.localizationPreferences.measurementSystem.name,
            "languageCode" to prefs.languagePreferences.languageCode,
            "securityNotice" to "Auth credentials and session tokens are never exported.",
          )
        }
        val json = mapAdapter.toJson(root)
        GeneratedExportPackage(format, fileName, json, json.toByteArray(StandardCharsets.UTF_8), effectiveCategories, warnings)
      }
      DataExportFormat.CSV -> {
        val csv = buildString {
          appendLine("category,id,title,detail,updated_at_ms")
          inv.forEach { appendLine("INVENTORY,${csvEsc(it.id)},${csvEsc(it.displayName)},${csvEsc(it.category)},${it.updatedAtMillis}") }
          recipes.forEach { appendLine("RECIPES,${csvEsc(it.id)},${csvEsc(it.title)},${csvEsc(it.provenanceType)},${it.updatedAtMillis}") }
          shopping.forEach { appendLine("SHOPPING,${csvEsc(it.id)},${csvEsc(it.name)},${csvEsc(it.templateType)},${it.updatedAtMillis}") }
          mealPlans.forEach { appendLine("MEAL_PLANS,${csvEsc(it.id)},${csvEsc(it.customMealTitle ?: it.recipeId ?: it.slotType)},${csvEsc(it.localDateKey)},${it.updatedAtMillis}") }
          waste.forEach { appendLine("WASTE,${csvEsc(it.id)},${csvEsc(it.itemName)},${csvEsc(it.reason)},${it.recordedAtMillis}") }
          if (DataExportCategory.PREFERENCES in effectiveCategories) {
            appendLine("PREFERENCES,user_prefs,${csvEsc(prefs.preferredName)},Allergies=${prefs.allergies.size} Strict=${prefs.strictDietaryTags.size},${prefs.lastModifiedEpochMs}")
          }
        }
        GeneratedExportPackage(format, fileName, csv, csv.toByteArray(StandardCharsets.UTF_8), effectiveCategories, warnings)
      }
      DataExportFormat.PDF -> {
        val bytes = renderPdfExport(
          title = "Zestory Personal Kitchen Data Export",
          categories = effectiveCategories,
          invCount = inv.size,
          recipeTitles = recipes.map { it.title },
          shoppingNames = shopping.map { it.name },
          mealCount = mealPlans.size,
          wasteCount = waste.size,
          prefsSummary = PersonalizationExportAndConflictEngine.exportPreferences(prefs, emptyList(), emptyList()).humanReadableSummary,
          warnings = warnings,
        )
        GeneratedExportPackage(format, fileName, null, bytes, effectiveCategories, warnings)
      }
    }
  }

  fun writeExportToSafUri(uri: Uri, pkg: GeneratedExportPackage): Boolean {
    val ctx = context ?: return false
    return runCatching {
      ctx.contentResolver.openOutputStream(uri)?.use { out ->
        out.write(pkg.binaryBytes)
      }
      true
    }.getOrDefault(false)
  }

  fun launchShareSheet(pkg: GeneratedExportPackage): Boolean {
    val ctx = context ?: return false
    return runCatching {
      val dir = File(ctx.cacheDir, com.example.core.model.SecurityGovernanceConstants.EXPORTS_DIR_NAME).apply { mkdirs() }
      val file = com.example.core.security.FileAndImportSecurityValidator.resolveConfinedFile(dir, pkg.fileName)
        ?: return false
      FileOutputStream(file).use { it.write(pkg.binaryBytes) }
      val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.fileprovider", file)
      val intent = Intent(Intent.ACTION_SEND).apply {
        type = pkg.format.mimeType
        putExtra(Intent.EXTRA_SUBJECT, "Zestory Kitchen Export")
        putExtra(Intent.EXTRA_STREAM, uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
      }
      ctx.startActivity(Intent.createChooser(intent, "Share Zestory Export").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
      true
    }.getOrDefault(false)
  }

  fun readBoundedSafImportText(uri: Uri): com.example.core.security.BoundedReadResult {
    return com.example.core.security.FileAndImportSecurityValidator.readBoundedUtf8Text(
      context = context,
      uri = uri,
      maxBytes = com.example.core.model.SecurityGovernanceConstants.MAX_IMPORT_BYTES,
      label = "Import file",
    )
  }

  suspend fun validateImportContent(
    rawText: String,
    format: DataExportFormat,
  ): ImportValidationPreview {
    if (rawText.isBlank()) {
      return ImportValidationPreview(format, null, isValid = false, blockingError = "Selected file is empty.")
    }
    val sizeErr = com.example.core.security.FileAndImportSecurityValidator.validateRawSize(
      byteCount = rawText.toByteArray(Charsets.UTF_8).size.toLong(),
      maxBytes = com.example.core.model.SecurityGovernanceConstants.MAX_IMPORT_BYTES,
      label = "Import file",
    )
    if (sizeErr != null) {
      return ImportValidationPreview(format, null, isValid = false, blockingError = sizeErr)
    }
    return when (format) {
      DataExportFormat.PDF -> ImportValidationPreview(
        format, null, isValid = false,
        blockingError = "PDF exports are human-readable reports. Import requires JSON or CSV format.",
      )
      DataExportFormat.JSON -> {
        val root = runCatching { mapAdapter.fromJson(rawText) }.getOrNull()
          ?: return ImportValidationPreview(format, null, isValid = false, blockingError = "Malformed JSON syntax: unable to parse import file.")
        val header = root["format"] as? String
        if (header != null && header != EXPORT_FORMAT_MAGIC) {
          return ImportValidationPreview(format, null, isValid = false, blockingError = "Unsupported export format '$header'.")
        }
        val schemaVersion = (root["schemaVersion"] as? Number)?.toInt() ?: 1
        if (schemaVersion > CURRENT_EXPORT_SCHEMA_VERSION) {
          return ImportValidationPreview(
            format, schemaVersion, isValid = false,
            blockingError = "Export schema v$schemaVersion is newer than this app supports (v$CURRENT_EXPORT_SCHEMA_VERSION).",
          )
        }
        val invList = (root["inventory"] as? List<*>).orEmpty()
        val recList = (root["recipes"] as? List<*>).orEmpty()
        val shopList = (root["shoppingLists"] as? List<*>).orEmpty()
        val mealList = (root["mealPlans"] as? List<*>).orEmpty()

        val existingInv = database.inventoryV2Dao().getEntriesOnce()
        val existingInvIds = existingInv.map { it.id }.toSet()
        val existingCanonKeys = existingInv.map { it.canonicalKey }.toSet()
        val existingRecipeIds = database.culinaryStudioDao().getCreatedRecipesOnce().map { it.id }.toSet()
        val existingShopIds = database.shoppingDao().observeLists().first().map { it.id }.toSet()

        var dupIds = 0
        var dupCanonical = 0
        invList.forEach { raw ->
          val m = raw as? Map<*, *> ?: return@forEach
          val id = m["id"] as? String
          val key = m["canonicalKey"] as? String
          if (id != null && id in existingInvIds) dupIds++
          else if (key != null && key in existingCanonKeys) dupCanonical++
        }
        recList.forEach { raw ->
          val m = raw as? Map<*, *> ?: return@forEach
          val id = m["id"] as? String
          if (id != null && id in existingRecipeIds) dupIds++
        }
        shopList.forEach { raw ->
          val m = raw as? Map<*, *> ?: return@forEach
          val id = m["id"] as? String
          if (id != null && id in existingShopIds) dupIds++
        }

        val warnings = mutableListOf<String>()
        if (dupIds > 0) warnings.add("$dupIds item(s) match existing IDs and will be deduplicated.")
        if (dupCanonical > 0) warnings.add("$dupCanonical ingredient(s) share an existing canonical key.")

        ImportValidationPreview(
          sourceFormat = format,
          schemaVersion = schemaVersion,
          isValid = true,
          newInventoryCount = invList.size,
          newRecipeCount = recList.size,
          newShoppingListCount = shopList.size,
          newMealPlanCount = mealList.size,
          duplicateIdsDetected = dupIds,
          duplicateCanonicalMatches = dupCanonical,
          warnings = warnings,
        )
      }
      DataExportFormat.CSV -> {
        val lines = rawText.lines().filter { it.isNotBlank() }
        if (lines.isEmpty() || !lines.first().startsWith("category,id,")) {
          return ImportValidationPreview(
            format, null, isValid = false,
            blockingError = "CSV header mismatch. Expected: category,id,title,detail,updated_at_ms",
          )
        }
        val rows = lines.drop(1)
        var invC = 0
        var recC = 0
        var shopC = 0
        rows.forEach { row ->
          when {
            row.startsWith("INVENTORY,") -> invC++
            row.startsWith("RECIPES,") -> recC++
            row.startsWith("SHOPPING,") -> shopC++
          }
        }
        ImportValidationPreview(
          sourceFormat = format,
          schemaVersion = 1,
          isValid = true,
          newInventoryCount = invC,
          newRecipeCount = recC,
          newShoppingListCount = shopC,
          newMealPlanCount = 0,
        )
      }
    }
  }

  suspend fun applyValidatedImport(
    rawText: String,
    format: DataExportFormat,
    replaceExistingSameId: Boolean = false,
  ): ImportApplyResult {
    val preview = validateImportContent(rawText, format)
    if (!preview.isValid) {
      return ImportApplyResult(false, 0, 0, 0, preview.blockingError ?: "Import validation failed.")
    }

    var imported = 0
    var skippedDup = 0
    var replaced = 0

    database.withTransaction {
      when (format) {
        DataExportFormat.JSON -> {
          val root = mapAdapter.fromJson(rawText) ?: emptyMap()
          val existingInvIds = database.inventoryV2Dao().getEntriesOnce().map { it.id }.toSet()
          val existingRecipes = database.culinaryStudioDao().getCreatedRecipesOnce().map { it.id }.toSet()
          val existingShopIds = database.shoppingDao().observeLists().first().map { it.id }.toSet()

          (root["inventory"] as? List<*>)?.forEach { raw ->
            val m = raw as? Map<*, *> ?: return@forEach
            val id = m["id"] as? String ?: return@forEach
            val name = (m["displayName"] as? String)?.trim()?.ifBlank { return@forEach } ?: return@forEach
            val isDup = id in existingInvIds
            if (isDup && !replaceExistingSameId) {
              skippedDup++
              return@forEach
            }
            if (isDup) replaced++ else imported++
            database.inventoryV2Dao().upsertEntry(
              InventoryEntryEntity(
                id = id,
                canonicalKey = (m["canonicalKey"] as? String) ?: IngredientIdentityResolver.normalizeKey(name),
                displayName = name,
                category = (m["category"] as? String) ?: "OTHER",
                subCategory = "",
                customCategoryLabel = "",
                tagsJoined = "",
                minimumStockQuantity = null,
                minimumStockUnit = "",
                preferredRestockQuantity = null,
                preferredRestockUnit = "",
                notes = (m["notes"] as? String).orEmpty(),
                primaryStorageId = (m["primaryStorageId"] as? String) ?: "loc_pantry",
                isArchived = false,
                syncState = "LOCAL_ONLY",
                createdAtMillis = System.currentTimeMillis(),
                updatedAtMillis = (m["updatedAtMillis"] as? Number)?.toLong() ?: System.currentTimeMillis(),
              ),
            )
          }

          (root["recipes"] as? List<*>)?.forEach { raw ->
            val m = raw as? Map<*, *> ?: return@forEach
            val id = m["id"] as? String ?: return@forEach
            val recipeJson = m["recipeJson"] as? String ?: return@forEach
            if (RecipeJsonCodec.decodeRecipe(recipeJson) == null) return@forEach
            val isDup = id in existingRecipes
            if (isDup && !replaceExistingSameId) {
              skippedDup++
              return@forEach
            }
            if (isDup) replaced++ else imported++
            database.culinaryStudioDao().upsertCreatedRecipe(
              CreatedRecipeEntity(
                id = id,
                title = (m["title"] as? String) ?: "Imported Recipe",
                recipeJson = recipeJson,
                provenanceType = (m["provenanceType"] as? String) ?: "USER_CREATED",
                originalRecipeId = null,
                sourceAttribution = "Imported Data",
                isSaved = true,
                updatedAtMillis = (m["updatedAtMillis"] as? Number)?.toLong() ?: System.currentTimeMillis(),
              ),
            )
          }

          (root["shoppingLists"] as? List<*>)?.forEach { raw ->
            val m = raw as? Map<*, *> ?: return@forEach
            val id = m["id"] as? String ?: return@forEach
            val isDup = id in existingShopIds
            if (isDup && !replaceExistingSameId) {
              skippedDup++
              return@forEach
            }
            if (isDup) replaced++ else imported++
            database.shoppingDao().insertList(
              ShoppingListEntity(
                id = id,
                name = (m["name"] as? String) ?: "Imported List",
                templateType = (m["templateType"] as? String) ?: "CUSTOM",
                updatedAtMillis = (m["updatedAtMillis"] as? Number)?.toLong() ?: System.currentTimeMillis(),
              ),
            )
          }
        }
        DataExportFormat.CSV -> {
          val existingInvIds = database.inventoryV2Dao().getEntriesOnce().map { it.id }.toSet()
          val existingShopIds = database.shoppingDao().observeLists().first().map { it.id }.toSet()
          rawText.lines().drop(1).filter { it.isNotBlank() }.forEach { line ->
            val cols = parseCsvLine(line)
            if (cols.size < 4) return@forEach
            val cat = cols[0]
            val id = cols[1].trim()
            val title = cols[2].trim()
            val detail = cols[3].trim()
            when (cat) {
              "INVENTORY" -> {
                if (id in existingInvIds && !replaceExistingSameId) {
                  skippedDup++
                } else {
                  if (id in existingInvIds) replaced++ else imported++
                  database.inventoryV2Dao().upsertEntry(
                    InventoryEntryEntity(
                      id = id,
                      canonicalKey = IngredientIdentityResolver.normalizeKey(title),
                      displayName = title,
                      category = detail.ifBlank { "OTHER" },
                      subCategory = "",
                      customCategoryLabel = "",
                      tagsJoined = "",
                      minimumStockQuantity = null,
                      minimumStockUnit = "",
                      preferredRestockQuantity = null,
                      preferredRestockUnit = "",
                      notes = "",
                      primaryStorageId = "loc_pantry",
                      isArchived = false,
                      syncState = "LOCAL_ONLY",
                      createdAtMillis = System.currentTimeMillis(),
                      updatedAtMillis = System.currentTimeMillis(),
                    ),
                  )
                }
              }
              "SHOPPING" -> {
                if (id in existingShopIds && !replaceExistingSameId) {
                  skippedDup++
                } else {
                  if (id in existingShopIds) replaced++ else imported++
                  database.shoppingDao().insertList(
                    ShoppingListEntity(id = id, name = title, templateType = detail.ifBlank { "CUSTOM" }),
                  )
                }
              }
            }
          }
        }
        DataExportFormat.PDF -> Unit
      }
    }

    return ImportApplyResult(
      succeeded = true,
      importedRecordsCount = imported,
      skippedDuplicateCount = skippedDup,
      replacedRecordsCount = replaced,
      message = "Import finished: $imported new record(s) added, $replaced updated, $skippedDup duplicate(s) skipped.",
    )
  }

  private fun renderPdfExport(
    title: String,
    categories: Set<DataExportCategory>,
    invCount: Int,
    recipeTitles: List<String>,
    shoppingNames: List<String>,
    mealCount: Int,
    wasteCount: Int,
    prefsSummary: String,
    warnings: List<String>,
  ): ByteArray {
    // Pure JVM fallback if context is unavailable during non-Robolectric tests
    val doc = runCatching { PdfDocument() }.getOrNull()
      ?: return buildString {
        appendLine(title)
        appendLine("Categories: ${categories.joinToString { it.label }}")
        appendLine("Inventory: $invCount | Recipes: ${recipeTitles.size} | Shopping Lists: ${shoppingNames.size}")
        appendLine("Meal Plans: $mealCount | Waste Records: $wasteCount")
      }.toByteArray(StandardCharsets.UTF_8)

    val page = doc.startPage(PdfDocument.PageInfo.Builder(595, 842, 1).create())
    val canvas = page.canvas
    val titlePaint = Paint().apply { textSize = 17f; isFakeBoldText = true; color = 0xFF174D35.toInt() }
    val headingPaint = Paint().apply { textSize = 12.5f; isFakeBoldText = true; color = 0xFF202820.toInt() }
    val bodyPaint = Paint().apply { textSize = 10f; color = 0xFF202820.toInt() }

    var y = 44f
    canvas.drawText(title, 36f, y, titlePaint)
    y += 24f
    canvas.drawText("Included Sections: ${categories.joinToString { it.label }}".take(88), 36f, y, bodyPaint)
    y += 22f
    canvas.drawText("Summary Counts", 36f, y, headingPaint)
    y += 16f
    canvas.drawText("• Inventory entries: $invCount   • Studio recipes: ${recipeTitles.size}", 42f, y, bodyPaint)
    y += 15f
    canvas.drawText("• Shopping lists: ${shoppingNames.size}   • Meal plans: $mealCount   • Waste logs: $wasteCount", 42f, y, bodyPaint)
    y += 22f

    if (recipeTitles.isNotEmpty()) {
      canvas.drawText("Recipes (${recipeTitles.size})", 36f, y, headingPaint)
      y += 15f
      recipeTitles.take(12).forEach { rt ->
        canvas.drawText("• ${rt.take(80)}", 42f, y, bodyPaint)
        y += 14f
      }
      y += 10f
    }

    canvas.drawText("Preferences & Safety", 36f, y, headingPaint)
    y += 15f
    prefsSummary.lines().take(10).forEach { line ->
      canvas.drawText(line.take(88), 42f, y, bodyPaint)
      y += 13f
    }

    if (warnings.isNotEmpty()) {
      y += 10f
      canvas.drawText("Notices", 36f, y, headingPaint)
      y += 14f
      warnings.forEach { w ->
        canvas.drawText("- ${w.take(88)}", 42f, y, bodyPaint)
        y += 13f
      }
    }

    doc.finishPage(page)
    val baos = ByteArrayOutputStream()
    doc.writeTo(baos)
    doc.close()
    return baos.toByteArray()
  }

  private fun csvEsc(raw: String): String = "\"${raw.replace("\"", "\"\"")}\""

  private fun parseCsvLine(line: String): List<String> {
    val result = mutableListOf<String>()
    val cur = StringBuilder()
    var inQuotes = false
    var i = 0
    while (i < line.length) {
      val c = line[i]
      if (c == '"') {
        if (inQuotes && i + 1 < line.length && line[i + 1] == '"') {
          cur.append('"')
          i++
        } else {
          inQuotes = !inQuotes
        }
      } else if (c == ',' && !inQuotes) {
        result.add(cur.toString())
        cur.clear()
      } else {
        cur.append(c)
      }
      i++
    }
    result.add(cur.toString())
    return result
  }

  companion object {
    const val EXPORT_FORMAT_MAGIC = "ZESTORY_EXPORT_V1"
    const val CURRENT_EXPORT_SCHEMA_VERSION = 12
  }
}
