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
import com.tangem.grow.datasource.polymarket.models.PolymarketPositionsCountResponse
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
import com.tangem.utils.time.CurrentTimeProvider

@Suppress("TooManyFunctions")
internal class ObservedPolymarketApi(
    private val delegate: PolymarketApi,
    private val observer: PolymarketApiResponseObserver,
    private val deviceClock: CurrentTimeProvider,
) : PolymarketApi {

    override suspend fun getActivity(
        walletId: String,
        depositWalletAddress: String,
        type: String?,
        redeemResult: String?,
        limit: Int?,
        cursor: String?,
    ): ApiResponse<PolymarketActivityPageResponse> = observe {
        delegate.getActivity(
            walletId = walletId,
            depositWalletAddress = depositWalletAddress,
            type = type,
            redeemResult = redeemResult,
            limit = limit,
            cursor = cursor,
        )
    }

    override suspend fun reconcileDeposits(
        walletId: String,
        depositWalletAddress: String,
    ): ApiResponse<PolymarketDepositReconcileResponse> = observe {
        delegate.reconcileDeposits(
            walletId = walletId,
            depositWalletAddress = depositWalletAddress,
        )
    }

    override suspend fun getPositions(
        walletId: String,
        depositWalletAddress: String,
        limit: Int?,
        cursor: String?,
    ): ApiResponse<PolymarketPositionsResponse> = observe {
        delegate.getPositions(
            walletId = walletId,
            depositWalletAddress = depositWalletAddress,
            limit = limit,
            cursor = cursor,
        )
    }

    override suspend fun getClosedPositions(
        walletId: String,
        depositWalletAddress: String,
        limit: Int?,
        cursor: String?,
    ): ApiResponse<PolymarketClosedPositionsResponse> = observe {
        delegate.getClosedPositions(
            walletId = walletId,
            depositWalletAddress = depositWalletAddress,
            limit = limit,
            cursor = cursor,
        )
    }

    override suspend fun getPosition(
        walletId: String,
        depositWalletAddress: String,
        conditionId: String,
        assetId: String,
    ): ApiResponse<PolymarketPositionResponse> = observe {
        delegate.getPosition(
            walletId = walletId,
            depositWalletAddress = depositWalletAddress,
            conditionId = conditionId,
            assetId = assetId,
        )
    }

    override suspend fun getPositionsCount(
        walletId: String,
        depositWalletAddress: String,
    ): ApiResponse<PolymarketPositionsCountResponse> = observe {
        delegate.getPositionsCount(
            walletId = walletId,
            depositWalletAddress = depositWalletAddress,
        )
    }

    override suspend fun getOwnedShares(
        walletId: String,
        request: PolymarketOwnedSharesRequest,
    ): ApiResponse<PolymarketOwnedSharesResponse> = observe {
        delegate.getOwnedShares(
            walletId = walletId,
            request = request,
        )
    }

    override suspend fun getCategories(walletId: String, locale: String?): ApiResponse<PolymarketCategoriesResponse> =
        observe { delegate.getCategories(walletId = walletId, locale = locale) }

    override suspend fun getEvents(
        walletId: String,
        category: Int?,
        limit: Int,
        cursor: String?,
        filter: String?,
    ): ApiResponse<PolymarketEventsResponse> = observe {
        delegate.getEvents(
            walletId = walletId,
            category = category,
            limit = limit,
            cursor = cursor,
            filter = filter,
        )
    }

    override suspend fun searchEvents(
        walletId: String,
        query: String,
        limit: Int,
        page: Int,
    ): ApiResponse<PolymarketSearchResponse> = observe {
        delegate.searchEvents(
            walletId = walletId,
            query = query,
            limit = limit,
            page = page,
        )
    }

    override suspend fun getEvent(walletId: String, eventId: String): ApiResponse<PolymarketEventResponse> =
        observe { delegate.getEvent(walletId = walletId, eventId = eventId) }

    override suspend fun getSoccerEvent(
        walletId: String,
        sport: String,
        eventId: String,
    ): ApiResponse<PolymarketSoccerEventResponse> = observe {
        delegate.getSoccerEvent(
            walletId = walletId,
            sport = sport,
            eventId = eventId,
        )
    }

    override suspend fun getWalletStatus(
        walletId: String,
        ownerAddress: String,
    ): ApiResponse<PolymarketWalletStatusResponse> = observe {
        delegate.getWalletStatus(
            walletId = walletId,
            ownerAddress = ownerAddress,
        )
    }

    override suspend fun getWalletStatusByWalletId(walletId: String): ApiResponse<PolymarketWalletStatusResponse> =
        observe { delegate.getWalletStatusByWalletId(walletId = walletId) }

    override suspend fun getConfiguration(walletId: String): ApiResponse<PolymarketConfigurationResponse> =
        observe { delegate.getConfiguration(walletId = walletId) }

    override suspend fun deployWallet(
        walletId: String,
        request: PolymarketWalletDeployRequest,
    ): ApiResponse<PolymarketWalletOperationResponse> = observe {
        delegate.deployWallet(
            walletId = walletId,
            request = request,
        )
    }

    override suspend fun submitApprovals(
        walletId: String,
        request: PolymarketWalletApprovalsRequest,
    ): ApiResponse<PolymarketWalletOperationResponse> = observe {
        delegate.submitApprovals(
            walletId = walletId,
            request = request,
        )
    }

    override suspend fun authorizeSessionKey(
        walletId: String,
        request: PolymarketAuthorizeSessionKeyRequest,
    ): ApiResponse<PolymarketSessionKeyDto> = observe {
        delegate.authorizeSessionKey(
            walletId = walletId,
            request = request,
        )
    }

    override suspend fun revokeSessionKey(
        walletId: String,
        request: PolymarketRevokeSessionKeyRequest,
    ): ApiResponse<PolymarketSessionKeyDto> = observe {
        delegate.revokeSessionKey(
            walletId = walletId,
            request = request,
        )
    }

    override suspend fun setSessionKeyEnabled(
        walletId: String,
        sessionKeyAddress: String,
        request: PolymarketSetSessionKeyEnabledRequest,
    ): ApiResponse<PolymarketSessionKeyDto> = observe {
        delegate.setSessionKeyEnabled(
            walletId = walletId,
            sessionKeyAddress = sessionKeyAddress,
            request = request,
        )
    }

    override suspend fun getOrderQuote(
        walletId: String,
        request: PolymarketOrderQuoteRequest,
    ): ApiResponse<PolymarketOrderQuoteResponse> = observe {
        delegate.getOrderQuote(
            walletId = walletId,
            request = request,
        )
    }

    override suspend fun submitWithdraw(
        walletId: String,
        request: PolymarketRelayedBatchRequest,
    ): ApiResponse<PolymarketRelayedBatchResponse> = observe {
        delegate.submitWithdraw(
            walletId = walletId,
            request = request,
        )
    }

    override suspend fun getWithdrawState(
        walletId: String,
        transactionId: String,
    ): ApiResponse<PolymarketRelayedBatchResponse> = observe {
        delegate.getWithdrawState(
            walletId = walletId,
            transactionId = transactionId,
        )
    }

    override suspend fun getRedeemCall(
        walletId: String,
        conditionId: String,
        isNegRisk: Boolean,
    ): ApiResponse<PolymarketRedeemCallResponse> = observe {
        delegate.getRedeemCall(
            walletId = walletId,
            conditionId = conditionId,
            isNegRisk = isNegRisk,
        )
    }

    override suspend fun submitRedeem(
        walletId: String,
        request: PolymarketRelayedBatchRequest,
    ): ApiResponse<PolymarketRelayedBatchResponse> = observe {
        delegate.submitRedeem(
            walletId = walletId,
            request = request,
        )
    }

    override suspend fun getRedeemState(
        walletId: String,
        transactionId: String,
    ): ApiResponse<PolymarketRelayedBatchResponse> = observe {
        delegate.getRedeemState(
            walletId = walletId,
            transactionId = transactionId,
        )
    }

    private inline fun <T : Any> observe(call: () -> ApiResponse<T>): ApiResponse<T> {
        val sentAtMillis = deviceClock.nowMillis()
        return call().also { observer.onResponse(response = it, sentAtMillis = sentAtMillis) }
    }
}