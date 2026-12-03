package com.tangem.spend.datasource.tangempay

import com.tangem.core.remote.response.ApiResponse
import com.tangem.spend.datasource.tangempay.models.request.*
import com.tangem.spend.datasource.tangempay.models.response.*
import retrofit2.http.*

private const val TX_HISTORY_PAGING_DEFAULT_LIMIT = 20

@Suppress("TooManyFunctions")
interface TangemPayApi {

    @GET("v1/transactions")
    suspend fun getTangemPayTxHistory(
        @Header("Authorization") authHeader: String,
        @Query("cursor") cursor: String?,
        @Query("limit") limit: Int = TX_HISTORY_PAGING_DEFAULT_LIMIT,
    ): ApiResponse<TangemPayTxHistoryResponse>

    @GET("v1/transactions/{transaction_id}")
    suspend fun getTransaction(
        @Header("Authorization") authHeader: String,
        @Path("transaction_id") transactionId: String,
    ): ApiResponse<TangemPayTransactionResponse>

    @GET("v1/customer/kyc")
    suspend fun getKycAccess(@Header("Authorization") authHeader: String): ApiResponse<KycAccessInfoResponse>

    @GET("v1/customer/me")
    suspend fun getCustomerMe(@Header("Authorization") authHeader: String): ApiResponse<CustomerMeResponse>

    @GET("v1/customer/summary")
    suspend fun getCustomerSummary(@Header("Authorization") authHeader: String): ApiResponse<CustomerSummaryResponse>

    @GET("v1/customer/tariff-plan/transitions")
    suspend fun getTariffPlanTransitions(
        @Header("Authorization") authHeader: String,
    ): ApiResponse<TariffPlanTransitionsResponse>

    @POST("v1/customer/tariff-plan/pending-transition")
    suspend fun setPendingTariffPlanTransition(
        @Header("Authorization") authHeader: String,
        @Body body: SetPendingTariffPlanTransitionRequest,
    ): ApiResponse<Unit>

    @POST("v1/customer/tariff-plan/pending-transition/cancel")
    suspend fun cancelPendingTariffPlanTransition(@Header("Authorization") authHeader: String): ApiResponse<Unit>

    /** Fiat bank requisites for the Virtual Account on-ramp (VA MVP0, TWI-1638). */
    @GET("v1/account/bank-credentials/{product_instance_id}")
    suspend fun getBankCredentials(
        @Header("Authorization") authHeader: String,
        @Path("product_instance_id") productInstanceId: String,
    ): ApiResponse<BankCredentialsResponse>

    @GET("v1/account/bank-credentials/{product_instance_id}")
    suspend fun getAllBankCredentials(
        @Header("Authorization") authHeader: String,
        @Path("product_instance_id") productInstanceId: String,
        @Query("rails") rails: String,
    ): ApiResponse<BankCredentialsListResponse>

    /** Recipients saved for bank off-ramp withdrawals. */
    @GET("v1/account/bank-accounts")
    suspend fun getBankAccounts(
        @Header("Authorization") authHeader: String,
        @Query("rail") rail: String?,
    ): ApiResponse<BankAccountsResponse>

    /** Source tokens and bank rails a withdrawal can use, with each rail's fee and ETA. */
    @GET("v1/account/bank-offramp/options")
    suspend fun getBankOfframpOptions(
        @Header("Authorization") authHeader: String,
        @Query("account_type") accountType: String,
    ): ApiResponse<BankOfframpOptionsResponse>

    @POST("v1/account/bank-offramp/route")
    suspend fun createBankOfframpRoute(
        @Header("Authorization") authHeader: String,
        @Header("X-Idempotency-Key") idempotencyKey: String,
        @Body body: BankOfframpRouteRequest,
    ): ApiResponse<BankOfframpRouteResponse>

    @POST("v1/account/bank-offramp/quote")
    suspend fun createBankOfframpQuote(
        @Header("Authorization") authHeader: String,
        @Header("X-Idempotency-Key") idempotencyKey: String,
        @Body body: BankOfframpQuoteRequest,
    ): ApiResponse<BankOfframpQuoteResponse>

    @POST("v1/account/bank-offramp/transfer")
    suspend fun createBankOfframpTransfer(
        @Header("Authorization") authHeader: String,
        @Body body: BankOfframpTransferRequest,
    ): ApiResponse<BankOfframpTransferResponse>

    @GET("v1/customer/wallets/{customer_wallet_id}")
    suspend fun checkCustomerWalletId(
        @Path("customer_wallet_id") customerWalletId: String,
    ): ApiResponse<CheckCustomerWalletResponse>

    @PATCH("v1/customer/pay-enabled")
    suspend fun setTangemPayEnabledStatus(
        @Header("Authorization") authHeader: String,
        @Body body: SetTangemPayEnabledRequest,
    ): ApiResponse<Unit>

    @POST("v1/deeplink/validate")
    suspend fun validateDeeplink(@Body body: DeeplinkValidityRequest): ApiResponse<DeeplinkValidityResponse>

    @GET("v1/images")
    suspend fun getImages(@Query("deeplink_value") deeplinkValue: String): ApiResponse<ImagesResponse>

    @GET("v1/eligibility/channels")
    suspend fun getEligibilityChannels(): ApiResponse<TangemPayEligibilityChannels>

    /** Eligibility channels fetched with the user (customer-wallet) token (VA MVP0, TWI-1638). */
    @GET("v1/eligibility/channels")
    suspend fun getUserEligibilityChannels(
        @Header("Authorization") authHeader: String,
    ): ApiResponse<TangemPayEligibilityChannels>

    @GET("v1/geo/countries")
    suspend fun getGeoCountries(): ApiResponse<GeoCountriesResponse>

    @GET("v1/geo/countries/{country_code}/regions")
    suspend fun getGeoRegions(@Path("country_code") countryCode: String): ApiResponse<GeoRegionsResponse>

    @GET("v1/eligibility/check")
    suspend fun checkEligibilityForCountry(
        @Query("product") product: String,
        @Query("country_code") country: String,
        @Query("region_code") region: String?,
    ): ApiResponse<EligibilityCheckResponse>

    @POST("v1/waitlist")
    suspend fun joinWaitlist(
        @Header("Authorization") authHeader: String?,
        @Header("X-Idempotency-Key") idempotencyKey: String,
        @Body body: WaitlistRequest,
    ): ApiResponse<WaitlistResponse>

    @GET("v1/order/{order_id}")
    suspend fun getOrder(
        @Header("Authorization") authHeader: String,
        @Path("order_id") orderId: String,
    ): ApiResponse<OrderResponse>

    /**
     * Find user orders, filtered by types and/or statuses. Source of truth for resolving active orders.
     *
     * Multiple values for the same query key are sent as repeated `order_types=A&order_types=B` params.
     */
    @GET("v1/order")
    suspend fun findOrders(
        @Header("Authorization") authHeader: String,
        @Query("order_types") orderTypes: List<String>?,
        @Query("order_statuses") orderStatuses: List<String>?,
    ): ApiResponse<FindOrdersResponse>

    @POST("v1/order")
    suspend fun createOrder(
        @Header("Authorization") authHeader: String,
        @Header("X-Idempotency-Key") idempotencyKey: String,
        @Body body: OrderRequest,
    ): ApiResponse<OrderResponse>

    @POST("v1/order")
    suspend fun createBankOfframpOrder(
        @Header("Authorization") authHeader: String,
        @Header("X-Idempotency-Key") idempotencyKey: String,
        @Body body: BankOfframpPlaceOrderRequest,
    ): ApiResponse<OrderResponse>

    /** Hands the backend the card's signature over the hash the order is waiting for. */
    @POST("v1/order/{order_id}/bank-offramp/signature")
    suspend fun submitBankOfframpSignature(
        @Header("Authorization") authHeader: String,
        @Header("X-Idempotency-Key") idempotencyKey: String,
        @Path("order_id") orderId: String,
        @Body body: BankOfframpSignatureRequest,
    ): ApiResponse<Unit>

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

    /** Customer offers — used to gate the issue-additional-card flow. */
    @GET("v1/customer/offers")
    suspend fun getCustomerOffers(
        @Header("Authorization") authHeader: String,
        @Query("deeplink_value") deeplinkValue: String?,
    ): ApiResponse<CustomerOffersResponse>

    @GET("v1/product-instances/{product_instance_id}/offers")
    suspend fun getProductInstanceOffers(
        @Header("Authorization") authHeader: String,
        @Path("product_instance_id") productInstanceId: String,
    ): ApiResponse<CustomerOffersResponse>

    @GET("v1/customer/balance")
    suspend fun getCardBalance(@Header("Authorization") authHeader: String): ApiResponse<CardBalanceResponse>

    /** Card-scoped reveal. `{card_id}` = selected card id. */
    @POST("v1/customer/card/{card_id}/details")
    suspend fun revealCardDetails(
        @Header("Authorization") authHeader: String,
        @Path("card_id") cardId: String,
        @Body body: CardDetailsRequest,
    ): ApiResponse<CardDetailsResponse>

    @GET("v1/customer/card/{card_id}/pin")
    suspend fun getPin(
        @Header("Authorization") authHeader: String,
        @Path("card_id") cardId: String,
        @Header("X-Session-Id") sessionId: String,
    ): ApiResponse<GetPinResponse>

    @PUT("v1/customer/card/{card_id}/pin")
    suspend fun setPin(
        @Header("Authorization") authHeader: String,
        @Path("card_id") cardId: String,
        @Body body: SetPinRequest,
    ): ApiResponse<SetPinResponse>

    @POST("v1/customer/card/freeze")
    suspend fun freezeCard(
        @Header("Authorization") authHeader: String,
        @Body body: FreezeUnfreezeCardRequest,
    ): ApiResponse<FreezeUnfreezeCardResponse>

    @POST("v1/customer/card/unfreeze")
    suspend fun unfreezeCard(
        @Header("Authorization") authHeader: String,
        @Body body: FreezeUnfreezeCardRequest,
    ): ApiResponse<FreezeUnfreezeCardResponse>

    @GET("v1/fees/{type}")
    suspend fun getFee(
        @Header("Authorization") authHeader: String,
        @Path("type") type: String,
    ): ApiResponse<FeeResponse>

    @GET("v1/fees")
    suspend fun getFees(
        @Header("Authorization") authHeader: String,
        @Query("account_type") accountType: String,
        @Query("groups") groups: List<String>,
    ): ApiResponse<FeesResponse>

    @GET("v1/payment-methods")
    suspend fun getPaymentMethods(): ApiResponse<PaymentMethodsResponse>

    @POST("v1/customer/card/reissue")
    suspend fun reissueCard(
        @Header("Authorization") authHeader: String,
        @Body body: ReissueCardRequest,
    ): ApiResponse<ReissueCardResponse>

    @POST("v1/customer/card/close")
    suspend fun closeCard(
        @Header("Authorization") authHeader: String,
        @Body body: CloseCardRequest,
    ): ApiResponse<CloseCardResponse>

    @POST("v1/customer/card/withdraw/data")
    suspend fun getWithdrawData(
        @Header("Authorization") authHeader: String,
        @Body body: WithdrawDataRequest,
    ): ApiResponse<WithdrawDataResponse>

    @POST("v1/customer/card/withdraw")
    suspend fun withdraw(
        @Header("Authorization") authHeader: String,
        @Body body: WithdrawRequest,
    ): ApiResponse<WithdrawResponse>

    @PATCH("v1/customer/card/{card_id}")
    suspend fun updateCard(
        @Header("Authorization") authHeader: String,
        @Body body: UpdateCardRequest,
        @Path("card_id") cardId: String,
    ): ApiResponse<UpdateCardDisplayNameResponse>

    @GET("v1/customer/cashback/summary")
    suspend fun getCashbackSummary(@Header("Authorization") authHeader: String): ApiResponse<CashbackSummaryResponse>

    @GET("v1/customer/cashback/promotions")
    suspend fun getCashbackPromotions(
        @Header("Authorization") authHeader: String,
    ): ApiResponse<CashbackPromotionsResponse>

    @GET("v1/customer/cashback/accruals/docs")
    suspend fun getCashbackAccrualDocs(
        @Header("Authorization") authHeader: String,
    ): ApiResponse<CashbackAccrualDocsResponse>

    @GET("v1/customer/cashback/history")
    suspend fun getCashbackHistory(
        @Header("Authorization") authHeader: String,
        @Query("months_number") monthsNumber: Int,
    ): ApiResponse<CashbackHistoryResponse>

    @GET("v1/customer/cashback/{transaction_id}/details")
    suspend fun getCashbackDetails(
        @Header("Authorization") authHeader: String,
        @Path("transaction_id") transactionId: String,
    ): ApiResponse<CashbackTransactionDetailsResponse>
}