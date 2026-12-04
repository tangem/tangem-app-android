package com.tangem.features.biometry

import com.tangem.core.decompose.factory.ComponentFactory
import com.tangem.core.ui.decompose.ComposableContentComponent

interface OnboardingAskBiometryComponent : ComposableContentComponent {

    fun skip()

    data class Params(val modelCallbacks: AskBiometryComponent.ModelCallbacks)

    interface Factory : ComponentFactory<Params, OnboardingAskBiometryComponent>
}