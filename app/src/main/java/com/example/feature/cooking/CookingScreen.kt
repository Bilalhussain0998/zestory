package com.example.feature.cooking

import android.Manifest
import android.app.Activity
import android.os.Build
import android.view.WindowManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.outlined.AccessibilityNew
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Contrast
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.outlined.FormatListNumbered
import androidx.compose.material.icons.outlined.HealthAndSafety
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.RadioButtonUnchecked
import androidx.compose.material.icons.outlined.ScreenLockPortrait
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.cooking.CookingNotificationHelper
import com.example.core.cooking.CookingVoiceRecognizerHelper
import com.example.core.cooking.VoiceRecognizerEvent
import com.example.core.designsystem.motion.LocalZestoryMotionConfig
import com.example.core.designsystem.motion.ZestoryCollapsibleSection
import com.example.core.designsystem.motion.zestoryPressScale
import com.example.core.designsystem.theme.LocalAccessibilityPreferences
import com.example.core.designsystem.theme.LocalPerformanceProfile
import com.example.core.designsystem.theme.ZestoryForestGreen
import com.example.core.designsystem.theme.ZestoryForestGreenDeep
import com.example.core.designsystem.theme.ZestoryLeafGreen
import com.example.core.designsystem.theme.ZestoryLeafGreenContainer
import com.example.core.designsystem.theme.ZestoryWarning
import com.example.core.designsystem.theme.ZestoryWarningContainer
import com.example.core.model.CookingSessionStatus
import com.example.core.model.InstructionDetailLevel
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun CookingScreen(
  viewModel: CookingViewModel,
  onExitCooking: () -> Unit,
) {
  val state by viewModel.uiState.collectAsStateWithLifecycle()
  val recipe = state.recipe
  val session = state.session
  if (recipe == null || session == null) {
    Scaffold(
      topBar = {
        TopAppBar(
          title = { Text("Guided Cooking") },
          navigationIcon = {
            IconButton(
              onClick = onExitCooking,
              modifier = Modifier.minimumInteractiveComponentSize().testTag("cooking_missing_recipe_back"),
            ) {
              Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
            }
          },
        )
      },
    ) { inner ->
      Box(
        modifier = Modifier
          .fillMaxSize()
          .padding(inner)
          .padding(24.dp),
        contentAlignment = Alignment.Center,
      ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
          Text(
            text = "Recipe unavailable",
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.semantics { heading() },
          )
          Text(
            text = "This cooking session's recipe could not be loaded. Return cleanly to choose a recipe.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          Button(
            onClick = onExitCooking,
            colors = ButtonDefaults.buttonColors(containerColor = ZestoryForestGreen, contentColor = Color.White),
            modifier = Modifier.minimumInteractiveComponentSize(),
          ) {
            Text("Back to Kitchen")
          }
        }
      }
    }
    return
  }

  val context = LocalContext.current
  val coroutineScope = rememberCoroutineScope()
  val motion = LocalZestoryMotionConfig.current
  val effectiveReducedMotion = state.isReducedMotion ||
    motion.isReducedMotion ||
    LocalAccessibilityPreferences.current.reducedMotionEnabled ||
    LocalPerformanceProfile.current.reduceComplexAnimations
  val pagerState = rememberPagerState(initialPage = state.currentStepIndex, pageCount = { recipe.steps.size.coerceAtLeast(1) })

  var showOverviewSheet by remember { mutableStateOf(false) }
  var showAssistantSheet by remember { mutableStateOf(false) }
  var showCustomTimerDialog by remember { mutableStateOf(false) }
  var showTimerHistorySheet by remember { mutableStateOf(false) }
  var showAccessibilityDialog by remember { mutableStateOf(false) }
  var showExitCancelDialog by remember { mutableStateOf(false) }
  var zoomVisualRes by remember { mutableStateOf<Int?>(null) }
  var pendingTimerRequest by remember { mutableStateOf<Pair<String, Int>?>(null) }

  val voiceHelper = remember(context) { CookingVoiceRecognizerHelper(context) }

  val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current

  DisposableEffect(lifecycleOwner) {
    val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
      if (event == androidx.lifecycle.Lifecycle.Event.ON_PAUSE || event == androidx.lifecycle.Lifecycle.Event.ON_STOP) {
        voiceHelper.stopListening()
        viewModel.setVoiceListeningActive(false, null)
      }
    }
    lifecycleOwner.lifecycle.addObserver(observer)
    onDispose {
      lifecycleOwner.lifecycle.removeObserver(observer)
      voiceHelper.stopListening()
    }
  }

  // Keep screen awake ONLY when cooking session is actively running and keepScreenAwake is enabled
  DisposableEffect(state.keepScreenAwake, session.status) {
    val activity = context as? Activity
    val shouldKeepAwake = state.keepScreenAwake && session.status != CookingSessionStatus.PAUSED
    if (shouldKeepAwake) {
      activity?.window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    } else {
      activity?.window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }
    onDispose {
      activity?.window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
      voiceHelper.stopListening()
    }
  }

  // Permission launcher for Android 13+ timer completion notifications (requested only when starting a timer)
  val notificationPermLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.RequestPermission(),
  ) { _ ->
    pendingTimerRequest?.let { (lbl, secs) ->
      viewModel.startSuggestedTimer(lbl, secs, pagerState.currentPage + 1)
      pendingTimerRequest = null
    }
  }

  // Permission launcher for opt-in Voice Assistant (RECORD_AUDIO only on user mic tap)
  val micPermLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.RequestPermission(),
  ) { granted ->
    if (granted) {
      viewModel.setVoiceListeningActive(true, "Listening for cooking commands...")
      voiceHelper.startListening(state.languageCode) { event ->
        when (event) {
          is VoiceRecognizerEvent.PartialResult -> viewModel.setVoiceListeningActive(true, event.text)
          is VoiceRecognizerEvent.FinalResult -> {
            viewModel.handleVoiceTranscript(event.transcript) { targetIdx ->
              coroutineScope.launch { pagerState.animateScrollToPage(targetIdx) }
            }
          }
          is VoiceRecognizerEvent.Error -> viewModel.setVoiceListeningActive(true, event.message)
          else -> Unit
        }
      }
    } else {
      viewModel.setVoiceListeningActive(
        true,
        "Microphone permission declined — typed voice commands remain available below.",
      )
    }
  }

  LaunchedEffect(pagerState.currentPage) {
    viewModel.setStepIndex(pagerState.currentPage)
  }

  LaunchedEffect(state.currentStepIndex, effectiveReducedMotion) {
    if (pagerState.currentPage != state.currentStepIndex && state.currentStepIndex in 0 until pagerState.pageCount) {
      if (effectiveReducedMotion) {
        pagerState.scrollToPage(state.currentStepIndex)
      } else {
        pagerState.animateScrollToPage(state.currentStepIndex)
      }
    }
  }

  LaunchedEffect(state.justCompletedTimerLabel, state.timerVibrationEnabled) {
    if (state.justCompletedTimerLabel != null && state.timerVibrationEnabled) {
      CookingNotificationHelper.triggerTimerVibration(context)
    }
  }

  val startStepTimerSafely: (String, Int) -> Unit = { label, secs ->
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !CookingNotificationHelper.hasNotificationPermission(context)) {
      pendingTimerRequest = label to secs
      notificationPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
    } else {
      viewModel.startSuggestedTimer(label, secs, pagerState.currentPage + 1)
    }
  }

  val bgColor = if (state.isHighContrastCooking) Color(0xFF0A140E) else MaterialTheme.colorScheme.background
  val fgColor = if (state.isHighContrastCooking) Color.White else MaterialTheme.colorScheme.onBackground
  val cardColor = if (state.isHighContrastCooking) Color(0xFF14241B) else MaterialTheme.colorScheme.surface
  val textScale = state.cookingTextScale

  Scaffold(
    containerColor = bgColor,
    topBar = {
      TopAppBar(
        title = {
          Column {
            Text(recipe.title, style = MaterialTheme.typography.titleMedium, color = fgColor, maxLines = 1)
            Text(
              text = "Step ${pagerState.currentPage + 1}/${recipe.steps.size} • ${session.servings} srv • ${session.status.label}",
              style = MaterialTheme.typography.bodySmall,
              color = if (state.isHighContrastCooking) ZestoryLeafGreen else MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        },
        navigationIcon = {
          IconButton(
            onClick = { showExitCancelDialog = true },
            modifier = Modifier.minimumInteractiveComponentSize().testTag("cooking_exit_button"),
          ) {
            Icon(Icons.Outlined.Close, contentDescription = "Exit or pause cooking", tint = fgColor)
          }
        },
        actions = {
          IconButton(
            onClick = viewModel::pauseCookingSession,
            modifier = Modifier.minimumInteractiveComponentSize().testTag("cooking_pause_button"),
          ) {
            Icon(
              imageVector = if (session.status == CookingSessionStatus.PAUSED) Icons.Outlined.PlayArrow else Icons.Outlined.Pause,
              contentDescription = if (session.status == CookingSessionStatus.PAUSED) "Resume session" else "Pause session",
              tint = fgColor,
            )
          }
          IconButton(
            onClick = { showAccessibilityDialog = true },
            modifier = Modifier.minimumInteractiveComponentSize().testTag("cooking_accessibility_button"),
          ) {
            Icon(Icons.Outlined.AccessibilityNew, contentDescription = "Hands-free & contrast settings", tint = fgColor)
          }
          IconButton(
            onClick = { showAssistantSheet = true },
            modifier = Modifier.minimumInteractiveComponentSize().testTag("cooking_assistant_button"),
          ) {
            Icon(Icons.Outlined.AutoAwesome, contentDescription = "Cooking assistant", tint = if (state.isHighContrastCooking) ZestoryLeafGreen else ZestoryForestGreen)
          }
          IconButton(
            onClick = { showOverviewSheet = true },
            modifier = Modifier.minimumInteractiveComponentSize().testTag("cooking_overview_button"),
          ) {
            Icon(Icons.Outlined.FormatListNumbered, contentDescription = "Step overview", tint = fgColor)
          }
        },
        colors = TopAppBarDefaults.topAppBarColors(containerColor = bgColor),
      )
    },
    bottomBar = {
      if (state.workspaceMode == CookingWorkspaceMode.STEP_BY_STEP) {
        Surface(color = cardColor, shadowElevation = 6.dp) {
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .navigationBarsPadding()
              .padding(horizontal = 20.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
          ) {
            OutlinedButton(
              onClick = {
                val target = (pagerState.currentPage - 1).coerceAtLeast(0)
                coroutineScope.launch {
                  if (effectiveReducedMotion) pagerState.scrollToPage(target) else pagerState.animateScrollToPage(target)
                }
              },
              enabled = pagerState.currentPage > 0,
              shape = RoundedCornerShape(14.dp),
              modifier = Modifier.weight(1f).height(54.dp).testTag("cooking_prev_button"),
            ) {
              Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null)
              Spacer(Modifier.width(6.dp))
              Text("Previous")
            }

            val isLast = pagerState.currentPage == recipe.steps.lastIndex
            val nextInteraction = remember { MutableInteractionSource() }
            Button(
              onClick = {
                if (isLast) {
                  viewModel.onFinishCookingRequested(onExitCooking)
                } else {
                  val target = pagerState.currentPage + 1
                  coroutineScope.launch {
                    if (effectiveReducedMotion) pagerState.scrollToPage(target) else pagerState.animateScrollToPage(target)
                  }
                }
              },
              interactionSource = nextInteraction,
              colors = ButtonDefaults.buttonColors(containerColor = ZestoryForestGreen, contentColor = Color.White),
              shape = RoundedCornerShape(14.dp),
              modifier = Modifier
                .weight(1f)
                .height(54.dp)
                .zestoryPressScale(nextInteraction)
                .testTag("cooking_next_button"),
            ) {
              Text(if (isLast) "Finish" else "Next")
              if (!isLast) {
                Spacer(Modifier.width(6.dp))
                Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = null)
              }
            }
          }
        }
      }
    },
  ) { innerPadding ->
    Box(
      modifier = Modifier
        .fillMaxSize()
        .padding(innerPadding),
      contentAlignment = Alignment.TopCenter,
    ) {
      Column(
        modifier = Modifier
          .fillMaxSize()
          .widthIn(max = 720.dp),
      ) {
        val rawStepProgress = (session.completedStepNumbers.size.coerceAtLeast(pagerState.currentPage + 1)).toFloat() / recipe.steps.size.coerceAtLeast(1)
        val animatedStepProgress by animateFloatAsState(
          targetValue = rawStepProgress.coerceIn(0f, 1f),
          animationSpec = motion.spatialSpring(),
          label = "cookingStepProgress",
        )
        LinearProgressIndicator(
          progress = { if (effectiveReducedMotion) rawStepProgress.coerceIn(0f, 1f) else animatedStepProgress },
          color = ZestoryForestGreen,
          trackColor = ZestoryLeafGreen.copy(alpha = 0.25f),
          modifier = Modifier.fillMaxWidth().height(5.dp),
        )

        // Prepare Checklist vs Step-by-Step Cooking Switch
        TabRow(
          selectedTabIndex = state.workspaceMode.ordinal,
          containerColor = cardColor,
          contentColor = if (state.isHighContrastCooking) ZestoryLeafGreen else ZestoryForestGreen,
        ) {
          Tab(
            selected = state.workspaceMode == CookingWorkspaceMode.PREP_CHECKLIST,
            onClick = { viewModel.setWorkspaceMode(CookingWorkspaceMode.PREP_CHECKLIST) },
            text = { Text("Prep & Checklists (${session.checkedIngredientIds.size}/${recipe.ingredients.size})") },
            modifier = Modifier.testTag("cooking_tab_prep"),
          )
          Tab(
            selected = state.workspaceMode == CookingWorkspaceMode.STEP_BY_STEP,
            onClick = { viewModel.setWorkspaceMode(CookingWorkspaceMode.STEP_BY_STEP) },
            text = { Text("Cook Steps (${session.completedStepNumbers.size}/${recipe.steps.size})") },
            modifier = Modifier.testTag("cooking_tab_cook"),
          )
        }

        // Session Status / Restoration / Pause Banner
        ZestoryCollapsibleSection(visible = state.statusBannerMessage != null) {
          state.statusBannerMessage?.let { msg ->
            Surface(color = ZestoryLeafGreenContainer, modifier = Modifier.fillMaxWidth()) {
              Row(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
              ) {
                Text(
                  text = msg,
                  style = MaterialTheme.typography.labelMedium,
                  color = ZestoryForestGreenDeep,
                  modifier = Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite },
                )
                TextButton(onClick = viewModel::dismissStatusBanner) { Text("Dismiss") }
              }
            }
          }
        }

        ZestoryCollapsibleSection(visible = session.status == CookingSessionStatus.PAUSED) {
          Surface(color = ZestoryWarningContainer, modifier = Modifier.fillMaxWidth()) {
            Row(
              modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.SpaceBetween,
            ) {
              Text("Cooking paused — progress & timers are preserved.", style = MaterialTheme.typography.labelMedium)
              Button(
                onClick = viewModel::pauseCookingSession,
                colors = ButtonDefaults.buttonColors(containerColor = ZestoryForestGreen),
              ) { Text("Resume") }
            }
          }
        }

        // Persistent Multi-Timer Bar (always accessible)
        MultiTimerWorkspaceBar(
          timers = state.timers,
          onToggleTimer = viewModel::toggleTimerRunning,
          onAdjustTimer = viewModel::adjustTimer,
          onCancelTimer = viewModel::cancelTimer,
          onOpenAddCustomTimer = { showCustomTimerDialog = true },
          onOpenHistory = { showTimerHistorySheet = true },
        )

        if (state.workspaceMode == CookingWorkspaceMode.PREP_CHECKLIST) {
          PrepOverviewWorkspace(
            recipe = recipe,
            session = session,
            state = state,
            viewModel = viewModel,
            onStartStepByStep = { viewModel.setWorkspaceMode(CookingWorkspaceMode.STEP_BY_STEP) },
          )
        } else {
          // Adaptive Detail Level Selector
          LazyRow(
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            items(InstructionDetailLevel.entries, key = { it.name }) { level ->
              FilterChip(
                selected = state.instructionDetailLevel == level,
                onClick = { viewModel.setInstructionDetailLevel(level) },
                label = { Text(level.label, style = MaterialTheme.typography.labelSmall) },
                modifier = Modifier.testTag("cooking_detail_${level.name}"),
              )
            }
          }

          // Advisory Session Intelligence Banner
          state.sessionIntelligence?.let { intel ->
            if (intel.incompletePriorSteps.isNotEmpty()) {
              Surface(
                color = ZestoryWarningContainer,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 2.dp),
                shape = RoundedCornerShape(10.dp),
              ) {
                Text(
                  text = intel.nextActionSuggestion,
                  style = MaterialTheme.typography.labelSmall,
                  modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                )
              }
            }
          }

          // Swipeable Distraction-Free Step Pager
          HorizontalPager(
            state = pagerState,
            modifier = Modifier.weight(1f).fillMaxWidth(),
          ) { pageIndex ->
            val step = state.structuredSteps.getOrNull(pageIndex) ?: return@HorizontalPager
            var noteDraft by remember(step.stepNumber, step.personalNote) { mutableStateOf(step.personalNote) }

            Column(
              modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 12.dp),
              verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
              // Step Header & Manual Complete Toggle
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Surface(shape = RoundedCornerShape(50), color = ZestoryLeafGreenContainer) {
                  Text(
                    text = "Step ${step.stepNumber} • ${step.title}",
                    style = MaterialTheme.typography.labelLarge,
                    color = ZestoryForestGreenDeep,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                  )
                }
                val stepDoneTint by animateColorAsState(
                  targetValue = if (step.isCompleted) ZestoryForestGreen else fgColor,
                  animationSpec = motion.shortTween(),
                  label = "cookingStepDoneTint_${step.stepNumber}",
                )
                OutlinedButton(
                  onClick = { viewModel.toggleStepComplete(step.stepNumber) },
                  shape = RoundedCornerShape(50),
                  modifier = Modifier.minimumInteractiveComponentSize().testTag("cooking_mark_step_complete"),
                ) {
                  AnimatedContent(
                    targetState = step.isCompleted,
                    transitionSpec = { fadeIn(motion.shortTween()) togetherWith fadeOut(motion.shortTween()) },
                    label = "cookingStepDoneIcon_${step.stepNumber}",
                  ) { done ->
                    Icon(
                      imageVector = if (done) Icons.Outlined.CheckCircle else Icons.Outlined.RadioButtonUnchecked,
                      contentDescription = "Mark step complete",
                      tint = stepDoneTint,
                      modifier = Modifier.size(18.dp),
                    )
                  }
                  Spacer(Modifier.width(4.dp))
                  Text(if (step.isCompleted) "Done" else "Mark Done", color = fgColor)
                }
              }

              // Visual Guidance Card (matches step context, zoomable, never autoplays video)
              StepVisualReferenceCard(
                visualRes = step.visualRes,
                description = step.visualDescription,
                onClickZoom = { zoomVisualRes = step.visualRes },
              )

              // Main Instruction (scaled by hands-free text size; calm swap when detail level changes)
              AnimatedContent(
                targetState = step.adaptedInstruction,
                transitionSpec = {
                  if (effectiveReducedMotion) androidx.compose.animation.EnterTransition.None togetherWith androidx.compose.animation.ExitTransition.None
                  else fadeIn(motion.shortTween()) togetherWith fadeOut(motion.shortTween())
                },
                label = "cookingInstructionText_${step.stepNumber}",
              ) { adaptedText ->
                Text(
                  text = adaptedText,
                  fontSize = (20f * textScale).sp,
                  lineHeight = (28f * textScale).sp,
                  fontWeight = FontWeight.Medium,
                  color = fgColor,
                )
              }

              // Step Metadata Badges (Technique, Equipment, Estimated Duration)
              FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Surface(shape = RoundedCornerShape(8.dp), color = ZestoryLeafGreenContainer) {
                  Text("Technique: ${step.cookingTechnique}", style = MaterialTheme.typography.labelSmall, color = ZestoryForestGreenDeep, modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp))
                }
                step.estimatedMinutes?.let { mins ->
                  Surface(shape = RoundedCornerShape(8.dp), color = ZestoryLeafGreenContainer) {
                    Text("~${mins} min", style = MaterialTheme.typography.labelSmall, color = ZestoryForestGreenDeep, modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp))
                  }
                }
                step.requiredEquipment.forEach { eq ->
                  Surface(shape = RoundedCornerShape(8.dp), color = cardColor, border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)) {
                    Text(eq, style = MaterialTheme.typography.labelSmall, color = fgColor, modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp))
                  }
                }
              }

              // Step Ingredients & Prep Actions
              if (step.requiredIngredients.isNotEmpty()) {
                Card(shape = RoundedCornerShape(14.dp), colors = CardDefaults.cardColors(containerColor = cardColor)) {
                  Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("In This Step", style = MaterialTheme.typography.labelLarge, color = if (state.isHighContrastCooking) ZestoryLeafGreen else ZestoryForestGreenDeep)
                    step.requiredIngredients.forEach { ref ->
                      Text(
                        "• ${ref.name}: ${ref.formattedQuantity} (${ref.preparationAction})",
                        style = MaterialTheme.typography.bodySmall,
                        color = fgColor,
                      )
                    }
                  }
                }
              }

              // Reliable Temperature & Food Safety Callout (explicit attribution)
              step.temperatureGuidance?.let { tg ->
                Card(
                  shape = RoundedCornerShape(14.dp),
                  colors = CardDefaults.cardColors(containerColor = ZestoryWarningContainer),
                ) {
                  Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                      Icon(Icons.Outlined.HealthAndSafety, contentDescription = null, tint = ZestoryWarning, modifier = Modifier.size(18.dp))
                      Text("Verified Temperature Reference", style = MaterialTheme.typography.labelLarge, color = ZestoryWarning)
                    }
                    Text(tg.displayText, style = MaterialTheme.typography.bodySmall)
                    Text("Source: ${tg.sourceAttribution}", style = MaterialTheme.typography.labelSmall)
                  }
                }
              }

              if (step.safetyNotes.isNotEmpty()) {
                Surface(shape = RoundedCornerShape(12.dp), color = ZestoryWarningContainer, modifier = Modifier.fillMaxWidth()) {
                  Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    step.safetyNotes.forEach { sn ->
                      Text("Safety: $sn", style = MaterialTheme.typography.labelSmall)
                    }
                  }
                }
              }

              step.tipNote?.let { note ->
                Card(shape = RoundedCornerShape(14.dp), colors = CardDefaults.cardColors(containerColor = cardColor)) {
                  Text(
                    text = "Chef Tip: $note\nCommon Pitfall: ${step.commonMistakesNote}",
                    style = MaterialTheme.typography.bodySmall,
                    color = fgColor.copy(alpha = 0.85f),
                    modifier = Modifier.padding(12.dp),
                  )
                }
              }

              // Explicit Step Timer Start Button (never starts automatically!)
              step.suggestedTimerSeconds?.let { secs ->
                OutlinedButton(
                  onClick = { startStepTimerSafely(step.title, secs) },
                  shape = RoundedCornerShape(14.dp),
                  modifier = Modifier.minimumInteractiveComponentSize().testTag("cooking_start_timer_button"),
                ) {
                  Icon(Icons.Outlined.Timer, contentDescription = null)
                  Spacer(Modifier.width(8.dp))
                  Text("Start ${secs / 60} min Timer (Step ${step.stepNumber})", color = fgColor)
                }
              }

              // Contextual Step Help & Opt-in Voice Command Bar
              ContextualHelpAndVoiceStrip(
                isVoiceActive = state.isVoiceActive,
                voiceStatus = state.voiceStatusMessage,
                isLoadingHelp = state.isLoadingContextHelp,
                onToggleVoice = {
                  if (state.isVoiceActive) {
                    voiceHelper.stopListening()
                    viewModel.setVoiceListeningActive(false, null)
                  } else if (!state.userPreferences.dataGovernancePreferences.voiceInputEnabled) {
                    viewModel.setVoiceListeningActive(
                      true,
                      "Voice Input is turned off in Consent Management. Typed commands remain available below.",
                    )
                  } else {
                    micPermLauncher.launch(Manifest.permission.RECORD_AUDIO)
                  }
                },
                onSubmitVoiceCommandText = { cmd ->
                  viewModel.handleVoiceTranscript(cmd) { idx ->
                    coroutineScope.launch { pagerState.animateScrollToPage(idx) }
                  }
                },
                onSelectTopic = viewModel::requestContextHelp,
              )

              state.contextHelpAdvice?.let { advice ->
                if (advice.stepNumber == step.stepNumber) {
                  Card(
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(containerColor = ZestoryLeafGreenContainer),
                    border = BorderStroke(1.dp, ZestoryForestGreen.copy(alpha = 0.4f)),
                  ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                      Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text(advice.title, style = MaterialTheme.typography.titleSmall, color = ZestoryForestGreenDeep)
                        TextButton(onClick = viewModel::dismissContextHelp) { Text("Close") }
                      }
                      Text(advice.content, style = MaterialTheme.typography.bodySmall, color = ZestoryForestGreenDeep)
                      Text("Source: ${advice.provenanceLabel}", style = MaterialTheme.typography.labelSmall, color = ZestoryForestGreen)
                      advice.safetyDisclaimer?.let { disc ->
                        Text(disc, style = MaterialTheme.typography.labelSmall, color = ZestoryWarning)
                      }
                    }
                  }
                }
              }

              // Editable Personal Step Note
              OutlinedTextField(
                value = noteDraft,
                onValueChange = { noteDraft = it },
                label = { Text("Personal Note for Step ${step.stepNumber}") },
                trailingIcon = {
                  IconButton(onClick = { viewModel.saveStepPersonalNote(step.stepNumber, noteDraft) }) {
                    Icon(Icons.Outlined.EditNote, contentDescription = "Save step note")
                  }
                },
                modifier = Modifier.fillMaxWidth(),
              )
              Spacer(Modifier.height(12.dp))
            }
          }
        }
      }
    }
  }

  // Step Overview Bottom Sheet
  if (showOverviewSheet) {
    ModalBottomSheet(onDismissRequest = { showOverviewSheet = false }) {
      LazyColumn(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        item {
          Text("Steps Overview (${session.completedStepNumbers.size}/${recipe.steps.size} Done)", style = MaterialTheme.typography.titleLarge)
        }
        itemsIndexed(state.structuredSteps) { index, step ->
          Card(
            shape = RoundedCornerShape(14.dp),
            colors = CardDefaults.cardColors(
              containerColor = if (index == pagerState.currentPage) ZestoryLeafGreenContainer else MaterialTheme.colorScheme.surface,
            ),
            modifier = Modifier
              .fillMaxWidth()
              .clickable {
                showOverviewSheet = false
                viewModel.setWorkspaceMode(CookingWorkspaceMode.STEP_BY_STEP)
                coroutineScope.launch { pagerState.scrollToPage(index) }
              },
          ) {
            Row(modifier = Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
              Icon(
                imageVector = if (step.isCompleted) Icons.Outlined.CheckCircle else Icons.Outlined.RadioButtonUnchecked,
                contentDescription = null,
                tint = if (step.isCompleted) ZestoryForestGreen else MaterialTheme.colorScheme.onSurfaceVariant,
              )
              Column(modifier = Modifier.weight(1f)) {
                Text("Step ${step.stepNumber}: ${step.title}", style = MaterialTheme.typography.titleSmall)
                Text(step.adaptedInstruction, style = MaterialTheme.typography.bodySmall, maxLines = 2)
              }
            }
          }
        }
        item { Spacer(Modifier.height(20.dp)) }
      }
    }
  }

  // Completed Timer Alert Dialog
  state.justCompletedTimerLabel?.let { label ->
    AlertDialog(
      onDismissRequest = { viewModel.acknowledgeCompletedTimer() },
      title = { Text("Timer Complete") },
      text = {
        val stepTxt = state.justCompletedTimerStepNumber?.let { " (Step $it)" }.orEmpty()
        Text("\"$label\"$stepTxt has finished. Steps never auto-advance — check food readiness safely.")
      },
      confirmButton = {
        Button(
          onClick = { viewModel.acknowledgeCompletedTimer() },
          colors = ButtonDefaults.buttonColors(containerColor = ZestoryForestGreen),
        ) { Text("OK") }
      },
    )
  }

  // Contextual Kitchen Assistant Bottom Sheet
  if (showAssistantSheet) {
    var question by remember { mutableStateOf("") }
    ModalBottomSheet(onDismissRequest = { showAssistantSheet = false }) {
      Column(
        modifier = Modifier
          .fillMaxWidth()
          .verticalScroll(rememberScrollState())
          .padding(horizontal = 20.dp, vertical = 10.dp)
          .navigationBarsPadding(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        Text("Kitchen Cooking Assistant (Step ${pagerState.currentPage + 1})", style = MaterialTheme.typography.titleLarge)
        Text(
          text = "Context: ${recipe.title} • Step ${pagerState.currentPage + 1} • ${state.timers.size} timer(s)",
          style = MaterialTheme.typography.bodySmall,
          color = ZestoryForestGreen,
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
          listOf(
            "What does this cooking step mean?",
            "How do I know when onions are ready?",
            "Can I prepare this without an oven?",
            "Why is my sauce too thick?",
            "What should I do next?",
          ).forEach { prompt ->
            FilterChip(
              selected = false,
              onClick = {
                question = prompt
                viewModel.askCookingAssistant(prompt)
              },
              label = { Text(prompt, style = MaterialTheme.typography.labelSmall) },
            )
          }
        }
        OutlinedTextField(
          value = question,
          onValueChange = { question = it },
          label = { Text("Ask about this step, substitutions, or safety") },
          singleLine = true,
          modifier = Modifier.fillMaxWidth().testTag("cooking_assistant_input"),
        )
        Button(
          onClick = { viewModel.askCookingAssistant(question) },
          enabled = question.isNotBlank() && !state.isAssistantLoading,
          colors = ButtonDefaults.buttonColors(containerColor = ZestoryForestGreen, contentColor = Color.White),
          modifier = Modifier.fillMaxWidth().testTag("cooking_assistant_ask_button"),
        ) {
          Text(if (state.isAssistantLoading) "Thinking..." else "Ask Cooking Assistant")
        }
        state.assistantStatusMessage?.let { msg ->
          Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surfaceVariant) {
            Text(msg, style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(10.dp))
          }
        }
        state.assistantResponse?.let { reply ->
          Card(
            shape = RoundedCornerShape(14.dp),
            colors = CardDefaults.cardColors(containerColor = ZestoryLeafGreenContainer),
          ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
              Text(reply.answer, style = MaterialTheme.typography.bodyMedium, color = ZestoryForestGreenDeep)
              reply.safetyGuidanceNote?.let { note ->
                Text(note, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
              }
            }
          }
        }
        Spacer(Modifier.height(12.dp))
      }
    }
  }

  // Exit / Pause / Cancel Cooking Confirmation Dialog
  if (showExitCancelDialog) {
    AlertDialog(
      onDismissRequest = { showExitCancelDialog = false },
      title = { Text("Leave Cooking Mode?") },
      text = {
        Text("You can pause and keep your progress & timers saved in the Kitchen Companion, or cancel this session.")
      },
      confirmButton = {
        Button(
          onClick = {
            showExitCancelDialog = false
            onExitCooking()
          },
          colors = ButtonDefaults.buttonColors(containerColor = ZestoryForestGreen),
        ) { Text("Keep Progress & Exit") }
      },
      dismissButton = {
        TextButton(
          onClick = {
            showExitCancelDialog = false
            viewModel.cancelCookingSession(onExitCooking)
          },
        ) { Text("Cancel Session", color = ZestoryWarning) }
      },
    )
  }

  // Hands-Free & Cooking Accessibility Dialog
  if (showAccessibilityDialog) {
    AlertDialog(
      onDismissRequest = { showAccessibilityDialog = false },
      title = { Text("Hands-Free & Cooking Display") },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
          Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
              Icon(Icons.Outlined.Contrast, contentDescription = null)
              Text("High-Contrast Cooking")
            }
            Switch(checked = state.isHighContrastCooking, onCheckedChange = { viewModel.toggleHighContrastCooking() })
          }
          Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
              Icon(Icons.Outlined.ScreenLockPortrait, contentDescription = null)
              Text("Keep Screen Awake")
            }
            Switch(checked = state.keepScreenAwake, onCheckedChange = { viewModel.toggleKeepScreenAwake() })
          }
          Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("Reduced Motion Transitions")
            Switch(checked = state.isReducedMotion, onCheckedChange = { viewModel.toggleReducedMotion() })
          }
          Text("Cooking Text Size")
          Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(1.0f to "Normal", 1.2f to "Large", 1.38f to "XL").forEach { (scale, lbl) ->
              FilterChip(
                selected = kotlin.math.abs(state.cookingTextScale - scale) < 0.05f,
                onClick = { viewModel.setCookingTextScale(scale) },
                label = { Text(lbl) },
              )
            }
          }
        }
      },
      confirmButton = {
        TextButton(onClick = { showAccessibilityDialog = false }) { Text("Done") }
      },
    )
  }

  // Add Custom Timer Dialog
  if (showCustomTimerDialog) {
    AddCustomTimerDialog(
      onDismiss = { showCustomTimerDialog = false },
      onStartTimer = { lbl, mins ->
        viewModel.startCustomTimer(lbl, mins)
      },
    )
  }

  // Timer History Sheet
  if (showTimerHistorySheet) {
    TimerHistorySheet(
      history = state.timerHistory,
      onDismiss = { showTimerHistorySheet = false },
    )
  }

  // Zoomable Visual Reference Dialog
  zoomVisualRes?.let { resId ->
    AlertDialog(
      onDismissRequest = { zoomVisualRes = null },
      title = { Text("Step Visual Reference") },
      text = {
        Image(
          painter = painterResource(id = resId),
          contentDescription = "Zoomed step reference",
          contentScale = ContentScale.Crop,
          modifier = Modifier.fillMaxWidth().height(260.dp).clip(RoundedCornerShape(14.dp)),
        )
      },
      confirmButton = { TextButton(onClick = { zoomVisualRes = null }) { Text("Close") } },
    )
  }

  // Ingredient Substitution Suggestions Dialog
  state.substitutionIngredientTarget?.let { targetIng ->
    AlertDialog(
      onDismissRequest = viewModel::dismissSubstitutionDialog,
      title = { Text("Substitutes for $targetIng") },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
          if (state.substitutionSuggestions.isNotEmpty()) {
            state.substitutionSuggestions.forEach { opt ->
              Text("• ${opt.substituteName}: ${opt.tasteImpact}", style = MaterialTheme.typography.bodySmall)
            }
          } else {
            state.substitutionFallbackNames.forEach { name ->
              Text("• Safe swap idea: $name", style = MaterialTheme.typography.bodySmall)
            }
          }
          Text(
            "Verify package labels against allergies and dietary settings before substituting.",
            style = MaterialTheme.typography.labelSmall,
            color = ZestoryWarning,
          )
        }
      },
      confirmButton = { TextButton(onClick = viewModel::dismissSubstitutionDialog) { Text("OK") } },
    )
  }

  // Post-Cooking Completion, Feedback & Confirmed Inventory Consumption Sheet
  if (state.showPostCookCompletionSheet || state.showPostCookDeductionSheet) {
    val elapsedMins = ((System.currentTimeMillis() - session.sessionStartedAtMillis) / 60_000L).toInt()
      .coerceAtLeast(1)
    PostCookingCompletionSheet(
      recipe = recipe,
      defaultServings = session.servings,
      sessionElapsedMinutes = elapsedMins,
      proposedDeductions = state.proposedDeductions,
      hasActiveHousehold = session.workspaceId != null,
      onToggleDeduction = viewModel::toggleProposedDeduction,
      onUpdateDeductionQty = viewModel::updateProposedDeductionQuantity,
      onCompleteCooking = { rating, diff, mins, srv, notes, mods, subs, photo, saveCopy, recLeft, leftQty, leftStorage, leftNotes, markPlan, shareHH ->
        viewModel.completeCookingWithFeedback(
          rating = rating,
          difficultyFeedback = diff,
          actualTotalMinutes = mins,
          actualServings = srv,
          cookingNotes = notes,
          modifications = mods,
          substitutions = subs,
          photoUri = photo,
          savePersonalRecipeCopy = saveCopy,
          recordLeftover = recLeft,
          leftoverQuantity = leftQty,
          leftoverStorageId = leftStorage,
          leftoverNotes = leftNotes,
          markMatchingMealPlanCompleted = markPlan,
          shareToHouseholdActivity = shareHH,
          onCompleted = onExitCooking,
        )
      },
      onDismissWithoutCompleting = { viewModel.dismissDeductionSheetAndExit(onExitCooking) },
    )
  }
}
