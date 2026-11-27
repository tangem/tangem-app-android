package com.tangem.domain.polymarket.usecase

import com.tangem.domain.polymarket.PolymarketRepository
import com.tangem.domain.polymarket.model.PolymarketAddresses
import com.tangem.domain.polymarket.model.PolymarketClobIdentity
import com.tangem.domain.polymarket.model.PredictionOrderSigningRoute
import com.tangem.domain.polymarket.model.PredictionOrderState
import com.tangem.domain.polymarket.model.PredictionOrderStateError
import com.tangem.domain.polymarket.model.PredictionOrderStatus
import com.tangem.utils.logging.TangemLogger
import kotlinx.coroutines.delay
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

class AwaitDelayedPredictionOrderUseCase(
    private val polymarketRepository: PolymarketRepository,
    private val getApiCredentials: GetPolymarketApiCredentialsUseCase,
    private val timeSource: TimeSource = TimeSource.Monotonic,
) {

    /** @param route the route the order was placed on; its identity reads the order back */
    suspend operator fun invoke(
        addresses: PolymarketAddresses,
        orderId: String,
        route: PredictionOrderSigningRoute = PredictionOrderSigningRoute.Owner,
    ): DelayedPredictionOrderOutcome {
        val identity = when (route) {
            PredictionOrderSigningRoute.Owner -> {
                val credentials = getApiCredentials(userWalletId = addresses.userWalletId)
                    ?: return unreadable(orderId = orderId, reason = "no stored CLOB credentials")
                PolymarketClobIdentity.Owner(address = addresses.ownerAddress, credentials = credentials)
            }
            is PredictionOrderSigningRoute.Session -> route.identity
        }

        var budget = SETTLEMENT_BUDGET
        while (budget.isPositive()) {
            delay(READ_INTERVAL)

            val readStart = timeSource.markNow()
            val outcome = polymarketRepository
                .getOrder(identity = identity, orderId = orderId)
                .fold(
                    ifLeft = { error -> error.toOutcome(orderId = orderId) },
                    ifRight = { order -> order.toOutcome(orderId = orderId) },
                )

            if (outcome != null) return outcome
            budget -= READ_INTERVAL + minOf(readStart.elapsedNow(), MAX_READ_COST)
        }

        return DelayedPredictionOrderOutcome.Unconfirmed
    }

    private fun PredictionOrderStateError.toOutcome(orderId: String): DelayedPredictionOrderOutcome? {
        return if (mayPassByTheNextRead()) {
            TangemLogger.v("Order $orderId: read failed with $this, reading again")
            null
        } else {
            unreadable(orderId = orderId, reason = "read failed with $this")
        }
    }

    private fun PredictionOrderStateError.mayPassByTheNextRead(): Boolean = when (this) {
        PredictionOrderStateError.Network,
        PredictionOrderStateError.Timeout,
        PredictionOrderStateError.NotFound,
        -> true
        is PredictionOrderStateError.Unknown -> httpCode == null || httpCode in SERVER_ERROR_CODES
        is PredictionOrderStateError.Unauthorized -> false
    }

    private fun unreadable(orderId: String, reason: String): DelayedPredictionOrderOutcome {
        TangemLogger.e("Order $orderId cannot be read back, its outcome stays unknown: $reason")
        return DelayedPredictionOrderOutcome.Unconfirmed
    }

    private fun PredictionOrderState.toOutcome(orderId: String): DelayedPredictionOrderOutcome? {
        return when (val status = status) {
            PredictionOrderStatus.Matched -> DelayedPredictionOrderOutcome.Matched(order = this)
            is PredictionOrderStatus.Canceled -> when (sizeMatched?.signum()) {
                null -> unreadable(orderId = orderId, reason = "it is ${status.raw} and its fill is missing")
                1 -> DelayedPredictionOrderOutcome.Matched(order = this)
                else -> DelayedPredictionOrderOutcome.NotFilled
            }
            is PredictionOrderStatus.Rejected -> when (sizeMatched?.signum()) {
                null -> unreadable(orderId = orderId, reason = "it is ${status.raw} and its fill is missing")
                1 -> DelayedPredictionOrderOutcome.Matched(order = this)
                else -> DelayedPredictionOrderOutcome.Failed(detail = "Order $orderId is ${status.raw}")
            }
            is PredictionOrderStatus.Other -> {
                TangemLogger.v("Order $orderId is ${status.raw}, reading again")
                null
            }
        }
    }

    private companion object {
        val SETTLEMENT_BUDGET = 30.seconds
        val READ_INTERVAL = 10.seconds
        val MAX_READ_COST = 10.seconds
        val SERVER_ERROR_CODES = 500..599
    }
}

sealed interface DelayedPredictionOrderOutcome {

    /** The order has a fill, whole or partial, even if the book has since cancelled the rest of it. */
    data class Matched(val order: PredictionOrderState) : DelayedPredictionOrderOutcome

    /** The book answered, and the answer is an order closed without a fill. */
    data object NotFilled : DelayedPredictionOrderOutcome

    data class Failed(val detail: String?) : DelayedPredictionOrderOutcome

    /** The book did not say whether the order matched, or could not be asked; it may still have. */
    data object Unconfirmed : DelayedPredictionOrderOutcome
}