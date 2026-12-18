package com.tangem.features.polymarket.impl.onboarding.model

import com.tangem.core.analytics.models.AnalyticsParam
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.features.polymarket.impl.common.analytics.PredictionsEntrySourceConsumer
import com.tangem.features.polymarket.impl.common.analytics.PredictionsWalletContextActivator

/**
 * Input of the entry gate.
 *
 * @property userWalletId the wallet `PolymarketRoute.Entry` settled — may differ from the wallet the feature
 *  was opened with when the caller left the choice to the user. `null` opens Welcome before any wallet is chosen,
 *  and the wallet is picked from it.
 * @property welcomeSource `Source` of the screen-opened event of the wallet-less Welcome
 * @property walletContextActivator points analytics at the wallet picked on the wallet-less Welcome; a settled
 *  wallet is activated by the feature stack itself
 */
internal data class PolymarketOnboardingParams(
    val userWalletId: UserWalletId?,
    val entrySourceConsumer: PredictionsEntrySourceConsumer = PredictionsEntrySourceConsumer.None,
    val welcomeSource: AnalyticsParam.ScreensSources? = null,
    val walletContextActivator: PredictionsWalletContextActivator = PredictionsWalletContextActivator.None,
)