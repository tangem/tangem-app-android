package com.tangem.features.onboarding.v2.design

import androidx.compose.runtime.Composable
import com.tangem.core.decompose.context.AppComponentContext
import com.tangem.core.ui.components.appbar.models.TopAppBarButtonUM
import com.tangem.core.ui.decompose.ComposableContentComponent
import com.tangem.features.biometry.AskBiometryComponent
import com.tangem.features.onboarding.v2.stepper.api.OnboardingStepperComponent
import com.tangem.features.onboarding.v2.stepper.api.OnboardingStepperContributor
import com.tangem.features.onboarding.v2.stepper.impl.ui.state.OnboardingStepperUM
import com.tangem.features.pushnotifications.api.PushNotificationsFeatureEntry
import com.tangem.features.pushnotifications.api.PushNotificationsModelCallbacks

internal interface OnboardingDesign {

    fun createStepperUM(
        state: OnboardingStepperComponent.StepperState,
        onBackClick: () -> Unit,
        onSupportClick: () -> Unit,
        endButton: TopAppBarButtonUM?,
    ): OnboardingStepperUM

    fun createAskBiometry(
        context: AppComponentContext,
        modelCallbacks: AskBiometryComponent.ModelCallbacks,
    ): OnboardingStep

    fun createPushNotifications(
        context: AppComponentContext,
        source: PushNotificationsFeatureEntry.Source,
        modelCallbacks: PushNotificationsModelCallbacks,
    ): OnboardingStep
}

internal interface OnboardingStep : ComposableContentComponent, OnboardingStepperContributor

internal class PermissionStep(
    content: ComposableContentComponent,
    private val endButton: TopAppBarButtonUM?,
) : OnboardingStep, ComposableContentComponent by content {

    @Composable
    override fun stepperEndButton(): TopAppBarButtonUM? = endButton
}