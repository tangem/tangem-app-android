package com.tangem.features.staking.api

import com.tangem.core.analytics.models.AnalyticsParam
import com.tangem.core.navigation.FeatureEntry
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.staking.model.StakingIntegrationID

data class StakingFeatureEntry(
    val userWalletId: UserWalletId,
    val cryptoCurrency: CryptoCurrency,
    val integrationId: StakingIntegrationID,
    val source: AnalyticsParam.ScreensSources? = null,
) : FeatureEntry