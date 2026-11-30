package com.tangem.grow.datasource.polymarket.clob

import com.tangem.core.remote.response.ApiResponse
import com.tangem.grow.datasource.polymarket.clob.models.PolymarketClobMarketInfoResponse
import com.tangem.grow.datasource.polymarket.clob.models.PolymarketApiKeyResponse
import com.tangem.grow.datasource.polymarket.clob.models.PolymarketBalanceAllowanceResponse
import com.tangem.grow.datasource.polymarket.clob.models.PolymarketOrderResponse
import com.tangem.grow.datasource.polymarket.clob.models.PolymarketPlaceOrderResponse
import com.tangem.grow.datasource.polymarket.clob.models.PolymarketPriceResponse
import com.tangem.grow.datasource.polymarket.clob.models.PolymarketPriceRequest
import com.tangem.grow.datasource.polymarket.clob.models.PolymarketPriceHistoryResponse
import com.tangem.grow.datasource.polymarket.clob.models.PolymarketSessionSignersResponse
import okhttp3.RequestBody
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.HeaderMap
import retrofit2.http.POST
import retrofit2.http.Path
import retrofit2.http.Query

interface PolymarketClobApi {

    @POST("auth/api-key")
    suspend fun createApiKey(@HeaderMap headers: Map<String, String>): ApiResponse<PolymarketApiKeyResponse>

    @GET("auth/derive-api-key")
    suspend fun deriveApiKey(@HeaderMap headers: Map<String, String>): ApiResponse<PolymarketApiKeyResponse>

    /**
     * Refreshes the CLOB's cached balance and allowance of the authenticated deposit wallet for one asset:
     * the collateral, or the outcome token [tokenId] of a `CONDITIONAL` / `CONDITIONAL-V2` [assetType].
     * L2-authenticated; the response body is not consumed.
     */
    @GET("balance-allowance/update")
    suspend fun updateBalanceAllowance(
        @HeaderMap headers: Map<String, String>,
        @Query("asset_type") assetType: String,
        @Query("signature_type") signatureType: Int,
        @Query("token_id") tokenId: String?,
    ): ApiResponse<Unit>

    /**
     * Reads the CLOB's cached collateral balance and allowance of the authenticated deposit wallet.
     * L2-authenticated; the sibling of [updateBalanceAllowance] that returns the numbers instead of
     * only refreshing them.
     */
    @POST("order")
    suspend fun placeOrder(
        @HeaderMap headers: Map<String, String>,
        @Body body: RequestBody,
    ): ApiResponse<PolymarketPlaceOrderResponse>

    /**
     * Best price on one [side] of the asset's book. Public market data, without auth headers.
     * A 404 means no orderbook exists for the token, i.e. the market is closed.
     */
    @GET("price")
    suspend fun getPrice(
        @Query("token_id") tokenId: String,
        @Query("side") side: String,
    ): ApiResponse<PolymarketPriceResponse>

    /** Public book-side prices, keyed by token ID and side. At most 500 token/side pairs per request. */
    @POST("prices")
    suspend fun getPrices(@Body requests: List<PolymarketPriceRequest>): ApiResponse<Map<String, Map<String, String>>>

    @GET("clob-markets/{conditionId}")
    suspend fun getMarketInfo(@Path("conditionId") conditionId: String): ApiResponse<PolymarketClobMarketInfoResponse>

    @GET("prices-history")
    suspend fun getPriceHistory(
        @Query("market") tokenId: String,
        @Query("fidelity") fidelityMinutes: Int,
        @Query("interval") interval: String?,
        @Query("startTs") startSeconds: Long?,
        @Query("endTs") endSeconds: Long?,
    ): ApiResponse<PolymarketPriceHistoryResponse>

    /**
     * One placed order as the book sees it. L2-authenticated, and the signed path carries the id. Polled after
     * `POST /order` answers `delayed`: the order is accepted first and matched later, and this is where the fill
     * shows up.
     */
    @GET("data/order/{id}")
    suspend fun getOrder(
        @HeaderMap headers: Map<String, String>,
        @Path("id") orderId: String,
    ): ApiResponse<PolymarketOrderResponse>

    @GET("balance-allowance")
    suspend fun getBalanceAllowance(
        @HeaderMap headers: Map<String, String>,
        @Query("asset_type") assetType: String,
        @Query("signature_type") signatureType: Int,
    ): ApiResponse<PolymarketBalanceAllowanceResponse>

    @GET("v1/user/session-signers")
    suspend fun getSessionSigners(
        @HeaderMap headers: Map<String, String>,
    ): ApiResponse<PolymarketSessionSignersResponse>
}