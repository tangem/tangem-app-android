package com.tangem.features.survey.impl.entry

import com.tangem.core.navigation.FeatureEntry
import com.tangem.domain.models.wallet.UserWalletId

// TODO: Remove once survey hosts its inner screens in its own childStack instead of the root stack
internal sealed interface SurveyInnerRoute : FeatureEntry {

    data class Survey(val token: String, val displayId: String? = null) : SurveyInnerRoute

    /**
     * @property stage the lifecycle stage label of the entry point, empty when it has none
     * @property repeatAfterDays how long an answer closes the survey on this device; null closes it for good
     * @property isAlreadyAnswered opens straight on the thank-you screen, for a survey answered within its term
     * @property isFromCache the entry point got the survey from the cache, without a request to the vendor
     * @property retryAfterCloseDays how long a first refusal keeps the invitation sheet away; null falls back to
     *                               [repeatAfterDays]
     */
    data class NativeSurvey(
        val surveyId: Long,
        val source: Source,
        val stage: String,
        val repeatAfterDays: Int?,
        val userWalletId: UserWalletId,
        val isAlreadyAnswered: Boolean,
        val isFromCache: Boolean,
        val retryAfterCloseDays: Int? = null,
    ) : SurveyInnerRoute {

        enum class Source { SHEET, PUSH, BANNER, LINK }
    }
}