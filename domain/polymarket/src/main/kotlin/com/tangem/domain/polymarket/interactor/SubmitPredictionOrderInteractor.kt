package com.tangem.domain.polymarket.interactor

import arrow.core.Either
import arrow.core.getOrElse
import arrow.core.left
import arrow.core.right
import com.tangem.domain.polymarket.PolymarketServerClock
import com.tangem.domain.polymarket.model.PolymarketSigningError
import com.tangem.domain.polymarket.model.PredictionOrderFailure
import com.tangem.domain.polymarket.model.PredictionOrderSigningPreference
import com.tangem.domain.polymarket.model.PredictionOrderSigningRoute
import com.tangem.domain.polymarket.model.PredictionPlaceOrderError
import com.tangem.domain.polymarket.model.PredictionPlaceOrderResult
import com.tangem.domain.polymarket.sessionkey.PolymarketOrderSigningRouter
import com.tangem.domain.polymarket.sessionkey.PolymarketSessionKeyStateService
import com.tangem.domain.polymarket.usecase.PlacePredictionOrderUseCase

class SubmitPredictionOrderInteractor(
    private val signOrder: SignPredictionOrderInteractor,
    private val placeOrder: PlacePredictionOrderUseCase,
    private val router: PolymarketOrderSigningRouter,
    private val stateService: PolymarketSessionKeyStateService,
    private val clock: PolymarketServerClock,
) {

    /**
     * @param request the order to sign; its route is chosen here
     * @param onStep told when a signature is requested and when a signed order is sent
     */
    suspend operator fun invoke(
        request: PredictionSignRequest,
        preference: PredictionOrderSigningPreference,
        onStep: (PredictionOrderSubmitStep) -> Unit = {},
    ): Either<PredictionSubmitOrderError, PredictionSubmittedOrder> = when (preference) {
        PredictionOrderSigningPreference.OWNER_ONLY -> submit(
            request = request,
            route = PredictionOrderSigningRoute.Owner,
            onStep = onStep,
        )
        PredictionOrderSigningPreference.SESSION_KEY_ONLY -> submitWithSessionKey(request = request, onStep = onStep)
    }

    private suspend fun submitWithSessionKey(
        request: PredictionSignRequest,
        onStep: (PredictionOrderSubmitStep) -> Unit,
    ): Either<PredictionSubmitOrderError, PredictionSubmittedOrder> {
        if (request.isClosed()) return PredictionSubmitOrderError.MarketClosed.left()
        val route = router.route(addresses = request.addresses) as? PredictionOrderSigningRoute.Session
            ?: return PredictionSubmitOrderError.SessionKeyUnavailable.left()

        onStep(PredictionOrderSubmitStep.SIGNING)
        val signedOrder = signOrder(request = request.copy(route = route)).getOrElse { failure ->
            if (!failure.isLocalSigningFailure()) return PredictionSubmitOrderError.NotSigned(failure).left()

            router.reportSigningFailed(addresses = request.addresses, identity = route.identity, failure = failure)
            stateService.refresh(request.addresses.userWalletId)
            return PredictionSubmitOrderError.SessionKeyUnavailable.left()
        }
        if (request.isClosed()) return PredictionSubmitOrderError.MarketClosed.left()
        val isOperationInFlight = router.isOperationInFlight(
            userWalletId = request.addresses.userWalletId,
            sessionKeyAddress = route.identity.address,
        )
        if (isOperationInFlight) return PredictionSubmitOrderError.SessionKeyUnavailable.left()

        onStep(PredictionOrderSubmitStep.POSTING)
        val result = placeOrder(
            addresses = request.addresses,
            signedOrder = signedOrder,
            version = request.quote.version,
            route = route,
            closesAtMillis = request.closesAtMillis,
        ).getOrElse { error ->
            if (!error.refusesSessionKey()) return error.toSubmitError(route = route).left()

            router.reportRefused(addresses = request.addresses, identity = route.identity, error = error)
            stateService.refresh(request.addresses.userWalletId)
            return PredictionSubmitOrderError.SessionKeyUnavailable.left()
        }

        return PredictionSubmittedOrder(result = result, route = route).right()
    }

    private suspend fun submit(
        request: PredictionSignRequest,
        route: PredictionOrderSigningRoute,
        onStep: (PredictionOrderSubmitStep) -> Unit,
    ): Either<PredictionSubmitOrderError, PredictionSubmittedOrder> {
        if (request.isClosed()) return PredictionSubmitOrderError.MarketClosed.left()

        onStep(PredictionOrderSubmitStep.SIGNING)
        val signedOrder = signOrder(request = request.copy(route = route))
            .getOrElse { failure -> return PredictionSubmitOrderError.NotSigned(failure).left() }
        if (request.isClosed()) return PredictionSubmitOrderError.MarketClosed.left()

        onStep(PredictionOrderSubmitStep.POSTING)
        return placeOrder(
            addresses = request.addresses,
            signedOrder = signedOrder,
            version = request.quote.version,
            route = route,
            closesAtMillis = request.closesAtMillis,
        )
            .mapLeft { error -> error.toSubmitError(route = route) }
            .map { result -> PredictionSubmittedOrder(result = result, route = route) }
    }

    /** Signing can take as long as the user holds a card to the phone, so the clock is read again after it. */
    private fun PredictionSignRequest.isClosed(): Boolean = closesAtMillis?.let { clock.nowMillis() >= it } == true

    private fun PredictionOrderFailure.isLocalSigningFailure(): Boolean =
        this is PredictionOrderFailure.Signing && error != PolymarketSigningError.UserCancelled

    private fun PredictionPlaceOrderError.refusesSessionKey(): Boolean = when (this) {
        is PredictionPlaceOrderError.Unauthorized,
        is PredictionPlaceOrderError.SessionKeyRefused,
        is PredictionPlaceOrderError.NotSent,
        -> true
        is PredictionPlaceOrderError.Rejected,
        is PredictionPlaceOrderError.NoLiquidity,
        is PredictionPlaceOrderError.InsufficientBalance,
        PredictionPlaceOrderError.NoConnection,
        is PredictionPlaceOrderError.Ambiguous,
        PredictionPlaceOrderError.MarketClosed,
        -> false
    }

    private fun PredictionPlaceOrderError.toSubmitError(
        route: PredictionOrderSigningRoute,
    ): PredictionSubmitOrderError = when (this) {
        PredictionPlaceOrderError.MarketClosed -> PredictionSubmitOrderError.MarketClosed
        is PredictionPlaceOrderError.Ambiguous -> PredictionSubmitOrderError.Unanswered(
            orderHash = orderHash,
            route = route,
            detail = detail,
        )
        else -> PredictionSubmitOrderError.NotPlaced(this)
    }
}

enum class PredictionOrderSubmitStep {
    SIGNING,
    POSTING,
}

/** @property route the route the placed order was signed on; a delayed order is read back on it */
data class PredictionSubmittedOrder(
    val result: PredictionPlaceOrderResult,
    val route: PredictionOrderSigningRoute,
)

sealed interface PredictionSubmitOrderError {

    data class NotSigned(val failure: PredictionOrderFailure) : PredictionSubmitOrderError

    data class NotPlaced(val error: PredictionPlaceOrderError) : PredictionSubmitOrderError

    data object SessionKeyUnavailable : PredictionSubmitOrderError

    data class Unanswered(
        val orderHash: String,
        val route: PredictionOrderSigningRoute,
        val detail: String?,
    ) : PredictionSubmitOrderError

    /** The order's deadline passed before it was signed or before it was sent: nothing reached the exchange. */
    data object MarketClosed : PredictionSubmitOrderError
}