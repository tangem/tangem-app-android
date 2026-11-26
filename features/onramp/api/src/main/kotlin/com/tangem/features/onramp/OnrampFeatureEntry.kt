package com.tangem.features.onramp

import com.tangem.core.navigation.FeatureEntry
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.onramp.model.OnrampSource
import java.math.BigDecimal

sealed interface OnrampFeatureEntry : FeatureEntry {

    data class Onramp(
        val source: OnrampSource,
        val userWalletId: UserWalletId,
        val currency: CryptoCurrency,
        val initialFiatAmount: BigDecimal? = null,
    ) : OnrampFeatureEntry

    /** Picking a currency to buy. */
    data class Buy(val userWalletId: UserWalletId) : OnrampFeatureEntry

    /** Picking a currency to sell. */
    data class Sell(val userWalletId: UserWalletId) : OnrampFeatureEntry
}