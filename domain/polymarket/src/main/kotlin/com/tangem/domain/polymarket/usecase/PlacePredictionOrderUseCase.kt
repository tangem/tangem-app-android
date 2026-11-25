package com.tangem.domain.polymarket.usecase

import arrow.core.Either
import arrow.core.left
import com.tangem.domain.polymarket.PolymarketCredentialsLock
import com.tangem.domain.polymarket.PolymarketRepository
import com.tangem.domain.polymarket.PolymarketServerClock
import com.tangem.domain.polymarket.model.PolymarketAddresses
import com.tangem.domain.polymarket.model.PolymarketClobAsset
import com.tangem.domain.polymarket.model.PolymarketClobIdentity
import com.tangem.domain.polymarket.model.PolymarketMarketVersion
import com.tangem.domain.polymarket.model.PredictionOrderSide
import com.tangem.domain.polymarket.model.PredictionOrderSigningRoute
import com.tangem.domain.polymarket.model.PredictionPlaceOrderError
import com.tangem.domain.polymarket.model.PredictionPlaceOrderResult
import com.tangem.domain.polymarket.model.PredictionSignedOrder
import com.tangem.domain.polymarket.sessionkey.PolymarketSessionCredentialsProvider
import com.tangem.utils.logging.TangemLogger

/**
 * Sends a signed order to the CLOB.
 *
 * A SELL first refreshes the CLOB's cached balance of the shares it spends, under the asset type of the market's
 * [PolymarketMarketVersion]: the book otherwise answers from a stale cache and refuses the order for a balance
 * the wallet does hold. The refresh is best-effort — the order is sent whether it succeeded or not, and a `401`
 * on it drops nothing; only the order's own `401` proves the credentials dead.
 */
class PlacePredictionOrderUseCase(
    private val polymarketRepository: PolymarketRepository,
    private val getApiCredentials: GetPolymarketApiCredentialsUseCase,
    private val invalidateCredentials: InvalidatePolymarketCredentialsUseCase,
    private val credentialsLock: PolymarketCredentialsLock,
    private val sessionCredentialsProvider: PolymarketSessionCredentialsProvider,
    private val clock: PolymarketServerClock,
) {

    /**
     * @param route the route [signedOrder] was signed on
     * @param closesAtMillis end of the order's crypto Up/Down window by the backend's clock. It is checked last,
     *  after the lock and the balance refresh have taken their time: past it the order is not sent
     */
    suspend operator fun invoke(
        addresses: PolymarketAddresses,
        signedOrder: PredictionSignedOrder,
        version: PolymarketMarketVersion,
        route: PredictionOrderSigningRoute = PredictionOrderSigningRoute.Owner,
        closesAtMillis: Long? = null,
    ): Either<PredictionPlaceOrderError, PredictionPlaceOrderResult> = when (route) {
        PredictionOrderSigningRoute.Owner -> credentialsLock.withLock(addresses.userWalletId) {
            place(addresses = addresses, signedOrder = signedOrder, version = version, closesAtMillis = closesAtMillis)
        }
        is PredictionOrderSigningRoute.Session -> placeWithSessionKey(
            addresses = addresses,
            identity = route.identity,
            signedOrder = signedOrder,
            version = version,
            closesAtMillis = closesAtMillis,
        )
    }

    private suspend fun placeWithSessionKey(
        addresses: PolymarketAddresses,
        identity: PolymarketClobIdentity.Session,
        signedOrder: PredictionSignedOrder,
        version: PolymarketMarketVersion,
        closesAtMillis: Long?,
    ): Either<PredictionPlaceOrderError, PredictionPlaceOrderResult> {
        if (signedOrder.order.side == PredictionOrderSide.SELL) {
            syncSharesBalance(identity = identity, signedOrder = signedOrder, version = version)
        }
        if (isClosed(closesAtMillis)) return PredictionPlaceOrderError.MarketClosed.left()

        return polymarketRepository.placeOrder(identity = identity, signedOrder = signedOrder).onLeft { error ->
            if (error is PredictionPlaceOrderError.Unauthorized) {
                sessionCredentialsProvider.invalidate(userWalletId = addresses.userWalletId, identity = identity)
            }
        }
    }

    private suspend fun place(
        addresses: PolymarketAddresses,
        signedOrder: PredictionSignedOrder,
        version: PolymarketMarketVersion,
        closesAtMillis: Long?,
    ): Either<PredictionPlaceOrderError, PredictionPlaceOrderResult> {
        val credentials = getApiCredentials(userWalletId = addresses.userWalletId)
            ?: return PredictionPlaceOrderError.Unauthorized(detail = "No stored CLOB credentials").left()

        val owner = PolymarketClobIdentity.Owner(address = addresses.ownerAddress, credentials = credentials)

        if (signedOrder.order.side == PredictionOrderSide.SELL) {
            syncSharesBalance(identity = owner, signedOrder = signedOrder, version = version)
        }
        if (isClosed(closesAtMillis)) return PredictionPlaceOrderError.MarketClosed.left()

        return polymarketRepository.placeOrder(identity = owner, signedOrder = signedOrder).onLeft { error ->
            if (error is PredictionPlaceOrderError.Unauthorized) {
                invalidateCredentials(userWalletId = addresses.userWalletId)
            }
        }
    }

    private fun isClosed(closesAtMillis: Long?): Boolean = closesAtMillis != null && clock.nowMillis() >= closesAtMillis

    private suspend fun syncSharesBalance(
        identity: PolymarketClobIdentity,
        signedOrder: PredictionSignedOrder,
        version: PolymarketMarketVersion,
    ) {
        polymarketRepository.syncBalanceAllowance(
            ownerAddress = identity.address,
            credentials = identity.credentials,
            asset = PolymarketClobAsset.Shares(tokenId = signedOrder.order.tokenId.toString(), version = version),
        ).onLeft { error ->
            TangemLogger.e("Polymarket shares balance sync before SELL failed, sending the order anyway: $error")
        }
    }
}