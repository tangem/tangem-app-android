package com.tangem.features.onramp.offramp

import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.core.navigation.url.UrlOpener
import com.tangem.domain.models.currency.CryptoCurrencyStatus
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.offramp.GetOfframpUrlUseCase
import com.tangem.features.onramp.OfframpLauncher
import javax.inject.Inject

internal class DefaultOfframpLauncher @Inject constructor(
    private val getOfframpUrlUseCase: GetOfframpUrlUseCase,
    private val urlOpener: UrlOpener,
    private val analyticsEventHandler: AnalyticsEventHandler,
) : OfframpLauncher {

    override suspend fun launch(
        userWalletId: UserWalletId,
        cryptoCurrencyStatus: CryptoCurrencyStatus,
        appCurrencyCode: String,
    ) {
        getOfframpUrlUseCase(
            userWalletId = userWalletId,
            cryptoCurrencyStatus = cryptoCurrencyStatus,
            appCurrencyCode = appCurrencyCode,
        ).onRight { url ->
            urlOpener.openUrl(url)
            analyticsEventHandler.send(OfframpAnalyticsEvent.ScreenOpened)
        }
    }
}