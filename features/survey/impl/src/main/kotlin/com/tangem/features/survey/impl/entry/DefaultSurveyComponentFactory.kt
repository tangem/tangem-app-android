package com.tangem.features.survey.impl.entry

import com.tangem.core.decompose.context.AppComponentContext
import com.tangem.core.ui.decompose.ComposableContentComponent
import com.tangem.core.ui.decompose.FeatureComponentFactory
import com.tangem.features.survey.NativeSurveyComponent
import com.tangem.features.survey.SurveyComponent
import com.tangem.features.survey.SurveyFeatureEntry
import javax.inject.Inject

internal class DefaultSurveyComponentFactory @Inject constructor(
    private val nativeSurveyComponentFactory: NativeSurveyComponent.Factory,
    private val surveyComponentFactory: SurveyComponent.Factory,
) : FeatureComponentFactory<SurveyFeatureEntry> {

    override fun create(context: AppComponentContext, entry: SurveyFeatureEntry): ComposableContentComponent =
        when (entry) {
            is SurveyFeatureEntry.Survey -> surveyComponentFactory.create(
                context = context,
                params = SurveyComponent.Params(token = entry.token, displayId = entry.displayId),
            )
            is SurveyFeatureEntry.NativeSurvey -> nativeSurveyComponentFactory.create(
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