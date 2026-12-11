package com.tangem.domain.polymarket.usecase

import arrow.core.Either
import arrow.core.left
import com.tangem.domain.polymarket.PolymarketCredentialsLock
import com.tangem.domain.polymarket.PolymarketRepository
import com.tangem.domain.polymarket.PolymarketServerClock
import com.tangem.domain.polymarket.model.PolymarketAddresses
import com.tangem.domain.polymarket.model.PolymarketClobIdentity
import com.tangem.domain.polymarket.model.PredictionOrderSigningRoute
import com.tangem.domain.polymarket.model.PredictionPlaceOrderError
import com.tangem.domain.polymarket.model.PredictionPlaceOrderResult
import com.tangem.domain.polymarket.model.PredictionSignedOrder
import com.tangem.domain.polymarket.sessionkey.PolymarketSessionCredentialsProvider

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
     *  after the lock has taken its time: past it the order is not sent
     */
    suspend operator fun invoke(
        addresses: PolymarketAddresses,
        signedOrder: PredictionSignedOrder,
        route: PredictionOrderSigningRoute = PredictionOrderSigningRoute.Owner,
        closesAtMillis: Long? = null,
    ): Either<PredictionPlaceOrderError, PredictionPlaceOrderResult> = when (route) {
        PredictionOrderSigningRoute.Owner -> credentialsLock.withLock(addresses.userWalletId) {
            place(addresses = addresses, signedOrder = signedOrder, closesAtMillis = closesAtMillis)
        }
        is PredictionOrderSigningRoute.Session -> placeWithSessionKey(
            addresses = addresses,
            identity = route.identity,
            signedOrder = signedOrder,
            closesAtMillis = closesAtMillis,
        )
    }

    private suspend fun placeWithSessionKey(
        addresses: PolymarketAddresses,
        identity: PolymarketClobIdentity.Session,
        signedOrder: PredictionSignedOrder,
        closesAtMillis: Long?,
    ): Either<PredictionPlaceOrderError, PredictionPlaceOrderResult> {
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
        closesAtMillis: Long?,
    ): Either<PredictionPlaceOrderError, PredictionPlaceOrderResult> {
        val credentials = getApiCredentials(userWalletId = addresses.userWalletId)
            ?: return PredictionPlaceOrderError.Unauthorized(detail = "No stored CLOB credentials").left()

        val owner = PolymarketClobIdentity.Owner(address = addresses.ownerAddress, credentials = credentials)

        if (isClosed(closesAtMillis)) return PredictionPlaceOrderError.MarketClosed.left()

        return polymarketRepository.placeOrder(identity = owner, signedOrder = signedOrder).onLeft { error ->
            if (error is PredictionPlaceOrderError.Unauthorized) {
                invalidateCredentials(userWalletId = addresses.userWalletId)
            }
        }
    }

    private fun isClosed(closesAtMillis: Long?): Boolean = closesAtMillis != null && clock.nowMillis() >= closesAtMillis
}