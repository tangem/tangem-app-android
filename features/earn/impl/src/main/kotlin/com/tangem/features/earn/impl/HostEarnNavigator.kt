package com.tangem.features.earn.impl

import com.tangem.core.navigation.Route
import com.tangem.core.navigation.Router
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.features.earn.api.EarnFeatureEntry
import com.tangem.features.earn.product.api.navigation.EarnFinishedTxRoute
import com.tangem.features.earn.product.api.navigation.EarnFlowRoute
import com.tangem.features.earn.product.api.navigation.EarnInfoRoute
import com.tangem.features.earn.product.api.navigation.EarnNavigator
import com.tangem.features.earn.product.api.navigation.EarnPickerRoute
import com.tangem.utils.logging.TangemLogger

/**
 * The navigator of the Earn banner and its Yield sheet: they live outside the Earn stack, so a route of the Earn
 * screens opens [EarnFeatureEntry] from [source] instead of being pushed onto a stack.
 */
internal class HostEarnNavigator(
    private val router: Router,
    private val userWalletId: UserWalletId,
    private val cryptoCurrency: CryptoCurrency,
    private val source: EarnFeatureEntry.Source,
) : EarnNavigator {

    override fun navigate(route: Route) {
        when (route) {
            is EarnInfoRoute -> openEntry(EarnFeatureEntry.Start.Info(productId = route.productId))
            is EarnPickerRoute -> openEntry(EarnFeatureEntry.Start.Picker(preselected = route.preselected))
            is EarnFlowRoute -> TangemLogger.e(
                "Earn flow can not be opened outside the Earn stack: ${route.productId.value}",
            )
            is EarnFinishedTxRoute -> openEntry(EarnFeatureEntry.Start.FinishedTx(transactionId = route.transactionId))
            else -> router.push(route)
        }
    }

    private fun openEntry(start: EarnFeatureEntry.Start) {
        router.push(
            EarnFeatureEntry(
                userWalletId = userWalletId,
                cryptoCurrency = cryptoCurrency,
                source = source,
                start = start,
            ),
        )
    }
}