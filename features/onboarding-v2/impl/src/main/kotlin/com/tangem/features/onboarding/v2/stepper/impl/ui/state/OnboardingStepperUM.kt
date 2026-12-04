package com.tangem.features.onboarding.v2.stepper.impl.ui.state

import com.tangem.core.ui.components.appbar.models.TopAppBarButtonUM
import com.tangem.core.ui.extensions.TextReference

internal data class OnboardingStepperUM(
    val title: TextReference?,
    val startButton: TopAppBarButtonUM?,
    val endButton: TopAppBarButtonUM?,
    val currentStep: Int,
    val totalSteps: Int,
    val isProgressVisible: Boolean,
)