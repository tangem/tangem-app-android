package com.tangem.features.biometry.impl

import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tangem.core.decompose.context.AppComponentContext
import com.tangem.core.decompose.model.getOrCreateModel
import com.tangem.features.biometry.AskBiometryComponent
import com.tangem.features.biometry.OnboardingAskBiometryComponent
import com.tangem.features.biometry.impl.model.AskBiometryModel
import com.tangem.features.biometry.impl.ui.OnboardingAskBiometry
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject

internal class DefaultOnboardingAskBiometryComponent @AssistedInject constructor(
    @Assisted appComponentContext: AppComponentContext,
    @Assisted params: OnboardingAskBiometryComponent.Params,
) : OnboardingAskBiometryComponent, AppComponentContext by appComponentContext {

    private val model: AskBiometryModel = getOrCreateModel(
        AskBiometryComponent.Params(
            isBottomSheetVariant = false,
            modelCallbacks = params.modelCallbacks,
        ),
    )

    override fun skip() = model.dontAllow()

    @Composable
    override fun Content(modifier: Modifier) {
        val state by model.uiState.collectAsStateWithLifecycle()

        OnboardingAskBiometry(
            state = state,
            modifier = modifier.navigationBarsPadding(),
        )
    }

    @AssistedFactory
    interface Factory : OnboardingAskBiometryComponent.Factory {
        override fun create(
            context: AppComponentContext,
            params: OnboardingAskBiometryComponent.Params,
        ): DefaultOnboardingAskBiometryComponent
    }
}