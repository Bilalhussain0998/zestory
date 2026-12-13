package com.example.feature.home

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Snooze
import androidx.compose.material.icons.outlined.ThumbDown
import androidx.compose.material.icons.outlined.ThumbUp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.designsystem.components.ZestoryProgressBar
import com.example.core.designsystem.components.ZestorySparkline
import com.example.core.designsystem.motion.LocalZestoryMotionConfig
import com.example.core.designsystem.motion.ZestoryCollapsibleSection
import com.example.core.designsystem.theme.ZestoryCharcoal
import com.example.core.designsystem.theme.ZestoryForestGreen
import com.example.core.designsystem.theme.ZestoryForestGreenSoft
import com.example.core.designsystem.theme.ZestoryMutedText
import com.example.core.designsystem.theme.ZestoryWarmOutline
import com.example.core.designsystem.theme.ZestoryWarmSurface
import com.example.core.designsystem.theme.ZestoryWarmSurfaceVariant
import com.example.core.designsystem.theme.ZestoryWarning
import com.example.core.designsystem.theme.ZestoryWarningContainer
import com.example.core.model.DashboardWidgetConfig
import com.example.core.model.DashboardWidgetType
import com.example.core.model.DietaryTag

@Composable
fun HomeDashboardWidgetCard(
  config: DashboardWidgetConfig,
  state: HomeUiState,
  onToggleCollapse: () -> Unit,
  onDismissInsight: (String) -> Unit,
  onSnoozeInsight: (String) -> Unit,
  onRateInsight: (String, Boolean) -> Unit,
  onOpenRoute: (String) -> Unit,
  onOpenRecipeDetail: (String) -> Unit,
  onOpenInventoryWorkspace: () -> Unit,
  onOpenAddInventory: () -> Unit,
  onOpenPlanning: (String) -> Unit,
  onOpenFoodSafety: (String) -> Unit,
  onOpenHouseholdHub: () -> Unit,
  onOpenDiscover: (DietaryTag?) -> Unit,
  onShowMoreActivity: () -> Unit,
  modifier: Modifier = Modifier,
) {
  Card(
    modifier = modifier
      .fillMaxWidth()
      .padding(horizontal = 20.dp)
      .testTag("home_widget_${config.widgetType.name.lowercase()}"),
    shape = RoundedCornerShape(20.dp),
    colors = CardDefaults.cardColors(containerColor = ZestoryWarmSurface),
    border = BorderStroke(1.dp, ZestoryWarmOutline.copy(alpha = 0.7f)),
  ) {
    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
      val motion = LocalZestoryMotionConfig.current
      val chevronAngle by animateFloatAsState(
        targetValue = if (config.isCollapsed) 0f else 180f,
        animationSpec = motion.snappySpring(),
        label = "widgetChevron_${config.widgetType.name}",
      )
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Column(modifier = Modifier.weight(1f)) {
          Text(config.widgetType.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = ZestoryCharcoal)
          Text(config.widgetType.subtitle, style = MaterialTheme.typography.labelSmall, color = ZestoryMutedText)
        }
        IconButton(
          onClick = onToggleCollapse,
          modifier = Modifier.testTag("collapse_widget_${config.widgetType.name.lowercase()}"),
        ) {
          Icon(
            imageVector = Icons.Outlined.ExpandMore,
            contentDescription = if (config.isCollapsed) "Expand ${config.widgetType.title}" else "Collapse ${config.widgetType.title}",
            modifier = Modifier.graphicsLayer { rotationZ = chevronAngle },
          )
        }
      }

      ZestoryCollapsibleSection(visible = !config.isCollapsed) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
      val snapshot = state.analyticsSnapshot
      when (config.widgetType) {
        DashboardWidgetType.KITCHEN_INSIGHTS -> {
          val list = state.insights.take(config.maxItemsToShow)
          if (list.isEmpty()) {
            WidgetEmptyText("Everything looks balanced right now — add ingredients or log meals to surface proactive tips.")
          } else {
            list.forEach { insight ->
              Surface(
                color = if (insight.isEstimate) ZestoryWarningContainer.copy(alpha = 0.6f) else ZestoryForestGreenSoft.copy(alpha = 0.75f),
                shape = RoundedCornerShape(14.dp),
              ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                  Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                  ) {
                    Text(
                      text = "${insight.kind.label} • ${insight.confidenceLabel}",
                      style = MaterialTheme.typography.labelSmall,
                      fontWeight = FontWeight.SemiBold,
                      color = if (insight.isEstimate) ZestoryWarning else ZestoryForestGreen,
                    )
                    Row {
                      IconButton(onClick = { onSnoozeInsight(insight.dedupKey) }, modifier = Modifier.size(32.dp)) {
                        Icon(Icons.Outlined.Snooze, contentDescription = "Snooze insight 24h", modifier = Modifier.size(16.dp))
                      }
                      IconButton(onClick = { onDismissInsight(insight.dedupKey) }, modifier = Modifier.size(32.dp)) {
                        Icon(Icons.Outlined.Close, contentDescription = "Dismiss insight", modifier = Modifier.size(16.dp))
                      }
                    }
                  }
                  Text(insight.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                  Text(insight.explanation, style = MaterialTheme.typography.bodySmall, color = ZestoryCharcoal)
                  Text(insight.whyItMatters, style = MaterialTheme.typography.labelSmall, color = ZestoryMutedText)
                  Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                  ) {
                    TextButton(onClick = { onOpenRoute(insight.actionTargetRoute) }) {
                      Text(insight.suggestedActionLabel, color = ZestoryForestGreen, fontWeight = FontWeight.SemiBold)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                      IconButton(onClick = { onRateInsight(insight.dedupKey, true) }, modifier = Modifier.size(32.dp)) {
                        Icon(
                          Icons.Outlined.ThumbUp,
                          contentDescription = "Mark helpful",
                          tint = if (insight.feedbackUseful == true) ZestoryForestGreen else ZestoryMutedText,
                          modifier = Modifier.size(16.dp),
                        )
                      }
                      IconButton(onClick = { onRateInsight(insight.dedupKey, false) }, modifier = Modifier.size(32.dp)) {
                        Icon(
                          Icons.Outlined.ThumbDown,
                          contentDescription = "Mark not helpful",
                          tint = if (insight.feedbackUseful == false) ZestoryWarning else ZestoryMutedText,
                          modifier = Modifier.size(16.dp),
                        )
                      }
                    }
                  }
                }
              }
            }
          }
        }

        DashboardWidgetType.INVENTORY_SUMMARY -> {
          val inv = state.inventorySummary
          Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            StatPill("${inv.totalIngredients} items", ZestoryForestGreenSoft, ZestoryForestGreen, Modifier.weight(1f))
            StatPill("${inv.lowStockCount} low stock", ZestoryForestGreenSoft, ZestoryForestGreen, Modifier.weight(1f))
            StatPill("${inv.approachingExpiryCount} urgent", if (inv.approachingExpiryCount > 0) ZestoryWarningContainer else ZestoryForestGreenSoft, if (inv.approachingExpiryCount > 0) ZestoryWarning else ZestoryForestGreen, Modifier.weight(1f))
          }
          if (config.showChartOrSparkline && snapshot != null && snapshot.inventory.quantityMovementTrend.isNotEmpty()) {
            ZestorySparkline(points = snapshot.inventory.quantityMovementTrend, modifier = Modifier.fillMaxWidth())
          }
          Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
              onClick = onOpenInventoryWorkspace,
              colors = ButtonDefaults.buttonColors(containerColor = ZestoryForestGreen, contentColor = Color.White),
              modifier = Modifier.weight(1f).testTag("home_open_inventory_button"),
            ) { Text("Open Inventory") }
            OutlinedButton(
              onClick = onOpenAddInventory,
              modifier = Modifier.weight(1f).testTag("home_add_inventory_button"),
            ) { Text("Add Stock") }
          }
        }

        DashboardWidgetType.FRESHNESS_OVERVIEW -> {
          val fresh = snapshot?.freshness
          if (fresh == null || state.inventorySummary.totalIngredients == 0) {
            WidgetEmptyText("No active batches tracked yet. Add food to monitor Use-By dates & opened packs.")
          } else {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
              StatPill("${fresh.approachingRecordedDateCount.displayValue} Use Soon", ZestoryWarningContainer, ZestoryWarning, Modifier.weight(1f))
              StatPill("${fresh.inspectionOrReviewNeededCount.displayValue} Inspect", ZestoryWarningContainer, ZestoryWarning, Modifier.weight(1f))
              StatPill("${fresh.openedPackagesCount.displayValue} Opened", ZestoryForestGreenSoft, ZestoryForestGreen, Modifier.weight(1f))
            }
          }
          OutlinedButton(
            onClick = { onOpenFoodSafety("OVERVIEW") },
            modifier = Modifier.fillMaxWidth().testTag("home_open_food_safety_button"),
          ) { Text("Food Safety & Freshness Hub", color = ZestoryForestGreen) }
        }

        DashboardWidgetType.EXPIRING_SOON -> {
          val items = state.expiringItems.take(config.maxItemsToShow)
          if (items.isEmpty()) {
            WidgetEmptyText("No items currently flagged near expiry.")
          } else {
            items.forEach { (name, status) ->
              WidgetLineRow(primary = name, secondary = status)
            }
          }
          TextButton(onClick = { onOpenFoodSafety("FRESHNESS") }) {
            Text("Review Freshness Dates", color = ZestoryForestGreen)
          }
        }

        DashboardWidgetType.UPCOMING_MEALS -> {
          val meals = state.upcomingMeals.take(config.maxItemsToShow)
          if (meals.isEmpty()) {
            WidgetEmptyText("No upcoming meals scheduled yet.")
          } else {
            meals.forEach { m ->
              WidgetLineRow(
                primary = m.customMealTitle ?: m.recipeId ?: m.slotDisplayName,
                secondary = "${m.localDateKey} • ${m.slotDisplayName}",
                onClick = { m.recipeId?.let(onOpenRecipeDetail) ?: onOpenPlanning("MEAL_PLAN") },
              )
            }
          }
          Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
              onClick = { onOpenPlanning("MEAL_PLAN") },
              colors = ButtonDefaults.buttonColors(containerColor = ZestoryForestGreen),
              modifier = Modifier.weight(1f).testTag("home_open_meal_plan_button"),
            ) { Text("Meal Plan") }
            OutlinedButton(
              onClick = { onOpenPlanning("CALENDAR_TASKS") },
              modifier = Modifier.weight(1f).testTag("home_open_calendar_button"),
            ) { Text("Calendar") }
            OutlinedButton(
              onClick = { onOpenPlanning("MEAL_PREP") },
              modifier = Modifier.weight(1f).testTag("home_open_meal_prep_button"),
            ) { Text("Prep") }
          }
        }

        DashboardWidgetType.RECIPE_SUGGESTIONS -> {
          val list = state.recommendedRecipes.take(config.maxItemsToShow)
          if (list.isEmpty()) {
            WidgetEmptyText("Explore recipes tailored to your dietary preferences.")
          } else {
            list.forEach { r ->
              WidgetLineRow(
                primary = r.title,
                secondary = "${r.cuisine} • ${r.totalMinutes}m",
                onClick = { onOpenRecipeDetail(r.id) },
              )
            }
          }
          TextButton(onClick = { onOpenDiscover(null) }) { Text("Explore All Recipes", color = ZestoryForestGreen) }
        }

        DashboardWidgetType.BEST_INGREDIENT_MATCHES -> {
          val matches = state.bestIngredientMatches.take(config.maxItemsToShow)
          if (matches.isEmpty()) {
            WidgetEmptyText("Add ingredients to your inventory to rank best pantry recipe matches.")
          } else {
            matches.forEach { (r, pct) ->
              WidgetLineRow(
                primary = r.title,
                secondary = "$pct% stock match",
                onClick = { onOpenRecipeDetail(r.id) },
              )
            }
          }
        }

        DashboardWidgetType.SHOPPING_PROGRESS -> {
          val total = state.shoppingTotalCount
          val done = state.shoppingCompletedCount
          val pct = if (total > 0) done.toFloat() / total else 0f
          ZestoryProgressBar(
            label = if (total == 0) "No active shopping items" else "$done of $total items checked",
            progressFraction = pct,
            detailText = if (total == 0) "Empty" else "${(pct * 100).toInt()}%",
          )
          snapshot?.shopping?.recordedSpendingTotal?.let { spend ->
            Text("Recorded Spend (30d): ${spend.displayValue}", style = MaterialTheme.typography.labelSmall, color = ZestoryMutedText)
          }
          TextButton(onClick = { onOpenPlanning("SHOPPING") }) { Text("Open Shopping Lists", color = ZestoryForestGreen) }
        }

        DashboardWidgetType.RESTOCKING_SUGGESTIONS -> {
          val recs = state.restockSuggestions.take(config.maxItemsToShow)
          if (recs.isEmpty()) {
            WidgetEmptyText("No low-stock or recurring restock alerts right now.")
          } else {
            recs.forEach { rec ->
              WidgetLineRow(primary = rec.displayName, secondary = rec.reason)
            }
          }
          TextButton(onClick = { onOpenPlanning("SHOPPING") }) { Text("Review in Shopping", color = ZestoryForestGreen) }
        }

        DashboardWidgetType.FOOD_WASTE_SUMMARY -> {
          val fw = snapshot?.foodWaste
          if (fw == null) {
            WidgetEmptyText("Waste insights appear as items are consumed or logged.")
          } else {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
              StatPill("${fw.avoidableWasteCount.displayValue} avoidable", ZestoryWarningContainer, ZestoryWarning, Modifier.weight(1f))
              StatPill("${fw.wastePreventedActionsCount.displayValue} used/saved", ZestoryForestGreenSoft, ZestoryForestGreen, Modifier.weight(1f))
            }
            Text(
              text = "Recorded Loss (30d): ${fw.measuredFinancialLoss.displayValue}",
              style = MaterialTheme.typography.labelSmall,
              color = ZestoryMutedText,
            )
          }
          TextButton(onClick = { onOpenFoodSafety("WASTE") }) { Text("Open Waste & Leftovers", color = ZestoryForestGreen) }
        }

        DashboardWidgetType.KITCHEN_TASKS -> {
          val tasks = state.openTasks.take(config.maxItemsToShow)
          if (tasks.isEmpty()) {
            WidgetEmptyText("No pending kitchen tasks due.")
          } else {
            tasks.forEach { task ->
              WidgetLineRow(primary = task.title, secondary = "${task.localDateKey}${task.assignedMemberName?.let { " • $it" } ?: ""}")
            }
          }
          TextButton(onClick = { onOpenPlanning("TASKS") }) { Text("Open Task Board", color = ZestoryForestGreen) }
        }

        DashboardWidgetType.HOUSEHOLD_ACTIVITY -> {
          if (!state.isSharedWorkspace) {
            WidgetEmptyText("Switch to a Household workspace above to track member updates & shared lists.")
          } else if (state.recentHouseholdActivities.isEmpty()) {
            WidgetEmptyText("No recent shared activity logged in ${state.activeWorkspaceName}.")
          } else {
            state.recentHouseholdActivities.take(config.maxItemsToShow).forEach { act ->
              WidgetLineRow(primary = act.title, secondary = "${act.actorName}: ${act.summary}")
            }
          }
          TextButton(onClick = onOpenHouseholdHub) { Text("Open Household Hub", color = ZestoryForestGreen) }
        }

        DashboardWidgetType.SAVED_RECIPES -> {
          val saved = state.savedRecipesList.take(config.maxItemsToShow)
          if (saved.isEmpty()) {
            WidgetEmptyText("Bookmark favorite recipes to see quick shortcuts here.")
          } else {
            saved.forEach { r ->
              WidgetLineRow(primary = r.title, secondary = "${r.cuisine} • ${r.totalMinutes}m", onClick = { onOpenRecipeDetail(r.id) })
            }
          }
        }

        DashboardWidgetType.RECENT_ACTIVITY -> {
          val feed = snapshot?.activityFeed.orEmpty()
          if (feed.isEmpty()) {
            WidgetEmptyText("Recent inventory updates, cooking logs, and safety reviews will appear here.")
          } else {
            feed.take(state.activityVisibleLimit).forEach { ev ->
              WidgetLineRow(primary = ev.title, secondary = ev.detail)
            }
            if (feed.size > state.activityVisibleLimit) {
              TextButton(onClick = onShowMoreActivity) {
                Text("Show more (${feed.size - state.activityVisibleLimit} left)", color = ZestoryForestGreen)
              }
            }
          }
        }
      }
        }
      }
    }
  }
}

@Composable
private fun StatPill(text: String, bg: Color, fg: Color, modifier: Modifier = Modifier) {
  Surface(color = bg, shape = RoundedCornerShape(10.dp), modifier = modifier) {
    Text(
      text = text,
      style = MaterialTheme.typography.labelMedium,
      fontWeight = FontWeight.SemiBold,
      color = fg,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
      modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
    )
  }
}

@Composable
private fun WidgetLineRow(primary: String, secondary: String, onClick: (() -> Unit)? = null) {
  Surface(
    color = ZestoryWarmSurfaceVariant.copy(alpha = 0.45f),
    shape = RoundedCornerShape(10.dp),
    modifier = if (onClick != null) Modifier.fillMaxWidth().clickable(onClick = onClick) else Modifier.fillMaxWidth(),
  ) {
    Row(
      modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Column(modifier = Modifier.weight(1f)) {
        Text(primary, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(secondary, style = MaterialTheme.typography.labelSmall, color = ZestoryMutedText, maxLines = 1, overflow = TextOverflow.Ellipsis)
      }
    }
  }
}

@Composable
private fun WidgetEmptyText(text: String) {
  Text(text = text, style = MaterialTheme.typography.bodySmall, color = ZestoryMutedText)
}
