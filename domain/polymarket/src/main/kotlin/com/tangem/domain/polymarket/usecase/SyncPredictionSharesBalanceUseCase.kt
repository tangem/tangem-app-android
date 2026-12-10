package com.tangem.domain.polymarket.usecase

import com.tangem.domain.polymarket.PolymarketCredentialsLock
import com.tangem.domain.polymarket.PolymarketRepository
import com.tangem.domain.polymarket.model.PolymarketAddresses
import com.tangem.domain.polymarket.model.PolymarketClobAsset
import com.tangem.domain.polymarket.model.PolymarketClobIdentity
import com.tangem.domain.polymarket.model.PolymarketMarketVersion
import com.tangem.domain.polymarket.model.PredictionOrderSigningRoute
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
        val asset = PolymarketClobAsset.Shares(tokenId = tokenId, version = version)
        when (route) {
            PredictionOrderSigningRoute.Owner -> credentialsLock.withLock(addresses.userWalletId) {
                val credentials = getApiCredentials(userWalletId = addresses.userWalletId) ?: return@withLock
                sync(identity = PolymarketClobIdentity.Owner(address = addresses.ownerAddress, credentials), asset)
            }
            is PredictionOrderSigningRoute.Session -> sync(identity = route.identity, asset = asset)
        }
    }

    private suspend fun sync(identity: PolymarketClobIdentity, asset: PolymarketClobAsset) {
        polymarketRepository.syncBalanceAllowance(
            ownerAddress = identity.address,
            credentials = identity.credentials,
            asset = asset,
        ).onLeft { error ->
            TangemLogger.e("Polymarket shares balance sync before SELL failed, sending the order anyway: $error")
        }
    }
}