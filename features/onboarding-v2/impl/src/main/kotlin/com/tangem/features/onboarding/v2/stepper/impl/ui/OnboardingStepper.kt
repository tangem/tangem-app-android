package com.tangem.features.onboarding.v2.stepper.impl.ui

import android.content.res.Configuration
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.tooling.preview.PreviewParameter
import androidx.compose.ui.tooling.preview.PreviewParameterProvider
import androidx.compose.ui.unit.dp
import com.tangem.core.res.R
import com.tangem.core.ui.components.appbar.TangemTopAppBar
import com.tangem.core.ui.components.appbar.models.TopAppBarButtonUM
import com.tangem.core.ui.components.progressbar.TangemLinearProgressIndicator
import com.tangem.core.ui.extensions.resolveReference
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.res.TangemAnimations
import com.tangem.core.ui.res.TangemTheme
import com.tangem.core.ui.res.TangemThemePreview
import com.tangem.features.onboarding.v2.stepper.impl.ui.state.OnboardingStepperUM
import com.tangem.core.ui.R as CoreUiR

@Composable
internal fun OnboardingStepper(state: OnboardingStepperUM, modifier: Modifier = Modifier) {
    val progressFraction = state.currentStep.toFloat() / state.totalSteps.coerceAtLeast(1)
    val animatedIndicatorFraction by TangemAnimations.horizontalIndicatorAsState(targetFraction = progressFraction)

    val progressAlpha by animateFloatAsState(
        targetValue = if (state.isProgressVisible) 1f else 0f,
        animationSpec = tween(
            durationMillis = 300,
            easing = LinearEasing,
        ),
        label = "progressAlpha",
    )

    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        TangemTopAppBar(
            title = state.title?.resolveReference(),
            startButton = state.startButton,
            endButton = state.endButton,
            containerColor = TangemTheme.colors3.bg.primary,
        )

        TangemLinearProgressIndicator(
            modifier = Modifier
                .alpha(progressAlpha)
                .padding(horizontal = 16.dp)
                .height(4.dp)
                .fillMaxWidth(),
            progress = { animatedIndicatorFraction },
            color = TangemTheme.colors3.icon.primary,
            backgroundColor = TangemTheme.colors3.icon.primary.copy(alpha = 0.4f),
            strokeCap = StrokeCap.Round,
        )
    }
}

@Preview
@Preview(uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun OnboardingStepper_Preview(
    @PreviewParameter(OnboardingStepperPreviewProvider::class) state: OnboardingStepperUM,
) {
    TangemThemePreview {
        Box(
            Modifier
                .fillMaxSize()
                .background(TangemTheme.colors3.bg.primary),
        ) {
            OnboardingStepper(
                modifier = Modifier.align(Alignment.TopCenter),
                state = state,
            )
        }
    }
}

private class OnboardingStepperPreviewProvider : PreviewParameterProvider<OnboardingStepperUM> {
    override val values = sequenceOf(
        OnboardingStepperUM(
            title = resourceReference(R.string.common_done),
            startButton = TopAppBarButtonUM.Back {},
            endButton = TopAppBarButtonUM.Icon(iconRes = CoreUiR.drawable.ic_chat_24, onClicked = {}),
            currentStep = 2,
            totalSteps = 3,
            isProgressVisible = true,
        ),
        OnboardingStepperUM(
            title = null,
            startButton = null,
            endButton = TopAppBarButtonUM.Text(text = resourceReference(R.string.common_skip), onTextClicked = {}),
            currentStep = 1,
            totalSteps = 3,
            isProgressVisible = true,
        ),
    )
}