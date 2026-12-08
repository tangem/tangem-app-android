package com.tangem.features.earn.impl.flow

import com.tangem.core.navigation.Router
import com.tangem.domain.models.earn.EarnProductId
import com.tangem.features.earn.api.EarnEntryComponent
import com.tangem.features.earn.api.EarnEntrySource
import com.tangem.features.earn.product.api.navigation.EarnInfoRoute
import com.tangem.features.earn.product.api.session.EarnFlowExit
import com.tangem.features.tokendetails.TokenDetailsFeatureEntry

internal class EarnFlowExitHandler(
    private val innerRouter: Router,
    private val hostRouter: Router,
    private val entry: EarnEntryComponent.Params,
) {

    fun onExit(productId: EarnProductId, exit: EarnFlowExit) {
        when (exit) {
            EarnFlowExit.Done -> innerRouter.pop()
            // Replaces the whole stack: a replace of the top would leave Info twice when Earn started from Info
            EarnFlowExit.ToYield -> innerRouter.replaceAll(EarnInfoRoute(productId, isAfterDeposit = true))
            EarnFlowExit.ToToken -> openToken()
            // The flow handles Support itself and never finishes with it
            EarnFlowExit.Support -> Unit
        }
    }

    private fun openToken() {
        when (entry.source) {
            EarnEntrySource.TokenPage,
            EarnEntrySource.EarnBanner,
            EarnEntrySource.YieldSheet,
            -> hostRouter.pop()
            EarnEntrySource.Markets,
            EarnEntrySource.ForYou,
            EarnEntrySource.Deeplink,
            -> hostRouter.replaceCurrent(
                TokenDetailsFeatureEntry(userWalletId = entry.userWalletId, currency = entry.cryptoCurrency),
            )
        }
    }
}