package com.tangem.features.tokendetails

import com.tangem.core.navigation.FeatureEntry
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.tokens.model.details.NavigationAction

data class TokenDetailsFeatureEntry(
    val userWalletId: UserWalletId,
    val currency: CryptoCurrency,
    val navigationAction: NavigationAction? = null,
    val shouldShowMarketBlock: Boolean = true,
) : FeatureEntry