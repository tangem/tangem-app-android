package com.tangem.features.survey.impl.entry

import com.tangem.core.decompose.context.AppComponentContext
import com.tangem.core.ui.decompose.ComposableContentComponent
import com.tangem.core.ui.decompose.FeatureComponentFactory
import com.tangem.features.survey.NativeSurveyComponent
import com.tangem.features.survey.SurveyComponent
import javax.inject.Inject

// TODO: Remove once survey hosts its inner screens in its own childStack instead of the root stack
internal class SurveyInnerComponentFactory @Inject constructor(
    private val nativeSurveyComponentFactory: NativeSurveyComponent.Factory,
    private val surveyComponentFactory: SurveyComponent.Factory,
) : FeatureComponentFactory<SurveyInnerRoute> {

    override fun create(context: AppComponentContext, entry: SurveyInnerRoute): ComposableContentComponent =
        when (entry) {
            is SurveyInnerRoute.Survey -> surveyComponentFactory.create(
                context = context,
                params = SurveyComponent.Params(token = entry.token, displayId = entry.displayId),
            )
            is SurveyInnerRoute.NativeSurvey -> nativeSurveyComponentFactory.create(
                context = context,
                params = NativeSurveyComponent.Params(
                    surveyId = entry.surveyId,
                    source = entry.source,
                    stage = entry.stage,
                    repeatAfterDays = entry.repeatAfterDays,
                    userWalletId = entry.userWalletId,
                    isAlreadyAnswered = entry.isAlreadyAnswered,
                    isFromCache = entry.isFromCache,
                    retryAfterCloseDays = entry.retryAfterCloseDays,
                ),
            )
        }
}