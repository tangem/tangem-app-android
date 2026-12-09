package com.tangem.data.polymarket.error

import com.tangem.core.remote.response.ApiResponseError
import com.tangem.core.remote.response.ApiResponseError.HttpException.Code
import com.tangem.domain.polymarket.model.PolymarketClobIdentity
import com.tangem.domain.polymarket.model.PredictionPlaceOrderError
import javax.inject.Inject

internal class PredictionPlaceOrderErrorResolver @Inject constructor() {

    /** @param identity the order's identity; only an order of a session key is refused for its key */
    fun resolve(
        error: ApiResponseError,
        identity: PolymarketClobIdentity,
        orderHash: String,
    ): PredictionPlaceOrderError = when (error) {
        is ApiResponseError.NetworkException,
        is ApiResponseError.TimeoutException,
        -> PredictionPlaceOrderError.Ambiguous(detail = error.message, orderHash = orderHash)
        is ApiResponseError.HttpException -> error.toPlaceOrderError(identity = identity, orderHash = orderHash)
        is ApiResponseError.UnknownException -> PredictionPlaceOrderError.Ambiguous(
            detail = error.cause.message ?: error.message,
            orderHash = orderHash,
        )
    }

    /** @param message what a `2xx` answer without success says of the order */
    fun resolveUnplaced(message: String?, orderHash: String): PredictionPlaceOrderError = when {
        message.saysTheOrderIsHeld() -> PredictionPlaceOrderError.Ambiguous(detail = message, orderHash = orderHash)
        message.saysTheBalanceIsShort() -> PredictionPlaceOrderError.InsufficientBalance(detail = message)
        else -> PredictionPlaceOrderError.Rejected(detail = message)
    }

    private fun ApiResponseError.HttpException.toPlaceOrderError(
        identity: PolymarketClobIdentity,
        orderHash: String,
    ): PredictionPlaceOrderError {
        val sessionKeyRefusal = ClobSignerRefusalParser.parse(errorBody)
            ?.takeIf { identity is PolymarketClobIdentity.Session && code.numericCode in CLIENT_ERROR_CODES }

        return when {
            code == Code.UNAUTHORIZED -> PredictionPlaceOrderError.Unauthorized(detail = errorBody)
            sessionKeyRefusal != null -> PredictionPlaceOrderError.SessionKeyRefused(
                httpCode = code.numericCode,
                reason = sessionKeyRefusal,
            )
            isNoMatchForFillAndKill() -> PredictionPlaceOrderError.NoLiquidity(detail = errorBody)
            code == Code.BAD_REQUEST && errorBody.saysTheOrderIsHeld() ->
                PredictionPlaceOrderError.Ambiguous(detail = errorBody, orderHash = orderHash)
            code == Code.BAD_REQUEST && errorBody.saysTheBalanceIsShort() ->
                PredictionPlaceOrderError.InsufficientBalance(detail = errorBody)
            code.numericCode in CLIENT_ERROR_CODES || isRefusalOnServerError() ->
                PredictionPlaceOrderError.Rejected(detail = errorBody)
            else -> PredictionPlaceOrderError.Ambiguous(detail = errorBody, orderHash = orderHash)
        }
    }

    private fun ApiResponseError.HttpException.isNoMatchForFillAndKill(): Boolean =
        code == Code.BAD_REQUEST && errorBody?.contains(other = NO_MATCH_MARKER, ignoreCase = true) == true

    /** The exchange holds the order: a copy of one already sent, its first answer lost, or one awaiting its match. */
    private fun String?.saysTheOrderIsHeld(): Boolean =
        this != null && HELD_ORDER_MARKERS.any { marker -> contains(other = marker, ignoreCase = true) }

    private fun String?.saysTheBalanceIsShort(): Boolean =
        this?.contains(other = INSUFFICIENT_BALANCE_MARKER, ignoreCase = true) == true

    /** A trading pause, or an order dropped before the book: the only `5xx` answers that say the order is not live. */
    private fun ApiResponseError.HttpException.isRefusalOnServerError(): Boolean {
        val body = errorBody ?: return false

        return SERVER_REFUSAL_MARKERS[code].orEmpty().any { marker -> body.contains(other = marker, ignoreCase = true) }
    }

    private companion object {
        const val NO_MATCH_MARKER = "no orders found to match"
        const val INSUFFICIENT_BALANCE_MARKER = "not enough balance"
        val HELD_ORDER_MARKERS = listOf("duplicated", "order match delayed")
        val SERVER_REFUSAL_MARKERS = mapOf(
            Code.SERVICE_UNAVAILABLE to listOf("cancel-only", "post-only", "trading is currently disabled"),
            Code.INTERNAL_SERVER_ERROR to listOf("order timed out"),
        )
        val CLIENT_ERROR_CODES = 400..499
    }
}