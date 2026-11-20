package com.tangem.feature.rating.ui.redesign

import android.content.res.Configuration.UI_MODE_NIGHT_YES
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.tangem.core.ui.R
import com.tangem.core.ui.components.bottomsheets.TangemBottomSheetConfig
import com.tangem.core.ui.ds2.button.TangemButton
import com.tangem.core.ui.ds2.modal.TangemModal
import com.tangem.core.ui.ds2.modal.TopNavigation
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.stringReference
import com.tangem.core.ui.extensions.stringResourceSafe
import com.tangem.core.ui.res.TangemTheme
import com.tangem.core.ui.res.TangemThemePreviewRedesign
import com.tangem.core.ui.test.RatingTestTags
import com.tangem.feature.rating.ui.RateExperienceTempTexts
import com.tangem.feature.rating.ui.RatingFeedbackBS
import com.tangem.feature.rating.ui.RatingUM

/**
 * "Rate experience" button of the swap details sheet. It opens [RateExperienceBottomSheet] and stays on screen once
 * the swap is rated, disabled, so the actions row next to it keeps its layout.
 *
 * [Figma](https://www.figma.com/design/Qqm0dNTOnqtxLYEcmgc32C/Store?node-id=32284-160220)
 */
@Composable
internal fun RateExperienceButton(state: RatingUM, modifier: Modifier = Modifier) {
    TangemButton(
        modifier = modifier.testTag(RatingTestTags.RATE_EXPERIENCE_BUTTON),
        variant = TangemButton.Variant.Secondary,
        text = stringReference(RateExperienceTempTexts.BUTTON),
        isEnabled = state.state is RatingUM.RatingState.Unrated,
        onClick = state.onRateExperienceClick,
    )
    RateExperienceBottomSheet(config = state.feedbackBottomSheet)
}

@Composable
@Suppress("MagicNumber")
internal fun RateExperienceBottomSheet(config: TangemBottomSheetConfig) {
    TangemModal<RatingFeedbackBS>(
        config = config,
        title = { content ->
            TangemModal.TopNavigation(
                title = stringReference(RateExperienceTempTexts.SHEET_TITLE),
                onBack = content.onDismiss,
                onClose = content.onDismiss,
            )
        },
        content = { content ->
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Spacer(modifier = Modifier.height(16.dp))
                RedesignStarRow(
                    selectedRating = content.selectedRating,
                    isEnabled = !content.isSubmitting,
                    onRatingSelect = content.onRatingSelected,
                )
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = stringResourceSafe(R.string.swapping_rate_feedback_title),
                    style = TangemTheme.typography3.heading.small,
                    color = TangemTheme.colors3.text.primary,
                    textAlign = TextAlign.Center,
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = RateExperienceTempTexts.FEEDBACK_SUBTITLE,
                    style = TangemTheme.typography3.caption.medium,
                    color = TangemTheme.colors3.text.secondary,
                    textAlign = TextAlign.Center,
                )
                Spacer(modifier = Modifier.height(40.dp))
                FeedbackTextField(
                    value = content.feedbackText,
                    onValueChange = content.onFeedbackChanged,
                )
                Spacer(modifier = Modifier.height(24.dp))
                TangemButton(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag(RatingTestTags.FEEDBACK_SUBMIT_BUTTON),
                    variant = TangemButton.Variant.Primary,
                    text = resourceReference(R.string.swapping_rate_feedback_submit),
                    isEnabled = content.selectedRating != null,
                    isLoading = content.isSubmitting,
                    onClick = content.onSubmit,
                )
                Spacer(modifier = Modifier.height(16.dp))
            }
        },
    )
}

// region Preview

@Preview(showBackground = true, widthDp = 360)
@Preview(showBackground = true, widthDp = 360, uiMode = UI_MODE_NIGHT_YES)
@Composable
private fun RateExperienceButtonPreview() {
    TangemThemePreviewRedesign {
        Column(
            modifier = Modifier
                .background(TangemTheme.colors3.bg.primary)
                .padding(16.dp),
        ) {
            RateExperienceButton(
                state = previewState(RatingUM.RatingState.Unrated(selectedRating = null)),
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(modifier = Modifier.height(12.dp))
            RateExperienceButton(
                state = previewState(RatingUM.RatingState.AlreadyRated(rating = 4)),
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Preview(showBackground = true, widthDp = 360, heightDp = 640)
@Preview(showBackground = true, widthDp = 360, heightDp = 640, uiMode = UI_MODE_NIGHT_YES)
@Composable
private fun RateExperienceBottomSheetPreview() {
    TangemThemePreviewRedesign(alwaysShowBottomSheets = true) {
        Box(modifier = Modifier.background(TangemTheme.colors3.bg.primary)) {
            RateExperienceBottomSheet(
                config = TangemBottomSheetConfig(
                    isShown = true,
                    onDismissRequest = {},
                    content = RatingFeedbackBS(
                        selectedRating = 4,
                        feedbackText = "",
                        isSubmitting = false,
                        onFeedbackChanged = {},
                        onDismiss = {},
                        onSubmit = {},
                    ),
                ),
            )
        }
    }
}

private fun previewState(ratingState: RatingUM.RatingState) = RatingUM(
    state = ratingState,
    feedbackBottomSheet = TangemBottomSheetConfig.Empty,
    onRatingSelected = {},
    onRateExperienceClick = {},
)

// endregion