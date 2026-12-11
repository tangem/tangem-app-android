package com.tangem.feature.referral.deeplink

import com.tangem.core.analytics.models.AnalyticsParam
import com.tangem.core.navigation.deeplink.DeepLinkHandler
import com.tangem.core.navigation.deeplink.DeepLinkRequest
import com.tangem.domain.card.common.util.cardTypesResolver
import com.tangem.domain.demo.IsDemoCardUseCase
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.wallets.usecase.GetSelectedWalletSyncUseCase
import com.tangem.feature.referral.api.ReferralFeatureEntry
import com.tangem.utils.logging.TangemLogger
import javax.inject.Inject

internal class ReferralDeepLinkHandler @Inject constructor(
    private val getSelectedWalletSyncUseCase: GetSelectedWalletSyncUseCase,
    private val isDemoCardUseCase: IsDemoCardUseCase,
) : DeepLinkHandler {

    override fun handle(request: DeepLinkRequest) {
        getSelectedWalletSyncUseCase().fold(
            ifLeft = {
                TangemLogger.e("Error on getting user wallet: $it")
            },
            ifRight = { userWallet ->
                if (userWallet.hasReferralProgram()) {
                    request.router.push(
                        ReferralFeatureEntry(
                            userWalletId = userWallet.walletId,
                            source = AnalyticsParam.ScreensSources.Deeplink,
                        ),
                    )
                }
            },
        )
    }

    private fun UserWallet.hasReferralProgram(): Boolean {
        val isSupportedWallet = this !is UserWallet.Cold || cardTypesResolver.isTangemWallet()
        return isSupportedWallet && !isDemoCardUseCase(userWallet = this)
    }

    companion object {
        const val DEEPLINK_KEY = "tangem://referral"
    }
}