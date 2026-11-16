package com.tangem.features.survey

import com.tangem.domain.models.wallet.UserWalletId
import kotlinx.serialization.Serializable

/**
 * What the experiment payload asks to offer on the main screen.
 *
 * @property stage the lifecycle stage label, empty when the payload has none
 * @property repeatAfterDays how long an answer or a second refusal keeps the survey away; null keeps it away for good
 * @property retryAfterCloseDays how long the first refusal keeps the sheet away; null falls back to [repeatAfterDays]
 */
@Serializable
data class NativeSurveyInvite(
    val surveyId: Long,
    val stage: String,
    val repeatAfterDays: Int?,
    val retryAfterCloseDays: Int?,
    val userWalletId: UserWalletId,
)