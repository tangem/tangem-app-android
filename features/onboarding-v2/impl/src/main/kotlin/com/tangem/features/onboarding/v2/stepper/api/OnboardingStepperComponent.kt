package com.tangem.features.onboarding.v2.stepper.api

import androidx.annotation.IntRange
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.tangem.core.ui.components.appbar.models.TopAppBarButtonUM
import com.tangem.core.decompose.factory.ComponentFactory
import com.tangem.core.ui.decompose.ComposableContentComponent
import com.tangem.domain.models.scan.ScanResponse
import com.tangem.features.onboarding.v2.title.OnboardingTitle
import kotlinx.coroutines.flow.MutableStateFlow

internal interface OnboardingStepperComponent : ComposableContentComponent {

    data class StepperState(
        @IntRange(from = 0) val currentStep: Int,
        @IntRange(from = 0) val steps: Int,
        val title: OnboardingTitle,
        val shouldShowProgress: Boolean,
    )

    class Params(
        val initState: StepperState,
        val popBack: () -> Unit,
        val scanResponse: ScanResponse,
    )

    val state: MutableStateFlow<StepperState>

    @Composable
    fun Content(endButton: TopAppBarButtonUM?, modifier: Modifier)

    @Composable
    override fun Content(modifier: Modifier) = Content(endButton = null, modifier = modifier)

    interface Factory : ComponentFactory<Params, OnboardingStepperComponent>
}