package com.tangem.features.survey

import com.tangem.core.decompose.factory.ComponentFactory
import com.tangem.core.ui.decompose.ComposableContentComponent
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.features.survey.impl.entry.SurveyInnerRoute

/** Full-screen native survey. Removes itself from the stack and reports nothing back to the caller. */
interface NativeSurveyComponent : ComposableContentComponent {

    data class Params(
        val surveyId: Long,
        val source: SurveyInnerRoute.NativeSurvey.Source,
        val stage: String,
        val repeatAfterDays: Int?,
        val userWalletId: UserWalletId,
        val isAlreadyAnswered: Boolean,
        val isFromCache: Boolean,
        val retryAfterCloseDays: Int?,
    )

    interface Factory : ComponentFactory<Params, NativeSurveyComponent>
}