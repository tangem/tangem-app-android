package com.tangem.grow.datasource.polymarket

import com.google.common.truth.Truth.assertThat
import com.tangem.core.remote.response.ApiResponse
import com.tangem.core.remote.response.ApiResponseError
import com.tangem.grow.datasource.polymarket.models.PolymarketAuthorizeSessionKeyRequest
import com.tangem.grow.datasource.polymarket.models.PolymarketOrderQuoteRequest
import com.tangem.grow.datasource.polymarket.models.PolymarketOwnedSharesRequest
import com.tangem.grow.datasource.polymarket.models.PolymarketRelayedBatchRequest
import com.tangem.grow.datasource.polymarket.models.PolymarketRevokeSessionKeyRequest
import com.tangem.grow.datasource.polymarket.models.PolymarketSetSessionKeyEnabledRequest
import com.tangem.grow.datasource.polymarket.models.PolymarketWalletApprovalsRequest
import com.tangem.grow.datasource.polymarket.models.PolymarketWalletDeployRequest
import com.tangem.test.core.ProvideTestModels
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class ObservedPolymarketApiTest {

    private val delegate: PolymarketApi = mockk()
    private val polymarketAuthorizeSessionKeyRequest: PolymarketAuthorizeSessionKeyRequest = mockk()
    private val polymarketOrderQuoteRequest: PolymarketOrderQuoteRequest = mockk()
    private val polymarketOwnedSharesRequest: PolymarketOwnedSharesRequest = mockk()
    private val polymarketRelayedBatchRequest: PolymarketRelayedBatchRequest = mockk()
    private val polymarketRevokeSessionKeyRequest: PolymarketRevokeSessionKeyRequest = mockk()
    private val polymarketSetSessionKeyEnabledRequest: PolymarketSetSessionKeyEnabledRequest = mockk()
    private val polymarketWalletApprovalsRequest: PolymarketWalletApprovalsRequest = mockk()
    private val polymarketWalletDeployRequest: PolymarketWalletDeployRequest = mockk()
    private val observed = mutableListOf<Pair<ApiResponse<*>, Long>>()
    private var deviceNow = SENT_AT
    private val api = ObservedPolymarketApi(
        delegate = delegate,
        observer = { response, sentAtMillis -> observed += response to sentAtMillis },
        deviceClock = { deviceNow },
    )

    @BeforeEach
    fun setup() {
        clearMocks(delegate)
        observed.clear()
        deviceNow = SENT_AT
    }

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN a BFF answer WHEN any endpoint is called THEN it is returned and reported once with the send time`(
        call: Call,
    ) = runTest {
        // Arrange
        coEvery { call.invoke(delegate) } answers {
            deviceNow = ARRIVED_AT
            ANSWER
        }

        // Act
        val actual = call.invoke(api)

        // Assert
        assertThat(actual).isSameInstanceAs(ANSWER)
        assertThat(observed).containsExactly(ANSWER to SENT_AT)
    }

    private fun provideTestModels() = listOf(
        Call("getActivity") {
            getActivity(
                walletId = "walletId",
                depositWalletAddress = "depositWalletAddress",
                type = "type",
                redeemResult = "redeemResult",
                limit = 1,
                cursor = "cursor",
            )
        },
        Call("reconcileDeposits") {
            reconcileDeposits(
                walletId = "walletId",
                depositWalletAddress = "depositWalletAddress",
            )
        },
        Call("getPositions") {
            getPositions(
                walletId = "walletId",
                depositWalletAddress = "depositWalletAddress",
                limit = 1,
                cursor = "cursor",
            )
        },
        Call("getClosedPositions") {
            getClosedPositions(
                walletId = "walletId",
                depositWalletAddress = "depositWalletAddress",
                limit = 1,
                cursor = "cursor",
            )
        },
        Call("getPosition") {
            getPosition(
                walletId = "walletId",
                depositWalletAddress = "depositWalletAddress",
                conditionId = "conditionId",
                assetId = "assetId",
            )
        },
        Call("getOwnedShares") { getOwnedShares(walletId = "walletId", request = polymarketOwnedSharesRequest) },
        Call("getCategories") { getCategories(walletId = "walletId", locale = "locale") },
        Call("getEvents") {
            getEvents(
                walletId = "walletId",
                category = 1,
                limit = 1,
                cursor = "cursor",
                filter = "filter",
            )
        },
        Call("searchEvents") { searchEvents(walletId = "walletId", query = "query", limit = 1, page = 1) },
        Call("getEvent") { getEvent(walletId = "walletId", eventId = "eventId") },
        Call("getSoccerEvent") { getSoccerEvent(walletId = "walletId", sport = "sport", eventId = "eventId") },
        Call("getWalletStatus") { getWalletStatus(walletId = "walletId", ownerAddress = "ownerAddress") },
        Call("getWalletStatusByWalletId") { getWalletStatusByWalletId(walletId = "walletId") },
        Call("getConfiguration") { getConfiguration(walletId = "walletId") },
        Call("deployWallet") { deployWallet(walletId = "walletId", request = polymarketWalletDeployRequest) },
        Call("submitApprovals") {
            submitApprovals(
                walletId = "walletId",
                request = polymarketWalletApprovalsRequest,
            )
        },
        Call("authorizeSessionKey") {
            authorizeSessionKey(
                walletId = "walletId",
                request = polymarketAuthorizeSessionKeyRequest,
            )
        },
        Call("revokeSessionKey") {
            revokeSessionKey(
                walletId = "walletId",
                request = polymarketRevokeSessionKeyRequest,
            )
        },
        Call("setSessionKeyEnabled") {
            setSessionKeyEnabled(
                walletId = "walletId",
                sessionKeyAddress = "sessionKeyAddress",
                request = polymarketSetSessionKeyEnabledRequest,
            )
        },
        Call("getOrderQuote") { getOrderQuote(walletId = "walletId", request = polymarketOrderQuoteRequest) },
        Call("submitWithdraw") {
            submitWithdraw(
                walletId = "walletId",
                request = polymarketRelayedBatchRequest,
            )
        },
        Call("getWithdrawState") { getWithdrawState(walletId = "walletId", transactionId = "transactionId") },
        Call("getRedeemCall") { getRedeemCall(walletId = "walletId", conditionId = "conditionId", isNegRisk = true) },
        Call("submitRedeem") { submitRedeem(walletId = "walletId", request = polymarketRelayedBatchRequest) },
        Call("getRedeemState") { getRedeemState(walletId = "walletId", transactionId = "transactionId") },
    )

    class Call(private val name: String, val invoke: suspend PolymarketApi.() -> ApiResponse<*>) {
        override fun toString(): String = name
    }

    private companion object {
        val ANSWER = ApiResponse.Error(
            cause = ApiResponseError.NetworkException(),
            headers = mapOf("date" to listOf("Thu, 17 Sep 2026 12:34:51 GMT")),
        )
        const val SENT_AT = 1_789_648_490_000L
        const val ARRIVED_AT = 1_789_648_493_000L
    }
}