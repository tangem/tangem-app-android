package com.tangem.features.staking.impl.navigation

import com.tangem.core.decompose.di.ModelScoped
import com.tangem.core.decompose.navigation.Router
import com.tangem.core.decompose.navigation.popToOrReplaceCurrent
import com.tangem.core.navigation.url.UrlOpener
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.features.tokendetails.TokenDetailsFeatureEntry
import javax.inject.Inject

@ModelScoped
internal class DefaultStakingRouter @Inject constructor(
    private val urlOpener: UrlOpener,
    private val router: Router,
) : InnerStakingRouter {

    override fun openUrl(url: String) {
        urlOpener.openUrl(url)
    }

    override fun openTokenDetails(userWalletId: UserWalletId, currency: CryptoCurrency) {
        router.popToOrReplaceCurrent(
            TokenDetailsFeatureEntry(
                userWalletId = userWalletId,
                currency = currency,
            ),
        )
    }
}