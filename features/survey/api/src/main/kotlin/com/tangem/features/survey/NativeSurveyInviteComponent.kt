package com.tangem.features.survey

import com.tangem.core.decompose.factory.ComponentFactory
import com.tangem.core.ui.decompose.ComposableBottomSheetComponent

interface NativeSurveyInviteComponent : ComposableBottomSheetComponent {

    data class Params(
        val invite: NativeSurveyInvite,
        val onDismiss: () -> Unit,
    )

    interface Factory : ComponentFactory<Params, NativeSurveyInviteComponent>
}