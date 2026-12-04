package com.tangem.features.pushnotifications.impl

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.tangem.core.decompose.context.AppComponentContext
import com.tangem.core.decompose.model.getOrCreateModel
import com.tangem.features.pushnotifications.api.OnboardingPushNotificationsComponent
import com.tangem.features.pushnotifications.api.PushNotificationsParams
import com.tangem.features.pushnotifications.impl.model.PushNotificationsModel
import com.tangem.features.pushnotifications.impl.presentation.ui.OnboardingPushNotificationsScreen
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject

internal class DefaultOnboardingPushNotificationsComponent @AssistedInject constructor(
    @Assisted appComponentContext: AppComponentContext,
    @Assisted params: OnboardingPushNotificationsComponent.Params,
) : OnboardingPushNotificationsComponent, AppComponentContext by appComponentContext {

    private val model: PushNotificationsModel = getOrCreateModel(
        PushNotificationsParams(
            modelCallbacks = params.modelCallbacks,
            source = params.source,
            isBackHandledByHost = true,
        ),
    )

    override fun skip() = model.onSkipClick()

    @Composable
    override fun Content(modifier: Modifier) {
        OnboardingPushNotificationsScreen(
            onAllowClick = model::onAllowClick,
            onAllowPermission = model::onAllowPermission,
            onDenyPermission = model::onDenyPermission,
            modifier = modifier,
        )
    }

    @AssistedFactory
    interface Factory : OnboardingPushNotificationsComponent.Factory {
        override fun create(
            context: AppComponentContext,
            params: OnboardingPushNotificationsComponent.Params,
        ): DefaultOnboardingPushNotificationsComponent
    }
}