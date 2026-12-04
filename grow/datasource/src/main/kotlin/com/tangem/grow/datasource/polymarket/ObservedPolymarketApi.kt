package com.tangem.grow.datasource.polymarket

import com.tangem.core.remote.response.ApiResponse
import com.tangem.grow.datasource.polymarket.models.PolymarketActivityPageResponse
import com.tangem.grow.datasource.polymarket.models.PolymarketAuthorizeSessionKeyRequest
import com.tangem.grow.datasource.polymarket.models.PolymarketCategoriesResponse
import com.tangem.grow.datasource.polymarket.models.PolymarketClosedPositionsResponse
import com.tangem.grow.datasource.polymarket.models.PolymarketConfigurationResponse
import com.tangem.grow.datasource.polymarket.models.PolymarketDepositReconcileResponse
import com.tangem.grow.datasource.polymarket.models.PolymarketEventResponse
import com.tangem.grow.datasource.polymarket.models.PolymarketEventsResponse
import com.tangem.grow.datasource.polymarket.models.PolymarketOrderQuoteRequest
import com.tangem.grow.datasource.polymarket.models.PolymarketOrderQuoteResponse
import com.tangem.grow.datasource.polymarket.models.PolymarketOwnedSharesRequest
import com.tangem.grow.datasource.polymarket.models.PolymarketOwnedSharesResponse
import com.tangem.grow.datasource.polymarket.models.PolymarketPositionResponse
import com.tangem.grow.datasource.polymarket.models.PolymarketPositionsResponse
import com.tangem.grow.datasource.polymarket.models.PolymarketRedeemCallResponse
import com.tangem.grow.datasource.polymarket.models.PolymarketRelayedBatchRequest
import com.tangem.grow.datasource.polymarket.models.PolymarketRelayedBatchResponse
import com.tangem.grow.datasource.polymarket.models.PolymarketRevokeSessionKeyRequest
import com.tangem.grow.datasource.polymarket.models.PolymarketSearchResponse
import com.tangem.grow.datasource.polymarket.models.PolymarketSessionKeyDto
import com.tangem.grow.datasource.polymarket.models.PolymarketSetSessionKeyEnabledRequest
import com.tangem.grow.datasource.polymarket.models.PolymarketSoccerEventResponse
import com.tangem.grow.datasource.polymarket.models.PolymarketWalletApprovalsRequest
import com.tangem.grow.datasource.polymarket.models.PolymarketWalletDeployRequest
import com.tangem.grow.datasource.polymarket.models.PolymarketWalletOperationResponse
import com.tangem.grow.datasource.polymarket.models.PolymarketWalletStatusResponse

@Suppress("TooManyFunctions")
internal class ObservedPolymarketApi(
    private val delegate: PolymarketApi,
    private val observer: PolymarketApiResponseObserver,
) : PolymarketApi {

    override suspend fun getActivity(
        walletId: String,
        depositWalletAddress: String,
        type: String?,
        redeemResult: String?,
        limit: Int?,
        cursor: String?,
    ): ApiResponse<PolymarketActivityPageResponse> = delegate.getActivity(
        walletId = walletId,
        depositWalletAddress = depositWalletAddress,
        type = type,
        redeemResult = redeemResult,
        limit = limit,
        cursor = cursor,
    ).also(observer::onResponse)

    override suspend fun reconcileDeposits(
        walletId: String,
        depositWalletAddress: String,
    ): ApiResponse<PolymarketDepositReconcileResponse> = delegate.reconcileDeposits(
        walletId = walletId,
        depositWalletAddress = depositWalletAddress,
    ).also(observer::onResponse)

    override suspend fun getPositions(
        walletId: String,
        depositWalletAddress: String,
        limit: Int?,
        cursor: String?,
    ): ApiResponse<PolymarketPositionsResponse> = delegate.getPositions(
        walletId = walletId,
        depositWalletAddress = depositWalletAddress,
        limit = limit,
        cursor = cursor,
    ).also(observer::onResponse)

    override suspend fun getClosedPositions(
        walletId: String,
        depositWalletAddress: String,
        limit: Int?,
        cursor: String?,
    ): ApiResponse<PolymarketClosedPositionsResponse> = delegate.getClosedPositions(
        walletId = walletId,
        depositWalletAddress = depositWalletAddress,
        limit = limit,
        cursor = cursor,
    ).also(observer::onResponse)

    override suspend fun getPosition(
        walletId: String,
        depositWalletAddress: String,
        conditionId: String,
        assetId: String,
    ): ApiResponse<PolymarketPositionResponse> = delegate.getPosition(
        walletId = walletId,
        depositWalletAddress = depositWalletAddress,
        conditionId = conditionId,
        assetId = assetId,
    ).also(observer::onResponse)

    override suspend fun getOwnedShares(
        walletId: String,
        request: PolymarketOwnedSharesRequest,
    ): ApiResponse<PolymarketOwnedSharesResponse> = delegate.getOwnedShares(
        walletId = walletId,
        request = request,
    ).also(observer::onResponse)

    override suspend fun getCategories(walletId: String, locale: String?): ApiResponse<PolymarketCategoriesResponse> =
        delegate.getCategories(walletId = walletId, locale = locale).also(observer::onResponse)

    override suspend fun getEvents(
        walletId: String,
        category: Int?,
        limit: Int,
        cursor: String?,
        filter: String?,
    ): ApiResponse<PolymarketEventsResponse> = delegate.getEvents(
        walletId = walletId,
        category = category,
        limit = limit,
        cursor = cursor,
        filter = filter,
    ).also(observer::onResponse)

    override suspend fun searchEvents(
        walletId: String,
        query: String,
        limit: Int,
        page: Int,
    ): ApiResponse<PolymarketSearchResponse> = delegate.searchEvents(
        walletId = walletId,
        query = query,
        limit = limit,
        page = page,
    ).also(observer::onResponse)

    override suspend fun getEvent(walletId: String, eventId: String): ApiResponse<PolymarketEventResponse> =
        delegate.getEvent(walletId = walletId, eventId = eventId).also(observer::onResponse)

    override suspend fun getSoccerEvent(
        walletId: String,
        sport: String,
        eventId: String,
    ): ApiResponse<PolymarketSoccerEventResponse> = delegate.getSoccerEvent(
        walletId = walletId,
        sport = sport,
        eventId = eventId,
    ).also(observer::onResponse)

    override suspend fun getWalletStatus(
        walletId: String,
        ownerAddress: String,
    ): ApiResponse<PolymarketWalletStatusResponse> = delegate.getWalletStatus(
        walletId = walletId,
        ownerAddress = ownerAddress,
    ).also(observer::onResponse)

    override suspend fun getWalletStatusByWalletId(walletId: String): ApiResponse<PolymarketWalletStatusResponse> =
        delegate.getWalletStatusByWalletId(walletId = walletId).also(observer::onResponse)

    override suspend fun getConfiguration(walletId: String): ApiResponse<PolymarketConfigurationResponse> =
        delegate.getConfiguration(walletId = walletId).also(observer::onResponse)

    override suspend fun deployWallet(
        walletId: String,
        request: PolymarketWalletDeployRequest,
    ): ApiResponse<PolymarketWalletOperationResponse> = delegate.deployWallet(
        walletId = walletId,
        request = request,
    ).also(observer::onResponse)

    override suspend fun submitApprovals(
        walletId: String,
        request: PolymarketWalletApprovalsRequest,
    ): ApiResponse<PolymarketWalletOperationResponse> = delegate.submitApprovals(
        walletId = walletId,
        request = request,
    ).also(observer::onResponse)

    override suspend fun authorizeSessionKey(
        walletId: String,
        request: PolymarketAuthorizeSessionKeyRequest,
    ): ApiResponse<PolymarketSessionKeyDto> = delegate.authorizeSessionKey(
        walletId = walletId,
        request = request,
    ).also(observer::onResponse)

    override suspend fun revokeSessionKey(
        walletId: String,
        request: PolymarketRevokeSessionKeyRequest,
    ): ApiResponse<PolymarketSessionKeyDto> = delegate.revokeSessionKey(
        walletId = walletId,
        request = request,
    ).also(observer::onResponse)

    override suspend fun setSessionKeyEnabled(
        walletId: String,
        sessionKeyAddress: String,
        request: PolymarketSetSessionKeyEnabledRequest,
    ): ApiResponse<PolymarketSessionKeyDto> = delegate.setSessionKeyEnabled(
        walletId = walletId,
        sessionKeyAddress = sessionKeyAddress,
        request = request,
    ).also(observer::onResponse)

    override suspend fun getOrderQuote(
        walletId: String,
        request: PolymarketOrderQuoteRequest,
    ): ApiResponse<PolymarketOrderQuoteResponse> = delegate.getOrderQuote(
        walletId = walletId,
        request = request,
    ).also(observer::onResponse)

    override suspend fun submitWithdraw(
        walletId: String,
        request: PolymarketRelayedBatchRequest,
    ): ApiResponse<PolymarketRelayedBatchResponse> = delegate.submitWithdraw(
        walletId = walletId,
        request = request,
    ).also(observer::onResponse)

    override suspend fun getWithdrawState(
        walletId: String,
        transactionId: String,
    ): ApiResponse<PolymarketRelayedBatchResponse> = delegate.getWithdrawState(
        walletId = walletId,
        transactionId = transactionId,
    ).also(observer::onResponse)

    override suspend fun getRedeemCall(
        walletId: String,
        conditionId: String,
        isNegRisk: Boolean,
    ): ApiResponse<PolymarketRedeemCallResponse> = delegate.getRedeemCall(
        walletId = walletId,
        conditionId = conditionId,
        isNegRisk = isNegRisk,
    ).also(observer::onResponse)

    override suspend fun submitRedeem(
        walletId: String,
        request: PolymarketRelayedBatchRequest,
    ): ApiResponse<PolymarketRelayedBatchResponse> = delegate.submitRedeem(
        walletId = walletId,
        request = request,
    ).also(observer::onResponse)

    override suspend fun getRedeemState(
        walletId: String,
        transactionId: String,
    ): ApiResponse<PolymarketRelayedBatchResponse> = delegate.getRedeemState(
        walletId = walletId,
        transactionId = transactionId,
    ).also(observer::onResponse)
}