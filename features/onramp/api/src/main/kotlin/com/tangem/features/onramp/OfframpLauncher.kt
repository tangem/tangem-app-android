package com.tangem.features.onramp

import com.tangem.domain.models.currency.CryptoCurrencyStatus
import com.tangem.domain.models.wallet.UserWalletId

/** Opens the offramp (sell) provider page for [cryptoCurrencyStatus] in the browser. */
interface OfframpLauncher {

    suspend fun launch(userWalletId: UserWalletId, cryptoCurrencyStatus: CryptoCurrencyStatus, appCurrencyCode: String)
}