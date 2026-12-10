package com.tangem.spend.datasource.tangempay

import com.tangem.core.remote.response.ApiResponse
import com.tangem.spend.datasource.tangempay.models.request.AccountIssueTermsRequest
import com.tangem.spend.datasource.tangempay.models.request.AccountIssueWalletSignatureRequest
import com.tangem.spend.datasource.tangempay.models.request.OrderRequest
import com.tangem.spend.datasource.tangempay.models.response.AccountIssueWalletMessageResponse
import com.tangem.spend.datasource.tangempay.models.response.TangemPayOrderResponse
import com.tangem.spend.datasource.tangempay.models.response.TangemPayOrdersResponse
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.POST
import retrofit2.http.Path
import retrofit2.http.Query

interface TangemPayOrderApi {

    @GET("v1/order/{order_id}")
    suspend fun getOrder(
        @Header("Authorization") authHeader: String,
        @Path("order_id") orderId: String,
    ): ApiResponse<TangemPayOrderResponse>

    @GET("v1/order")
    suspend fun findOrders(
        @Header("Authorization") authHeader: String,
        @Query("order_types") orderTypes: List<String>,
        @Query("order_statuses") orderStatuses: List<String>,
    ): ApiResponse<TangemPayOrdersResponse>

    @POST("v1/order")
    suspend fun createOrder(
        @Header("Authorization") authHeader: String,
        @Header("X-Idempotency-Key") idempotencyKey: String,
        @Body body: OrderRequest,
    ): ApiResponse<TangemPayOrderResponse>

    @POST("v1/order/{order_id}/bank-offramp/transfer-sent")
    suspend fun reportBankOfframpTransferSent(
        @Header("Authorization") authHeader: String,
        @Header("X-Idempotency-Key") idempotencyKey: String,
        @Path("order_id") orderId: String,
    ): ApiResponse<Unit>

    @POST("v1/order/{order_id}/account-issue/terms")
    suspend fun acceptAccountIssueTerms(
        @Header("Authorization") authHeader: String,
        @Header("X-Idempotency-Key") idempotencyKey: String,
        @Path("order_id") orderId: String,
        @Body body: AccountIssueTermsRequest,
    ): ApiResponse<Unit>

    @POST("v1/order/{order_id}/account-issue/verification-action-completed")
    suspend fun completeAccountIssueVerificationAction(
        @Header("Authorization") authHeader: String,
        @Header("X-Idempotency-Key") idempotencyKey: String,
        @Path("order_id") orderId: String,
    ): ApiResponse<Unit>

    @GET("v1/order/{order_id}/account-issue/wallet-message")
    suspend fun getAccountIssueWalletMessage(
        @Header("Authorization") authHeader: String,
        @Path("order_id") orderId: String,
    ): ApiResponse<AccountIssueWalletMessageResponse>

    @POST("v1/order/{order_id}/account-issue/wallet-signature")
    suspend fun submitAccountIssueWalletSignature(
        @Header("Authorization") authHeader: String,
        @Header("X-Idempotency-Key") idempotencyKey: String,
        @Path("order_id") orderId: String,
        @Body body: AccountIssueWalletSignatureRequest,
    ): ApiResponse<Unit>

    @POST("v1/order/{order_id}/cancel")
    suspend fun cancelOrder(
        @Header("Authorization") authHeader: String,
        @Path("order_id") orderId: String,
    ): ApiResponse<Unit>
}