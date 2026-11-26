package com.tangem.features.polymarket.impl.deeplink

import com.tangem.core.navigation.deeplink.DeepLinkHandler
import com.tangem.core.navigation.deeplink.DeepLinkRequest
import com.tangem.domain.polymarket.usecase.GetPolymarketEligibleWalletsUseCase
import com.tangem.features.polymarket.api.PolymarketFeatureEntry
import com.tangem.features.polymarket.api.PolymarketFeatureToggles
import com.tangem.features.polymarket.api.PredictionsAvailability
import com.tangem.utils.logging.TangemLogger
import kotlinx.coroutines.launch
import javax.inject.Inject

internal class PredictionsDeepLinkHandler @Inject constructor(
    private val predictionsAvailability: PredictionsAvailability,
    private val getPolymarketEligibleWallets: GetPolymarketEligibleWalletsUseCase,
    private val polymarketFeatureToggles: PolymarketFeatureToggles,
) : DeepLinkHandler {

    override val isEnabled: Boolean
        get() = polymarketFeatureToggles.isPolymarketPhaseTwoEnabled

    override fun handle(request: DeepLinkRequest) {
        request.scope.launch {
            if (!predictionsAvailability.isAvailable()) {
                TangemLogger.i("Predictions deeplink: Predictions are not available, ignoring")
                return@launch
            }
            if (getPolymarketEligibleWallets().isEmpty()) {
                TangemLogger.i("Predictions deeplink: no eligible wallets, ignoring")
                return@launch
            }
            request.router.navigate(
                transformer = { stack ->
                    if (stack.any { it is PolymarketFeatureEntry }) {
                        stack.dropLastWhile { it !is PolymarketFeatureEntry }
                    } else {
                        stack + PolymarketFeatureEntry()
                    }
                },
            )
        }
    }

    companion object {
        const val DEEPLINK_KEY = "tangem://predictions"
    }
}