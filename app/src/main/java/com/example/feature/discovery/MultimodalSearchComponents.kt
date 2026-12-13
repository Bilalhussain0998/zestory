package com.example.feature.discovery

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.speech.RecognizerIntent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.core.designsystem.theme.ZestoryForestGreen
import com.example.core.designsystem.theme.ZestoryForestGreenSoft
import com.example.core.designsystem.theme.ZestoryLeafGreenContainer
import com.example.core.designsystem.theme.ZestoryWarning
import com.example.core.designsystem.theme.ZestoryWarningContainer
import com.example.core.intelligence.LocalRecipeSearchEngine
import com.example.core.model.DiscoveryFeedbackType
import com.example.core.model.SearchHistoryEntry
import com.example.core.model.SearchPrivacyPreferences
import com.example.core.model.VisualSearchAnalysis

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun VoiceSearchModalSheet(
  initialQuery: String,
  languageCode: String,
  onApplyTranscript: (String) -> Unit,
  onDismiss: () -> Unit,
  voiceInputConsentEnabled: Boolean = true,
) {
  val context = LocalContext.current
  var transcript by remember { mutableStateOf(initialQuery) }
  var micNotice by remember { mutableStateOf<String?>(null) }

  val speechLauncher = rememberLauncherForActivityResult(
    ActivityResultContracts.StartActivityForResult(),
  ) { result ->
    if (result.resultCode == Activity.RESULT_OK) {
      val spoken = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
      if (!spoken.isNullOrBlank()) {
        transcript = spoken
        micNotice = "Captured speech transcript — edit if needed before searching."
      }
    }
  }

  val launchSpeechIntent: () -> Unit = {
    val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
      putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
      putExtra(RecognizerIntent.EXTRA_LANGUAGE, languageCode)
      putExtra(RecognizerIntent.EXTRA_PROMPT, "Say ingredients, dish style, or time...")
    }
    runCatching { speechLauncher.launch(intent) }.onFailure {
      micNotice = "System speech recognizer is unavailable here — edit or pick a prompt below."
    }
  }

  val audioPermissionLauncher = rememberLauncherForActivityResult(
    ActivityResultContracts.RequestPermission(),
  ) { granted ->
    if (granted) {
      launchSpeechIntent()
    } else {
      micNotice = "Microphone permission was declined. You can type or tap a spoken-style prompt below."
    }
  }

  ModalBottomSheet(onDismissRequest = onDismiss) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 20.dp, vertical = 10.dp)
        .navigationBarsPadding(),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Outlined.Mic, contentDescription = null, tint = ZestoryForestGreen)
        Spacer(Modifier.width(8.dp))
        Text("Voice Recipe Search", style = MaterialTheme.typography.titleLarge)
      }
      Text(
        text = "Microphone access is requested only when tapped. Speech recognition may use device speech services when available.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      Button(
        onClick = {
          if (!voiceInputConsentEnabled) {
            micNotice = "Voice Input is disabled in Profile -> Consent Management. You can still type or tap a quick prompt below."
            return@Button
          }
          val hasAudio = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
          if (hasAudio) {
            launchSpeechIntent()
          } else {
            audioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
          }
        },
        colors = ButtonDefaults.buttonColors(containerColor = ZestoryForestGreen, contentColor = Color.White),
        modifier = Modifier.fillMaxWidth().testTag("voice_search_mic_button"),
      ) {
        Icon(Icons.Outlined.Mic, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text(if (voiceInputConsentEnabled) "Tap to Speak (${languageCode.uppercase()})" else "Voice Consent Disabled (Use Text Below)")
      }

      micNotice?.let { msg ->
        Surface(shape = RoundedCornerShape(10.dp), color = ZestoryForestGreenSoft) {
          Text(msg, style = MaterialTheme.typography.bodySmall, color = ZestoryForestGreen, modifier = Modifier.padding(10.dp))
        }
      }

      OutlinedTextField(
        value = transcript,
        onValueChange = { transcript = it },
        label = { Text("Editable transcript / fallback search") },
        placeholder = { Text("e.g. Quick dinner without an oven") },
        singleLine = true,
        modifier = Modifier.fillMaxWidth().testTag("voice_transcript_input"),
      )

      Text("Quick spoken examples", style = MaterialTheme.typography.labelLarge)
      FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        LocalRecipeSearchEngine.sampleSearchPrompts.take(4).forEach { prompt ->
          FilterChip(
            selected = transcript.equals(prompt, ignoreCase = true),
            onClick = { transcript = prompt },
            label = { Text(prompt) },
          )
        }
      }

      Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
        OutlinedButton(onClick = onDismiss, modifier = Modifier.weight(1f)) { Text("Cancel") }
        Button(
          onClick = {
            onApplyTranscript(transcript)
            onDismiss()
          },
          enabled = transcript.isNotBlank(),
          colors = ButtonDefaults.buttonColors(containerColor = ZestoryForestGreen, contentColor = Color.White),
          modifier = Modifier.weight(1.3f).testTag("voice_search_submit_button"),
        ) {
          Icon(Icons.Outlined.Search, contentDescription = null, modifier = Modifier.size(16.dp))
          Spacer(Modifier.width(6.dp))
          Text("Search Recipes")
        }
      }
      Spacer(Modifier.height(8.dp))
    }
  }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun PhotoSearchModalSheet(
  visualAnalysis: VisualSearchAnalysis?,
  isAnalyzing: Boolean,
  onAnalyzePhotoUri: (Uri?, String) -> Unit,
  onAnalyzeCueText: (String) -> Unit,
  onToggleCandidate: (String) -> Unit,
  onConfirmVisualSearch: () -> Unit,
  onDismiss: () -> Unit,
) {
  val context = LocalContext.current
  var visibleHintText by remember { mutableStateOf("") }
  var selectedPhotoUri by remember { mutableStateOf<Uri?>(null) }

  val photoPickerLauncher = rememberLauncherForActivityResult(
    ActivityResultContracts.PickVisualMedia(),
  ) { uri ->
    if (uri != null) {
      selectedPhotoUri = uri
      onAnalyzePhotoUri(uri, visibleHintText)
    }
  }

  val cameraPreviewLauncher = rememberLauncherForActivityResult(
    ActivityResultContracts.TakePicturePreview(),
  ) { bitmap ->
    if (bitmap != null) {
      onAnalyzePhotoUri(null, visibleHintText.ifBlank { "Tomato,Garlic,Herbs" })
    }
  }

  val cameraPermissionLauncher = rememberLauncherForActivityResult(
    ActivityResultContracts.RequestPermission(),
  ) { granted ->
    if (granted) {
      cameraPreviewLauncher.launch(null)
    }
  }

  ModalBottomSheet(onDismissRequest = onDismiss) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 20.dp, vertical = 10.dp)
        .navigationBarsPadding(),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Outlined.CameraAlt, contentDescription = null, tint = ZestoryForestGreen)
        Spacer(Modifier.width(8.dp))
        Text("Search by Dish or Ingredient Photo", style = MaterialTheme.typography.titleLarge)
      }
      Text(
        text = "Photos stay transient on-device and are not uploaded unless a vision provider is connected. Only confirmed visible items are searched — hidden pantry items are never assumed.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )

      Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
        OutlinedButton(
          onClick = {
            photoPickerLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
          },
          modifier = Modifier.weight(1f).testTag("photo_search_pick_gallery"),
        ) {
          Icon(Icons.Outlined.PhotoLibrary, contentDescription = null, modifier = Modifier.size(16.dp))
          Spacer(Modifier.width(6.dp))
          Text("Pick Photo")
        }
        OutlinedButton(
          onClick = {
            val hasCam = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
              PackageManager.PERMISSION_GRANTED
            if (hasCam) cameraPreviewLauncher.launch(null)
            else cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
          },
          modifier = Modifier.weight(1f).testTag("photo_search_take_camera"),
        ) {
          Icon(Icons.Outlined.CameraAlt, contentDescription = null, modifier = Modifier.size(16.dp))
          Spacer(Modifier.width(6.dp))
          Text("Take Photo")
        }
      }

      OutlinedTextField(
        value = visibleHintText,
        onValueChange = { visibleHintText = it },
        label = { Text("Visible ingredients or dish cues (comma-separated)") },
        placeholder = { Text("e.g. tomato, spinach, egg") },
        singleLine = true,
        modifier = Modifier.fillMaxWidth().testTag("photo_search_hint_input"),
      )

      val quickCues = listOf("Tomato", "Spinach", "Eggs", "Salmon", "Chicken", "Avocado", "Chickpeas", "Mixed Berries")
      FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        quickCues.forEach { cue ->
          FilterChip(
            selected = visibleHintText.contains(cue, ignoreCase = true),
            onClick = {
              val tokens = visibleHintText.split(",").map { it.trim() }.filter { it.isNotBlank() }.toMutableList()
              if (tokens.any { it.equals(cue, ignoreCase = true) }) {
                tokens.removeAll { it.equals(cue, ignoreCase = true) }
              } else {
                tokens.add(cue)
              }
              visibleHintText = tokens.joinToString(", ")
            },
            label = { Text(cue) },
          )
        }
      }

      Button(
        onClick = {
          if (selectedPhotoUri != null) {
            onAnalyzePhotoUri(selectedPhotoUri, visibleHintText)
          } else {
            onAnalyzeCueText(visibleHintText)
          }
        },
        enabled = !isAnalyzing && visibleHintText.isNotBlank(),
        colors = ButtonDefaults.buttonColors(containerColor = ZestoryForestGreen, contentColor = Color.White),
        modifier = Modifier.fillMaxWidth().testTag("photo_search_analyze_button"),
      ) {
        Text(if (isAnalyzing) "Analyzing Visible Cues..." else "Extract Visible Cues for Confirmation")
      }

      visualAnalysis?.let { analysis ->
        Surface(
          shape = RoundedCornerShape(14.dp),
          color = ZestoryWarningContainer.copy(alpha = 0.65f),
          border = BorderStroke(1.dp, ZestoryWarning.copy(alpha = 0.4f)),
        ) {
          Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
              Icon(Icons.Outlined.WarningAmber, contentDescription = null, tint = ZestoryWarning, modifier = Modifier.size(16.dp))
              Spacer(Modifier.width(6.dp))
              Text(analysis.providerUsedLabel, style = MaterialTheme.typography.labelLarge, color = ZestoryWarning)
            }
            Text(analysis.isUncertainNotice, style = MaterialTheme.typography.bodySmall)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
              analysis.candidates.forEach { cand ->
                FilterChip(
                  selected = cand.isSelected,
                  onClick = { onToggleCandidate(cand.id) },
                  leadingIcon = if (cand.isSelected) {
                    { Icon(Icons.Outlined.CheckCircle, contentDescription = null, modifier = Modifier.size(15.dp)) }
                  } else null,
                  label = {
                    val unc = if (cand.isUncertain) " (confirm)" else ""
                    Text("${cand.label}$unc")
                  },
                  colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = ZestoryLeafGreenContainer,
                    selectedLabelColor = ZestoryForestGreen,
                  ),
                )
              }
            }
            Button(
              onClick = {
                onConfirmVisualSearch()
                onDismiss()
              },
              enabled = analysis.candidates.any { it.isSelected },
              colors = ButtonDefaults.buttonColors(containerColor = ZestoryForestGreen, contentColor = Color.White),
              modifier = Modifier.fillMaxWidth().testTag("photo_search_confirm_button"),
            ) {
              Text("Search With Confirmed Items")
            }
          }
        }
      }
      Spacer(Modifier.height(8.dp))
    }
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SearchPrivacyAndHistorySheet(
  history: List<SearchHistoryEntry>,
  privacy: SearchPrivacyPreferences,
  onToggleHistoryPaused: (Boolean) -> Unit,
  onToggleVoiceHistory: (Boolean) -> Unit,
  onToggleImageHistory: (Boolean) -> Unit,
  onSelectHistoryQuery: (SearchHistoryEntry) -> Unit,
  onDeleteHistoryEntry: (String) -> Unit,
  onClearAllHistory: () -> Unit,
  onDismiss: () -> Unit,
) {
  ModalBottomSheet(onDismissRequest = onDismiss) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 20.dp, vertical = 10.dp)
        .navigationBarsPadding(),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
          Icon(Icons.Outlined.History, contentDescription = null, tint = ZestoryForestGreen)
          Spacer(Modifier.width(8.dp))
          Text("Search History & Privacy", style = MaterialTheme.typography.titleLarge)
        }
        if (history.isNotEmpty()) {
          TextButton(
            onClick = onClearAllHistory,
            modifier = Modifier.testTag("search_history_clear_all"),
          ) { Text("Clear All") }
        }
      }
      Text(
        text = "Stored locally for your active profile only. Guests remain isolated from registered accounts.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )

      PrivacySwitchLine("Pause search history", privacy.searchHistoryPaused, onToggleHistoryPaused, "search_privacy_pause")
      PrivacySwitchLine("Save voice search transcripts", privacy.voiceSearchHistoryEnabled, onToggleVoiceHistory, "search_privacy_voice")
      PrivacySwitchLine("Save photo search cue queries", privacy.imageSearchHistoryEnabled, onToggleImageHistory, "search_privacy_image")

      if (history.isEmpty()) {
        Surface(shape = RoundedCornerShape(12.dp), color = ZestoryForestGreenSoft, modifier = Modifier.fillMaxWidth()) {
          Text(
            text = if (privacy.searchHistoryPaused) "Search history is paused." else "No recent searches recorded yet.",
            style = MaterialTheme.typography.bodySmall,
            color = ZestoryForestGreen,
            modifier = Modifier.padding(12.dp),
          )
        }
      } else {
        LazyColumn(
          modifier = Modifier.fillMaxWidth().heightIn(max = 260.dp),
          verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          items(history, key = { it.id }) { entry ->
            Surface(
              shape = RoundedCornerShape(12.dp),
              color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
              modifier = Modifier.fillMaxWidth().clickable {
                onSelectHistoryQuery(entry)
                onDismiss()
              },
            ) {
              Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Column(modifier = Modifier.weight(1f)) {
                  Text(entry.queryText, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                  Text("${entry.mode.label} • ${entry.resultCount} result(s)", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                IconButton(onClick = { onDeleteHistoryEntry(entry.id) }) {
                  Icon(Icons.Outlined.DeleteOutline, contentDescription = "Delete search item", modifier = Modifier.size(18.dp))
                }
              }
            }
          }
        }
      }
      Spacer(Modifier.height(8.dp))
    }
  }
}

@Composable
private fun PrivacySwitchLine(
  label: String,
  checked: Boolean,
  onCheckedChange: (Boolean) -> Unit,
  tag: String,
) {
  Row(
    modifier = Modifier.fillMaxWidth(),
    horizontalArrangement = Arrangement.SpaceBetween,
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
    Switch(
      checked = checked,
      onCheckedChange = onCheckedChange,
      colors = SwitchDefaults.colors(checkedTrackColor = ZestoryForestGreen),
      modifier = Modifier.testTag(tag),
    )
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DiscoveryFeedbackSheet(
  recipeTitle: String,
  onSubmitFeedback: (DiscoveryFeedbackType, String) -> Unit,
  onDismiss: () -> Unit,
) {
  var note by remember { mutableStateOf("") }
  ModalBottomSheet(onDismissRequest = onDismiss) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 20.dp, vertical = 10.dp)
        .navigationBarsPadding(),
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Text("Feedback for $recipeTitle", style = MaterialTheme.typography.titleLarge)
      Text(
        text = "Customize your discovery feed or flag recipe data issues. Allergy & dietary safety filters always remain protected.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      OutlinedTextField(
        value = note,
        onValueChange = { note = it },
        label = { Text("Optional note (for reports)") },
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
      )
      DiscoveryFeedbackType.entries.forEach { action ->
        OutlinedButton(
          onClick = {
            onSubmitFeedback(action, note)
            onDismiss()
          },
          modifier = Modifier.fillMaxWidth().testTag("feedback_action_${action.name}"),
        ) {
          Text(
            text = action.label,
            color = if (action.isReport || action == DiscoveryFeedbackType.HIDE) ZestoryWarning else ZestoryForestGreen,
          )
        }
      }
      Spacer(Modifier.height(8.dp))
    }
  }
}
