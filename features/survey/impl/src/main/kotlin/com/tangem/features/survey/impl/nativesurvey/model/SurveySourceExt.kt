package com.tangem.features.survey.impl.nativesurvey.model

import com.tangem.features.survey.impl.entry.SurveyInnerRoute

internal fun SurveyInnerRoute.NativeSurvey.Source.toSurveySource(): SurveySource = when (this) {
    SurveyInnerRoute.NativeSurvey.Source.SHEET -> SurveySource.SHEET
    SurveyInnerRoute.NativeSurvey.Source.PUSH -> SurveySource.PUSH
    SurveyInnerRoute.NativeSurvey.Source.BANNER -> SurveySource.BANNER
    SurveyInnerRoute.NativeSurvey.Source.LINK -> SurveySource.LINK
}