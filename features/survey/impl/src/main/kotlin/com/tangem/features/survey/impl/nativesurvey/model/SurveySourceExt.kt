package com.tangem.features.survey.impl.nativesurvey.model

import com.tangem.features.survey.SurveyFeatureEntry


internal fun SurveyFeatureEntry.NativeSurvey.Source.toSurveySource(): SurveySource = when (this) {
    SurveyFeatureEntry.NativeSurvey.Source.SHEET -> SurveySource.SHEET
    SurveyFeatureEntry.NativeSurvey.Source.PUSH -> SurveySource.PUSH
    SurveyFeatureEntry.NativeSurvey.Source.BANNER -> SurveySource.BANNER
    SurveyFeatureEntry.NativeSurvey.Source.LINK -> SurveySource.LINK
}