package com.tangem.store.features.adoffer.api.ui

import android.content.res.Configuration
import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.tangem.core.ui.ds2.fade.TangemFade
import com.tangem.core.ui.res.TangemTheme
import com.tangem.core.ui.res.TangemThemePreviewRedesign
import com.tangem.core.ui.test.AdOfferTestTags
import com.tangem.store.features.adoffer.api.AdOfferUM

private const val IMAGE_HEIGHT_FRACTION = 670f / 874f
private val HeaderFadeBelowStatusBar = 16.dp
private val TextsFadeOverhang = 58.dp
private val TextsBlockPadding = 16.dp
private val TextsFadeAlphas = listOf(
    0f, 0.009f, 0.036f, 0.082f, 0.147f, 0.232f, 0.332f, 0.443f,
    0.557f, 0.668f, 0.768f, 0.853f, 0.918f, 0.964f, 0.991f, 1f,
)

/**
 * The background of a start screen that shows the offer: the offer picture across the top of the screen under a fade
 * that keeps the status bar readable, and the page colour below it.
 *
 * @param offer the offer to draw
 * @param modifier fills the whole screen by default
 */
@Composable
fun AdOfferBackground(offer: AdOfferUM, modifier: Modifier = Modifier) {
    val fadeHeight = WindowInsets.statusBars.asPaddingValues().calculateTopPadding() + HeaderFadeBelowStatusBar
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(TangemTheme.colors3.bg.primary),
    ) {
        Image(
            bitmap = remember(offer.image) { offer.image.asImageBitmap() },
            contentDescription = null,
            contentScale = ContentScale.Crop,
            alignment = Alignment.Center,
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(IMAGE_HEIGHT_FRACTION)
                .testTag(AdOfferTestTags.IMAGE),
        )
        TangemFade(
            position = TangemFade.Position.Top,
            modifier = Modifier.height(fadeHeight),
        )
    }
}

/**
 * The offer texts that stand above the start screen buttons in place of its scenes: title, subtitle and an optional
 * disclaimer over a fade into the page colour. Texts that do not fit the given height scroll.
 *
 * @param offer the offer to describe
 * @param modifier the fade spans the full width it is given, so the caller must not pad it horizontally
 */
@Composable
fun AdOfferTexts(offer: AdOfferUM, modifier: Modifier = Modifier) {
    val fadeColor = TangemTheme.colors3.bg.primary
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(top = TextsBlockPadding)
            .drawWithCache {
                val overhang = TextsFadeOverhang.toPx()
                val fadeBottom = size.height - TextsBlockPadding.toPx()
                val fadeBrush = Brush.verticalGradient(
                    colorStops = TextsFadeAlphas
                        .mapIndexed { index, alpha ->
                            index / TextsFadeAlphas.lastIndex.toFloat() to fadeColor.copy(alpha = alpha)
                        }
                        .toTypedArray(),
                    startY = -overhang,
                    endY = fadeBottom,
                )
                onDrawBehind {
                    drawRect(
                        brush = fadeBrush,
                        topLeft = Offset(x = 0f, y = -overhang),
                        size = Size(width = size.width, height = fadeBottom + overhang),
                    )
                    drawRect(
                        color = fadeColor,
                        topLeft = Offset(x = 0f, y = fadeBottom),
                        size = Size(width = size.width, height = size.height - fadeBottom),
                    )
                }
            }
            .padding(bottom = TextsBlockPadding)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = offer.title,
            style = TangemTheme.typography3.heading.medium,
            color = TangemTheme.colors3.text.primary,
            modifier = Modifier.testTag(AdOfferTestTags.TITLE),
        )
        Text(
            text = offer.subtitle,
            style = TangemTheme.typography3.subheading.medium,
            color = TangemTheme.colors3.text.secondary,
            modifier = Modifier.testTag(AdOfferTestTags.SUBTITLE),
        )
        offer.disclaimer?.let { disclaimer ->
            Text(
                text = disclaimer,
                style = TangemTheme.typography3.caption.medium,
                color = TangemTheme.colors3.text.tertiary,
                modifier = Modifier.testTag(AdOfferTestTags.DISCLAIMER),
            )
        }
    }
}

// region Preview
@Preview(showBackground = true, widthDp = 360, heightDp = 780)
@Preview(showBackground = true, widthDp = 360, heightDp = 780, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun AdOfferContent_Preview() {
    val offer = AdOfferUM(
        key = "offer_preview",
        title = "Send USDT without TRX",
        subtitle = "The Tron fee is taken from your USDT",
        disclaimer = "Terms apply. The offer is valid for new wallets only.",
        image = remember {
            Bitmap.createBitmap(9, 16, Bitmap.Config.ARGB_8888).apply { eraseColor(PREVIEW_IMAGE_COLOR) }
        },
    )
    TangemThemePreviewRedesign {
        Box(modifier = Modifier.fillMaxSize()) {
            AdOfferBackground(offer = offer)
            AdOfferTexts(
                offer = offer,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 160.dp),
            )
        }
    }
}

private const val PREVIEW_IMAGE_COLOR = 0xFF1F6F5C.toInt()
// endregion Preview