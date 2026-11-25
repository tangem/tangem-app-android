package com.tangem.features.earn.impl

import com.tangem.core.decompose.navigation.Route
import com.tangem.core.decompose.navigation.Router
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.features.earn.api.EarnEntry
import com.tangem.features.earn.product.api.navigation.EarnFlowRoute
import com.tangem.features.earn.product.api.navigation.EarnInfoRoute
import com.tangem.features.earn.product.api.navigation.EarnNavigator
import com.tangem.features.earn.product.api.navigation.EarnPickerRoute
import com.tangem.utils.logging.TangemLogger

/**
 * The navigator of the Earn banner and its Yield sheet: they live outside the Earn stack, so a route of the Earn
 * screens opens [EarnEntry] from [source] instead of being pushed onto a stack.
 */
internal class HostEarnNavigator(
    private val router: Router,
    private val userWalletId: UserWalletId,
    private val cryptoCurrency: CryptoCurrency,
    private val source: EarnEntry.Source,
) : EarnNavigator {

    override fun navigate(route: Route) {
        when (route) {
            is EarnInfoRoute -> openEntry(EarnEntry.Start.Info(productId = route.productId))
            is EarnPickerRoute -> openEntry(EarnEntry.Start.Picker(preselected = route.preselected))
            is EarnFlowRoute -> TangemLogger.e(
                "Earn flow can not be opened outside the Earn stack: ${route.productId.value}",
            )
            else -> router.push(route)
        }
    }

    private fun openEntry(start: EarnEntry.Start) {
        router.push(
            EarnEntry(
                userWalletId = userWalletId,
                cryptoCurrency = cryptoCurrency,
                source = source,
                start = start,
            ),
        )
    }
}