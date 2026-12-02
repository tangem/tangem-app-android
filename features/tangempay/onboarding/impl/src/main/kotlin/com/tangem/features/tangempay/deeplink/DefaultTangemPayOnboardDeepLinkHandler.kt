package com.tangem.features.tangempay.deeplink

import com.tangem.core.navigation.deeplink.DeepLinkRequest
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.tangempay.TangemPayEligibilityManager
import com.tangem.features.tangempay.components.TangemPayDetailsFeatureEntry
import com.tangem.features.tangempay.components.TangemPayOnboardingFeatureEntry
import com.tangem.features.wallet.WalletFeatureEntry
import com.tangem.utils.logging.TangemLogger
import kotlinx.coroutines.launch
import javax.inject.Inject

internal class DefaultTangemPayOnboardDeepLinkHandler @Inject constructor(
    private val paymentAccountDeepLinkResolver: PaymentAccountDeepLinkResolver,
    private val eligibilityManager: TangemPayEligibilityManager,
) : TangemPayOnboardDeepLinkHandler {

    override fun handle(request: DeepLinkRequest) {
        val router = request.router

        request.scope.launch {
            when (val account = paymentAccountDeepLinkResolver.resolveSelectedWallet()) {
                SelectedWalletPaymentAccount.NoUnlockedWallet -> request.openTangemPayOnboarding()
                is SelectedWalletPaymentAccount.Openable -> {
                    TangemLogger.i("$TAG: payment account exists, opening it instead of the onboarding")
                    router.pushOnTopOfWallet(TangemPayDetailsFeatureEntry(status = account.status))
                }
                is SelectedWalletPaymentAccount.PlanNotChosen -> {
                    TangemLogger.i("$TAG: tariff plan is not chosen, opening the plan selection")
                    router.pushOnTopOfWallet(
                        TangemPayOnboardingFeatureEntry.TangemPayVerified(userWalletId = account.userWalletId),
                    )
                }
                SelectedWalletPaymentAccount.NotOpenable -> {
                    TangemLogger.i("$TAG: customer has nothing to open yet, returning to the wallet")
                    router.popTo(WalletFeatureEntry)
                }
                is SelectedWalletPaymentAccount.NoAccount -> if (hasTangemPayInAnotherWallet(account.userWalletId)) {
                    TangemLogger.i("$TAG: Tangem Pay is in another wallet, returning to the wallet")
                    router.popTo(WalletFeatureEntry)
                } else {
                    request.openTangemPayOnboarding()
                }
            }
        }
    }

    private suspend fun hasTangemPayInAnotherWallet(selectedWalletId: UserWalletId): Boolean {
        val compatibleWalletsIds = eligibilityManager.getCompatibleWalletsIds(shouldExcludePaeraCustomers = false)
        val offerWalletsIds = eligibilityManager.getCompatibleWalletsIds(shouldExcludePaeraCustomers = true).toSet()

        return compatibleWalletsIds.any { it != selectedWalletId && it !in offerWalletsIds }
    }

    private companion object {
        const val TAG = "TangemPayOnboardDeepLink"
    }
}