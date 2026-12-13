package com.example.core.designsystem.components

import android.view.LayoutInflater
import android.view.View
import android.widget.Button
import android.widget.ImageView
import android.widget.TextView
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.core.ads.AdHandle
import com.example.core.ads.AdPlacement
import com.example.core.ads.AdSlotUiState
import com.example.core.ads.GoogleNativeAdHandle
import com.example.core.ads.NativeAdManager
import com.example.core.ads.ProhibitedAdWorkflows
import com.example.core.designsystem.theme.ZestoryCharcoal
import com.example.core.designsystem.theme.ZestoryForestGreen
import com.example.core.designsystem.theme.ZestoryForestGreenDeep
import com.example.core.designsystem.theme.ZestoryLeafGreen
import com.example.core.designsystem.theme.ZestoryLeafGreenContainer
import com.example.core.designsystem.theme.ZestoryMutedText
import com.example.core.designsystem.theme.ZestoryWarmIvory
import com.example.core.designsystem.theme.ZestoryWarmOutline
import com.google.android.gms.ads.nativead.MediaView
import com.google.android.gms.ads.nativead.NativeAdView

/**
 * Editorial Zestory Native Ad slot.
 * - Strictly renders ONLY on allowed routes when a valid native ad is Loaded.
 * - Collapses cleanly (0.dp footprint) on Disabled, Loading, or Failed states (zero layout jumps).
 * - Never disguises ads as Zestory recipes; clearly presents "Ad" / "Sponsored" metadata.
 */
@Composable
fun ZestoryNativeAdSlot(
  placement: AdPlacement,
  currentRoute: String,
  adManager: NativeAdManager?,
  modifier: Modifier = Modifier,
  onAdImpressionFallback: (() -> Unit)? = null,
) {
  if (adManager == null) return
  if (!ProhibitedAdWorkflows.isPlacementAllowedInRoute(currentRoute, placement)) return

  LaunchedEffect(placement, currentRoute) {
    adManager.requestAdIfEligible(placement, currentRoute)
  }

  val states by adManager.slotStates.collectAsStateWithLifecycle()
  val slotState = states[placement] ?: AdSlotUiState.Idle
  if (slotState !is AdSlotUiState.Loaded) {
    return
  }

  ZestoryNativeAdContainerCard(
    placement = placement,
    adHandle = slotState.adHandle,
    isNonPersonalized = slotState.isNonPersonalized,
    modifier = modifier,
    onFallbackImpression = onAdImpressionFallback,
  )
}

@Composable
fun ZestoryNativeAdContainerCard(
  placement: AdPlacement,
  adHandle: AdHandle,
  isNonPersonalized: Boolean,
  modifier: Modifier = Modifier,
  onFallbackImpression: (() -> Unit)? = null,
) {
  Card(
    shape = RoundedCornerShape(20.dp),
    colors = CardDefaults.cardColors(containerColor = ZestoryWarmIvory),
    border = BorderStroke(1.dp, ZestoryWarmOutline),
    modifier = modifier
      .fillMaxWidth()
      .testTag("native_ad_slot_${placement.key}"),
  ) {
    Column(
      modifier = Modifier.fillMaxWidth(),
    ) {
      // Clear, unmistakable sponsored attribution bar separated from Zestory recipe cards
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .padding(horizontal = 14.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
          Surface(
            shape = RoundedCornerShape(8.dp),
            color = ZestoryLeafGreenContainer,
            border = BorderStroke(1.dp, ZestoryLeafGreen),
          ) {
            Text(
              text = stringResource(R.string.ad_badge_label),
              style = MaterialTheme.typography.labelSmall,
              fontWeight = FontWeight.Bold,
              color = ZestoryForestGreenDeep,
              modifier = Modifier
                .padding(horizontal = 8.dp, vertical = 2.dp)
                .testTag("native_ad_badge_${placement.key}"),
            )
          }
          Spacer(Modifier.width(8.dp))
          Text(
            text = stringResource(R.string.ad_sponsored_section_label),
            style = MaterialTheme.typography.labelSmall,
            color = ZestoryMutedText,
          )
        }
        if (isNonPersonalized) {
          Text(
            text = "Non-personalized",
            style = MaterialTheme.typography.labelSmall,
            color = ZestoryMutedText,
          )
        }
      }

      if (adHandle is GoogleNativeAdHandle) {
        AndroidView(
          modifier = Modifier
            .fillMaxWidth()
            .semantics(mergeDescendants = false) {},
          factory = { context ->
            LayoutInflater.from(context).inflate(R.layout.view_zestory_native_ad, null, false) as NativeAdView
          },
          update = { nativeAdView ->
            bindNativeAdToView(nativeAdView, adHandle)
          },
        )
      } else {
        LaunchedEffect(adHandle.adUnitId, adHandle.loadedAtMillis) {
          onFallbackImpression?.invoke()
        }
        Column(
          modifier = Modifier
            .fillMaxWidth()
            .padding(start = 14.dp, end = 14.dp, bottom = 14.dp),
          verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          adHandle.advertiser?.takeIf { it.isNotBlank() }?.let { advertiser ->
            Text(
              text = advertiser,
              style = MaterialTheme.typography.labelMedium,
              color = ZestoryMutedText,
            )
          }
          Text(
            text = adHandle.headline.ifBlank { "Kitchen Partner Highlight" },
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = ZestoryCharcoal,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
          )
          adHandle.body?.takeIf { it.isNotBlank() }?.let { body ->
            Text(
              text = body,
              style = MaterialTheme.typography.bodySmall,
              color = ZestoryMutedText,
              maxLines = 2,
              overflow = TextOverflow.Ellipsis,
            )
          }
          adHandle.callToAction?.takeIf { it.isNotBlank() }?.let { cta ->
            Button(
              onClick = { /* Test/preview handle renders visible accessible CTA */ },
              shape = RoundedCornerShape(14.dp),
              colors = ButtonDefaults.buttonColors(
                containerColor = ZestoryForestGreen,
                contentColor = Color.White,
              ),
              modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .testTag("native_ad_cta_${placement.key}"),
            ) {
              Text(cta, fontWeight = FontWeight.SemiBold)
            }
          }
        }
      }
    }
  }
}

private fun bindNativeAdToView(
  adView: NativeAdView,
  handle: GoogleNativeAdHandle,
) {
  val nativeAd = handle.nativeAd
  val headlineView = adView.findViewById<TextView>(R.id.ad_headline)
  val bodyView = adView.findViewById<TextView>(R.id.ad_body)
  val ctaView = adView.findViewById<Button>(R.id.ad_call_to_action)
  val iconView = adView.findViewById<ImageView>(R.id.ad_app_icon)
  val advertiserView = adView.findViewById<TextView>(R.id.ad_advertiser)
  val mediaView = adView.findViewById<MediaView>(R.id.ad_media)

  adView.headlineView = headlineView
  adView.bodyView = bodyView
  adView.callToActionView = ctaView
  adView.iconView = iconView
  adView.advertiserView = advertiserView
  adView.mediaView = mediaView

  headlineView.text = nativeAd.headline.orEmpty()

  val advertiserText = nativeAd.advertiser
  if (!advertiserText.isNullOrBlank()) {
    advertiserView.text = advertiserText
    advertiserView.visibility = View.VISIBLE
  } else {
    advertiserView.visibility = View.GONE
  }

  val bodyText = nativeAd.body
  if (!bodyText.isNullOrBlank()) {
    bodyView.text = bodyText
    bodyView.visibility = View.VISIBLE
  } else {
    bodyView.visibility = View.GONE
  }

  val icon = nativeAd.icon
  if (icon?.drawable != null) {
    iconView.setImageDrawable(icon.drawable)
    iconView.visibility = View.VISIBLE
  } else {
    iconView.visibility = View.GONE
  }

  val mediaContent = nativeAd.mediaContent
  val hasVisualMedia = mediaContent != null && (mediaContent.hasVideoContent() || nativeAd.images.isNotEmpty())
  if (hasVisualMedia) {
    mediaView.mediaContent = mediaContent
    mediaView.visibility = View.VISIBLE
  } else {
    mediaView.visibility = View.GONE
  }

  val ctaText = nativeAd.callToAction
  if (!ctaText.isNullOrBlank()) {
    ctaView.text = ctaText
    ctaView.visibility = View.VISIBLE
  } else {
    ctaView.visibility = View.GONE
  }

  adView.setNativeAd(nativeAd)
}
