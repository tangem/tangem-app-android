package com.tangem.data.common.currency

import com.google.common.truth.Truth.assertThat
import com.tangem.core.remote.response.ApiResponse
import com.tangem.core.remote.response.ApiResponseError
import com.tangem.core.remote.response.ETAG_HEADER
import com.tangem.data.common.account.SupportedAccountTypes
import com.tangem.data.common.cache.etag.ETagsStore
import com.tangem.data.common.cache.etag.WalletAccountsETags
import com.tangem.data.common.wallet.WalletServerBinder
import com.tangem.datasource.api.tangemTech.TangemTechApi
import com.tangem.datasource.api.tangemTech.models.UserTokensResponse
import com.tangem.datasource.api.tangemTech.models.WalletType
import com.tangem.datasource.api.tangemTech.models.account.GetWalletAccountsV2Response
import com.tangem.datasource.api.tangemTech.models.account.WalletAccountDTO
import com.tangem.domain.common.wallets.UserWalletsListRepository
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.test.core.ProvideTestModels
import com.tangem.utils.annotations.RemoveWithToggle
import com.tangem.utils.coroutines.TestingCoroutineDispatcherProvider
import com.tangem.utils.retryer.Retryer
import com.tangem.utils.retryer.RetryerPool
import io.mockk.*
import io.mockk.coVerify
import java.io.IOException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class UserTokensSaverTest {

    private val tangemTechApi: TangemTechApi = mockk()
    private val userWalletsListRepository: UserWalletsListRepository = mockk(relaxUnitFun = true)
    private val enricher: UserTokensResponseAddressesEnricher = mockk()
    private val walletServerBinder: WalletServerBinder = mockk()
    private val eTagsStore: ETagsStore = mockk(relaxUnitFun = true)
    private val walletTokensLocalStore: WalletTokensLocalStore = mockk(relaxUnitFun = true)
    private val supportedAccountTypes: SupportedAccountTypes = mockk { every { query } returns SUPPORTED_TYPES }
    private val pushTokensRetryerPool: RetryerPool = mockk(relaxed = true)

    @RemoveWithToggle("AND_19990_USER_TOKENS_V2_ENABLED")
    private val userTokensFeatureToggles: UserTokensFeatureToggles = mockk()

    private val userTokensSaver: UserTokensSaver = UserTokensSaver(
        tangemTechApi = tangemTechApi,
        userWalletsListRepository = userWalletsListRepository,
        dispatchers = TestingCoroutineDispatcherProvider(),
        addressesEnricher = enricher,
        walletServerBinder = walletServerBinder,
        pushTokensRetryerPool = pushTokensRetryerPool,
        walletAccountsETags = WalletAccountsETags(eTagsStore = eTagsStore),
        walletTokensLocalStore = walletTokensLocalStore,
        supportedAccountTypes = supportedAccountTypes,
        userTokensFeatureToggles = userTokensFeatureToggles,
    )

    @BeforeEach
    fun resetMocks() {
        clearMocks(
            tangemTechApi,
            userWalletsListRepository,
            enricher,
            walletServerBinder,
            eTagsStore,
            walletTokensLocalStore,
            pushTokensRetryerPool,
            userTokensFeatureToggles,
        )
        coEvery { eTagsStore.getSyncOrNull(any(), any()) } returns null
        every { userTokensFeatureToggles.isUserTokensV2Enabled } returns false
    }

    @Test
    fun `GIVEN user wallet id and response WHEN push AND api call fails THEN should log error and call onFailSend`() =
        runTest {
            // Arrange
            val userWalletId = UserWalletId("1234567890abcdef")
            stubUserWallet(userWalletId)

            val response = createResponse(tokens = emptyList(), sort = UserTokensResponse.SortType.BALANCE)
            val enrichedResponse = createResponse(tokens = emptyList(), sort = UserTokensResponse.SortType.MANUAL)
            val error = ApiResponseError.UnknownException(Exception("API Error"))
            var onFailSendCalled = false

            coEvery { enricher(userWalletId, response) } returns enrichedResponse
            coEvery { tangemTechApi.saveTokens(any(), any(), any()) } returns
                ApiResponse.Error(error) as ApiResponse<Unit>

            // Act
            userTokensSaver.push(
                userWalletId = userWalletId,
                response = response,
                onFailSend = { onFailSendCalled = true },
            )

            // Assert
            coVerifyOrder {
                userWalletsListRepository.userWallets
                enricher(userWalletId, response)
                tangemTechApi.saveTokens(userWalletId.stringValue, enrichedResponse, null)
            }
            assert(onFailSendCalled) { "onFailSend callback should be called when API call fails" }
        }

    @Test
    fun `GIVEN response with duplicated tokens WHEN push THEN duplicates are dropped before the api call`() = runTest {
        // Arrange
        val userWalletId = UserWalletId("1234567890abcdef")
        stubUserWallet(userWalletId)

        val token = createToken()
        val response = createResponse(tokens = listOf(token, token))
        val uniqueResponse = createResponse(tokens = listOf(token))

        coEvery { enricher(userWalletId, uniqueResponse) } returns uniqueResponse
        coEvery { tangemTechApi.saveTokens(any(), any(), any()) } returns ApiResponse.Success(Unit)

        // Act
        userTokensSaver.push(userWalletId = userWalletId, response = response)

        // Assert
        coVerify(exactly = 1) { tangemTechApi.saveTokens(userWalletId.stringValue, uniqueResponse, null) }
    }

    @Test
    fun `GIVEN tokens differing in account id only WHEN push THEN both of them are pushed`() = runTest {
        // Arrange
        val userWalletId = UserWalletId("1234567890abcdef")
        stubUserWallet(userWalletId)

        val token = createToken()
        val response = createResponse(tokens = listOf(token, token.copy(accountId = "other-account")))

        coEvery { enricher(userWalletId, response) } returns response
        coEvery { tangemTechApi.saveTokens(any(), any(), any()) } returns ApiResponse.Success(Unit)

        // Act
        userTokensSaver.push(userWalletId = userWalletId, response = response)

        // Assert
        coVerify(exactly = 1) { tangemTechApi.saveTokens(userWalletId.stringValue, response, null) }
    }

    @Test
    fun `GIVEN stored etag WHEN push THEN if-match sent and refreshed from the response`() =
        runTest {
            // Arrange
            val userWalletId = UserWalletId("1234567890abcdef")
            stubUserWallet(userWalletId)
            coEvery {
                eTagsStore.getSyncOrNull(userWalletId, ETagsStore.Key.WalletAccounts)
            } returns STALE_ETAG

            val response = createResponse(tokens = listOf(createToken()))
            coEvery { enricher(userWalletId, response) } returns response
            coEvery { tangemTechApi.saveTokens(any(), any(), any()) } returns ApiResponse.Success(
                data = Unit,
                headers = mapOf(ETAG_HEADER to listOf(FRESH_ETAG)),
            )

            // Act
            userTokensSaver.push(userWalletId = userWalletId, response = response)

            // Assert
            coVerify(exactly = 1) { tangemTechApi.saveTokens(userWalletId.stringValue, response, STALE_ETAG) }
            coVerify(exactly = 1) {
                eTagsStore.store(userWalletId, ETagsStore.Key.WalletAccounts, FRESH_ETAG)
            }
        }

    @Test
    fun `GIVEN successful write without etag header WHEN push THEN stored etag is dropped as stale`() = runTest {
        // Arrange
        val userWalletId = UserWalletId("1234567890abcdef")
        stubUserWallet(userWalletId)
        coEvery { eTagsStore.getSyncOrNull(userWalletId, ETagsStore.Key.WalletAccounts) } returns STALE_ETAG

        val response = createResponse(tokens = listOf(createToken()))
        coEvery { enricher(userWalletId, response) } returns response
        coEvery { tangemTechApi.saveTokens(any(), any(), any()) } returns ApiResponse.Success(Unit)

        // Act
        userTokensSaver.push(userWalletId = userWalletId, response = response)

        // Assert
        coVerify(exactly = 1) { eTagsStore.clear(userWalletId, ETagsStore.Key.WalletAccounts) }
        coVerify(exactly = 0) { eTagsStore.store(any(), any(), any()) }
    }

    @Test
    fun `GIVEN write rejected with 412 WHEN push THEN fresh state united with pushed list and retried`() = runTest {
        // Arrange
        val userWalletId = UserWalletId("1234567890abcdef")
        stubUserWallet(userWalletId)
        coEvery {
            eTagsStore.getSyncOrNull(userWalletId, ETagsStore.Key.WalletAccounts)
        } returnsMany listOf(STALE_ETAG, FRESH_ETAG)

        val pushedToken = createToken()
        val peerToken = createToken().copy(id = "polygon", networkId = "polygon")
        val response = createResponse(tokens = listOf(pushedToken))
        coEvery { enricher(userWalletId, response) } returns response
        coEvery { tangemTechApi.saveTokens(any(), any(), any()) } returnsMany listOf(
            preconditionFailed(),
            ApiResponse.Success(Unit),
        )
        coEvery { tangemTechApi.getFilteredAccounts(userWalletId) } returns ApiResponse.Success(
            data = createAccountsV2Response(tokens = listOf(pushedToken, peerToken)),
            headers = mapOf(ETAG_HEADER to listOf(FRESH_ETAG)),
        )

        // Act
        userTokensSaver.push(userWalletId = userWalletId, response = response)

        // Assert
        val merged = response.copy(tokens = listOf(pushedToken, peerToken))
        coVerifyOrder {
            tangemTechApi.saveTokens(userWalletId.stringValue, response, STALE_ETAG)
            tangemTechApi.getFilteredAccounts(userWalletId)
            eTagsStore.store(userWalletId, ETagsStore.Key.WalletAccounts, FRESH_ETAG)
            tangemTechApi.saveTokens(userWalletId.stringValue, merged, FRESH_ETAG)
        }
    }

    @Test
    fun `GIVEN wallet rebound after 404 WHEN retry hits 412 THEN merge recovery still applies`() = runTest {
        // Arrange
        val userWalletId = UserWalletId("1234567890abcdef")
        stubUserWallet(userWalletId)
        coEvery { eTagsStore.getSyncOrNull(userWalletId, ETagsStore.Key.WalletAccounts) } returns STALE_ETAG

        val token = createToken()
        val response = createResponse(tokens = listOf(token))
        coEvery { enricher(userWalletId, response) } returns response
        coEvery { walletServerBinder.bind(any<UserWallet>()) } returns ApiResponse.Success(Unit)
        coEvery { tangemTechApi.saveTokens(any(), any(), any()) } returnsMany listOf(
            ApiResponse.Error(
                ApiResponseError.HttpException(
                    code = ApiResponseError.HttpException.Code.NOT_FOUND,
                    message = null,
                    errorBody = null,
                ),
            ) as ApiResponse<Unit>,
            preconditionFailed(),
            ApiResponse.Success(Unit),
        )
        coEvery { tangemTechApi.getFilteredAccounts(userWalletId) } returns ApiResponse.Success(
            data = createAccountsV2Response(tokens = listOf(token)),
            headers = mapOf(ETAG_HEADER to listOf(FRESH_ETAG)),
        )

        // Act
        userTokensSaver.push(userWalletId = userWalletId, response = response)

        // Assert
        coVerify(exactly = 1) { tangemTechApi.getFilteredAccounts(userWalletId) }
        coVerify(exactly = 3) { tangemTechApi.saveTokens(any(), any(), any()) }
    }

    @Test
    fun `GIVEN backend tokens lacking account ids WHEN merging after 412 THEN they take the owning account id`() =
        runTest {
            // Arrange
            val userWalletId = UserWalletId("1234567890abcdef")
            stubUserWallet(userWalletId)
            coEvery {
                eTagsStore.getSyncOrNull(userWalletId, ETagsStore.Key.WalletAccounts)
            } returnsMany listOf(STALE_ETAG, FRESH_ETAG)

            val pushedToken = createToken()
            val response = createResponse(tokens = listOf(pushedToken))
            coEvery { enricher(userWalletId, response) } returns response
            coEvery { tangemTechApi.saveTokens(any(), any(), any()) } returnsMany listOf(
                preconditionFailed(),
                ApiResponse.Success(Unit),
            )
            // The same token, but as GET returns it: without the accountId the owning account implies
            coEvery {
                tangemTechApi.getFilteredAccounts(userWalletId)
            } returns ApiResponse.Success(
                data = createAccountsV2Response(tokens = listOf(pushedToken.copy(accountId = null))),
                headers = mapOf(ETAG_HEADER to listOf(FRESH_ETAG)),
            )

            // Act
            userTokensSaver.push(userWalletId = userWalletId, response = response)

            // Assert
            coVerify(exactly = 1) { tangemTechApi.saveTokens(userWalletId.stringValue, response, FRESH_ETAG) }
        }

    @Test
    fun `GIVEN refetched state without etag header WHEN merging after 412 THEN stored etag is kept`() = runTest {
        // Arrange
        val userWalletId = UserWalletId("1234567890abcdef")
        stubUserWallet(userWalletId)
        coEvery { eTagsStore.getSyncOrNull(userWalletId, ETagsStore.Key.WalletAccounts) } returns STALE_ETAG

        val response = createResponse(tokens = listOf(createToken()))
        coEvery { enricher(userWalletId, response) } returns response
        coEvery { tangemTechApi.saveTokens(any(), any(), any()) } returnsMany listOf(
            preconditionFailed(),
            preconditionFailed(),
        )
        coEvery { tangemTechApi.getFilteredAccounts(userWalletId) } returns ApiResponse.Success(
            data = createAccountsV2Response(tokens = emptyList()),
        )

        // Act
        userTokensSaver.push(userWalletId = userWalletId, response = response)

        // Assert
        coVerify(exactly = 0) { eTagsStore.clear(any(), any()) }
        coVerify(exactly = 0) { eTagsStore.store(any(), any(), any()) }
    }

    @Test
    fun `GIVEN 412 and failed refetch WHEN push THEN onFailSend is called`() = runTest {
        // Arrange
        val userWalletId = UserWalletId("1234567890abcdef")
        stubUserWallet(userWalletId)
        coEvery { eTagsStore.getSyncOrNull(userWalletId, ETagsStore.Key.WalletAccounts) } returns STALE_ETAG

        val response = createResponse(tokens = listOf(createToken()))
        var onFailSendCalled = false
        coEvery { enricher(userWalletId, response) } returns response
        coEvery { tangemTechApi.saveTokens(any(), any(), any()) } returns preconditionFailed()
        coEvery { tangemTechApi.getFilteredAccounts(userWalletId) } returns
            ApiResponse.Error(ApiResponseError.UnknownException(Exception("boom"))) as
                ApiResponse<GetWalletAccountsV2Response>

        // Act
        userTokensSaver.push(userWalletId = userWalletId, response = response, onFailSend = { onFailSendCalled = true })

        // Assert
        coVerify(exactly = 1) { tangemTechApi.saveTokens(any(), any(), any()) }
        assert(onFailSendCalled) { "onFailSend callback should be called when the 412 recovery fails" }
    }

    @Test
    fun `GIVEN 412 with peer tokens WHEN push THEN they are stored locally before the fresh etag`() = runTest {
        // Arrange
        val userWalletId = UserWalletId("1234567890abcdef")
        val peerToken = createPeerToken()
        val response = stubStaleWriteRecovery(
            userWalletId = userWalletId,
            pushedTokens = listOf(createToken()),
            remoteTokens = listOf(peerToken),
            mergedWriteResult = ApiResponse.Success(Unit),
        )

        // Act
        userTokensSaver.push(userWalletId = userWalletId, response = response)

        // Assert
        coVerifyOrder {
            walletTokensLocalStore.addRemoteTokens(userWalletId = userWalletId, tokens = listOf(peerToken))
            eTagsStore.store(userWalletId, ETagsStore.Key.WalletAccounts, FRESH_ETAG)
            tangemTechApi.saveTokens(userWalletId.stringValue, any(), FRESH_ETAG)
        }
    }

    @Test
    fun `GIVEN 412 and merged write fails WHEN push THEN peer tokens are still stored locally`() = runTest {
        // Arrange
        val userWalletId = UserWalletId("1234567890abcdef")
        val peerToken = createPeerToken()
        val response = stubStaleWriteRecovery(
            userWalletId = userWalletId,
            pushedTokens = listOf(createToken()),
            remoteTokens = listOf(peerToken),
            mergedWriteResult = preconditionFailed(),
        )

        // Act
        userTokensSaver.push(userWalletId = userWalletId, response = response)

        // Assert
        coVerify(exactly = 1) {
            walletTokensLocalStore.addRemoteTokens(userWalletId = userWalletId, tokens = listOf(peerToken))
        }
    }

    @Test
    fun `GIVEN 412 with no remote only tokens WHEN merging THEN local store is untouched`() = runTest {
        // Arrange
        val userWalletId = UserWalletId("1234567890abcdef")
        val response = stubStaleWriteRecovery(
            userWalletId = userWalletId,
            pushedTokens = listOf(createToken()),
            remoteTokens = emptyList(),
            mergedWriteResult = ApiResponse.Success(Unit),
        )

        // Act
        userTokensSaver.push(userWalletId = userWalletId, response = response)

        // Assert
        coVerify(exactly = 0) { walletTokensLocalStore.addRemoteTokens(any(), any()) }
    }

    @Test
    fun `GIVEN local store write fails WHEN merging after 412 THEN etag is kept and push fails`() = runTest {
        // Arrange
        val userWalletId = UserWalletId("1234567890abcdef")
        val response = stubStaleWriteRecovery(
            userWalletId = userWalletId,
            pushedTokens = listOf(createToken()),
            remoteTokens = listOf(createPeerToken()),
            mergedWriteResult = ApiResponse.Success(Unit),
        )
        coEvery { walletTokensLocalStore.addRemoteTokens(any(), any()) } throws IOException("disk full")
        var onFailSendCalled = false

        // Act
        userTokensSaver.push(userWalletId = userWalletId, response = response, onFailSend = { onFailSendCalled = true })

        // Assert
        coVerify(exactly = 0) { eTagsStore.store(any(), any(), any()) }
        coVerify(exactly = 1) { tangemTechApi.saveTokens(any(), any(), any()) }
        assert(onFailSendCalled) { "onFailSend callback should be called when the merged tokens are not stored" }
    }

    @Test
    fun `GIVEN write rejected with 412 WHEN pushUnlessStale THEN stale is reported and nothing is merged`() = runTest {
        // Arrange
        val userWalletId = UserWalletId("1234567890abcdef")
        val response = stubStaleWriteRecovery(
            userWalletId = userWalletId,
            pushedTokens = listOf(createToken()),
            remoteTokens = listOf(createPeerToken()),
            mergedWriteResult = ApiResponse.Success(Unit),
        )

        // Act
        val actual = userTokensSaver.pushUnlessStale(userWalletId = userWalletId, response = response)

        // Assert
        assertThat(actual).isTrue()
        coVerify(exactly = 1) { tangemTechApi.saveTokens(any(), any(), any()) }
        coVerify(exactly = 0) {
            tangemTechApi.getWalletAccountsV2(walletId = any(), eTag = any(), supportedAccountTypes = any())
        }
        coVerify(exactly = 0) { walletTokensLocalStore.addRemoteTokens(any(), any()) }
    }

    @Test
    fun `GIVEN write accepted WHEN pushUnlessStale THEN no stale write is reported`() = runTest {
        // Arrange
        val userWalletId = UserWalletId("1234567890abcdef")
        stubUserWallet(userWalletId)
        coEvery { eTagsStore.getSyncOrNull(userWalletId, ETagsStore.Key.WalletAccounts) } returns FRESH_ETAG
        val response = createResponse(tokens = listOf(createToken()))
        coEvery { enricher(userWalletId, response) } returns response
        coEvery { tangemTechApi.saveTokens(any(), any(), any()) } returns ApiResponse.Success(Unit)

        // Act
        val actual = userTokensSaver.pushUnlessStale(userWalletId = userWalletId, response = response)

        // Assert
        assertThat(actual).isFalse()
    }

    @Test
    fun `GIVEN a network error then a stale list WHEN pushUnlessStale is retried THEN nothing is merged or retried again`() =
        runTest {
            // Arrange
            val userWalletId = UserWalletId("1234567890abcdef")
            stubUserWallet(userWalletId)
            coEvery { eTagsStore.getSyncOrNull(userWalletId, ETagsStore.Key.WalletAccounts) } returns STALE_ETAG
            val response = createResponse(tokens = listOf(createToken()))
            coEvery { enricher(userWalletId, response) } returns response
            coEvery { tangemTechApi.saveTokens(any(), any(), any()) } returnsMany listOf(
                ApiResponse.Error(ApiResponseError.NetworkException()) as ApiResponse<Unit>,
                preconditionFailed(),
            )
            val retryer = slot<Retryer>()
            every { pushTokensRetryerPool + capture(retryer) } returns pushTokensRetryerPool

            // Act
            userTokensSaver.pushUnlessStale(userWalletId = userWalletId, response = response)
            retryer.captured.launch()

            // Assert
            coVerify(exactly = 2) { tangemTechApi.saveTokens(any(), any(), any()) }
            coVerify(exactly = 0) {
                tangemTechApi.getWalletAccountsV2(walletId = any(), eTag = any(), supportedAccountTypes = any())
            }
            coVerify(exactly = 0) { walletTokensLocalStore.addRemoteTokens(any(), any()) }
        }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class EndpointVersion {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN enriched list with notifyStatus WHEN push THEN it goes to the endpoint the toggle picks`(
            model: EndpointModel,
        ) = runTest {
            // Arrange
            val userWalletId = UserWalletId("1234567890abcdef")
            stubUserWallet(userWalletId)
            every { userTokensFeatureToggles.isUserTokensV2Enabled } returns model.isV2Enabled
            coEvery { eTagsStore.getSyncOrNull(userWalletId, ETagsStore.Key.WalletAccounts) } returns STALE_ETAG
            val response = createResponse(tokens = listOf(createToken()))
            val enriched = response.copy(notifyStatus = true)
            coEvery { enricher(userWalletId, response) } returns enriched
            val writes = stubWrites(
                ApiResponse.Success(data = Unit, headers = mapOf(ETAG_HEADER to listOf(FRESH_ETAG))),
            )

            // Act
            userTokensSaver.push(userWalletId = userWalletId, response = response)

            // Assert
            val expectedBody = enriched.copy(notifyStatus = model.expectedNotifyStatus)
            assertThat(writes).containsExactly(
                Write(endpoint = model.expectedEndpoint, body = expectedBody, eTag = STALE_ETAG),
            )
            coVerify(exactly = 1) { eTagsStore.store(userWalletId, ETagsStore.Key.WalletAccounts, FRESH_ETAG) }
        }

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN write rejected with 412 WHEN push THEN merged list goes to the same endpoint`(
            model: EndpointModel,
        ) = runTest {
            // Arrange
            val userWalletId = UserWalletId("1234567890abcdef")
            stubUserWallet(userWalletId)
            every { userTokensFeatureToggles.isUserTokensV2Enabled } returns model.isV2Enabled
            coEvery {
                eTagsStore.getSyncOrNull(userWalletId, ETagsStore.Key.WalletAccounts)
            } returnsMany listOf(STALE_ETAG, FRESH_ETAG)
            val pushedToken = createToken()
            val peerToken = createPeerToken()
            val response = createResponse(tokens = listOf(pushedToken))
            val enriched = response.copy(notifyStatus = true)
            coEvery { enricher(userWalletId, response) } returns enriched
            val writes = stubWrites(preconditionFailed(), ApiResponse.Success(Unit))
            coEvery { tangemTechApi.getFilteredAccounts(userWalletId) } returns ApiResponse.Success(
                data = createAccountsV2Response(tokens = listOf(pushedToken, peerToken)),
                headers = mapOf(ETAG_HEADER to listOf(FRESH_ETAG)),
            )

            // Act
            userTokensSaver.push(userWalletId = userWalletId, response = response)

            // Assert
            val expectedBody = enriched.copy(notifyStatus = model.expectedNotifyStatus)
            val expectedMergedBody = expectedBody.copy(tokens = listOf(pushedToken, peerToken))
            assertThat(writes).containsExactly(
                Write(endpoint = model.expectedEndpoint, body = expectedBody, eTag = STALE_ETAG),
                Write(endpoint = model.expectedEndpoint, body = expectedMergedBody, eTag = FRESH_ETAG),
            ).inOrder()
        }

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN wallet unknown to the backend WHEN push THEN list goes to the same endpoint after the bind`(
            model: EndpointModel,
        ) = runTest {
            // Arrange
            val userWalletId = UserWalletId("1234567890abcdef")
            stubUserWallet(userWalletId)
            every { userTokensFeatureToggles.isUserTokensV2Enabled } returns model.isV2Enabled
            val response = createResponse(tokens = listOf(createToken()))
            val enriched = response.copy(notifyStatus = true)
            coEvery { enricher(userWalletId, response) } returns enriched
            coEvery { walletServerBinder.bind(any<UserWallet>()) } returns ApiResponse.Success(Unit)
            val writes = stubWrites(notFound(), ApiResponse.Success(Unit))

            // Act
            userTokensSaver.push(userWalletId = userWalletId, response = response)

            // Assert
            val expectedWrite = Write(
                endpoint = model.expectedEndpoint,
                body = enriched.copy(notifyStatus = model.expectedNotifyStatus),
                eTag = null,
            )
            assertThat(writes).containsExactly(expectedWrite, expectedWrite).inOrder()
            coVerify(exactly = 1) { walletServerBinder.bind(any<UserWallet>()) }
        }

        private fun provideTestModels() = listOf(
            EndpointModel(isV2Enabled = false, expectedEndpoint = Endpoint.V1, expectedNotifyStatus = true),
            EndpointModel(isV2Enabled = true, expectedEndpoint = Endpoint.V2, expectedNotifyStatus = null),
        )
    }

    enum class Endpoint { V1, V2 }

    data class EndpointModel(
        val isV2Enabled: Boolean,
        val expectedEndpoint: Endpoint,
        val expectedNotifyStatus: Boolean?,
    )

    data class Write(val endpoint: Endpoint, val body: UserTokensResponse, val eTag: String?)

    private fun stubWrites(vararg results: ApiResponse<Unit>): List<Write> {
        val writes = mutableListOf<Write>()
        val pendingResults = ArrayDeque(results.toList())

        coEvery { tangemTechApi.saveTokens(any(), any(), any()) } answers {
            writes += Write(endpoint = Endpoint.V1, body = secondArg(), eTag = thirdArg())
            pendingResults.removeFirst()
        }
        coEvery { tangemTechApi.saveTokensV2(any(), any(), any()) } answers {
            writes += Write(endpoint = Endpoint.V2, body = secondArg(), eTag = thirdArg())
            pendingResults.removeFirst()
        }

        return writes
    }

    private fun notFound(): ApiResponse<Unit> {
        val cause = ApiResponseError.HttpException(
            code = ApiResponseError.HttpException.Code.NOT_FOUND,
            message = null,
            errorBody = null,
        )
        return ApiResponse.Error(cause) as ApiResponse<Unit>
    }

    private fun stubStaleWriteRecovery(
        userWalletId: UserWalletId,
        pushedTokens: List<UserTokensResponse.Token>,
        remoteTokens: List<UserTokensResponse.Token>,
        mergedWriteResult: ApiResponse<Unit>,
    ): UserTokensResponse {
        stubUserWallet(userWalletId)
        coEvery {
            eTagsStore.getSyncOrNull(userWalletId, ETagsStore.Key.WalletAccounts)
        } returnsMany listOf(STALE_ETAG, FRESH_ETAG)

        val response = createResponse(tokens = pushedTokens)
        coEvery { enricher(userWalletId, response) } returns response
        coEvery { tangemTechApi.saveTokens(any(), any(), any()) } returnsMany listOf(
            preconditionFailed(),
            mergedWriteResult,
        )
        coEvery { tangemTechApi.getFilteredAccounts(userWalletId) } returns ApiResponse.Success(
            data = createAccountsV2Response(tokens = pushedTokens + remoteTokens),
            headers = mapOf(ETAG_HEADER to listOf(FRESH_ETAG)),
        )

        return response
    }

    private fun createPeerToken(): UserTokensResponse.Token {
        return createToken().copy(id = "polygon", networkId = "polygon")
    }

    private fun stubUserWallet(userWalletId: UserWalletId) {
        val userWallet = mockk<UserWallet.Cold> {
            every { this@mockk.walletId } returns userWalletId
            every { this@mockk.name } returns ""
        }
        every { userWalletsListRepository.userWallets } returns MutableStateFlow(listOf(userWallet))
    }

    private fun preconditionFailed(): ApiResponse<Unit> {
        val cause = ApiResponseError.HttpException(
            code = ApiResponseError.HttpException.Code.PRECONDITION_FAILED,
            message = null,
            errorBody = null,
        )
        return ApiResponse.Error(cause) as ApiResponse<Unit>
    }

    private fun createAccountsV2Response(tokens: List<UserTokensResponse.Token>): GetWalletAccountsV2Response {
        return GetWalletAccountsV2Response(
            wallet = GetWalletAccountsV2Response.Wallet(
                version = 0,
                group = UserTokensResponse.GroupType.NETWORK,
                sort = UserTokensResponse.SortType.BALANCE,
                totalCryptoAccounts = 1,
                totalArchivedAccounts = 0,
                totalJointAccounts = 0,
            ),
            accounts = listOf(
                WalletAccountDTO(
                    id = "account",
                    name = "Main",
                    derivationIndex = 0,
                    icon = "Family",
                    iconColor = "Azure",
                    tokens = tokens,
                ),
            ),
            unassignedTokens = emptyList(),
        )
    }

    private fun createResponse(
        tokens: List<UserTokensResponse.Token>,
        sort: UserTokensResponse.SortType = UserTokensResponse.SortType.BALANCE,
    ): UserTokensResponse {
        return UserTokensResponse(
            version = 0,
            group = UserTokensResponse.GroupType.NETWORK,
            sort = sort,
            tokens = tokens,
            walletName = null,
            walletType = WalletType.COLD,
        )
    }

    private fun createToken(): UserTokensResponse.Token {
        return UserTokensResponse.Token(
            id = "ethereum",
            accountId = "account",
            networkId = "ethereum",
            derivationPath = "m/44'/60'/0'/0/1",
            name = "Ethereum",
            symbol = "ETH",
            decimals = 18,
            contractAddress = null,
        )
    }

    private suspend fun TangemTechApi.getFilteredAccounts(userWalletId: UserWalletId) = getWalletAccountsV2(
        walletId = userWalletId.stringValue,
        supportedAccountTypes = SUPPORTED_TYPES,
    )

    private companion object {
        const val SUPPORTED_TYPES = "crypto,joint"
        const val STALE_ETAG = """{"a":1,"t":1}"""
        const val FRESH_ETAG = """{"a":1,"t":2}"""
    }
}