package com.tangem.features.tangempay.deeplink

import com.tangem.core.navigation.Router
import com.tangem.core.navigation.deeplink.DeepLinkHandler
import com.tangem.core.navigation.deeplink.DeepLinkRequest
import com.tangem.domain.models.tangempay.TangemPayDetailsInitialRoute
import com.tangem.features.tangempay.components.TangemPayDetailsFeatureEntry
import com.tangem.features.tangempay.components.TangemPayOnboardingFeatureEntry
import com.tangem.features.wallet.WalletFeatureEntry
import com.tangem.utils.logging.TangemLogger
import kotlinx.coroutines.launch
import javax.inject.Inject

internal class TangemPayAccountDeepLinkHandler @Inject constructor(
    private val paymentAccountDeepLinkResolver: PaymentAccountDeepLinkResolver,
) : DeepLinkHandler {

    override fun handle(request: DeepLinkRequest) {
        val router = request.router
        val screen = request.queryParams[SCREEN_KEY]?.takeIf(String::isNotBlank)?.lowercase()

        request.scope.launch {
            when (val account = paymentAccountDeepLinkResolver.resolveSelectedWallet()) {
                SelectedWalletPaymentAccount.NoUnlockedWallet -> {
                    TangemLogger.i("$TAG: no unlocked selected wallet")
                    router.popTo(WalletFeatureEntry)
                }
                is SelectedWalletPaymentAccount.Openable -> router.pushOnTopOfWallet(
                    TangemPayDetailsFeatureEntry(status = account.status, initialRoute = resolveInitialRoute(screen)),
                )
                is SelectedWalletPaymentAccount.PlanNotChosen -> if (screen == SELECT_PLAN_SCREEN) {
                    router.pushOnTopOfWallet(
                        TangemPayOnboardingFeatureEntry.TangemPayVerified(userWalletId = account.userWalletId),
                    )
                } else {
                    returnToWallet(router)
                }
                is SelectedWalletPaymentAccount.NoAccount,
                SelectedWalletPaymentAccount.NotOpenable,
                -> returnToWallet(router)
            }
        }
    }

    private fun returnToWallet(router: Router) {
        TangemLogger.i("$TAG: selected wallet has no openable payment account")
        router.popTo(WalletFeatureEntry)
    }

    private fun resolveInitialRoute(screen: String?): TangemPayDetailsInitialRoute {
        if (screen == null || screen == SELECT_PLAN_SCREEN) return TangemPayDetailsInitialRoute.ACCOUNT_DETAILS

        return SCREEN_ROUTES[screen] ?: run {
            TangemLogger.i("$TAG: unknown '$SCREEN_KEY' value '$screen', falling back to the account details")
            TangemPayDetailsInitialRoute.ACCOUNT_DETAILS
        }
    }

    companion object {

        const val DEEPLINK_KEY = "tangem://pay-account"

        private const val TAG = "TangemPayAccountDeepLink"
        private const val SELECT_PLAN_SCREEN = "select_plan"

        private val SCREEN_ROUTES = mapOf(
            "add_funds" to TangemPayDetailsInitialRoute.ADD_FUNDS,
            "va_onramp" to TangemPayDetailsInitialRoute.VA_ONRAMP,
            "va_onramp_details" to TangemPayDetailsInitialRoute.VA_ONRAMP_DETAILS,
            "current_plan" to TangemPayDetailsInitialRoute.CURRENT_PLAN,
            "change_plan" to TangemPayDetailsInitialRoute.CHANGE_PLAN,
            "cashback" to TangemPayDetailsInitialRoute.CASHBACK,
            "order_card" to TangemPayDetailsInitialRoute.ORDER_CARD,
        )
    }
}

private const val SCREEN_KEY = "screen"