package com.tangem.feature.rating.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.tangem.core.res.R
import com.tangem.core.ui.components.RectangleShimmer
import com.tangem.core.ui.extensions.stringResourceSafe
import com.tangem.core.ui.res.TangemTheme
import com.tangem.core.ui.test.RatingTestTags
import com.tangem.core.ui.R as CoreUiR

private const val STARS_COUNT = 5

@Composable
fun RatingBlock(state: RatingUM, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag(RatingTestTags.BLOCK)
            .clip(TangemTheme.shapes.roundedCornersXMedium)
            .background(TangemTheme.colors3.bg.secondary)
            .padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        when (val ratingState = state.state) {
            is RatingUM.RatingState.Loading -> RatingLoadingState()
            is RatingUM.RatingState.Unrated -> UnratedState(
                state = ratingState,
                onRatingSelect = state.onRatingSelected,
            )
            is RatingUM.RatingState.AlreadyRated -> AlreadyRatedState(rating = ratingState.rating)
        }
    }
    RatingFeedbackBottomSheet(config = state.feedbackBottomSheet)
}

@Composable
private fun RatingLoadingState() {
    RectangleShimmer(
        modifier = Modifier
            .fillMaxWidth()
            .height(48.dp),
    )
}

@Composable
private fun UnratedState(state: RatingUM.RatingState.Unrated, onRatingSelect: (Int) -> Unit) {
    Text(
        text = stringResourceSafe(R.string.swapping_rate_experience_title),
        style = TangemTheme.typography.subtitle2,
        color = TangemTheme.colors3.text.primary,
        textAlign = TextAlign.Center,
    )
    Spacer(modifier = Modifier.height(8.dp))
    StarRow(
        selectedRating = state.selectedRating,
        isEnabled = true,
        onRatingSelect = onRatingSelect,
    )
}

@Composable
private fun AlreadyRatedState(rating: Int) {
    Text(
        text = stringResourceSafe(R.string.swapping_rate_experience_title),
        style = TangemTheme.typography.subtitle2,
        color = TangemTheme.colors3.text.primary,
        textAlign = TextAlign.Center,
    )
    Spacer(modifier = Modifier.height(8.dp))
    StarRow(
        selectedRating = rating,
        isEnabled = false,
        onRatingSelect = {},
    )
}

@Composable
private fun StarRow(selectedRating: Int?, isEnabled: Boolean, onRatingSelect: (Int) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        for (star in 1..STARS_COUNT) {
            val isFilled = selectedRating != null && star <= selectedRating
            IconButton(
                onClick = { if (isEnabled) onRatingSelect(star) },
                enabled = isEnabled,
                modifier = Modifier.testTag("${RatingTestTags.STAR}_$star"),
            ) {
                Icon(
                    painter = painterResource(CoreUiR.drawable.ic_rating_star_24),
                    contentDescription = null,
                    tint = if (isFilled) {
                        TangemTheme.colors3.icon.accent.yellow
                    } else {
                        TangemTheme.colors3.icon.tertiary
                    },
                    modifier = Modifier.size(32.dp),
                )
            }
        }
    }
}