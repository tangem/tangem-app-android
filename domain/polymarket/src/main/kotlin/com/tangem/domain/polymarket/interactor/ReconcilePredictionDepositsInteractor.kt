package com.tangem.domain.polymarket.interactor

import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.polymarket.PolymarketActivityRepository
import com.tangem.domain.polymarket.model.PolymarketAddresses
import com.tangem.domain.polymarket.model.PolymarketAuthError
import com.tangem.domain.polymarket.model.PolymarketGeoblock
import com.tangem.domain.polymarket.usecase.CheckPolymarketGeoblockUseCase
import com.tangem.domain.polymarket.usecase.DerivePolymarketAddressesUseCase
import com.tangem.utils.coroutines.AppCoroutineScope
import com.tangem.utils.logging.TangemLogger
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap

class ReconcilePredictionDepositsInteractor(
    private val activityRepository: PolymarketActivityRepository,
    private val deriveAddresses: DerivePolymarketAddressesUseCase,
    private val checkGeoblock: CheckPolymarketGeoblockUseCase,
    private val appScope: AppCoroutineScope,
) {

    private val reconciledOnLaunch: MutableSet<UserWalletId> = ConcurrentHashMap.newKeySet()

    fun reconcileOncePerLaunch(addresses: PolymarketAddresses, balanceError: PolymarketAuthError?) {
        if (balanceError.isTransient()) return
        if (!reconciledOnLaunch.add(addresses.userWalletId)) return

        appScope.launch {
            if (checkGeoblock().getOrNull() == PolymarketGeoblock.BLOCKED) return@launch
            reconcile(addresses = addresses, trigger = "on launch")
        }
    }

    fun reconcileAfterDeposit(userWalletId: UserWalletId) {
        appScope.launch {
            val addresses = deriveAddresses.stored(userWalletId = userWalletId)
            if (addresses == null) {
                logger.e("Deposit wallet of $userWalletId is not derived here, skipping the scan after a deposit")
                return@launch
            }
            reconcile(addresses = addresses, trigger = "after a deposit")
        }
    }

    private suspend fun reconcile(addresses: PolymarketAddresses, trigger: String) {
        activityRepository.reconcileDeposits(addresses = addresses)
            .onLeft { logger.e("Failed to ask for a deposits scan $trigger for ${addresses.userWalletId}: $it") }
    }

    private fun PolymarketAuthError?.isTransient(): Boolean =
        this is PolymarketAuthError.Network || this is PolymarketAuthError.RateLimited

    private companion object {
        val logger = TangemLogger.withTag("ReconcilePredictionDeposits")
    }
}