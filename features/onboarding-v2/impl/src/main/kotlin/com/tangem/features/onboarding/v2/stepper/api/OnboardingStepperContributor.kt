package com.tangem.features.onboarding.v2.stepper.api

import androidx.compose.runtime.Composable
import com.tangem.core.ui.components.appbar.models.TopAppBarButtonUM

internal interface OnboardingStepperContributor {

    @Composable
    fun stepperEndButton(): TopAppBarButtonUM? = null
}