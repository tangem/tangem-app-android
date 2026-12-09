package com.tangem.data.polymarket.error

import com.google.common.truth.Truth.assertThat
import com.tangem.core.remote.response.ApiResponseError
import com.tangem.core.remote.response.ApiResponseError.HttpException.Code
import com.tangem.domain.polymarket.model.PolymarketApiCredentials
import com.tangem.domain.polymarket.model.PolymarketClobIdentity
import com.tangem.domain.polymarket.model.PredictionPlaceOrderError
import com.tangem.test.core.ProvideTestModels
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.MethodSource
import java.io.IOException

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class PredictionPlaceOrderErrorResolverTest {

    private val resolver = PredictionPlaceOrderErrorResolver()

    @ParameterizedTest
    @ProvideTestModels
    fun resolve(model: ResolveModel) {
        // Act
        val actual = resolver.resolve(error = model.error, identity = model.identity, orderHash = ORDER_HASH)

        // Assert
        assertThat(actual).isEqualTo(model.expected)
    }

    @ParameterizedTest
    @MethodSource("provideUnplacedModels")
    fun resolveUnplaced(model: UnplacedModel) {
        // Act
        val actual = resolver.resolveUnplaced(message = model.message, orderHash = ORDER_HASH)

        // Assert
        assertThat(actual).isEqualTo(model.expected)
    }

    internal data class UnplacedModel(
        val name: String,
        val message: String?,
        val expected: PredictionPlaceOrderError,
    ) {
        override fun toString(): String = name
    }

    private fun provideUnplacedModels() = listOf(
        UnplacedModel(
            name = "a refusal is a rejection",
            message = "invalid amount for a marketable BUY order",
            expected = PredictionPlaceOrderError.Rejected(detail = "invalid amount for a marketable BUY order"),
        ),
        UnplacedModel(
            name = "a short balance is an insufficient balance",
            message = "not enough balance / allowance",
            expected = PredictionPlaceOrderError.InsufficientBalance(detail = "not enough balance / allowance"),
        ),
        UnplacedModel(
            name = "a held order is looked up even when the balance is short",
            message = "order match delayed due to market conditions, not enough balance / allowance",
            expected = PredictionPlaceOrderError.Ambiguous(
                detail = "order match delayed due to market conditions, not enough balance / allowance",
                orderHash = ORDER_HASH,
            ),
        ),
        UnplacedModel(
            name = "a short balance in any case is an insufficient balance",
            message = "Not Enough Balance / Allowance",
            expected = PredictionPlaceOrderError.InsufficientBalance(detail = "Not Enough Balance / Allowance"),
        ),
        UnplacedModel(
            name = "no message is a rejection still",
            message = null,
            expected = PredictionPlaceOrderError.Rejected(detail = null),
        ),
        UnplacedModel(
            name = "a duplicate is held by the exchange: its outcome is unknown",
            message = "order 0x310aecad is invalid. Duplicated.",
            expected = PredictionPlaceOrderError.Ambiguous(
                detail = "order 0x310aecad is invalid. Duplicated.",
                orderHash = ORDER_HASH,
            ),
        ),
        UnplacedModel(
            name = "an order awaiting its match may still fill: its outcome is unknown",
            message = "order match delayed due to market conditions",
            expected = PredictionPlaceOrderError.Ambiguous(
                detail = "order match delayed due to market conditions",
                orderHash = ORDER_HASH,
            ),
        ),
    )

    internal data class ResolveModel(
        val name: String,
        val error: ApiResponseError,
        val expected: PredictionPlaceOrderError,
        val identity: PolymarketClobIdentity = OWNER,
    ) {
        override fun toString(): String = name
    }

    private val networkError = ApiResponseError.NetworkException()
    private val timeoutError = ApiResponseError.TimeoutException()

    private fun provideTestModels() = listOf(
        ResolveModel(
            name = "a transport failure leaves the outcome unknown, never failed",
            error = networkError,
            expected = PredictionPlaceOrderError.Ambiguous(detail = networkError.message, orderHash = ORDER_HASH),
        ),
        ResolveModel(
            name = "a timeout is equally unknown: the order may have reached the book",
            error = timeoutError,
            expected = PredictionPlaceOrderError.Ambiguous(detail = timeoutError.message, orderHash = ORDER_HASH),
        ),
        ResolveModel(
            name = "401 is about our credentials, not about the order",
            error = ApiResponseError.HttpException(code = Code.UNAUTHORIZED, message = null, errorBody = "bad key"),
            expected = PredictionPlaceOrderError.Unauthorized(detail = "bad key"),
        ),
        ResolveModel(
            name = "another 4xx is the exchange refusing this order",
            error = ApiResponseError.HttpException(code = Code.BAD_REQUEST, message = null, errorBody = "min size"),
            expected = PredictionPlaceOrderError.Rejected(detail = "min size"),
        ),
        ResolveModel(
            name = "a fill-and-kill order that found no match is a market without liquidity",
            error = ApiResponseError.HttpException(code = Code.BAD_REQUEST, message = null, errorBody = FAK_NO_MATCH),
            expected = PredictionPlaceOrderError.NoLiquidity(detail = FAK_NO_MATCH),
        ),
        ResolveModel(
            name = "a short balance on a 400 is an insufficient balance",
            error = ApiResponseError.HttpException(
                code = Code.BAD_REQUEST,
                message = null,
                errorBody = NOT_ENOUGH_BALANCE,
            ),
            expected = PredictionPlaceOrderError.InsufficientBalance(detail = NOT_ENOUGH_BALANCE),
        ),
        ResolveModel(
            name = "a short balance on a session order is no refusal of the session key",
            error = ApiResponseError.HttpException(
                code = Code.BAD_REQUEST,
                message = null,
                errorBody = NOT_ENOUGH_BALANCE,
            ),
            identity = SESSION,
            expected = PredictionPlaceOrderError.InsufficientBalance(detail = NOT_ENOUGH_BALANCE),
        ),
        ResolveModel(
            name = "a held order on a 400 is looked up even when the balance is short",
            error = ApiResponseError.HttpException(
                code = Code.BAD_REQUEST,
                message = null,
                errorBody = HELD_AND_SHORT,
            ),
            expected = PredictionPlaceOrderError.Ambiguous(detail = HELD_AND_SHORT, orderHash = ORDER_HASH),
        ),
        ResolveModel(
            name = "a short balance on a 5xx is no verdict on the order",
            error = ApiResponseError.HttpException(
                code = Code.INTERNAL_SERVER_ERROR,
                message = null,
                errorBody = NOT_ENOUGH_BALANCE,
            ),
            expected = PredictionPlaceOrderError.Ambiguous(detail = NOT_ENOUGH_BALANCE, orderHash = ORDER_HASH),
        ),
        ResolveModel(
            name = "a duplicate means an earlier copy of the order reached the exchange: its outcome is unknown",
            error = ApiResponseError.HttpException(code = Code.BAD_REQUEST, message = null, errorBody = DUPLICATED),
            expected = PredictionPlaceOrderError.Ambiguous(detail = DUPLICATED, orderHash = ORDER_HASH),
        ),
        ResolveModel(
            name = "an order awaiting its match may still fill: its outcome is unknown",
            error = ApiResponseError.HttpException(code = Code.BAD_REQUEST, message = null, errorBody = MATCH_DELAYED),
            expected = PredictionPlaceOrderError.Ambiguous(detail = MATCH_DELAYED, orderHash = ORDER_HASH),
        ),
        ResolveModel(
            name = "the same body on another 4xx is the exchange refusing the order",
            error = ApiResponseError.HttpException(code = Code.FORBIDDEN, message = null, errorBody = MATCH_DELAYED),
            expected = PredictionPlaceOrderError.Rejected(detail = MATCH_DELAYED),
        ),
        ResolveModel(
            name = "a duplicate on a session order is no refusal of the session key",
            error = ApiResponseError.HttpException(code = Code.BAD_REQUEST, message = null, errorBody = DUPLICATED),
            identity = SESSION,
            expected = PredictionPlaceOrderError.Ambiguous(detail = DUPLICATED, orderHash = ORDER_HASH),
        ),
        ResolveModel(
            name = "the same body on a 401 is still about our credentials",
            error = ApiResponseError.HttpException(code = Code.UNAUTHORIZED, message = null, errorBody = FAK_NO_MATCH),
            expected = PredictionPlaceOrderError.Unauthorized(detail = FAK_NO_MATCH),
        ),
        ResolveModel(
            name = "the same body on a 5xx is no verdict, so the outcome stays unknown",
            error = ApiResponseError.HttpException(
                code = Code.INTERNAL_SERVER_ERROR,
                message = null,
                errorBody = FAK_NO_MATCH,
            ),
            expected = PredictionPlaceOrderError.Ambiguous(detail = FAK_NO_MATCH, orderHash = ORDER_HASH),
        ),
        ResolveModel(
            name = "a 5xx is no verdict on the order, so its outcome is unknown",
            error = ApiResponseError.HttpException(code = Code.INTERNAL_SERVER_ERROR, message = null, errorBody = "x"),
            expected = PredictionPlaceOrderError.Ambiguous(detail = "x", orderHash = ORDER_HASH),
        ),
        ResolveModel(
            name = "cancel-only trading refuses the order",
            error = ApiResponseError.HttpException(
                code = Code.SERVICE_UNAVAILABLE,
                message = null,
                errorBody = CANCEL_ONLY,
            ),
            expected = PredictionPlaceOrderError.Rejected(detail = CANCEL_ONLY),
        ),
        ResolveModel(
            name = "post-only trading refuses the order",
            error = ApiResponseError.HttpException(
                code = Code.SERVICE_UNAVAILABLE,
                message = null,
                errorBody = POST_ONLY,
            ),
            expected = PredictionPlaceOrderError.Rejected(detail = POST_ONLY),
        ),
        ResolveModel(
            name = "paused trading refuses the order",
            error = ApiResponseError.HttpException(
                code = Code.SERVICE_UNAVAILABLE,
                message = null,
                errorBody = TRADING_DISABLED,
            ),
            expected = PredictionPlaceOrderError.Rejected(detail = TRADING_DISABLED),
        ),
        ResolveModel(
            name = "an order timed out before the book is refused",
            error = ApiResponseError.HttpException(
                code = Code.INTERNAL_SERVER_ERROR,
                message = null,
                errorBody = ORDER_TIMED_OUT,
            ),
            expected = PredictionPlaceOrderError.Rejected(detail = ORDER_TIMED_OUT),
        ),
        ResolveModel(
            name = "a 503 that names no pause is no verdict on the order",
            error = ApiResponseError.HttpException(
                code = Code.SERVICE_UNAVAILABLE,
                message = null,
                errorBody = "upstream connect error",
            ),
            expected = PredictionPlaceOrderError.Ambiguous(detail = "upstream connect error", orderHash = ORDER_HASH),
        ),
        ResolveModel(
            name = "a gateway timing out is no verdict on the order, whatever its text",
            error = ApiResponseError.HttpException(
                code = Code.GATEWAY_TIMEOUT,
                message = null,
                errorBody = ORDER_TIMED_OUT,
            ),
            expected = PredictionPlaceOrderError.Ambiguous(detail = ORDER_TIMED_OUT, orderHash = ORDER_HASH),
        ),
        ResolveModel(
            name = "a pause text on a 500 is no verdict on the order",
            error = ApiResponseError.HttpException(
                code = Code.INTERNAL_SERVER_ERROR,
                message = null,
                errorBody = TRADING_DISABLED,
            ),
            expected = PredictionPlaceOrderError.Ambiguous(detail = TRADING_DISABLED, orderHash = ORDER_HASH),
        ),
        ResolveModel(
            name = "a 5xx without a body is no verdict on the order",
            error = ApiResponseError.HttpException(code = Code.BAD_GATEWAY, message = null, errorBody = null),
            expected = PredictionPlaceOrderError.Ambiguous(detail = null, orderHash = ORDER_HASH),
        ),
        ResolveModel(
            name = "an unclassifiable failure may still have reached the exchange",
            error = ApiResponseError.UnknownException(IOException("boom")),
            expected = PredictionPlaceOrderError.Ambiguous(detail = "boom", orderHash = ORDER_HASH),
        ),
        ResolveModel(
            name = "an invalid signature on a session order refuses the session key",
            error = ApiResponseError.HttpException(
                code = Code.BAD_REQUEST,
                message = null,
                errorBody = INVALID_SIGNATURE,
            ),
            identity = SESSION,
            expected = PredictionPlaceOrderError.SessionKeyRefused(httpCode = 400, reason = "invalid signature"),
        ),
        ResolveModel(
            name = "an unauthorized signer on a session order refuses the session key",
            error = ApiResponseError.HttpException(code = Code.BAD_REQUEST, message = null, errorBody = SIGNER_REFUSED),
            identity = SESSION,
            expected = PredictionPlaceOrderError.SessionKeyRefused(
                httpCode = 400,
                reason = "the order signer address has to be the address of the API KEY",
            ),
        ),
        ResolveModel(
            name = "a bare 403 on a session order is a geoblock, not a refusal of the key",
            error = ApiResponseError.HttpException(code = Code.FORBIDDEN, message = null, errorBody = GEOBLOCKED),
            identity = SESSION,
            expected = PredictionPlaceOrderError.Rejected(detail = GEOBLOCKED),
        ),
        ResolveModel(
            name = "a 403 naming the API key on a session order refuses the session key",
            error = ApiResponseError.HttpException(code = Code.FORBIDDEN, message = null, errorBody = API_KEY_REFUSED),
            identity = SESSION,
            expected = PredictionPlaceOrderError.SessionKeyRefused(httpCode = 403, reason = "api key not allowed"),
        ),
        ResolveModel(
            name = "any other 4xx naming the signer on a session order refuses the session key",
            error = ApiResponseError.HttpException(code = Code.CONFLICT, message = null, errorBody = SIGNER_REFUSED),
            identity = SESSION,
            expected = PredictionPlaceOrderError.SessionKeyRefused(
                httpCode = 409,
                reason = "the order signer address has to be the address of the API KEY",
            ),
        ),
        ResolveModel(
            name = "a 5xx naming the signature on a session order is no verdict on the key",
            error = ApiResponseError.HttpException(
                code = Code.INTERNAL_SERVER_ERROR,
                message = null,
                errorBody = INVALID_SIGNATURE,
            ),
            identity = SESSION,
            expected = PredictionPlaceOrderError.Ambiguous(detail = INVALID_SIGNATURE, orderHash = ORDER_HASH),
        ),
        ResolveModel(
            name = "a 401 on a session order stays about the session credentials",
            error = ApiResponseError.HttpException(code = Code.UNAUTHORIZED, message = null, errorBody = "bad key"),
            identity = SESSION,
            expected = PredictionPlaceOrderError.Unauthorized(detail = "bad key"),
        ),
        ResolveModel(
            name = "another 400 on a session order is the exchange refusing the order",
            error = ApiResponseError.HttpException(code = Code.BAD_REQUEST, message = null, errorBody = MIN_SIZE),
            identity = SESSION,
            expected = PredictionPlaceOrderError.Rejected(detail = MIN_SIZE),
        ),
        ResolveModel(
            name = "an invalid signature on an owner order is rejected as before",
            error = ApiResponseError.HttpException(
                code = Code.BAD_REQUEST,
                message = null,
                errorBody = INVALID_SIGNATURE,
            ),
            expected = PredictionPlaceOrderError.Rejected(detail = INVALID_SIGNATURE),
        ),
        ResolveModel(
            name = "a 403 on an owner order is the exchange's refusal: the order is not live",
            error = ApiResponseError.HttpException(code = Code.FORBIDDEN, message = null, errorBody = "forbidden"),
            expected = PredictionPlaceOrderError.Rejected(detail = "forbidden"),
        ),
        ResolveModel(
            name = "a 429 is a refusal too: the exchange did not take the order",
            error = ApiResponseError.HttpException(
                code = Code.TOO_MANY_REQUESTS,
                message = null,
                errorBody = "slow down",
            ),
            expected = PredictionPlaceOrderError.Rejected(detail = "slow down"),
        ),
        ResolveModel(
            name = "a geoblock 403 on an owner order is the exchange refusing it",
            error = ApiResponseError.HttpException(code = Code.FORBIDDEN, message = null, errorBody = GEOBLOCKED),
            expected = PredictionPlaceOrderError.Rejected(detail = GEOBLOCKED),
        ),
        ResolveModel(
            name = "a 404 on an owner order is the exchange refusing it",
            error = ApiResponseError.HttpException(code = Code.NOT_FOUND, message = null, errorBody = "not found"),
            expected = PredictionPlaceOrderError.Rejected(detail = "not found"),
        ),
        ResolveModel(
            name = "a 409 on an owner order is the exchange refusing it",
            error = ApiResponseError.HttpException(code = Code.CONFLICT, message = null, errorBody = "conflict"),
            expected = PredictionPlaceOrderError.Rejected(detail = "conflict"),
        ),
    )

    private companion object {
        const val NOT_ENOUGH_BALANCE = "{\"error\":\"not enough balance / allowance\"}"
        const val HELD_AND_SHORT =
            "{\"error\":\"order 0x310aecad is invalid. Duplicated. not enough balance / allowance\"}"
        const val ORDER_HASH = "0xa7fea8aa10e918a92ce2cc90c2c02715659dd5e75514be976d33b86fb434955a"
        const val INVALID_SIGNATURE = "{\"error\":\"invalid signature\"}"
        const val SIGNER_REFUSED = "{\"error\":\"the order signer address has to be the address of the API KEY\"}"
        const val GEOBLOCKED = "{\"error\":\"Trading restricted in your region\"}"
        const val API_KEY_REFUSED = "{\"error\":\"api key not allowed\"}"
        const val CANCEL_ONLY = "{\"error\":\"Trading is currently cancel-only. New orders are not accepted, " +
            "but cancels are allowed.\"}"
        const val POST_ONLY = "{\"error\":\"post-only mode: only post-only orders and cancels are allowed\"," +
            "\"code\":\"post_only_mode\",\"retry_after_seconds\":79}"
        const val TRADING_DISABLED =
            "{\"error\":\"Trading is currently disabled. Check polymarket.com for updates\"}"
        const val ORDER_TIMED_OUT = "{\"error\":\"order timed out\"}"
        const val MATCH_DELAYED = "{\"error\":\"order match delayed due to market conditions\"}"
        const val DUPLICATED = "{\"error\":\"order 0x310aecad is invalid. Duplicated.\"}"
        const val MIN_SIZE ="{\"error\":\"invalid amount for a marketable BUY order, min size: 1\"}"
        val CREDENTIALS = PolymarketApiCredentials(apiKey = "key", secret = "c2VjcmV0", passphrase = "pass")
        val OWNER = PolymarketClobIdentity.Owner(address = "0xowner", credentials = CREDENTIALS)
        val SESSION = PolymarketClobIdentity.Session(address = "0xsession", credentials = CREDENTIALS)
        const val FAK_NO_MATCH = "{\"error\":\"no orders found to match with FAK order. FAK orders are " +
            "partially filled or killed if no match is found.\",\"orderID\":\"0x310aecad\"}"
    }
}