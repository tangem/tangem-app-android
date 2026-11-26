package com.tangem.feature.tokendetails.presentation.router

import com.tangem.core.decompose.navigation.Router
import com.tangem.domain.staking.model.StakingIntegrationID
import com.tangem.core.decompose.di.ModelScoped
import com.tangem.core.navigation.share.ShareManager
import com.tangem.core.navigation.url.UrlOpener
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.features.staking.api.StakingFeatureEntry
import com.tangem.features.tokendetails.TokenDetailsFeatureEntry
import javax.inject.Inject

@ModelScoped
internal class DefaultTokenDetailsRouter @Inject constructor(
    private val router: Router,
    private val urlOpener: UrlOpener,
    private val shareManager: ShareManager,
) : InnerTokenDetailsRouter {

    override fun popBackStack() {
        router.pop()
    }

    override fun openUrl(url: String) {
        urlOpener.openUrl(url)
    }

    override fun share(text: String) {
        shareManager.shareText(text)
    }

    override fun openTokenDetails(userWalletId: UserWalletId, currency: CryptoCurrency) {
        router.push(
            TokenDetailsFeatureEntry(
                userWalletId = userWalletId,
                currency = currency,
            ),
        )
    }

    override fun openStaking(
        userWalletId: UserWalletId,
        cryptoCurrency: CryptoCurrency,
        integrationId: StakingIntegrationID,
    ) {
        router.push(
            StakingFeatureEntry(
                userWalletId = userWalletId,
                cryptoCurrency = cryptoCurrency,
                integrationId = integrationId,
            ),
        )
    }
}