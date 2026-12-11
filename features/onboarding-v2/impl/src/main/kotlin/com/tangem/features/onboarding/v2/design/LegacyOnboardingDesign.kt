package com.tangem.features.onboarding.v2.design

import com.tangem.core.decompose.context.AppComponentContext
import com.tangem.core.res.R
import com.tangem.core.ui.components.appbar.models.TopAppBarButtonUM
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.features.biometry.AskBiometryComponent
import com.tangem.features.onboarding.v2.stepper.api.OnboardingStepperComponent
import com.tangem.features.onboarding.v2.stepper.impl.ui.state.OnboardingStepperUM
import com.tangem.features.pushnotifications.api.PushNotificationsComponent
import com.tangem.features.pushnotifications.api.PushNotificationsFeatureEntry
import com.tangem.features.pushnotifications.api.PushNotificationsModelCallbacks
import com.tangem.features.pushnotifications.api.PushNotificationsParams
import javax.inject.Inject
import com.tangem.core.ui.R as CoreUiR

internal class LegacyOnboardingDesign @Inject constructor(
    private val askBiometryComponentFactory: AskBiometryComponent.Factory,
    private val pushNotificationsComponentFactory: PushNotificationsComponent.Factory,
) : OnboardingDesign {

    override fun createStepperUM(
        state: OnboardingStepperComponent.StepperState,
        onBackClick: () -> Unit,
        onSupportClick: () -> Unit,
        endButton: TopAppBarButtonUM?,
    ): OnboardingStepperUM {
        val isLastStep = state.steps == state.currentStep
        return OnboardingStepperUM(
            title = if (isLastStep && !state.title.shouldForceTitle) {
                resourceReference(R.string.common_done)
            } else {
                state.title.text
            },
            startButton = TopAppBarButtonUM.Back(onBackClick),
            endButton = TopAppBarButtonUM.Icon(iconRes = CoreUiR.drawable.ic_chat_24, onClicked = onSupportClick)
                .takeUnless { isLastStep },
            currentStep = state.currentStep,
            totalSteps = state.steps,
            isProgressVisible = state.shouldShowProgress,
        )
    }

    override fun createAskBiometry(
        context: AppComponentContext,
        modelCallbacks: AskBiometryComponent.ModelCallbacks,
    ): OnboardingStep = PermissionStep(
        content = askBiometryComponentFactory.create(
            context = context,
            params = AskBiometryComponent.Params(isBottomSheetVariant = false, modelCallbacks = modelCallbacks),
        ),
        endButton = null,
    )

    override fun createPushNotifications(
        context: AppComponentContext,
        source: PushNotificationsFeatureEntry.Source,
        modelCallbacks: PushNotificationsModelCallbacks,
    ): OnboardingStep = PermissionStep(
        content = pushNotificationsComponentFactory.create(
            context = context,
            params = PushNotificationsParams(
                modelCallbacks = modelCallbacks,
                source = source,
                isBackHandledByHost = true,
            ),
        ),
        endButton = null,
    )
}