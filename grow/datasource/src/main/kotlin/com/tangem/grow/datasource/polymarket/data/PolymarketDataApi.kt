package com.tangem.grow.datasource.polymarket.data

import com.tangem.core.remote.response.ApiResponse
import com.tangem.grow.datasource.polymarket.data.models.PolymarketPositionsValueResponse
import com.tangem.grow.datasource.polymarket.data.models.PolymarketPriceHistoryResponse
import retrofit2.http.GET
import retrofit2.http.Query

interface PolymarketDataApi {

    /**
     * @param user deposit wallet address whose open positions are valued
     * @return the wallet's total, zero when it holds no positions
     */
    @GET("v2/value")
    suspend fun getPositionsValue(@Query("user") user: String): ApiResponse<PolymarketPositionsValueResponse>

    @GET("v2/prices-history")
    suspend fun getPriceHistory(
        @Query("token_id") tokenId: String,
        @Query("bucket_seconds") bucketSeconds: Int,
        @Query("interval") interval: String?,
        @Query("start") startSeconds: Long?,
        @Query("end") endSeconds: Long?,
    ): ApiResponse<PolymarketPriceHistoryResponse>
}