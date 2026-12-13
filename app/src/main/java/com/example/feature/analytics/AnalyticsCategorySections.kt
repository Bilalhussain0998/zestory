package com.example.feature.analytics

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.core.designsystem.components.TransparentMetricCard
import com.example.core.designsystem.components.ZestoryBarChart
import com.example.core.designsystem.components.ZestoryDonutChart
import com.example.core.designsystem.components.ZestoryLineChart
import com.example.core.designsystem.components.ZestoryProgressBar
import com.example.core.designsystem.theme.ZestoryCharcoal
import com.example.core.designsystem.theme.ZestoryForestGreen
import com.example.core.designsystem.theme.ZestoryForestGreenSoft
import com.example.core.designsystem.theme.ZestoryMutedText
import com.example.core.designsystem.theme.ZestoryWarmOutline
import com.example.core.designsystem.theme.ZestoryWarmSurface
import com.example.core.designsystem.theme.ZestoryWarning
import com.example.core.designsystem.theme.ZestoryWarningContainer
import com.example.core.model.KitchenActivityFeedItem
import com.example.core.model.PredictiveForecastItem
import com.example.core.model.TransparentMetric
import com.example.core.model.UnifiedKitchenAnalyticsSnapshot
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun OverviewAnalyticsSection(
  snapshot: UnifiedKitchenAnalyticsSnapshot,
  onInspectMetric: (TransparentMetric<*>) -> Unit,
  onNavigateCategory: (AnalyticsHubCategory) -> Unit,
) {
  Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
    SectionHeadingRow("Kitchen Intelligence Snapshot", "Tap any metric card to inspect formula & data completeness")
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
      TransparentMetricCard(snapshot.inventory.totalActiveItems, onInspectMetric, Modifier.weight(1f))
      TransparentMetricCard(snapshot.freshness.approachingRecordedDateCount, onInspectMetric, Modifier.weight(1f))
    }
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
      TransparentMetricCard(snapshot.shopping.recordedSpendingTotal, onInspectMetric, Modifier.weight(1f))
      TransparentMetricCard(snapshot.foodWaste.avoidableWasteCount, onInspectMetric, Modifier.weight(1f))
    }
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
      TransparentMetricCard(snapshot.recipes.recipesCookedCount, onInspectMetric, Modifier.weight(1f))
      TransparentMetricCard(snapshot.mealPlanning.planningConsistencyPercent, onInspectMetric, Modifier.weight(1f))
    }

    Card(
      colors = CardDefaults.cardColors(containerColor = ZestoryWarmSurface),
      border = BorderStroke(1.dp, ZestoryWarmOutline.copy(alpha = 0.7f)),
      shape = RoundedCornerShape(16.dp),
    ) {
      Column(modifier = Modifier.padding(14.dp)) {
        ZestoryLineChart(
          title = "Inventory Additions vs Consumption",
          points = snapshot.inventory.quantityMovementTrend,
          primaryLegend = "Added Events",
          secondaryLegend = "Consumed Events",
          unitLabel = "events",
        )
      }
    }

    if (snapshot.predictions.isNotEmpty()) {
      PredictionsSection(snapshot.predictions)
    }

    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
      OutlinedButton(
        onClick = { onNavigateCategory(AnalyticsHubCategory.INVENTORY) },
        modifier = Modifier.weight(1f),
      ) { Text("Inventory Detail") }
      OutlinedButton(
        onClick = { onNavigateCategory(AnalyticsHubCategory.FOOD_WASTE) },
        modifier = Modifier.weight(1f),
      ) { Text("Waste Detail") }
    }
  }
}

@Composable
fun InventoryAnalyticsSection(
  snapshot: UnifiedKitchenAnalyticsSnapshot,
  onInspectMetric: (TransparentMetric<*>) -> Unit,
) {
  val inv = snapshot.inventory
  Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
    SectionHeadingRow("Inventory Analytics", "Unit-safe aggregation & movement tracking")
    inv.unmeasuredOrIncompatibleNote?.let { note ->
      WarningBanner(note)
    }
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
      TransparentMetricCard(inv.totalActiveItems, onInspectMetric, Modifier.weight(1f))
      TransparentMetricCard(inv.totalActiveBatches, onInspectMetric, Modifier.weight(1f))
    }
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
      TransparentMetricCard(inv.utilizationRatePercent, onInspectMetric, Modifier.weight(1f))
      TransparentMetricCard(inv.lowStockItemsCount, onInspectMetric, Modifier.weight(1f))
    }
    ChartCard {
      ZestoryDonutChart(
        title = "Active Items by Category",
        points = inv.categoryDistribution,
      )
    }
    ChartCard {
      ZestoryLineChart(
        title = "Stock Activity Trend",
        points = inv.quantityMovementTrend,
        primaryLegend = "Added",
        secondaryLegend = "Consumed",
        unitLabel = "events",
      )
    }
    RankingListCard("Most Frequently Used Ingredients", inv.frequentlyUsedIngredients, suffix = " uses", emptyText = "No consumption events recorded in this date range.")
    RankingListCard("Underused / Forgotten Stock", inv.underusedIngredients, suffix = "d idle", emptyText = "No idle items over 14 days.")
  }
}

@Composable
fun FreshnessAnalyticsSection(
  snapshot: UnifiedKitchenAnalyticsSnapshot,
  onInspectMetric: (TransparentMetric<*>) -> Unit,
) {
  val f = snapshot.freshness
  Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
    SectionHeadingRow("Freshness & Date Quality", "Verified dates vs estimated shelf windows")
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
      TransparentMetricCard(f.approachingRecordedDateCount, onInspectMetric, Modifier.weight(1f))
      TransparentMetricCard(f.inspectionOrReviewNeededCount, onInspectMetric, Modifier.weight(1f))
    }
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
      TransparentMetricCard(f.openedPackagesCount, onInspectMetric, Modifier.weight(1f))
      TransparentMetricCard(f.unopenedPackagesCount, onInspectMetric, Modifier.weight(1f))
    }
    TransparentMetricCard(f.freshnessActionsLogged, onInspectMetric, Modifier.fillMaxWidth())
    ChartCard {
      ZestoryDonutChart(
        title = "Assessed Freshness Status",
        points = f.statusDistribution,
      )
    }
    ChartCard {
      ZestoryBarChart(
        title = "Date Source Confidence",
        points = f.dateSourceConfidenceBreakdown,
        unitLabel = "batches",
      )
    }
  }
}

@Composable
fun RecipesAnalyticsSection(
  snapshot: UnifiedKitchenAnalyticsSnapshot,
  onInspectMetric: (TransparentMetric<*>) -> Unit,
) {
  val r = snapshot.recipes
  Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
    SectionHeadingRow("Recipes & Cooking Insights", "Only reflects confirmed cooked or completed entries")
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
      TransparentMetricCard(r.recipesCookedCount, onInspectMetric, Modifier.weight(1f))
      TransparentMetricCard(r.averageCookTimeMinutes, onInspectMetric, Modifier.weight(1f))
    }
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
      TransparentMetricCard(r.savedTotalCount, onInspectMetric, Modifier.weight(1f))
      TransparentMetricCard(r.savedAlsoCookedCount, onInspectMetric, Modifier.weight(1f))
    }
    TransparentMetricCard(r.ingredientUtilizationRatePercent, onInspectMetric, Modifier.fillMaxWidth())
    ChartCard {
      ZestoryBarChart(
        title = "Cuisine Breakdown",
        points = r.cuisinePreferences,
        unitLabel = "recipes",
      )
    }
    ChartCard {
      ZestoryBarChart(
        title = "Cook Time Distribution",
        points = r.cookingTimeDistribution,
        unitLabel = "recipes",
      )
    }
    RankingListCard("Most Prepared Recipes", r.mostPreparedRecipes, suffix = "x", emptyText = "No cooked recipe sessions logged in this period yet.")
  }
}

@Composable
fun ShoppingAnalyticsSection(
  snapshot: UnifiedKitchenAnalyticsSnapshot,
  onInspectMetric: (TransparentMetric<*>) -> Unit,
) {
  val s = snapshot.shopping
  Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
    SectionHeadingRow("Shopping & Purchase Analytics", "Missing prices are excluded rather than estimated")
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
      TransparentMetricCard(s.purchaseCount, onInspectMetric, Modifier.weight(1f))
      TransparentMetricCard(s.recordedSpendingTotal, onInspectMetric, Modifier.weight(1f))
    }
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
      TransparentMetricCard(s.activeShoppingCompletionPercent, onInspectMetric, Modifier.weight(1f))
      TransparentMetricCard(s.plannedVsPurchasedRatePercent, onInspectMetric, Modifier.weight(1f))
    }
    ChartCard {
      val pct = (s.activeShoppingCompletionPercent.value ?: 0) / 100f
      ZestoryProgressBar(
        label = "Active Shopping List Progress",
        progressFraction = pct,
        detailText = s.activeShoppingCompletionPercent.displayValue,
      )
    }
    ChartCard {
      ZestoryLineChart(
        title = "Recorded Spending Trend",
        points = s.spendingTrend,
        primaryLegend = "Recorded Spend",
        emptyMessage = "No purchase prices recorded in this date range.",
      )
    }
    RankingListCard("Frequently Purchased Items", s.frequentlyPurchasedIngredients, suffix = "x", emptyText = "No purchase trips logged in this date range.")
  }
}

@Composable
fun MealPlanningAnalyticsSection(
  snapshot: UnifiedKitchenAnalyticsSnapshot,
  onInspectMetric: (TransparentMetric<*>) -> Unit,
) {
  val mp = snapshot.mealPlanning
  Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
    SectionHeadingRow("Meal Planning & Leftovers", "Workspace-isolated calendar adherence")
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
      TransparentMetricCard(mp.plannedMealsCount, onInspectMetric, Modifier.weight(1f))
      TransparentMetricCard(mp.completedMealsCount, onInspectMetric, Modifier.weight(1f))
    }
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
      TransparentMetricCard(mp.planningConsistencyPercent, onInspectMetric, Modifier.weight(1f))
      TransparentMetricCard(mp.leftoverUtilizationPercent, onInspectMetric, Modifier.weight(1f))
    }
    TransparentMetricCard(mp.mealVarietyDistinctCount, onInspectMetric, Modifier.fillMaxWidth())
    ChartCard {
      ZestoryLineChart(
        title = "Planned vs Completed Meals",
        points = mp.weeklyPlanningTrend,
        primaryLegend = "Planned",
        secondaryLegend = "Completed",
        unitLabel = "meals",
      )
    }
  }
}

@Composable
fun FoodWasteAnalyticsSection(
  snapshot: UnifiedKitchenAnalyticsSnapshot,
  onInspectMetric: (TransparentMetric<*>) -> Unit,
) {
  val fw = snapshot.foodWaste
  Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
    SectionHeadingRow("Food Waste & Prevention", "Based on confirmed disposal logs & active consumption")
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
      TransparentMetricCard(fw.confirmedWasteRecordsCount, onInspectMetric, Modifier.weight(1f))
      TransparentMetricCard(fw.avoidableWasteCount, onInspectMetric, Modifier.weight(1f))
    }
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
      TransparentMetricCard(fw.wastePreventedActionsCount, onInspectMetric, Modifier.weight(1f))
      TransparentMetricCard(fw.measuredFinancialLoss, onInspectMetric, Modifier.weight(1f))
    }
    if (fw.wasteQuantitiesByUnitSummary.isNotEmpty()) {
      ChartCard {
        Text("Disposed Quantities by Unit", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(4.dp))
        Text(
          text = fw.wasteQuantitiesByUnitSummary.joinToString(" • "),
          style = MaterialTheme.typography.bodyMedium,
          color = ZestoryCharcoal,
        )
      }
    }
    ChartCard {
      ZestoryDonutChart(
        title = "Disposal Reasons Breakdown",
        points = fw.wasteReasonsDistribution,
      )
    }
    ChartCard {
      ZestoryBarChart(
        title = "Avoidable Waste Trend",
        points = fw.wasteTrend,
        unitLabel = "events",
      )
    }
    RankingListCard("Most Frequently Wasted Items", fw.topWastedIngredients, suffix = "x", emptyText = "Zero avoidable waste logs in this range.")
  }
}

@Composable
fun HouseholdAnalyticsSection(
  snapshot: UnifiedKitchenAnalyticsSnapshot,
  onInspectMetric: (TransparentMetric<*>) -> Unit,
) {
  val hh = snapshot.household
  Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
    SectionHeadingRow("Household Collaboration", "Permission-filtered shared activity")
    hh.permissionNotice?.let { notice ->
      WarningBanner(notice)
    }
    if (hh.isHouseholdActive && hh.isAuthorizedToView) {
      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        TransparentMetricCard(hh.sharedShoppingCompletionRate, onInspectMetric, Modifier.weight(1f))
        TransparentMetricCard(hh.tasksCompletedCount, onInspectMetric, Modifier.weight(1f))
      }
      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        TransparentMetricCard(hh.inventoryContributionsCount, onInspectMetric, Modifier.weight(1f))
        TransparentMetricCard(hh.mealPlanParticipationCount, onInspectMetric, Modifier.weight(1f))
      }
      ChartCard {
        ZestoryBarChart(
          title = "Member Activity & Task Participation",
          points = hh.memberParticipationChart,
          unitLabel = "actions",
        )
      }
    }
  }
}

@Composable
fun PredictionsSection(predictions: List<PredictiveForecastItem>) {
  Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    SectionHeadingRow("Predictive Intelligence", "Clearly separated estimates from historical usage")
    predictions.forEach { pred ->
      Card(
        colors = CardDefaults.cardColors(containerColor = ZestoryWarmSurface),
        border = BorderStroke(1.dp, ZestoryWarmOutline.copy(alpha = 0.7f)),
        shape = RoundedCornerShape(14.dp),
      ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Surface(
              color = if (pred.isEstimate) ZestoryWarningContainer else ZestoryForestGreenSoft,
              shape = RoundedCornerShape(8.dp),
            ) {
              Text(
                text = pred.kind.label,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                color = if (pred.isEstimate) ZestoryWarning else ZestoryForestGreen,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
              )
            }
            Text(pred.forecastHorizonLabel, style = MaterialTheme.typography.labelSmall, color = ZestoryMutedText)
          }
          Text(pred.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
          Text(pred.predictionSummary, style = MaterialTheme.typography.bodySmall, color = ZestoryCharcoal)
          Text(pred.reasoning, style = MaterialTheme.typography.labelSmall, color = ZestoryMutedText)
        }
      }
    }
  }
}

@Composable
fun PaginatedActivityFeedSection(
  feed: List<KitchenActivityFeedItem>,
  visibleLimit: Int,
  onLoadMore: () -> Unit,
) {
  Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    SectionHeadingRow("Detailed Kitchen Timeline", "Showing ${minOf(visibleLimit, feed.size)} of ${feed.size} recorded entries")
    if (feed.isEmpty()) {
      ChartCard {
        Text("No non-undone events or activity logs in the selected range.", style = MaterialTheme.typography.bodySmall, color = ZestoryMutedText)
      }
      return
    }
    val fmt = SimpleDateFormat("MMM d, HH:mm", Locale.getDefault())
    feed.take(visibleLimit).forEach { item ->
      Card(
        colors = CardDefaults.cardColors(containerColor = ZestoryWarmSurface),
        border = BorderStroke(1.dp, ZestoryWarmOutline.copy(alpha = 0.5f)),
        shape = RoundedCornerShape(12.dp),
      ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
          Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(item.categoryLabel, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold, color = ZestoryForestGreen)
            Text(fmt.format(Date(item.timestampMillis)), style = MaterialTheme.typography.labelSmall, color = ZestoryMutedText)
          }
          Text(item.title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
          Text(item.detail, style = MaterialTheme.typography.bodySmall, color = ZestoryMutedText)
          item.actorName?.let { actor ->
            Text("Member: $actor", style = MaterialTheme.typography.labelSmall, color = ZestoryMutedText)
          }
        }
      }
    }
    if (feed.size > visibleLimit) {
      Button(
        onClick = onLoadMore,
        colors = ButtonDefaults.buttonColors(containerColor = ZestoryForestGreen),
        modifier = Modifier
          .fillMaxWidth()
          .testTag("load_more_activity_button"),
      ) {
        Text("Load More (${feed.size - visibleLimit} remaining)")
      }
    }
  }
}

@Composable
private fun SectionHeadingRow(title: String, subtitle: String) {
  Column {
    Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = ZestoryCharcoal)
    Text(subtitle, style = MaterialTheme.typography.bodySmall, color = ZestoryMutedText)
  }
}

@Composable
private fun ChartCard(content: @Composable () -> Unit) {
  Card(
    modifier = Modifier.fillMaxWidth(),
    colors = CardDefaults.cardColors(containerColor = ZestoryWarmSurface),
    border = BorderStroke(1.dp, ZestoryWarmOutline.copy(alpha = 0.7f)),
    shape = RoundedCornerShape(16.dp),
  ) {
    Column(modifier = Modifier.padding(14.dp)) {
      content()
    }
  }
}

@Composable
private fun WarningBanner(message: String) {
  Surface(
    modifier = Modifier.fillMaxWidth(),
    color = ZestoryWarningContainer,
    shape = RoundedCornerShape(12.dp),
  ) {
    Text(
      text = message,
      style = MaterialTheme.typography.bodySmall,
      color = ZestoryCharcoal,
      modifier = Modifier.padding(12.dp),
    )
  }
}

@Composable
private fun RankingListCard(
  title: String,
  items: List<Pair<String, Int>>,
  suffix: String,
  emptyText: String,
) {
  ChartCard {
    Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
    Spacer(Modifier.height(8.dp))
    if (items.isEmpty()) {
      Text(emptyText, style = MaterialTheme.typography.bodySmall, color = ZestoryMutedText)
    } else {
      items.forEachIndexed { idx, (name, count) ->
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp),
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          Text("${idx + 1}. $name", style = MaterialTheme.typography.bodySmall, color = ZestoryCharcoal)
          Text("$count$suffix", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, color = ZestoryForestGreen)
        }
      }
    }
  }
}
