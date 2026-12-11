package com.tangem.grow.datasource.collectibles

import com.tangem.core.remote.response.ApiResponse
import com.tangem.grow.datasource.collectibles.models.request.BuybackAvailabilityBulkRequestBody
import com.tangem.grow.datasource.collectibles.models.request.BuybackTxSentRequestBody
import com.tangem.grow.datasource.collectibles.models.request.CollectibleTxRequestBody
import com.tangem.grow.datasource.collectibles.models.request.GenerateBuybackDataRequestBody
import com.tangem.grow.datasource.collectibles.models.request.GeneratePurchaseTxRequestBody
import com.tangem.grow.datasource.collectibles.models.request.PurchaseTxSentRequestBody
import com.tangem.grow.datasource.collectibles.models.response.ActiveTxsResponse
import com.tangem.grow.datasource.collectibles.models.response.BuybackAvailabilityBulkResponse
import com.tangem.grow.datasource.collectibles.models.response.BuybackAvailabilityResponse
import com.tangem.grow.datasource.collectibles.models.response.BuybackStatusResponse
import com.tangem.grow.datasource.collectibles.models.response.CollectibleTxResponse
import com.tangem.grow.datasource.collectibles.models.response.CollectiblesHistoryResponse
import com.tangem.grow.datasource.collectibles.models.response.GenerateBuybackDataResponse
import com.tangem.grow.datasource.collectibles.models.response.GeneratePurchaseTxResponse
import com.tangem.grow.datasource.collectibles.models.response.GeoblockResponse
import com.tangem.grow.datasource.collectibles.models.response.MachineCategoriesResponse
import com.tangem.grow.datasource.collectibles.models.response.MachineNftsResponse
import com.tangem.grow.datasource.collectibles.models.response.MachinesResponse
import com.tangem.grow.datasource.collectibles.models.response.RecentWinnersResponse
import com.tangem.grow.datasource.collectibles.models.response.model.CollectiblesNftDTO
import com.tangem.grow.datasource.collectibles.models.response.model.MachineDTO
import com.tangem.lib.auth.api.RequiresSessionAuth
import retrofit2.http.*

/**
 * Collector Crypt gacha API: machine catalog, collectible purchase and buyback transactions.
 *
 * Every endpoint is session-protected.
 */
@RequiresSessionAuth
interface CollectiblesApi {

    @GET("api/v1/machine/categories")
    suspend fun getCategories(): ApiResponse<MachineCategoriesResponse>

    @GET("api/v1/machine/machines")
    suspend fun getMachines(
        @Query("categoryId") categoryId: String? = null,
        @Query("search") search: String? = null,
        @Query("limit") limit: Int? = null,
        @Query("cursor") cursor: String? = null,
    ): ApiResponse<MachinesResponse>

    /**
     * Machine by its [externalId] (e.g. `pokemon_50`), not by the internal `id`.
     */
    @GET("api/v1/machine/{externalId}")
    suspend fun getMachine(@Path("externalId") externalId: String): ApiResponse<MachineDTO>

    /**
     * Collectibles currently in the prize pool of the machine [externalId], paged by the [cursor] of the previous page.
     */
    @GET("api/v1/machine/{externalId}/nfts")
    suspend fun getMachineNfts(
        @Path("externalId") externalId: String,
        @Query("cursor") cursor: String? = null,
        @Query("limit") limit: Int? = null,
    ): ApiResponse<MachineNftsResponse>

    @GET("api/v1/machine/{externalId}/recent-winners")
    suspend fun getRecentWinners(@Path("externalId") externalId: String): ApiResponse<RecentWinnersResponse>

    /** Card details of one collectible by its mint address. */
    @GET("api/v1/nft-metadata/{nftAddress}")
    suspend fun getNftMetadata(
        @Header("user-id") userWalletId: String,
        @Path("nftAddress") nftAddress: String,
    ): ApiResponse<CollectiblesNftDTO>

    /** Issues the gacha's memo and price for one spin; the app builds, signs and sends the transaction itself. */
    @POST("api/v1/collectible/purchase-data")
    suspend fun generatePurchaseTx(
        @Header("user-id") userWalletId: String,
        @Body body: GeneratePurchaseTxRequestBody,
    ): ApiResponse<GeneratePurchaseTxResponse>

    @POST("api/v1/collectible/purchase-tx-sent")
    suspend fun purchaseTxSent(
        @Header("user-id") userWalletId: String,
        @Body body: PurchaseTxSentRequestBody,
    ): ApiResponse<CollectibleTxResponse>

    @GET("api/v1/collectible/status")
    suspend fun getTxStatus(
        @Header("user-id") userWalletId: String,
        @Query("txId") txId: String,
        @Query("includeNftWon") includeNftWon: Boolean,
        @Query("includeAutoBuyback") includeAutoBuyback: Boolean,
    ): ApiResponse<CollectibleTxResponse>

    /** Only meaningful once the purchase is confirmed; before that the gacha answers "No spin transaction found". */
    @POST("api/v1/collectible/open-pack")
    suspend fun openPack(
        @Header("user-id") userWalletId: String,
        @Body body: CollectibleTxRequestBody,
        @Query("includeNftWon") includeNftWon: Boolean,
        @Query("includeAutoBuyback") includeAutoBuyback: Boolean,
    ): ApiResponse<CollectibleTxResponse>

    @GET("api/v1/collectible/active-txs")
    suspend fun getActiveTxs(
        @Header("user-id") userWalletId: String,
        @Query("includeMachine") includeMachine: Boolean,
    ): ApiResponse<ActiveTxsResponse>

    @GET("api/v1/buyback/available")
    suspend fun getBuybackAvailability(
        @Header("user-id") userWalletId: String,
        @Query("nftAddress") nftAddress: String,
    ): ApiResponse<BuybackAvailabilityResponse>

    @POST("api/v1/buyback/available/bulk")
    suspend fun getBuybackAvailabilityBulk(
        @Header("user-id") userWalletId: String,
        @Body body: BuybackAvailabilityBulkRequestBody,
    ): ApiResponse<BuybackAvailabilityBulkResponse>

    @POST("api/v1/buyback/buyback-data")
    suspend fun generateBuybackData(
        @Header("user-id") userWalletId: String,
        @Body body: GenerateBuybackDataRequestBody,
    ): ApiResponse<GenerateBuybackDataResponse>

    @POST("api/v1/buyback/buyback-tx-sent")
    suspend fun buybackTxSent(
        @Header("user-id") userWalletId: String,
        @Body body: BuybackTxSentRequestBody,
    ): ApiResponse<BuybackStatusResponse>

    @GET("api/v1/buyback/status")
    suspend fun getBuybackStatus(
        @Header("user-id") userWalletId: String,
        @Query("buybackId") buybackId: String,
    ): ApiResponse<BuybackStatusResponse>

    @RequiresSessionAuth
    @GET("api/v1/history")
    suspend fun getHistory(
        @Header("user-id") userWalletId: String,
        @Query("limit") limit: Int,
        @Query("cursor") cursor: String? = null,
    ): ApiResponse<CollectiblesHistoryResponse>

    /** The country is taken from the request's IP, so the answer follows the network, not the wallet. */
    @GET("api/v1/geoblock")
    suspend fun getGeoblock(@Header("user-id") userWalletId: String): ApiResponse<GeoblockResponse>
}