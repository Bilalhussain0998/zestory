package com.example

import com.example.core.data.RecipeCatalogSeed
import com.example.core.data.ScannerSessionRepository
import com.example.core.model.AllergyOption
import com.example.core.model.BoundingBox
import com.example.core.model.ConfidenceTier
import com.example.core.model.DetectedIngredient
import com.example.core.model.DetectionSource
import com.example.core.model.IngredientCategory
import com.example.core.network.DemoScannerSampleCatalog
import com.example.core.network.IngredientIdentityResolver
import com.example.core.network.StructuredIngredientDataset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ZestoryCoreLogicTest {

  @Test
  fun `scanner prevents duplicate ingredients and suppresses removed items in same session`() {
    val repo = ScannerSessionRepository()
    repo.addManualIngredient("Tomatoes")
    repo.addManualIngredient("Heirloom Tomato") // normalizes to "tomato"
    assertEquals(1, repo.ingredients.value.size)
    assertEquals("", repo.ingredients.value.first().quantity) // blank by default

    val id = repo.ingredients.value.first().id
    repo.removeIngredient(id)
    assertTrue(repo.ingredients.value.isEmpty())
    assertEquals(1, repo.recentlyRemoved.value.size)

    // Merging a camera detection for the same normalized key must NOT auto-reappear
    repo.mergeDetections(
      listOf(
        DetectedIngredient(
          id = "cam_tomato",
          normalizedKey = "tomato",
          displayName = "Tomato",
          category = IngredientCategory.PRODUCE,
          confidence = 0.95f,
          confidenceTier = ConfidenceTier.HIGH,
          source = DetectionSource.CAMERA_VISION,
        ),
      ),
    )
    assertTrue(repo.ingredients.value.isEmpty())

    // Restoring recovers the item cleanly
    repo.restoreRemovedIngredient(id)
    assertEquals(1, repo.ingredients.value.size)
    assertTrue(repo.ingredients.value.first().isSelected)
  }

  @Test
  fun `overlapping detections keep separate detection IDs and never auto-merge`() {
    val repo = ScannerSessionRepository()
    val first = DetectedIngredient(
      id = "det_1",
      normalizedKey = "basil",
      displayName = "Fresh Herb",
      category = IngredientCategory.PRODUCE,
      confidence = 0.62f,
      confidenceTier = ConfidenceTier.NEEDS_CONFIRMATION,
      possibleMatches = listOf("Fresh Basil", "Parsley"),
      source = DetectionSource.CAMERA_VISION,
      isSelected = false,
      boundingBoxNormalized = BoundingBox(0.50f, 0.50f, 0.80f, 0.70f),
    )
    val overlapping = DetectedIngredient(
      id = "det_2",
      normalizedKey = "garlic",
      displayName = "Partially Visible Bulb",
      category = IngredientCategory.PRODUCE,
      confidence = 0.45f,
      confidenceTier = ConfidenceTier.UNCERTAIN,
      possibleMatches = listOf("Garlic", "Shallot"),
      source = DetectionSource.CAMERA_VISION,
      isSelected = false,
      boundingBoxNormalized = BoundingBox(0.45f, 0.48f, 0.65f, 0.65f),
    )
    repo.mergeDetections(listOf(first, overlapping))
    assertEquals(2, repo.ingredients.value.size)

    // Dismissing "None of these" suppresses only det_2 without affecting det_1
    repo.dismissUncertainDetection("det_2")
    assertEquals(1, repo.ingredients.value.size)
    assertEquals("det_1", repo.ingredients.value.first().id)
  }

  @Test
  fun `clear selection only deselects while clear session resets completely`() {
    val repo = ScannerSessionRepository()
    repo.addManualIngredient("Lemon")
    repo.addManualIngredient("Avocado")
    assertEquals(2, repo.ingredients.value.count { it.isSelected })

    repo.clearSelectionOnly()
    assertEquals(2, repo.ingredients.value.size)
    assertEquals(0, repo.ingredients.value.count { it.isSelected })

    repo.clearSession()
    assertTrue(repo.ingredients.value.isEmpty())
    assertTrue(repo.recentlyRemoved.value.isEmpty())
    assertFalse(repo.demoModeActive.value)
  }

  @Test
  fun `offline structured ingredient dataset searches by name, alias, and category`() {
    val byAlias = StructuredIngredientDataset.search("evoo")
    assertTrue(byAlias.any { it.normalizedKey == "olive oil" })

    val byCategory = StructuredIngredientDataset.search("Dairy")
    assertTrue(byCategory.any { it.category == IngredientCategory.DAIRY })
  }

  @Test
  fun `allergy derivative detection flags tahini for sesame allergy`() {
    val bowl = RecipeCatalogSeed.recipes.first { it.id == "rec_chickpea_harvest_bowl" }
    val warnings = IngredientIdentityResolver.detectAllergyConflicts(bowl, setOf(AllergyOption.SESAME))
    assertTrue(warnings.any { it.contains("Tahini") && it.contains("Sesame") })
  }

  @Test
  fun `demo scanner samples are explicitly tagged as DEMO_SAMPLE`() {
    val samples = DemoScannerSampleCatalog.createSampleDetections()
    assertTrue(samples.isNotEmpty())
    assertTrue(samples.all { it.source == DetectionSource.DEMO_SAMPLE })
  }
}
