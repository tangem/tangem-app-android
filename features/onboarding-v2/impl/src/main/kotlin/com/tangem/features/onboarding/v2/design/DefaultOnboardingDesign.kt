package com.tangem.features.onboarding.v2.design

import com.tangem.core.decompose.context.AppComponentContext
import com.tangem.core.res.R
import com.tangem.core.ui.components.appbar.models.TopAppBarButtonUM
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.features.biometry.AskBiometryComponent
import com.tangem.features.biometry.OnboardingAskBiometryComponent
import com.tangem.features.onboarding.v2.stepper.api.OnboardingStepperComponent
import com.tangem.features.onboarding.v2.stepper.impl.ui.state.OnboardingStepperUM
import com.tangem.features.pushnotifications.api.OnboardingPushNotificationsComponent
import com.tangem.features.pushnotifications.api.PushNotificationsFeatureEntry
import com.tangem.features.pushnotifications.api.PushNotificationsModelCallbacks
import javax.inject.Inject
import com.tangem.core.ui.R as CoreUiR

internal class DefaultOnboardingDesign @Inject constructor(
    private val askBiometryComponentFactory: OnboardingAskBiometryComponent.Factory,
    private val pushNotificationsComponentFactory: OnboardingPushNotificationsComponent.Factory,
) : OnboardingDesign {

    override fun createStepperUM(
        state: OnboardingStepperComponent.StepperState,
        onBackClick: () -> Unit,
        onSupportClick: () -> Unit,
        endButton: TopAppBarButtonUM?,
    ): OnboardingStepperUM {
        // the redesigned permission steps bring their own Skip and have no Back
        val isPermissionStep = endButton != null
        val isLastStep = state.steps == state.currentStep
        val supportButton = TopAppBarButtonUM.Icon(iconRes = CoreUiR.drawable.ic_chat_24, onClicked = onSupportClick)
        return OnboardingStepperUM(
            title = null,
            startButton = TopAppBarButtonUM.Back(onBackClick).takeUnless { isPermissionStep },
            endButton = endButton ?: supportButton.takeUnless { isLastStep },
            currentStep = state.currentStep,
            totalSteps = state.steps,
            isProgressVisible = state.shouldShowProgress,
        )
    }

    override fun createAskBiometry(
        context: AppComponentContext,
        modelCallbacks: AskBiometryComponent.ModelCallbacks,
    ): OnboardingStep {
        val component = askBiometryComponentFactory.create(
            context = context,
            params = OnboardingAskBiometryComponent.Params(modelCallbacks = modelCallbacks),
        )
        return PermissionStep(content = component, endButton = skipButton(onSkip = component::skip))
    }

    override fun createPushNotifications(
        context: AppComponentContext,
        source: PushNotificationsFeatureEntry.Source,
        modelCallbacks: PushNotificationsModelCallbacks,
    ): OnboardingStep {
        val component = pushNotificationsComponentFactory.create(
            context = context,
            params = OnboardingPushNotificationsComponent.Params(source = source, modelCallbacks = modelCallbacks),
        )
        return PermissionStep(content = component, endButton = skipButton(onSkip = component::skip))
    }

    private fun skipButton(onSkip: () -> Unit) = TopAppBarButtonUM.Text(
        text = resourceReference(R.string.common_skip),
        onTextClicked = onSkip,
    )
}