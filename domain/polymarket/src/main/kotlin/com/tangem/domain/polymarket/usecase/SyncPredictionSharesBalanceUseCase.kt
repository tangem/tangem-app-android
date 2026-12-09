package com.tangem.domain.polymarket.usecase

import com.tangem.domain.polymarket.PolymarketCredentialsLock
import com.tangem.domain.polymarket.PolymarketRepository
import com.tangem.domain.polymarket.model.PolymarketAddresses
import com.tangem.domain.polymarket.model.PolymarketClobAsset
import com.tangem.domain.polymarket.model.PolymarketClobIdentity
import com.tangem.domain.polymarket.model.PolymarketMarketVersion
import com.tangem.domain.polymarket.model.PredictionOrderSigningRoute
import com.tangem.utils.coroutines.runSuspendCatching
import com.tangem.utils.logging.TangemLogger

class SyncPredictionSharesBalanceUseCase(
    private val polymarketRepository: PolymarketRepository,
    private val getApiCredentials: GetPolymarketApiCredentialsUseCase,
    private val credentialsLock: PolymarketCredentialsLock,
) {

    suspend operator fun invoke(
        addresses: PolymarketAddresses,
        route: PredictionOrderSigningRoute,
        tokenId: String,
        version: PolymarketMarketVersion,
    ) {
        runSuspendCatching {
            val identity = identity(addresses = addresses, route = route) ?: return@runSuspendCatching

            polymarketRepository.syncBalanceAllowance(
                ownerAddress = identity.address,
                credentials = identity.credentials,
                asset = PolymarketClobAsset.Shares(tokenId = tokenId, version = version),
            ).onLeft { error ->
                TangemLogger.e("Polymarket shares balance sync before SELL failed, sending the order anyway: $error")
            }
        }.onFailure { error ->
            TangemLogger.e("Polymarket shares balance sync before SELL threw, sending the order anyway", error)
        }
    }

    private suspend fun identity(
        addresses: PolymarketAddresses,
        route: PredictionOrderSigningRoute,
    ): PolymarketClobIdentity? = when (route) {
        PredictionOrderSigningRoute.Owner -> {
            val userWalletId = addresses.userWalletId
            credentialsLock.withLock(userWalletId) { getApiCredentials(userWalletId = userWalletId) }
                ?.let { credentials -> PolymarketClobIdentity.Owner(address = addresses.ownerAddress, credentials) }
        }
        is PredictionOrderSigningRoute.Session -> route.identity
    }
}