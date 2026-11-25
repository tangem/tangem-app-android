package com.tangem.features.survey.impl.nativesurvey.invite

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tangem.core.decompose.context.AppComponentContext
import com.tangem.core.decompose.model.getOrCreateModel
import com.tangem.features.survey.NativeSurveyInviteComponent
import com.tangem.features.survey.impl.nativesurvey.invite.model.NativeSurveyInviteModel
import com.tangem.features.survey.impl.nativesurvey.invite.ui.NativeSurveyInviteSheet
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject

internal class DefaultNativeSurveyInviteComponent @AssistedInject constructor(
    @Assisted context: AppComponentContext,
    @Assisted params: NativeSurveyInviteComponent.Params,
) : NativeSurveyInviteComponent, AppComponentContext by context {

    private val model: NativeSurveyInviteModel = getOrCreateModel(params)

    override fun dismiss() {
        model.dismiss()
    }

    @Composable
    override fun BottomSheet() {
        val state by model.uiState.collectAsStateWithLifecycle()
        NativeSurveyInviteSheet(state = state)
    }

    @AssistedFactory
    interface Factory : NativeSurveyInviteComponent.Factory {
        override fun create(
            context: AppComponentContext,
            params: NativeSurveyInviteComponent.Params,
        ): DefaultNativeSurveyInviteComponent
    }
}