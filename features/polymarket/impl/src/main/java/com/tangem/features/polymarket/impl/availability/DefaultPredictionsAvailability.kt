package com.tangem.features.polymarket.impl.availability

import com.tangem.core.abtests.manager.ABTestsManager
import com.tangem.domain.common.wallets.UserWalletsListRepository
import com.tangem.domain.models.wallet.hashedStringValue
import com.tangem.features.polymarket.api.PredictionsAvailability
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject

internal class DefaultPredictionsAvailability @Inject constructor(
    private val abTestsManager: ABTestsManager,
    private val userWalletsListRepository: UserWalletsListRepository,
) : PredictionsAvailability {

    override suspend fun isAvailable(): Boolean {
        val variant = abTestsManager.getValue(key = EXPERIMENT_KEY, defaultValue = OFF_VARIANT)
        return variant == ON_VARIANT
    }

    override suspend fun isAvailableForSelectedWallet(): Boolean = awaitWalletVariants() && isAvailable()

    private suspend fun awaitWalletVariants(): Boolean {
        val userId = userWalletsListRepository.selectedUserWalletSync()?.walletId?.hashedStringValue ?: return true
        val isFetched = withTimeoutOrNull(VARIANTS_TIMEOUT_MS) {
            while (!abTestsManager.hasFetchedVariants(userId)) {
                delay(VARIANTS_POLL_MS)
            }
        }
        return isFetched != null
    }

    private companion object {
        const val EXPERIMENT_KEY = "twi_1576_polymarket"
        const val ON_VARIANT = "on"
        const val OFF_VARIANT = "off"
        const val VARIANTS_TIMEOUT_MS = 5_000L
        const val VARIANTS_POLL_MS = 100L
    }
}