package com.tangem.features.polymarket.impl.deeplink

import com.tangem.core.navigation.deeplink.DeepLinkHandler
import com.tangem.core.navigation.deeplink.DeepLinkRequest
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.polymarket.PolymarketOnboardedStore
import com.tangem.domain.polymarket.usecase.GetPolymarketEligibleWalletsUseCase
import com.tangem.features.polymarket.api.PolymarketEntrySource
import com.tangem.features.polymarket.api.PolymarketFeatureEntry
import com.tangem.features.polymarket.api.PolymarketFeatureToggles
import com.tangem.features.polymarket.api.PredictionsAvailability
import com.tangem.utils.logging.TangemLogger
import kotlinx.coroutines.launch
import javax.inject.Inject

internal class PredictionsDeepLinkHandler @Inject constructor(
    private val predictionsAvailability: PredictionsAvailability,
    private val getPolymarketEligibleWallets: GetPolymarketEligibleWalletsUseCase,
    private val polymarketOnboardedStore: PolymarketOnboardedStore,
    private val polymarketFeatureToggles: PolymarketFeatureToggles,
) : DeepLinkHandler {

    override val isEnabled: Boolean
        get() = polymarketFeatureToggles.isPolymarketPhaseTwoEnabled

    override fun handle(request: DeepLinkRequest) {
        request.scope.launch {
            val wallets = getPolymarketEligibleWallets()
            if (wallets.isEmpty()) {
                TangemLogger.i("Predictions deeplink: no eligible wallets, ignoring")
                return@launch
            }
            if (!isAccessible(wallets)) {
                TangemLogger.i("Predictions deeplink: Predictions are not accessible, ignoring")
                return@launch
            }
            request.router.navigate(
                transformer = { stack ->
                    if (stack.any { it is PolymarketFeatureEntry }) {
                        stack
                    } else {
                        stack + PolymarketFeatureEntry(entrySource = PolymarketEntrySource.DEEPLINK)
                    }
                },
            )
        }
    }

    private suspend fun isAccessible(wallets: List<UserWallet>): Boolean {
        return wallets.any { polymarketOnboardedStore.isOnboardedSync(it.walletId) } ||
            predictionsAvailability.isAvailableForSelectedWallet()
    }

    companion object {
        const val DEEPLINK_KEY = "tangem://predictions"
    }
}