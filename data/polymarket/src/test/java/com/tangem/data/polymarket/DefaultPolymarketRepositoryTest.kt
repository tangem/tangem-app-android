package com.tangem.data.polymarket

import com.tangem.data.polymarket.converter.SoccerFixtures
import com.tangem.data.polymarket.converter.PolymarketSoccerEventConverter
import com.tangem.grow.datasource.polymarket.models.PolymarketSoccerEventResponse
import arrow.core.Either
import arrow.core.left
import arrow.core.right
import com.google.common.truth.Truth.assertThat
import com.squareup.moshi.Moshi
import com.tangem.domain.polymarket.sessionkey.PolymarketSessionKeyEnvelope
import com.tangem.domain.polymarket.model.PolymarketExchangeDomain
import com.tangem.domain.polymarket.model.PolymarketGeoblock
import com.tangem.domain.polymarket.model.PredictionOrderQuoteError
import com.tangem.domain.polymarket.model.PredictionQuoteStatus
import com.tangem.grow.datasource.polymarket.models.PolymarketOrderQuoteFeesResponse
import com.tangem.grow.datasource.polymarket.models.PolymarketOrderQuoteRequest
import com.tangem.grow.datasource.polymarket.models.PolymarketOrderQuoteResponse
import com.tangem.domain.polymarket.model.PredictionOrderQuoteRequest
import com.tangem.domain.polymarket.model.PredictionOrderSide
import com.tangem.data.polymarket.builder.PolymarketOrderTypedDataBuilder
import com.tangem.data.polymarket.error.PolymarketAuthErrorResolver
import com.tangem.data.polymarket.error.PolymarketEventErrorResolver
import com.tangem.data.polymarket.error.PredictionPlaceOrderErrorResolver
import com.tangem.data.polymarket.error.PolymarketWalletErrorResolver
import com.tangem.data.polymarket.error.ProblemDetailParser
import com.tangem.data.polymarket.signer.Base64UrlCodec
import com.tangem.data.polymarket.signer.PolymarketHmacSigner
import com.tangem.data.polymarket.signer.PolymarketL2HeaderBuilder
import com.tangem.test.core.assertEitherLeft
import com.tangem.core.local.connection.NetworkConnectionManager
import com.tangem.core.remote.response.ApiResponse
import com.tangem.core.remote.response.ApiResponseError
import com.tangem.core.remote.response.ApiResponseError.HttpException.Code
import com.tangem.grow.datasource.polymarket.PolymarketApi
import com.tangem.grow.datasource.polymarket.clob.PolymarketClobApi
import com.tangem.grow.datasource.polymarket.clob.models.PolymarketClobMarketInfoResponse
import com.tangem.grow.datasource.polymarket.clob.models.PolymarketApiKeyResponse
import com.tangem.grow.datasource.polymarket.clob.models.PolymarketBalanceAllowanceResponse
import com.tangem.grow.datasource.polymarket.clob.models.PolymarketOrderResponse
import com.tangem.grow.datasource.polymarket.clob.models.PolymarketPlaceOrderResponse
import com.tangem.grow.datasource.polymarket.clob.models.PolymarketPriceRequest
import com.tangem.grow.datasource.polymarket.clob.models.PolymarketPriceResponse
import com.tangem.grow.datasource.polymarket.geo.PolymarketGeoApi
import com.tangem.grow.datasource.polymarket.geo.models.PolymarketGeoblockResponse
import com.tangem.grow.datasource.polymarket.models.PolymarketCategoriesResponse
import com.tangem.grow.datasource.polymarket.models.PolymarketConfigurationResponse
import com.tangem.grow.datasource.polymarket.models.PolymarketCategoryDto
import com.tangem.grow.datasource.polymarket.models.PolymarketEventDto
import com.tangem.grow.datasource.polymarket.models.PolymarketEventResponse
import com.tangem.grow.datasource.polymarket.models.PolymarketEventsResponse
import com.tangem.grow.datasource.polymarket.models.PolymarketSearchResponse
import com.tangem.grow.datasource.polymarket.models.PolymarketWalletApprovalsRequest
import com.tangem.grow.datasource.polymarket.models.PolymarketWalletDeployRequest
import com.tangem.grow.datasource.polymarket.models.PolymarketWalletOperationResponse
import com.tangem.grow.datasource.polymarket.models.PolymarketWalletStatusResponse
import com.tangem.grow.datasource.polymarket.relayer.PolymarketRelayerApi
import com.tangem.grow.datasource.polymarket.relayer.models.PolymarketNonceResponse
import com.tangem.domain.core.error.DataError
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.polymarket.model.PolymarketApiCredentials
import com.tangem.domain.polymarket.model.PolymarketClobIdentity
import com.tangem.domain.polymarket.model.PolymarketCategory
import com.tangem.domain.polymarket.model.PolymarketCategoryFilter
import com.tangem.domain.polymarket.model.PolymarketCategoryIcon
import com.tangem.domain.polymarket.model.PolymarketEventError
import com.tangem.domain.polymarket.model.PolymarketMatchSport
import com.tangem.domain.polymarket.model.PolymarketEventsListConfig
import com.tangem.domain.polymarket.model.PolymarketSearchConfig
import com.tangem.domain.polymarket.model.PolymarketApprovalCall
import com.tangem.domain.polymarket.model.PolymarketApprovalsBatch
import com.tangem.domain.polymarket.model.PolymarketAuthError
import com.tangem.domain.polymarket.model.PolymarketBalanceAllowance
import com.tangem.domain.polymarket.model.PolymarketClobAsset
import com.tangem.domain.polymarket.model.PolymarketMarketVersion
import com.tangem.domain.polymarket.model.PolymarketL1Headers
import com.tangem.domain.polymarket.model.PolymarketWalletError
import com.tangem.domain.polymarket.model.PolymarketWalletState
import com.tangem.domain.polymarket.model.PolymarketWalletStatus
import com.tangem.domain.polymarket.model.PredictionOrder
import com.tangem.domain.polymarket.model.PredictionOrderState
import com.tangem.domain.polymarket.model.PredictionOrderStateError
import com.tangem.domain.polymarket.model.PredictionOrderStatus
import com.tangem.domain.polymarket.model.PredictionPlaceOrderError
import com.tangem.domain.polymarket.model.PredictionPlaceOrderResult
import com.tangem.domain.polymarket.model.PredictionPriceError
import com.tangem.domain.polymarket.model.PredictionSignedOrder
import com.tangem.pagination.BatchAction
import com.tangem.pagination.BatchingContext
import com.tangem.pagination.PaginationStatus
import com.tangem.utils.coroutines.TestingCoroutineDispatcherProvider
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import kotlinx.coroutines.CancellationException
import okhttp3.RequestBody
import okio.Buffer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.SerializationException
import com.tangem.test.core.ProvideTestModels
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.provider.ValueSource
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import java.math.BigDecimal
import java.math.BigInteger
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec
import java.util.Base64 as JavaBase64
import com.tangem.domain.polymarket.model.PolymarketSearchBatchAction
import com.tangem.domain.polymarket.model.PolymarketSearchUpdateRequest

internal class DefaultPolymarketRepositoryTest {

    private val api: PolymarketApi = mockk()
    private val geoApi: PolymarketGeoApi = mockk()
    private val relayerApi: PolymarketRelayerApi = mockk()
    private val clobApi: PolymarketClobApi = mockk()
    private val problemDetailParser = ProblemDetailParser(Moshi.Builder().build())
    private val walletErrorResolver = PolymarketWalletErrorResolver(problemDetailParser)
    private val authErrorResolver = PolymarketAuthErrorResolver()
    private val eventErrorResolver = PolymarketEventErrorResolver()
    private val placeOrderErrorResolver = PredictionPlaceOrderErrorResolver()
    private val dispatchers = TestingCoroutineDispatcherProvider()
    private val networkConnectionManager: NetworkConnectionManager = mockk { every { isOnlineSync } returns true }
    private val jvmCodec = object : Base64UrlCodec {
        override fun decode(value: String): ByteArray = JavaBase64.getUrlDecoder().decode(value)
        override fun encode(bytes: ByteArray): String = JavaBase64.getUrlEncoder().encodeToString(bytes)
    }
    private val l2HeaderBuilder = PolymarketL2HeaderBuilder(PolymarketHmacSigner(jvmCodec))
    private val userWalletId = UserWalletId(WALLET_ID)
    private val serverClock = DefaultPolymarketServerClock(deviceClock = { DEVICE_NOW_MILLIS })

    private val configurationSource = PolymarketConfigurationSource(api, dispatchers)

    private val repository = DefaultPolymarketRepository(
        polymarketApi = api,
        geoApi = geoApi,
        relayerApi = relayerApi,
        clobApi = clobApi,
        configurationSource = configurationSource,
        walletErrorResolver = walletErrorResolver,
        authErrorResolver = authErrorResolver,
        eventErrorResolver = eventErrorResolver,
        placeOrderErrorResolver = placeOrderErrorResolver,
        problemDetailParser = problemDetailParser,
        l2HeaderBuilder = l2HeaderBuilder,
        serverClock = serverClock,
        networkConnectionManager = networkConnectionManager,
        dispatchers = dispatchers,
    )

    @Test
    fun `GIVEN numeric CLOB fee details WHEN loading terms THEN prices use six decimal precision`() = runTest {
        val adapter = Moshi.Builder().build().adapter(PolymarketClobMarketInfoResponse::class.java)
        val json = """{"mts":0.00999999,"fd":{"r":0.06999999,"e":1.9}}"""
        coEvery { clobApi.getMarketInfo("condition") } returns ApiResponse.Success(requireNotNull(adapter.fromJson(json)))

        val info = requireNotNull(repository.getClobMarketInfo("condition").getOrNull())

        assertThat(info.tickSize).isEqualTo(BigDecimal("0.01"))
        assertThat(info.feeRate).isEqualTo(BigDecimal("0.07"))
        assertThat(info.feeExponent).isEqualTo(1)
    }

    @Nested
    inner class GetBuilderCode {

        @Test
        fun `GIVEN the configuration is served WHEN asked twice THEN the network is hit once`() = runTest {
            // Arrange
            coEvery { api.getConfiguration(any()) } returns ApiResponse.Success(
                PolymarketConfigurationResponse(builderCode = BUILDER_CODE),
            )

            // Act
            val first = repository.getBuilderCode(walletId = WALLET_ID)
            val second = repository.getBuilderCode(walletId = WALLET_ID)

            // Assert
            assertThat(first.getOrNull()).isEqualTo(BUILDER_CODE)
            assertThat(second.getOrNull()).isEqualTo(BUILDER_CODE)
            coVerify(exactly = 1) { api.getConfiguration(WALLET_ID) }
        }

        @Test
        fun `GIVEN the configuration call fails WHEN asked again THEN it is retried rather than cached`() =
            runTest {
                // Arrange
                coEvery { api.getConfiguration(any()) } returns networkError()

                // Act
                val first = repository.getBuilderCode(walletId = WALLET_ID)
                val second = repository.getBuilderCode(walletId = WALLET_ID)

                // Assert
                assertThat(first.isLeft()).isTrue()
                assertThat(second.isLeft()).isTrue()
                coVerify(exactly = 2) { api.getConfiguration(WALLET_ID) }
            }
    }

    @Test
    fun `GIVEN categories response WHEN getCategories THEN maps to domain categories in order`() = runTest {
        // Arrange
        coEvery { api.getCategories(walletId = WALLET_ID, locale = null) } returns ApiResponse.Success(
            PolymarketCategoriesResponse(
                categories = listOf(
                    PolymarketCategoryDto(id = 1, label = "Trending", icon = "trending"),
                    PolymarketCategoryDto(id = 2, label = "Sport", icon = null),
                ),
            ),
        )

        // Act
        val result = repository.getCategories(userWalletId = userWalletId)

        // Assert
        assertThat(result).isEqualTo(
            listOf(
                PolymarketCategory(id = 1, label = "Trending", icon = PolymarketCategoryIcon.TRENDING),
                PolymarketCategory(id = 2, label = "Sport", icon = null),
            ).right(),
        )
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class GetCategoriesIcon {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN an icon key WHEN getCategories THEN maps it to the category icon`(model: CategoryIconModel) =
            runTest {
                // Arrange
                coEvery { api.getCategories(walletId = WALLET_ID, locale = null) } returns ApiResponse.Success(
                    PolymarketCategoriesResponse(
                        categories = listOf(PolymarketCategoryDto(id = 7, label = "Label", icon = model.key)),
                    ),
                )

                // Act
                val result = repository.getCategories(userWalletId = userWalletId)

                // Assert
                assertThat(result).isEqualTo(
                    listOf(PolymarketCategory(id = 7, label = "Label", icon = model.expected)).right(),
                )
            }

        private fun provideTestModels() = listOf(
            CategoryIconModel(key = "world", expected = PolymarketCategoryIcon.WORLD),
            CategoryIconModel(key = "geopolitics", expected = PolymarketCategoryIcon.GEOPOLITICS),
            CategoryIconModel(key = "elections", expected = PolymarketCategoryIcon.ELECTIONS),
            CategoryIconModel(key = "soccer", expected = PolymarketCategoryIcon.SOCCER),
            CategoryIconModel(key = "nba", expected = PolymarketCategoryIcon.NBA),
            CategoryIconModel(key = "nfl", expected = PolymarketCategoryIcon.NFL),
            CategoryIconModel(key = "hockey", expected = PolymarketCategoryIcon.HOCKEY),
            CategoryIconModel(key = "tennis", expected = PolymarketCategoryIcon.TENNIS),
            CategoryIconModel(key = "formula1", expected = PolymarketCategoryIcon.FORMULA_1),
            CategoryIconModel(key = "tech", expected = PolymarketCategoryIcon.TECH),
            CategoryIconModel(key = "economy", expected = PolymarketCategoryIcon.ECONOMY),
            CategoryIconModel(key = "mentions", expected = PolymarketCategoryIcon.MENTIONS),
            CategoryIconModel(key = "trending", expected = PolymarketCategoryIcon.TRENDING),
            CategoryIconModel(key = "new", expected = PolymarketCategoryIcon.NEW),
            CategoryIconModel(key = "politics", expected = PolymarketCategoryIcon.POLITICS),
            CategoryIconModel(key = "sports", expected = PolymarketCategoryIcon.SPORTS),
            CategoryIconModel(key = "esports", expected = PolymarketCategoryIcon.ESPORTS),
            CategoryIconModel(key = "culture", expected = PolymarketCategoryIcon.CULTURE),
            CategoryIconModel(key = "weather", expected = PolymarketCategoryIcon.WEATHER),
            CategoryIconModel(key = "finance", expected = PolymarketCategoryIcon.FINANCE),
            CategoryIconModel(key = "crypto", expected = PolymarketCategoryIcon.CRYPTO),
            CategoryIconModel(key = "astrology", expected = null),
            CategoryIconModel(key = "Politics", expected = null),
            CategoryIconModel(key = "https://cdn.example.com/icons/politics.svg", expected = null),
            CategoryIconModel(key = null, expected = null),
        )
    }

    data class CategoryIconModel(val key: String?, val expected: PolymarketCategoryIcon?)

    @Test
    fun `GIVEN network exception WHEN getCategories THEN returns left no internet`() = runTest {
        // Arrange
        coEvery { api.getCategories(walletId = WALLET_ID, locale = null) } returns networkError()

        // Act
        val result = repository.getCategories(userWalletId = userWalletId)

        // Assert
        assertEitherLeft(result, DataError.NetworkError.NoInternetConnection())
    }

    @Test
    fun `GIVEN event response WHEN getEvent THEN converts and returns right event`() = runTest {
        // Arrange
        coEvery { api.getEvent(walletId = WALLET_ID, eventId = "event-1") } returns ApiResponse.Success(
            PolymarketEventResponse(event = EVENT_DTO),
        )

        // Act
        val result = repository.getEvent(userWalletId = userWalletId, eventId = "event-1")

        // Assert
        val event = result.getOrNull()
        assertThat(event?.id).isEqualTo("event-id")
        assertThat(event?.title).isEqualTo("Event title")
    }

    @Test
    fun `GIVEN event response with a date WHEN getEvent THEN the server clock follows the backend`() = runTest {
        // Arrange
        coEvery { api.getEvent(walletId = WALLET_ID, eventId = "event-1") } returns ApiResponse.Success(
            data = PolymarketEventResponse(event = EVENT_DTO),
            headers = mapOf("date" to listOf(SERVER_DATE)),
        )

        // Act
        repository.getEvent(userWalletId = userWalletId, eventId = "event-1")

        // Assert
        assertThat(serverClock.nowMillis()).isEqualTo(SERVER_NOW_MILLIS)
    }

    @Test
    fun `GIVEN events page with a date WHEN the feed loads THEN the server clock follows the backend`() = runTest {
        // Arrange
        coEvery { api.getEvents(walletId = WALLET_ID, category = null, limit = 20, cursor = null) } returns
            ApiResponse.Success(
                data = PolymarketEventsResponse(events = listOf(EVENT_DTO), cursor = null, hasNext = false),
                headers = mapOf("date" to listOf(SERVER_DATE)),
            )
        val actions = MutableSharedFlow<BatchAction<Int, PolymarketEventsListConfig, Nothing>>(replay = 1)
        val sourceScope = testSourceScope()
        repository.getEventsBatchFlow(
            userWalletId = userWalletId,
            context = BatchingContext(actionsFlow = actions, coroutineScope = sourceScope),
            batchSize = 20,
        )

        // Act
        actions.emit(BatchAction.Reload(requestParams = PolymarketEventsListConfig(category = null)))
        advanceUntilIdle()

        // Assert
        assertThat(serverClock.nowMillis()).isEqualTo(SERVER_NOW_MILLIS)
        sourceScope.cancel()
    }

    @Test
    fun `GIVEN network exception WHEN getEvent THEN returns left network error`() = runTest {
        // Arrange
        coEvery { api.getEvent(walletId = WALLET_ID, eventId = "event-1") } returns networkError()

        // Act
        val result = repository.getEvent(userWalletId = userWalletId, eventId = "event-1")

        // Assert
        assertThat(result).isEqualTo(PolymarketEventError.Network.left())
    }

    @Nested
    inner class GetSoccerEvent {
        @Test
        fun `GIVEN child id WHEN soccer fetched THEN wallet header is forwarded and main match returned`() = runTest {
            // Arrange
            val dto = SoccerFixtures.event()
            coEvery { api.getSoccerEvent(walletId = WALLET_ID, sport = "soccer", eventId = "child") } returns
                ApiResponse.Success(PolymarketSoccerEventResponse(dto))

            // Act
            val result = repository.getSoccerEvent(userWalletId, PolymarketMatchSport.SOCCER, "child")

            // Assert
            assertThat(result).isEqualTo(
                PolymarketSoccerEventConverter.convert(dto, PolymarketMatchSport.SOCCER).right(),
            )
            coVerify(exactly = 1) { api.getSoccerEvent(walletId = WALLET_ID, sport = "soccer", eventId = "child") }
            coVerify(exactly = 0) { api.getEvent(any(), any()) }
        }

        @Test
        fun `GIVEN american football WHEN match fetched THEN its sport path is requested`() = runTest {
            // Arrange
            val dto = SoccerFixtures.event()
            coEvery { api.getSoccerEvent(any(), any(), any()) } returns
                ApiResponse.Success(PolymarketSoccerEventResponse(dto))

            // Act
            val result = repository.getSoccerEvent(userWalletId, PolymarketMatchSport.AMERICAN_FOOTBALL, "main")

            // Assert
            assertThat(result).isEqualTo(
                PolymarketSoccerEventConverter.convert(dto, PolymarketMatchSport.AMERICAN_FOOTBALL).right(),
            )
            coVerify(exactly = 1) {
                api.getSoccerEvent(walletId = WALLET_ID, sport = "american_football", eventId = "main")
            }
        }

        @Test
        fun `GIVEN NOT_A_MATCH WHEN soccer fetched THEN returns not found without generic fallback`() = runTest {
            // Arrange
            coEvery { api.getSoccerEvent(any(), any(), any()) } returns httpError(Code.NOT_FOUND, "NOT_A_MATCH")

            // Act
            val result = repository.getSoccerEvent(userWalletId, PolymarketMatchSport.SOCCER, "child")

            // Assert
            assertThat(result).isEqualTo(PolymarketEventError.NotFound.left())
            coVerify(exactly = 0) { api.getEvent(any(), any()) }
        }

        @Test
        fun `GIVEN timeout WHEN soccer fetched THEN network error is returned`() = runTest {
            // Arrange
            coEvery { api.getSoccerEvent(any(), any(), any()) } returns timeoutError()

            // Act
            val result = repository.getSoccerEvent(userWalletId, PolymarketMatchSport.SOCCER, "main")

            // Assert
            assertThat(result).isEqualTo(PolymarketEventError.Network.left())
        }

        @ParameterizedTest
        @ValueSource(strings = ["startTime", "dataFetchedAt"])
        fun `GIVEN malformed timestamp WHEN soccer converted THEN parsing failure stays in Either`(field: String) = runTest {
            // Arrange
            val dto = if (field == "startTime") SoccerFixtures.event().copy(startTime = "invalid")
            else SoccerFixtures.event().copy(dataFetchedAt = "invalid")
            coEvery { api.getSoccerEvent(any(), any(), any()) } returns ApiResponse.Success(PolymarketSoccerEventResponse(dto))

            // Act
            val result = repository.getSoccerEvent(userWalletId, PolymarketMatchSport.SOCCER, "main")

            // Assert
            assertThat(result.leftOrNull()).isInstanceOf(PolymarketEventError.Unknown::class.java)
        }

        @Test
        fun `GIVEN cancelled request WHEN soccer fetched THEN cancellation propagates`() = runTest {
            // Arrange
            val cancellation = CancellationException("screen closed")
            coEvery { api.getSoccerEvent(any(), any(), any()) } throws cancellation

            // Act
            val result = runCatching { repository.getSoccerEvent(userWalletId, PolymarketMatchSport.SOCCER, "main") }

            // Assert
            assertThat(result.exceptionOrNull()).isSameInstanceAs(cancellation)
        }
    }

    @ParameterizedTest
    @ValueSource(strings = ["", "games", "props"])
    fun `GIVEN pages WHEN batch flow reloaded and scrolled THEN the body cursor drives the next page`(filterValue: String) = runTest {
        // Arrange
        val filter = filterValue.takeIf { it.isNotEmpty() }
        coEvery { api.getEvents(walletId = WALLET_ID, category = 5, filter = filter, limit = 20, cursor = null) } returns ApiResponse.Success(
            PolymarketEventsResponse(events = listOf(EVENT_DTO), cursor = "cursor-1", hasNext = true),
        )
        coEvery { api.getEvents(walletId = WALLET_ID, category = 5, filter = filter, limit = 20, cursor = "cursor-1") } returns ApiResponse.Success(
            PolymarketEventsResponse(events = listOf(EVENT_DTO), cursor = null, hasNext = false),
        )
        val actions = MutableSharedFlow<BatchAction<Int, PolymarketEventsListConfig, Nothing>>(replay = 1)
        val sourceScope = testSourceScope()
        val batchFlow = repository.getEventsBatchFlow(
            userWalletId = userWalletId,
            context = BatchingContext(actionsFlow = actions, coroutineScope = sourceScope),
            batchSize = 20,
        )

        // Act
        actions.emit(BatchAction.Reload(requestParams = PolymarketEventsListConfig(category = 5, filter = filter?.let(PolymarketCategoryFilter::fromValue))))
        advanceUntilIdle()
        actions.emit(BatchAction.LoadMore())
        advanceUntilIdle()

        // Assert
        val events = batchFlow.state.value.data.flatMap { batch -> batch.data.events }
        assertThat(events.map { it.id }).containsExactly("event-id", "event-id")
        coVerify(exactly = 1) { api.getEvents(walletId = WALLET_ID, category = 5, filter = filter, limit = 20, cursor = "cursor-1") }
        sourceScope.cancel()
    }

    @Test
    fun `GIVEN failing first page WHEN batch flow reloaded THEN one silent retry precedes the error state`() =
        runTest {
            // Arrange
            coEvery { api.getEvents(walletId = WALLET_ID, category = null, limit = 20, cursor = null) } returns networkError()
            val repository = DefaultPolymarketRepository(
                polymarketApi = api,
                geoApi = geoApi,
                relayerApi = relayerApi,
                clobApi = clobApi,
                configurationSource = configurationSource,
                walletErrorResolver = walletErrorResolver,
                authErrorResolver = authErrorResolver,
                eventErrorResolver = eventErrorResolver,
                placeOrderErrorResolver = placeOrderErrorResolver,
                problemDetailParser = problemDetailParser,
                l2HeaderBuilder = l2HeaderBuilder,
                serverClock = serverClock,
                networkConnectionManager = networkConnectionManager,
                // The silent retry waits on a virtual-time dispatcher, so the test skips the 2s delay.
                dispatchers = TestingCoroutineDispatcherProvider(io = StandardTestDispatcher(testScheduler)),
            )
            val actions = MutableSharedFlow<BatchAction<Int, PolymarketEventsListConfig, Nothing>>(replay = 1)
            val sourceScope = testSourceScope()
            val batchFlow = repository.getEventsBatchFlow(
                userWalletId = userWalletId,
                context = BatchingContext(actionsFlow = actions, coroutineScope = sourceScope),
                batchSize = 20,
            )

            // Act
            actions.emit(BatchAction.Reload(requestParams = PolymarketEventsListConfig(category = null)))
            advanceUntilIdle()

            // Assert
            assertThat(batchFlow.state.value.status)
                .isInstanceOf(PaginationStatus.InitialLoadingError::class.java)
            coVerify(exactly = 2) { api.getEvents(walletId = WALLET_ID, category = null, limit = 20, cursor = null) }
            sourceScope.cancel()
        }

    @Test
    fun `GIVEN result pages WHEN search flow reloaded and scrolled THEN pages are requested by number`() = runTest {
        // Arrange
        coEvery { api.searchEvents(walletId = WALLET_ID, query = "uzb", limit = 20, page = 1) } returns ApiResponse.Success(
            PolymarketSearchResponse(events = listOf(EVENT_DTO), page = 1, total = 2, hasNext = true),
        )
        coEvery { api.searchEvents(walletId = WALLET_ID, query = "uzb", limit = 20, page = 2) } returns ApiResponse.Success(
            PolymarketSearchResponse(events = listOf(EVENT_DTO), page = 2, total = 2, hasNext = false),
        )
        val actions = MutableSharedFlow<PolymarketSearchBatchAction>(replay = 1)
        val sourceScope = testSourceScope()
        val batchFlow = repository.searchEventsBatchFlow(
            userWalletId = userWalletId,
            context = BatchingContext(actionsFlow = actions, coroutineScope = sourceScope),
            batchSize = 20,
        )

        // Act
        actions.emit(BatchAction.Reload(requestParams = PolymarketSearchConfig(query = "uzb")))
        advanceUntilIdle()
        actions.emit(BatchAction.LoadMore())
        advanceUntilIdle()

        // Assert
        val events = batchFlow.state.value.data.flatMap { batch -> batch.data }
        assertThat(events.map { it.id }).containsExactly("event-id", "event-id")
        coVerify(exactly = 1) { api.searchEvents(walletId = WALLET_ID, query = "uzb", limit = 20, page = 2) }
        sourceScope.cancel()
    }

    @Test
    fun `GIVEN a loaded result page WHEN the search flow is asked to refresh it THEN the page is read again in place`() =
        runTest {
            // Arrange
            val refreshed = EVENT_DTO.copy(title = "Refreshed")
            coEvery { api.searchEvents(walletId = WALLET_ID, query = "uzb", limit = 20, page = 1) } returnsMany listOf(
                ApiResponse.Success(PolymarketSearchResponse(events = listOf(EVENT_DTO), page = 1, total = 1, hasNext = false)),
                ApiResponse.Success(PolymarketSearchResponse(events = listOf(refreshed), page = 1, total = 1, hasNext = false)),
            )
            val actions = MutableSharedFlow<PolymarketSearchBatchAction>(replay = 1)
            val sourceScope = testSourceScope()
            val batchFlow = repository.searchEventsBatchFlow(
                userWalletId = userWalletId,
                context = BatchingContext(actionsFlow = actions, coroutineScope = sourceScope),
                batchSize = 20,
            )
            val config = PolymarketSearchConfig(query = "uzb")
            actions.emit(BatchAction.Reload(requestParams = config))
            advanceUntilIdle()

            // Act
            actions.emit(
                BatchAction.UpdateBatches(
                    keys = setOf(0),
                    updateRequest = PolymarketSearchUpdateRequest(config, isListComplete = false),
                    isAsync = true,
                    operationId = "refresh",
                ),
            )
            advanceUntilIdle()

            // Assert
            val batch = batchFlow.state.value.data.single()
            assertThat(batch.key).isEqualTo(0)
            assertThat(batch.data.map { it.title }).containsExactly("Refreshed")
            coVerify(exactly = 2) { api.searchEvents(walletId = WALLET_ID, query = "uzb", limit = 20, page = 1) }
            sourceScope.cancel()
        }

    @Test
    fun `GIVEN an answer naming a later page than asked WHEN the search flow refreshes THEN it goes on from that page`() =
        runTest {
            // Arrange
            val refreshed = EVENT_DTO.copy(title = "Refreshed")
            coEvery { api.searchEvents(walletId = WALLET_ID, query = "uzb", limit = 20, page = 1) } returnsMany listOf(
                ApiResponse.Success(PolymarketSearchResponse(events = listOf(EVENT_DTO), page = 1, total = 1, hasNext = true)),
                ApiResponse.Success(PolymarketSearchResponse(events = emptyList(), page = 4, total = 1, hasNext = true)),
            )
            coEvery { api.searchEvents(walletId = WALLET_ID, query = "uzb", limit = 20, page = 5) } returns ApiResponse.Success(
                PolymarketSearchResponse(events = listOf(refreshed), page = 5, total = 1, hasNext = false),
            )
            val actions = MutableSharedFlow<PolymarketSearchBatchAction>(replay = 1)
            val sourceScope = testSourceScope()
            val batchFlow = repository.searchEventsBatchFlow(
                userWalletId = userWalletId,
                context = BatchingContext(actionsFlow = actions, coroutineScope = sourceScope),
                batchSize = 20,
            )
            val config = PolymarketSearchConfig(query = "uzb")
            actions.emit(BatchAction.Reload(requestParams = config))
            advanceUntilIdle()

            // Act
            actions.emit(
                BatchAction.UpdateBatches(
                    keys = setOf(0),
                    updateRequest = PolymarketSearchUpdateRequest(config, isListComplete = false),
                    isAsync = true,
                    operationId = "refresh",
                ),
            )
            advanceUntilIdle()

            // Assert
            assertThat(batchFlow.state.value.data.single().data.map { it.title }).containsExactly("Refreshed")
            coVerify(exactly = 1) { api.searchEvents(walletId = WALLET_ID, query = "uzb", limit = 20, page = 5) }
            sourceScope.cancel()
        }

    @Test
    fun `GIVEN nothing found WHEN search flow reloaded THEN an empty last page is served without an error`() =
        runTest {
            // Arrange
            coEvery { api.searchEvents(walletId = WALLET_ID, query = "nothing", limit = 20, page = 1) } returns ApiResponse.Success(
                PolymarketSearchResponse(events = emptyList(), page = 1, total = 0, hasNext = false),
            )
            val actions = MutableSharedFlow<PolymarketSearchBatchAction>(replay = 1)
            val sourceScope = testSourceScope()
            val batchFlow = repository.searchEventsBatchFlow(
                userWalletId = userWalletId,
                context = BatchingContext(actionsFlow = actions, coroutineScope = sourceScope),
                batchSize = 20,
            )

            // Act
            actions.emit(BatchAction.Reload(requestParams = PolymarketSearchConfig(query = "nothing")))
            advanceUntilIdle()

            // Assert
            val state = batchFlow.state.value
            assertThat(state.status).isInstanceOf(PaginationStatus.EndOfPagination::class.java)
            assertThat(state.data.flatMap { batch -> batch.data }).isEmpty()
            sourceScope.cancel()
        }

    @Test
    fun `GIVEN failing search WHEN search flow reloaded THEN the error is served without a retry`() = runTest {
        // Arrange
        coEvery { api.searchEvents(walletId = WALLET_ID, query = "boom", limit = 20, page = 1) } returns networkError()
        val actions = MutableSharedFlow<PolymarketSearchBatchAction>(replay = 1)
        val sourceScope = testSourceScope()
        val batchFlow = repository.searchEventsBatchFlow(
            userWalletId = userWalletId,
            context = BatchingContext(actionsFlow = actions, coroutineScope = sourceScope),
            batchSize = 20,
        )

        // Act
        actions.emit(BatchAction.Reload(requestParams = PolymarketSearchConfig(query = "boom")))
        advanceUntilIdle()

        // Assert
        assertThat(batchFlow.state.value.status)
            .isInstanceOf(PaginationStatus.InitialLoadingError::class.java)
        coVerify(exactly = 1) { api.searchEvents(walletId = WALLET_ID, query = "boom", limit = 20, page = 1) }
        sourceScope.cancel()
    }

    /**
     * A scope for the batch source, driven by the scheduler of the test. Deliberately NOT [TestScope.backgroundScope]:
     * its tasks carry the background marker, which [advanceUntilIdle] does not run. The job is detached so the
     * source's never-completing collectors do not keep [runTest] waiting; cancel the scope at the end of the test.
     */
    private fun TestScope.testSourceScope(): CoroutineScope = CoroutineScope(coroutineContext + Job())

    @Test
    fun `GIVEN the event is gone WHEN getEvent THEN returns left not found`() = runTest {
        // Arrange
        coEvery { api.getEvent(walletId = WALLET_ID, eventId = "event-1") } returns httpError(code = Code.NOT_FOUND, body = null)

        // Act
        val result = repository.getEvent(userWalletId = userWalletId, eventId = "event-1")

        // Assert
        assertThat(result).isEqualTo(PolymarketEventError.NotFound.left())
    }

    @Test
    fun `GIVEN stored wallet WHEN getWalletStatusByWalletId THEN maps to domain state`() = runTest {
        // Arrange
        coEvery { api.getWalletStatusByWalletId(walletIdHeader = WALLET_ID, walletId = WALLET_ID) } returns
            ApiResponse.Success(PolymarketWalletStatusResponse(depositWalletAddress = DW, status = "DEPLOYED"))

        // Act
        val result = repository.getWalletStatusByWalletId(walletId = WALLET_ID)

        // Assert
        assertThat(result).isEqualTo(PolymarketWalletState(DW, PolymarketWalletStatus.DEPLOYED).right())
    }

    @Test
    fun `GIVEN a wallet id WHEN getWalletStatusByWalletId THEN it is both the lookup key and the wallet-id header`() =
        runTest {
            // Arrange
            coEvery { api.getWalletStatusByWalletId(walletIdHeader = any(), walletId = any()) } returns
                ApiResponse.Success(PolymarketWalletStatusResponse(depositWalletAddress = DW, status = "DEPLOYED"))

            // Act
            repository.getWalletStatusByWalletId(walletId = WALLET_ID)

            // Assert
            coVerify(exactly = 1) { api.getWalletStatusByWalletId(walletIdHeader = WALLET_ID, walletId = WALLET_ID) }
        }

    @Test
    fun `GIVEN unknown status string WHEN getWalletStatusByWalletId THEN maps to UNKNOWN`() = runTest {
        // Arrange
        coEvery { api.getWalletStatusByWalletId(walletIdHeader = WALLET_ID, walletId = WALLET_ID) } returns
            ApiResponse.Success(PolymarketWalletStatusResponse(depositWalletAddress = null, status = "SOME_FUTURE_STATE"))

        // Act
        val result = repository.getWalletStatusByWalletId(walletId = WALLET_ID)

        // Assert
        assertThat(result).isEqualTo(PolymarketWalletState(null, PolymarketWalletStatus.UNKNOWN).right())
    }

    @Test
    fun `GIVEN 409 WHEN getWalletStatusByWalletId THEN WalletNotDeployed error (delegated to resolver)`() = runTest {
        // Arrange
        coEvery { api.getWalletStatusByWalletId(walletIdHeader = WALLET_ID, walletId = WALLET_ID) } returns httpError(Code.CONFLICT, body = null)

        // Act
        val result = repository.getWalletStatusByWalletId(walletId = WALLET_ID)

        // Assert
        assertThat(result).isEqualTo(PolymarketWalletError.WalletNotDeployed.left())
    }

    @Test
    fun `GIVEN network exception WHEN getWalletStatusByWalletId THEN Network error`() = runTest {
        // Arrange
        coEvery { api.getWalletStatusByWalletId(walletIdHeader = WALLET_ID, walletId = WALLET_ID) } returns networkError()

        // Act
        val result = repository.getWalletStatusByWalletId(walletId = WALLET_ID)

        // Assert
        assertThat(result).isEqualTo(PolymarketWalletError.Network.left())
    }

    @Test
    fun `GIVEN cancellation WHEN getWalletStatusByWalletId THEN it propagates and is not mapped to a domain error`() = runTest {
        // Arrange
        coEvery { api.getWalletStatusByWalletId(walletIdHeader = WALLET_ID, walletId = WALLET_ID) } throws CancellationException("cancelled")

        // Act
        val thrown = runCatching { repository.getWalletStatusByWalletId(walletId = WALLET_ID) }.exceptionOrNull()

        // Assert
        assertThat(thrown).isInstanceOf(CancellationException::class.java)
    }

    @Test
    fun `GIVEN a deployed wallet WHEN getWalletStatus by owner THEN looks up the owner with the wallet-id header`() =
        runTest {
            // Arrange
            coEvery { api.getWalletStatus(walletId = WALLET_ID, ownerAddress = OWNER) } returns
                ApiResponse.Success(PolymarketWalletStatusResponse(depositWalletAddress = DW, status = "DEPLOYED"))

            // Act
            val result = repository.getWalletStatus(userWalletId = userWalletId, ownerAddress = OWNER)

            // Assert
            assertThat(result).isEqualTo(PolymarketWalletState(DW, PolymarketWalletStatus.DEPLOYED).right())
            coVerify(exactly = 1) { api.getWalletStatus(walletId = WALLET_ID, ownerAddress = OWNER) }
        }

    @Test
    fun `GIVEN accepted WHEN deployWallet THEN maps operation status`() = runTest {
        // Arrange
        val request = slot<PolymarketWalletDeployRequest>()
        coEvery { api.deployWallet(walletId = WALLET_ID, request = capture(request)) } returns
            ApiResponse.Success(PolymarketWalletOperationResponse(status = "DEPLOYMENT_IN_PROGRESS"))

        // Act
        val result = repository.deployWallet(
            ownerAddress = OWNER,
            walletId = WALLET_ID,
            depositWalletAddress = "0xDeF0000000000000000000000000000000000002",
        )

        // Assert
        assertThat(result).isEqualTo(PolymarketWalletStatus.DEPLOYMENT_IN_PROGRESS.right())
        assertThat(request.captured.ownerAddress).isEqualTo(OWNER)
        assertThat(request.captured.walletId).isEqualTo(WALLET_ID)
        assertThat(request.captured.depositWalletAddress).isEqualTo("0xDeF0000000000000000000000000000000000002")
    }

    @Test
    fun `GIVEN signed batch WHEN submitApprovals THEN sends converted request and maps status`() = runTest {
        // Arrange
        val requestSlot = slot<PolymarketWalletApprovalsRequest>()
        coEvery { api.submitApprovals(walletId = WALLET_ID, request = capture(requestSlot)) } returns
            ApiResponse.Success(PolymarketWalletOperationResponse(status = "READY_TO_TRADE"))
        val batch = PolymarketApprovalsBatch(
            ownerAddress = OWNER,
            depositWalletAddress = DW,
            nonce = "0",
            deadline = "1752346200",
            calls = listOf(PolymarketApprovalCall(target = "0xToken", value = "0", data = "0x095ea7b3")),
            signature = "0xbatchSig",
        )

        // Act
        val result = repository.submitApprovals(userWalletId = userWalletId, batch = batch)

        // Assert
        assertThat(result).isEqualTo(PolymarketWalletStatus.READY_TO_TRADE.right())
        val sent = requestSlot.captured
        assertThat(sent.ownerAddress).isEqualTo(OWNER)
        assertThat(sent.depositWalletAddress).isEqualTo(DW)
        assertThat(sent.nonce).isEqualTo("0")
        assertThat(sent.calls).hasSize(1)
        assertThat(sent.calls.first().data).isEqualTo("0x095ea7b3")
        assertThat(sent.signature).isEqualTo("0xbatchSig")
    }

    @ParameterizedTest
    @ValueSource(booleans = [true, false])
    fun `GIVEN geoblock response WHEN checkGeoblock THEN returns its blocked flag`(isBlocked: Boolean) = runTest {
        // Arrange
        coEvery { geoApi.getGeoblock() } returns ApiResponse.Success(PolymarketGeoblockResponse(blocked = isBlocked))
        val expected = if (isBlocked) PolymarketGeoblock.BLOCKED else PolymarketGeoblock.ALLOWED

        // Act
        val actual = repository.checkGeoblock()

        // Assert
        assertThat(actual).isEqualTo(expected.right())
    }

    @Test
    fun `GIVEN geoblock body that does not decode WHEN checkGeoblock THEN returns unrecognized response`() = runTest {
        // Arrange
        coEvery { geoApi.getGeoblock() } returns unknownError(SerializationException("Unexpected JSON token"))

        // Act
        val actual = repository.checkGeoblock()

        // Assert
        assertThat(actual).isEqualTo(PolymarketGeoblock.UNRECOGNIZED_RESPONSE.right())
    }

    @Test
    fun `GIVEN geo api unknown error not from decoding WHEN checkGeoblock THEN returns left no internet`() = runTest {
        // Arrange
        coEvery { geoApi.getGeoblock() } returns unknownError(IllegalStateException("boom"))

        // Act
        val actual = repository.checkGeoblock()

        // Assert
        assertEitherLeft(actual, DataError.NetworkError.NoInternetConnection())
    }

    @Test
    fun `GIVEN geo api network error WHEN checkGeoblock THEN returns no response`() = runTest {
        // Arrange
        coEvery { geoApi.getGeoblock() } returns networkError()

        // Act
        val actual = repository.checkGeoblock()

        // Assert
        assertThat(actual).isEqualTo(PolymarketGeoblock.NO_RESPONSE.right())
    }

    @Test
    fun `GIVEN geo api timeout WHEN checkGeoblock THEN returns no response`() = runTest {
        // Arrange
        coEvery { geoApi.getGeoblock() } returns timeoutError()

        // Act
        val actual = repository.checkGeoblock()

        // Assert
        assertThat(actual).isEqualTo(PolymarketGeoblock.NO_RESPONSE.right())
    }

    @Test
    fun `GIVEN geo api server error WHEN checkGeoblock THEN returns left no internet`() = runTest {
        // Arrange
        coEvery { geoApi.getGeoblock() } returns httpError(Code.INTERNAL_SERVER_ERROR, body = "<html>oops</html>")

        // Act
        val actual = repository.checkGeoblock()

        // Assert
        assertEitherLeft(actual, DataError.NetworkError.NoInternetConnection())
    }

    @Test
    fun `GIVEN nonce string WHEN getRelayerNonce THEN returns right BigInteger`() = runTest {
        // Arrange
        coEvery { relayerApi.getNonce(OWNER, "WALLET") } returns ApiResponse.Success(PolymarketNonceResponse(nonce = "7"))

        // Act
        val actual = repository.getRelayerNonce(OWNER)

        // Assert
        assertThat(actual).isEqualTo(BigInteger("7").right())
    }

    @Test
    fun `GIVEN relayer throws WHEN getRelayerNonce THEN returns left no internet`() = runTest {
        // Arrange
        coEvery { relayerApi.getNonce(OWNER, "WALLET") } returns networkError()

        // Act
        val actual = repository.getRelayerNonce(OWNER)

        // Assert
        assertEitherLeft(actual, DataError.NetworkError.NoInternetConnection())
    }

    @Test
    fun `GIVEN malformed nonce WHEN getRelayerNonce THEN returns left no internet`() = runTest {
        // Arrange
        coEvery { relayerApi.getNonce(OWNER, "WALLET") } returns
            ApiResponse.Success(PolymarketNonceResponse(nonce = "not-a-number"))

        // Act
        val actual = repository.getRelayerNonce(OWNER)

        // Assert
        assertEitherLeft(actual, DataError.NetworkError.NoInternetConnection())
    }

    @Test
    fun `GIVEN api key response WHEN deriveApiCredentials THEN returns right credentials`() = runTest {
        // Arrange
        coEvery { clobApi.deriveApiKey(HEADERS.toMap()) } returns
            ApiResponse.Success(PolymarketApiKeyResponse(apiKey = "k", secret = "s", passphrase = "p"))

        // Act
        val actual = repository.deriveApiCredentials(HEADERS)

        // Assert
        assertThat(actual).isEqualTo(PolymarketApiCredentials(apiKey = "k", secret = "s", passphrase = "p").right())
    }

    @Test
    fun `GIVEN 404 WHEN deriveApiCredentials THEN returns left KeyNotFound`() = runTest {
        // Arrange
        coEvery { clobApi.deriveApiKey(HEADERS.toMap()) } returns httpError(Code.NOT_FOUND, body = null)

        // Act
        val actual = repository.deriveApiCredentials(HEADERS)

        // Assert
        assertThat(actual).isEqualTo(PolymarketAuthError.KeyNotFound.left())
    }

    @Test
    fun `GIVEN api key response WHEN createApiCredentials THEN returns right credentials`() = runTest {
        // Arrange
        coEvery { clobApi.createApiKey(HEADERS.toMap()) } returns
            ApiResponse.Success(PolymarketApiKeyResponse(apiKey = "k", secret = "s", passphrase = "p"))

        // Act
        val actual = repository.createApiCredentials(HEADERS)

        // Assert
        assertThat(actual).isEqualTo(PolymarketApiCredentials(apiKey = "k", secret = "s", passphrase = "p").right())
    }

    @Test
    fun `GIVEN credentials WHEN syncBalanceAllowance THEN signs the path without query and sends the fixed params`() =
        runTest {
            // Arrange
            val headers = slot<Map<String, String>>()
            val assetType = slot<String>()
            val signatureType = slot<Int>()
            val tokenId = slot<String?>()
            coEvery {
                clobApi.updateBalanceAllowance(
                    capture(headers),
                    capture(assetType),
                    capture(signatureType),
                    captureNullable(tokenId),
                )
            } returns ApiResponse.Success(Unit)

            // Act
            val result = repository.syncBalanceAllowance(
                ownerAddress = OWNER,
                credentials = SYNC_CREDENTIALS,
                asset = PolymarketClobAsset.Collateral,
            )

            // Assert
            assertThat(result).isEqualTo(Unit.right())
            assertThat(assetType.captured).isEqualTo("COLLATERAL")
            assertThat(signatureType.captured).isEqualTo(3)
            assertThat(tokenId.captured).isNull()
            assertThat(headers.captured["POLY_ADDRESS"]).isEqualTo(OWNER)
            assertThat(headers.captured["POLY_API_KEY"]).isEqualTo(SYNC_CREDENTIALS.apiKey)
            assertThat(headers.captured["POLY_PASSPHRASE"]).isEqualTo(SYNC_CREDENTIALS.passphrase)
            val timestamp = headers.captured.getValue("POLY_TIMESTAMP")
            assertThat(headers.captured["POLY_SIGNATURE"])
                .isEqualTo(hmac(timestamp + "GET" + "/balance-allowance/update"))
            val nowSeconds = System.currentTimeMillis() / 1_000L
            assertThat(timestamp.toLong()).isAtLeast(nowSeconds - TIMESTAMP_TOLERANCE_SECONDS)
            assertThat(timestamp.toLong()).isAtMost(nowSeconds + TIMESTAMP_TOLERANCE_SECONDS)
        }

    @Test
    fun `GIVEN a signed order WHEN placeOrder THEN the signature covers exactly the bytes that are sent`() =
        runTest {
            // Arrange
            val headers = slot<Map<String, String>>()
            val body = slot<RequestBody>()
            coEvery { clobApi.placeOrder(capture(headers), capture(body)) } returns
                ApiResponse.Success(placeOrderResponse())

            // Act
            val result = repository.placeOrder(
                identity = OWNER_IDENTITY,
                signedOrder = signedOrder(),
            )

            // Assert
            assertThat(result.isRight()).isTrue()
            val sent = Buffer().also { body.captured.writeTo(it) }.readUtf8()
            val timestamp = headers.captured.getValue("POLY_TIMESTAMP")
            assertThat(headers.captured["POLY_SIGNATURE"]).isEqualTo(hmac(timestamp + "POST" + "/order" + sent))
            assertThat(sent).contains(""""orderType":"FAK"""")
            assertThat(sent).contains(""""owner":"k"""")
        }

    @Test
    fun `GIVEN a session identity WHEN placeOrder THEN the session key authenticates and owns the order`() = runTest {
        // Arrange
        val headers = slot<Map<String, String>>()
        val body = slot<RequestBody>()
        coEvery { clobApi.placeOrder(capture(headers), capture(body)) } returns ApiResponse.Success(placeOrderResponse())

        // Act
        val result = repository.placeOrder(
            identity = SESSION_IDENTITY,
            signedOrder = signedOrder(signature = sessionSignature()),
        )

        // Assert
        assertThat(result.isRight()).isTrue()
        val sent = Buffer().also { body.captured.writeTo(it) }.readUtf8()
        assertThat(headers.captured["POLY_ADDRESS"]).isEqualTo(SESSION_KEY)
        assertThat(headers.captured["POLY_API_KEY"]).isEqualTo(SESSION_IDENTITY.credentials.apiKey)
        assertThat(sent).contains(""""owner":"session-k"""")
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class PlaceOrderSigner {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN a signature that is not of the placing identity WHEN placeOrder THEN nothing is sent`(
            model: ForeignSignatureModel,
        ) = runTest {
            // Act
            val result = repository.placeOrder(
                identity = model.identity,
                signedOrder = signedOrder(signature = model.signature),
            )

            // Assert
            assertThat(result.leftOrNull()).isInstanceOf(PredictionPlaceOrderError.NotSent::class.java)
            coVerify(exactly = 0) { clobApi.placeOrder(any(), any()) }
        }

        private fun provideTestModels() = listOf(
            ForeignSignatureModel(identity = OWNER_IDENTITY, signature = sessionSignature()),
            ForeignSignatureModel(identity = SESSION_IDENTITY, signature = standardExchangeSignature()),
            ForeignSignatureModel(
                identity = SESSION_IDENTITY,
                signature = sessionSignature(sessionKey = "0x01d0000000000000000000000000000000000009"),
            ),
        )
    }

    @Test
    fun `GIVEN a session identity WHEN getOrder THEN reads the order as the session key`() = runTest {
        // Arrange
        val headers = slot<Map<String, String>>()
        coEvery { clobApi.getOrder(capture(headers), ORDER_ID) } returns httpError(code = Code.NOT_FOUND, body = null)

        // Act
        repository.getOrder(identity = SESSION_IDENTITY, orderId = ORDER_ID)

        // Assert
        assertThat(headers.captured["POLY_ADDRESS"]).isEqualTo(SESSION_KEY)
        assertThat(headers.captured["POLY_API_KEY"]).isEqualTo(SESSION_IDENTITY.credentials.apiKey)
    }

    @Test
    fun `GIVEN no connection WHEN placeOrder THEN the order is not sent`() = runTest {
        // Arrange
        every { networkConnectionManager.isOnlineSync } returns false

        // Act
        val result = repository.placeOrder(
            identity = OWNER_IDENTITY,
            signedOrder = signedOrder(),
        )
        every { networkConnectionManager.isOnlineSync } returns true

        // Assert
        assertThat(result.leftOrNull()).isEqualTo(PredictionPlaceOrderError.NoConnection)
        coVerify(exactly = 0) { clobApi.placeOrder(any(), any()) }
    }

    @Test
    fun `GIVEN a timeout WHEN placeOrder THEN the outcome is ambiguous rather than failed`() = runTest {
        // Arrange
        coEvery { clobApi.placeOrder(any(), any()) } returns timeoutError()

        // Act
        val result = repository.placeOrder(
            identity = OWNER_IDENTITY,
            signedOrder = signedOrder(),
        )

        // Assert
        assertThat(result).isEqualTo(
            PredictionPlaceOrderError.Ambiguous(
                detail = ApiResponseError.TimeoutException().message,
                orderHash = SDK_ORDER_HASH,
            ).left(),
        )
    }

    @Test
    fun `GIVEN an order that cannot be hashed WHEN placeOrder THEN nothing is sent`() = runTest {
        // Act
        val result = repository.placeOrder(
            identity = OWNER_IDENTITY,
            signedOrder = signedOrder().let { it.copy(order = it.order.copy(maker = "0xMaker")) },
        )

        // Assert
        assertThat(result.leftOrNull()).isInstanceOf(PredictionPlaceOrderError.NotSent::class.java)
        coVerify(exactly = 0) { clobApi.placeOrder(any(), any()) }
    }

    @Test
    fun `GIVEN an order signed for the other exchange WHEN placeOrder THEN nothing is sent`() = runTest {
        // Arrange
        val standardExchangeOrder = signedOrder(
            signature = standardExchangeSignature(),
            domain = PolymarketExchangeDomain.NEG_RISK_CTF,
        )

        // Act
        val result = repository.placeOrder(
            identity = OWNER_IDENTITY,
            signedOrder = standardExchangeOrder,
        )

        // Assert
        assertThat(result.leftOrNull()).isInstanceOf(PredictionPlaceOrderError.NotSent::class.java)
        coVerify(exactly = 0) { clobApi.placeOrder(any(), any()) }
    }

    @Test
    fun `GIVEN a refusal inside a 2xx WHEN placeOrder THEN it is a rejection and not a result`() = runTest {
        // Arrange
        coEvery { clobApi.placeOrder(any(), any()) } returns ApiResponse.Success(
            placeOrderResponse(isSuccess = false, errorMessage = "not enough balance"),
        )

        // Act
        val result = repository.placeOrder(
            identity = OWNER_IDENTITY,
            signedOrder = signedOrder(),
        )

        // Assert
        assertThat(result.leftOrNull())
            .isEqualTo(PredictionPlaceOrderError.Rejected(detail = "not enough balance"))
    }

    @Test
    fun `GIVEN an order awaiting its match inside a 2xx WHEN placeOrder THEN its outcome is unknown`() = runTest {
        // Arrange
        coEvery { clobApi.placeOrder(any(), any()) } returns ApiResponse.Success(
            placeOrderResponse(isSuccess = false, errorMessage = "order match delayed due to market conditions"),
        )

        // Act
        val result = repository.placeOrder(
            identity = OWNER_IDENTITY,
            signedOrder = signedOrder(),
        )

        // Assert
        assertThat(result.leftOrNull()).isEqualTo(
            PredictionPlaceOrderError.Ambiguous(
                detail = "order match delayed due to market conditions",
                orderHash = SDK_ORDER_HASH,
            ),
        )
    }

    @Test
    fun `GIVEN a 5xx WHEN placeOrder THEN the outcome is ambiguous rather than retryable`() = runTest {
        // Arrange
        coEvery { clobApi.placeOrder(any(), any()) } returns
            httpError(code = Code.INTERNAL_SERVER_ERROR, body = "upstream timeout")

        // Act
        val result = repository.placeOrder(
            identity = OWNER_IDENTITY,
            signedOrder = signedOrder(),
        )

        // Assert
        assertThat(result).isEqualTo(
            PredictionPlaceOrderError.Ambiguous(detail = "upstream timeout", orderHash = SDK_ORDER_HASH).left(),
        )
    }

    @Test
    fun `GIVEN a filled response WHEN placeOrder THEN the fill amounts come from the exchange`() = runTest {
        // Arrange
        coEvery { clobApi.placeOrder(any(), any()) } returns ApiResponse.Success(
            placeOrderResponse(status = "matched", makingAmount = "36.00", takingAmount = "48.97959"),
        )

        // Act
        val result = repository.placeOrder(
            identity = OWNER_IDENTITY,
            signedOrder = signedOrder(),
        )

        // Assert
        assertThat(result).isEqualTo(
            PredictionPlaceOrderResult(
                isSuccess = true,
                orderId = "0xorder",
                status = "matched",
                makingAmount = BigDecimal("36.00"),
                takingAmount = BigDecimal("48.97959"),
                transactionHashes = listOf("0xtx"),
                errorMessage = null,
            ).right(),
        )
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class SyncSharesBalance {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN shares of a versioned market WHEN syncBalanceAllowance THEN sends the token under its asset type`(
            model: SharesAssetTypeModel,
        ) = runTest {
            // Arrange
            val assetType = slot<String>()
            val tokenId = slot<String?>()
            coEvery {
                clobApi.updateBalanceAllowance(any(), capture(assetType), any(), captureNullable(tokenId))
            } returns ApiResponse.Success(Unit)

            // Act
            val result = repository.syncBalanceAllowance(
                ownerAddress = OWNER,
                credentials = SYNC_CREDENTIALS,
                asset = PolymarketClobAsset.Shares(tokenId = "777", version = model.version),
            )

            // Assert
            assertThat(result).isEqualTo(Unit.right())
            assertThat(assetType.captured).isEqualTo(model.expectedAssetType)
            assertThat(tokenId.captured).isEqualTo("777")
        }

        private fun provideTestModels() = listOf(
            SharesAssetTypeModel(version = PolymarketMarketVersion.V1, expectedAssetType = "CONDITIONAL"),
            SharesAssetTypeModel(version = PolymarketMarketVersion.V2, expectedAssetType = "CONDITIONAL-V2"),
        )
    }

    data class SharesAssetTypeModel(val version: PolymarketMarketVersion, val expectedAssetType: String)

    @Test
    fun `GIVEN shares of an unknown market version WHEN syncBalanceAllowance THEN fails without calling the api`() =
        runTest {
            // Act
            val result = repository.syncBalanceAllowance(
                ownerAddress = OWNER,
                credentials = SYNC_CREDENTIALS,
                asset = PolymarketClobAsset.Shares(tokenId = "777", version = PolymarketMarketVersion.UNKNOWN),
            )

            // Assert
            assertThat(result.leftOrNull()).isInstanceOf(PolymarketAuthError.Unknown::class.java)
            coVerify(exactly = 0) { clobApi.updateBalanceAllowance(any(), any(), any(), any()) }
        }

    @Test
    fun `GIVEN a 401 WHEN syncBalanceAllowance THEN maps to InvalidSignature`() = runTest {
        // Arrange
        coEvery { clobApi.updateBalanceAllowance(any(), any(), any(), any()) } returns
            httpError(Code.UNAUTHORIZED, body = null)

        // Act
        val result = repository.syncBalanceAllowance(
            ownerAddress = OWNER,
            credentials = SYNC_CREDENTIALS,
            asset = PolymarketClobAsset.Collateral,
        )

        // Assert
        assertThat(result).isEqualTo(PolymarketAuthError.InvalidSignature.left())
    }

    @Test
    fun `GIVEN a secret with non-url-safe base64 characters WHEN syncBalanceAllowance THEN returns Unknown without calling the api`() =
        runTest {
            // Arrange
            val credentials = SYNC_CREDENTIALS.copy(secret = "abc+def/==")

            // Act
            val result = repository.syncBalanceAllowance(
                ownerAddress = OWNER,
                credentials = credentials,
                asset = PolymarketClobAsset.Collateral,
            )

            // Assert
            val error = result.leftOrNull() as? PolymarketAuthError.Unknown
            assertThat(error).isNotNull()
            assertThat(error?.httpCode).isNull()
            assertThat(error?.detail).isNotNull()
            coVerify(exactly = 0) { clobApi.updateBalanceAllowance(any(), any(), any(), any()) }
        }

    @Test
    fun `GIVEN an empty secret WHEN syncBalanceAllowance THEN returns Unknown without calling the api`() = runTest {
        // Arrange
        val credentials = SYNC_CREDENTIALS.copy(secret = "")

        // Act
        val result = repository.syncBalanceAllowance(
            ownerAddress = OWNER,
            credentials = credentials,
            asset = PolymarketClobAsset.Collateral,
        )

        // Assert
        val error = result.leftOrNull() as? PolymarketAuthError.Unknown
        assertThat(error).isNotNull()
        assertThat(error?.httpCode).isNull()
        assertThat(error?.detail).isNotNull()
        coVerify(exactly = 0) { clobApi.updateBalanceAllowance(any(), any(), any(), any()) }
    }

    @Test
    fun `GIVEN credentials WHEN getOrder THEN signs the path with the id and reads the fill`() = runTest {
        // Arrange
        val headers = slot<Map<String, String>>()
        coEvery { clobApi.getOrder(capture(headers), ORDER_ID) } returns ApiResponse.Success(
            PolymarketOrderResponse(
                id = ORDER_ID,
                status = "MATCHED",
                price = "0.148",
                originalSize = "6.75675",
                sizeMatched = "6.993007",
            ),
        )

        // Act
        val result = repository.getOrder(identity = OWNER_IDENTITY, orderId = ORDER_ID)

        // Assert
        assertThat(result).isEqualTo(
            PredictionOrderState(
                status = PredictionOrderStatus.Matched,
                price = BigDecimal("0.148"),
                originalSize = BigDecimal("6.75675"),
                sizeMatched = BigDecimal("6.993007"),
            ).right(),
        )
        val timestamp = headers.captured.getValue("POLY_TIMESTAMP")
        assertThat(headers.captured["POLY_SIGNATURE"]).isEqualTo(hmac(timestamp + "GET" + "/data/order/" + ORDER_ID))
    }

    @Test
    fun `GIVEN the book does not know the id WHEN getOrder THEN reports not found`() = runTest {
        // Arrange
        coEvery { clobApi.getOrder(any(), ORDER_ID) } returns httpError(code = Code.NOT_FOUND, body = "order not found")

        // Act
        val result = repository.getOrder(identity = OWNER_IDENTITY, orderId = ORDER_ID)

        // Assert
        assertThat(result).isEqualTo(PredictionOrderStateError.NotFound.left())
    }

    @Test
    fun `GIVEN a 200 without an order WHEN getOrder THEN reports not found`() = runTest {
        // Arrange
        coEvery { clobApi.getOrder(any(), ORDER_ID) } returns httpError(code = Code.OK, body = null)

        // Act
        val result = repository.getOrder(identity = OWNER_IDENTITY, orderId = ORDER_ID)

        // Assert
        assertThat(result).isEqualTo(PredictionOrderStateError.NotFound.left())
    }

    @Test
    fun `GIVEN refused credentials WHEN getOrder THEN reports unauthorized with the body`() = runTest {
        // Arrange
        coEvery { clobApi.getOrder(any(), ORDER_ID) } returns httpError(code = Code.UNAUTHORIZED, body = "bad sig")

        // Act
        val result = repository.getOrder(identity = OWNER_IDENTITY, orderId = ORDER_ID)

        // Assert
        assertThat(result).isEqualTo(PredictionOrderStateError.Unauthorized(detail = "bad sig").left())
    }

    @Test
    fun `GIVEN a timeout WHEN getOrder THEN reports a timeout apart from other failures`() = runTest {
        // Arrange
        coEvery { clobApi.getOrder(any(), ORDER_ID) } returns timeoutError()

        // Act
        val result = repository.getOrder(identity = OWNER_IDENTITY, orderId = ORDER_ID)

        // Assert
        assertThat(result).isEqualTo(PredictionOrderStateError.Timeout.left())
    }

    @Test
    fun `GIVEN a 5xx WHEN getOrder THEN reports unknown with the code`() = runTest {
        // Arrange
        coEvery { clobApi.getOrder(any(), ORDER_ID) } returns
            httpError(code = Code.INTERNAL_SERVER_ERROR, body = "upstream")

        // Act
        val result = repository.getOrder(identity = OWNER_IDENTITY, orderId = ORDER_ID)

        // Assert
        assertThat(result).isEqualTo(PredictionOrderStateError.Unknown(httpCode = 500, detail = "upstream").left())
    }

    internal data class PriceModel(
        val side: PredictionOrderSide,
        val price: String,
        val expected: Either<PredictionPriceError, BigDecimal>,
    ) {
        override fun toString(): String = "$side answers $price"
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class GetPrice {

        @ParameterizedTest
        @ProvideTestModels
        fun getPrice(model: PriceModel) = runTest {
            // Arrange
            coEvery { clobApi.getPrice(tokenId = ASSET_ID, side = model.side.name) } returns
                ApiResponse.Success(PolymarketPriceResponse(price = model.price))

            // Act
            val result = repository.getPrice(assetId = ASSET_ID, side = model.side)

            // Assert
            assertThat(result).isEqualTo(model.expected)
        }

        private fun provideTestModels() = listOf(
            PriceModel(
                side = PredictionOrderSide.BUY,
                price = "0",
                expected = PredictionPriceError.EmptyBook.left(),
            ),
            PriceModel(
                side = PredictionOrderSide.BUY,
                price = "0.000",
                expected = PredictionPriceError.EmptyBook.left(),
            ),
            PriceModel(
                side = PredictionOrderSide.SELL,
                price = "1",
                expected = PredictionPriceError.EmptyBook.left(),
            ),
            PriceModel(
                side = PredictionOrderSide.SELL,
                price = "1.000",
                expected = PredictionPriceError.EmptyBook.left(),
            ),
            PriceModel(
                side = PredictionOrderSide.BUY,
                price = "0.001",
                expected = BigDecimal("0.001").right(),
            ),
            PriceModel(
                side = PredictionOrderSide.SELL,
                price = "0.999",
                expected = BigDecimal("0.999").right(),
            ),
            PriceModel(
                side = PredictionOrderSide.BUY,
                price = "1",
                expected = BigDecimal("1").right(),
            ),
            PriceModel(
                side = PredictionOrderSide.SELL,
                price = "0",
                expected = BigDecimal("0").right(),
            ),
        )

        @Test
        fun `GIVEN an unreadable price WHEN getPrice THEN reports unknown`() = runTest {
            // Arrange
            coEvery { clobApi.getPrice(tokenId = ASSET_ID, side = any()) } returns
                ApiResponse.Success(PolymarketPriceResponse(price = "not a number"))

            // Act
            val result = repository.getPrice(assetId = ASSET_ID, side = PredictionOrderSide.BUY)

            // Assert
            assertThat(result.leftOrNull()).isInstanceOf(PredictionPriceError.Unknown::class.java)
        }

        @Test
        fun `GIVEN no orderbook WHEN getPrice THEN reports a closed market apart from an empty book`() = runTest {
            // Arrange
            coEvery { clobApi.getPrice(tokenId = ASSET_ID, side = any()) } returns
                httpError(code = Code.NOT_FOUND, body = null)

            // Act
            val result = repository.getPrice(assetId = ASSET_ID, side = PredictionOrderSide.BUY)

            // Assert
            assertThat(result).isEqualTo(PredictionPriceError.MarketClosed.left())
        }
    }

    @Nested
    inner class GetPrices {

        @ParameterizedTest
        @ValueSource(strings = ["0", "0.000"])
        fun `GIVEN empty bids WHEN fetched THEN BUY is sent and one remains a valid price`(emptyPrice: String) = runTest {
            // Arrange
            coEvery { clobApi.getPrices(any()) } returns ApiResponse.Success(
                mapOf("empty" to mapOf("BUY" to emptyPrice), "one" to mapOf("BUY" to "1")),
            )

            // Act
            val result = repository.getPrices(listOf("empty", "one"), PredictionOrderSide.BUY)

            // Assert
            assertThat(result.getOrNull()).containsExactly("empty", null, "one", BigDecimal.ONE)
            coVerify(exactly = 1) {
                clobApi.getPrices(listOf(PolymarketPriceRequest("empty", "BUY"), PolymarketPriceRequest("one", "BUY")))
            }
        }

        @Test
        fun `GIVEN duplicate assets exceeding a batch WHEN fetched THEN unique requests stay within the limit`() = runTest {
            // Arrange
            val assetIds = (0..500).map(Int::toString)
            val batches = mutableListOf<List<PolymarketPriceRequest>>()
            coEvery { clobApi.getPrices(capture(batches)) } answers {
                ApiResponse.Success(
                    firstArg<List<PolymarketPriceRequest>>().associate { it.tokenId to mapOf("SELL" to "0.42") },
                )
            }

            // Act
            val result = repository.getPrices(assetIds + assetIds, PredictionOrderSide.SELL)

            // Assert
            assertThat(batches.map { it.size }).containsExactly(500, 1).inOrder()
            assertThat(batches.flatten().map { it.tokenId }).containsExactlyElementsIn(assetIds).inOrder()
            assertThat(batches.flatten().map { it.side }.toSet()).containsExactly("SELL")
            assertThat(result.getOrNull()?.size).isEqualTo(501)
        }

        @Test
        fun `GIVEN missing and empty asks WHEN fetched THEN unavailable prices remain distinct from zero`() = runTest {
            // Arrange
            coEvery { clobApi.getPrices(any()) } returns ApiResponse.Success(
                mapOf(
                    "priced" to mapOf("BUY" to "0.10", "SELL" to "0.420"),
                    "empty" to mapOf("SELL" to "1.000"),
                    "wrong-side" to mapOf("BUY" to "0.10"),
                    "zero" to mapOf("SELL" to "0"),
                    "extra" to mapOf("SELL" to "0.50"),
                ),
            )

            // Act
            val result = repository.getPrices(
                listOf("priced", "empty", "missing", "wrong-side", "zero"), PredictionOrderSide.SELL,
            )

            // Assert
            assertThat(result.getOrNull()).containsExactly(
                "priced", BigDecimal("0.420"), "empty", null, "missing", null, "wrong-side", null,
                "zero", BigDecimal.ZERO,
            )
        }

        @Test
        fun `GIVEN no assets WHEN fetched THEN no request is sent`() = runTest {
            // Act
            val result = repository.getPrices(emptyList(), PredictionOrderSide.SELL)

            // Assert
            assertThat(result.getOrNull()).isEmpty()
            coVerify(exactly = 0) { clobApi.getPrices(any()) }
        }

        @Test
        fun `GIVEN blank asset WHEN fetched THEN entire input is rejected before network`() = runTest {
            // Act
            val result = repository.getPrices(listOf("valid", " "), PredictionOrderSide.SELL)

            // Assert
            assertThat(result).isEqualTo(PredictionPriceError.InvalidAsset.left())
            coVerify(exactly = 0) { clobApi.getPrices(any()) }
        }

        @ParameterizedTest
        @ValueSource(strings = ["not a price", "-0.1", "1.1"])
        fun `GIVEN malformed price WHEN fetched THEN result reports parsing failure`(price: String) = runTest {
            // Arrange
            coEvery { clobApi.getPrices(any()) } returns ApiResponse.Success(mapOf("asset" to mapOf("SELL" to price)))

            // Act
            val result = repository.getPrices(listOf("asset"), PredictionOrderSide.SELL)

            // Assert
            assertThat(result.leftOrNull()).isInstanceOf(PredictionPriceError.Unknown::class.java)
        }

        @Test
        fun `GIVEN failed middle batch WHEN fetched THEN partial snapshot is not returned or retried individually`() = runTest {
            // Arrange
            coEvery { clobApi.getPrices(any()) } returnsMany listOf(
                ApiResponse.Success(emptyMap()),
                httpError(code = Code.NOT_FOUND, body = "missing book"),
            )

            // Act
            val result = repository.getPrices((0..1000).map(Int::toString), PredictionOrderSide.SELL)

            // Assert
            assertThat(result).isEqualTo(PredictionPriceError.Unknown(404, "missing book").left())
            coVerify(exactly = 2) { clobApi.getPrices(any()) }
            coVerify(exactly = 0) { clobApi.getPrice(any(), any()) }
        }

        @Test
        fun `GIVEN transport timeout WHEN fetched THEN network failure is preserved`() = runTest {
            // Arrange
            coEvery { clobApi.getPrices(any()) } returns timeoutError()

            // Act
            val result = repository.getPrices(listOf("asset"), PredictionOrderSide.SELL)

            // Assert
            assertThat(result).isEqualTo(PredictionPriceError.Network.left())
        }

        @Test
        fun `GIVEN cancellation WHEN fetching a batch THEN cancellation propagates`() = runTest {
            // Arrange
            val cancellation = CancellationException("left the screen")
            coEvery { clobApi.getPrices(any()) } throws cancellation

            // Act
            val result = runCatching { repository.getPrices(listOf("asset"), PredictionOrderSide.SELL) }

            // Assert
            assertThat(result.exceptionOrNull()).isSameInstanceAs(cancellation)
        }
    }

    @Test
    fun `GIVEN credentials WHEN getBalanceAllowance THEN signs the read path and converts the base units`() = runTest {
        // Arrange
        val headers = slot<Map<String, String>>()
        val assetType = slot<String>()
        val signatureType = slot<Int>()
        coEvery {
            clobApi.getBalanceAllowance(capture(headers), capture(assetType), capture(signatureType))
        } returns ApiResponse.Success(
            PolymarketBalanceAllowanceResponse(balance = "12340000", allowances = mapOf(SPENDER to "1000000")),
        )

        // Act
        val result = repository.getBalanceAllowance(ownerAddress = OWNER, credentials = SYNC_CREDENTIALS)

        // Assert
        assertThat(result).isEqualTo(
            PolymarketBalanceAllowance(balance = BigDecimal("12.34"), allowances = mapOf(SPENDER to BigDecimal("1"))).right(),
        )
        assertThat(assetType.captured).isEqualTo("COLLATERAL")
        assertThat(signatureType.captured).isEqualTo(3)
        val timestamp = headers.captured.getValue("POLY_TIMESTAMP")
        assertThat(headers.captured["POLY_SIGNATURE"]).isEqualTo(hmac(timestamp + "GET" + "/balance-allowance"))
    }

    @Test
    fun `GIVEN no allowance reported WHEN getBalanceAllowance THEN leaves it absent rather than zero`() = runTest {
        // Arrange
        coEvery { clobApi.getBalanceAllowance(any(), any(), any()) } returns ApiResponse.Success(
            PolymarketBalanceAllowanceResponse(balance = "12340000", allowances = null),
        )

        // Act
        val result = repository.getBalanceAllowance(ownerAddress = OWNER, credentials = SYNC_CREDENTIALS)

        // Assert
        assertThat(result).isEqualTo(
            PolymarketBalanceAllowance(balance = BigDecimal("12.34"), allowances = null).right(),
        )
    }

    @Test
    fun `GIVEN an empty wallet WHEN getBalanceAllowance THEN the balance equals zero rather than merely scaling to it`() =
        runTest {
            // Arrange
            coEvery { clobApi.getBalanceAllowance(any(), any(), any()) } returns ApiResponse.Success(
                PolymarketBalanceAllowanceResponse(balance = "0", allowances = mapOf(SPENDER to "1000000000")),
            )

            // Act
            val result = repository.getBalanceAllowance(ownerAddress = OWNER, credentials = SYNC_CREDENTIALS)

            // Assert
            assertThat(result).isEqualTo(
                PolymarketBalanceAllowance(
                    balance = BigDecimal.ZERO,
                    allowances = mapOf(SPENDER to BigDecimal("1000")),
                ).right(),
            )
        }

    @Test
    fun `GIVEN a spender with no allowance WHEN getBalanceAllowance THEN the zero survives as itself`() = runTest {
        // Arrange
        coEvery { clobApi.getBalanceAllowance(any(), any(), any()) } returns ApiResponse.Success(
            PolymarketBalanceAllowanceResponse(
                balance = "2950011",
                allowances = mapOf(SPENDER to "1000000000", "0xD91E80cF" to "0"),
            ),
        )

        // Act
        val result = repository.getBalanceAllowance(ownerAddress = OWNER, credentials = SYNC_CREDENTIALS)

        // Assert
        assertThat(result.getOrNull()?.allowances)
            .containsExactly(SPENDER, BigDecimal("1000"), "0xd91e80cf", BigDecimal.ZERO)
    }

    @Test
    fun `GIVEN an unparsable balance WHEN getBalanceAllowance THEN returns Unknown instead of a wrong amount`() =
        runTest {
            // Arrange
            coEvery { clobApi.getBalanceAllowance(any(), any(), any()) } returns ApiResponse.Success(
                PolymarketBalanceAllowanceResponse(balance = "not-a-number", allowances = null),
            )

            // Act
            val result = repository.getBalanceAllowance(ownerAddress = OWNER, credentials = SYNC_CREDENTIALS)

            // Assert
            assertThat(result.leftOrNull()).isInstanceOf(PolymarketAuthError.Unknown::class.java)
        }

    @Test
    fun `GIVEN a 401 WHEN getBalanceAllowance THEN maps to InvalidSignature`() = runTest {
        // Arrange
        coEvery { clobApi.getBalanceAllowance(any(), any(), any()) } returns httpError(Code.UNAUTHORIZED, body = null)

        // Act
        val result = repository.getBalanceAllowance(ownerAddress = OWNER, credentials = SYNC_CREDENTIALS)

        // Assert
        assertThat(result).isEqualTo(PolymarketAuthError.InvalidSignature.left())
    }

    private fun hmac(message: String): String {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(JavaBase64.getUrlDecoder().decode(SYNC_CREDENTIALS.secret), "HmacSHA256"))
        return JavaBase64.getUrlEncoder().encodeToString(mac.doFinal(message.toByteArray(Charsets.UTF_8)))
    }

    @Test
    fun `GIVEN a priced quote WHEN getOrderQuote THEN the figures arrive as the exchange stated them`() = runTest {
        // Arrange
        coEvery { api.getOrderQuote(walletId = WALLET_ID, request = any()) } returns ApiResponse.Success(quoteResponse())

        // Act
        val result = repository.getOrderQuote(userWalletId = userWalletId, request = quoteRequest())

        // Assert
        val quote = result.getOrNull()!!
        assertThat(quote.status).isEqualTo(PredictionQuoteStatus.FULL)
        assertThat(quote.shares).isEqualTo(BigDecimal("40.81632"))
        assertThat(quote.notional).isEqualTo(BigDecimal("2.00"))
        assertThat(quote.total).isEqualTo(BigDecimal("2.05000"))
        assertThat(quote.worstCasePrice).isEqualTo(BigDecimal("0.049"))
        assertThat(quote.isLive).isFalse()
    }

    @Test
    fun `GIVEN an unreadable amount WHEN getOrderQuote THEN it fails instead of escaping as an exception`() =
        runTest {
            // Arrange — safeApiCall recovers a raise, not a throw, so an unparsable figure would otherwise
            coEvery { api.getOrderQuote(walletId = WALLET_ID, request = any()) } returns
                ApiResponse.Success(quoteResponse(shares = "not-a-number"))

            // Act
            val result = repository.getOrderQuote(userWalletId = userWalletId, request = quoteRequest())

            // Assert
            assertThat(result.leftOrNull()).isInstanceOf(PredictionOrderQuoteError.Unknown::class.java)
        }

    @Test
    fun `GIVEN a quote request WHEN getOrderQuote THEN the market and the outcome are sent as asked`() = runTest {
        // Arrange
        val body = slot<PolymarketOrderQuoteRequest>()
        coEvery { api.getOrderQuote(walletId = WALLET_ID, request = capture(body)) } returns ApiResponse.Success(quoteResponse())

        // Act
        repository.getOrderQuote(userWalletId = userWalletId, request = quoteRequest())

        // Assert — a swapped market and outcome would quote the opposite bet instead of failing
        assertThat(body.captured.marketId).isEqualTo("2944989")
        assertThat(body.captured.assetId).isEqualTo("1116047")
    }

    @Test
    fun `GIVEN a refusal from the endpoint WHEN getOrderQuote THEN the status survives for the poller`() = runTest {
        // Arrange — a deterministic 400 repeats on every tick, unlike a transient 5xx
        coEvery { api.getOrderQuote(walletId = WALLET_ID, request = any()) } returns httpError(Code.BAD_REQUEST, body = "bad amount")

        // Act
        val result = repository.getOrderQuote(userWalletId = userWalletId, request = quoteRequest())

        // Assert
        assertThat(result.leftOrNull())
            .isEqualTo(PredictionOrderQuoteError.Unknown(httpCode = 400, detail = "bad amount"))
    }

    @Test
    fun `GIVEN an unclassifiable failure WHEN getOrderQuote THEN its cause is carried`() = runTest {
        // Arrange
        coEvery { api.getOrderQuote(walletId = WALLET_ID, request = any()) } returns
            (ApiResponse.Error(ApiResponseError.UnknownException(IllegalStateException("boom"))) as ApiResponse<PolymarketOrderQuoteResponse>)

        // Act
        val result = repository.getOrderQuote(userWalletId = userWalletId, request = quoteRequest())

        // Assert
        assertThat(result.leftOrNull()).isEqualTo(PredictionOrderQuoteError.Unknown(httpCode = null, detail = "boom"))
    }

    @Test
    fun `GIVEN no connection WHEN getOrderQuote THEN the failure keeps its kind`() = runTest {
        // Arrange
        coEvery { api.getOrderQuote(walletId = WALLET_ID, request = any()) } returns networkError()

        // Act
        val result = repository.getOrderQuote(userWalletId = userWalletId, request = quoteRequest())

        // Assert
        assertThat(result.leftOrNull()).isEqualTo(PredictionOrderQuoteError.Network)
    }

    @Test
    fun `GIVEN 403 WALLET_NOT_AUTHORIZED WHEN getOrderQuote THEN reports WalletNotAuthorized`() = runTest {
        // Arrange
        coEvery { api.getOrderQuote(walletId = WALLET_ID, request = any()) } returns
            httpError(Code.FORBIDDEN, body = WALLET_NOT_AUTHORIZED_BODY)

        // Act
        val result = repository.getOrderQuote(userWalletId = userWalletId, request = quoteRequest())

        // Assert
        assertThat(result.leftOrNull()).isEqualTo(PredictionOrderQuoteError.WalletNotAuthorized)
    }

    @Test
    fun `GIVEN 403 without a code WHEN getOrderQuote THEN it stays unknown with the status`() = runTest {
        // Arrange
        coEvery { api.getOrderQuote(walletId = WALLET_ID, request = any()) } returns
            httpError(Code.FORBIDDEN, body = "forbidden")

        // Act
        val result = repository.getOrderQuote(userWalletId = userWalletId, request = quoteRequest())

        // Assert
        assertThat(result.leftOrNull())
            .isEqualTo(PredictionOrderQuoteError.Unknown(httpCode = 403, detail = "forbidden"))
    }

    @Suppress("UNCHECKED_CAST")
    private fun <T : Any> unknownError(cause: Throwable): ApiResponse<T> =
        ApiResponse.Error(ApiResponseError.UnknownException(cause)) as ApiResponse<T>

    @Suppress("UNCHECKED_CAST")
    private fun <T : Any> httpError(code: Code, body: String?): ApiResponse<T> =
        ApiResponse.Error(
            ApiResponseError.HttpException(code = code, message = "error", errorBody = body),
        ) as ApiResponse<T>

    @Suppress("UNCHECKED_CAST")
    private fun <T : Any> networkError(): ApiResponse<T> =
        ApiResponse.Error(ApiResponseError.NetworkException()) as ApiResponse<T>

    @Suppress("UNCHECKED_CAST")
    private fun <T : Any> timeoutError(): ApiResponse<T> =
        ApiResponse.Error(ApiResponseError.TimeoutException()) as ApiResponse<T>

    data class ForeignSignatureModel(val identity: PolymarketClobIdentity, val signature: String)

    private companion object {
        const val WALLET_NOT_AUTHORIZED_BODY = """{"status":403,"code":"WALLET_NOT_AUTHORIZED"}"""
        const val SPENDER = "0xe111180000d2663c0091e4f400237545b87b996b"
        const val TIMESTAMP_TOLERANCE_SECONDS = 60L
        const val OWNER = "0xAbC0000000000000000000000000000000000001"
        const val SESSION_KEY = "0x5e55000000000000000000000000000000000002"
        const val ORDER_ID = "0x6b2e"
        const val ASSET_ID = "1116047"
        const val DEVICE_NOW_MILLIS = 1_787_000_000_000L
        const val SERVER_DATE = "Thu, 17 Sep 2026 12:34:51 GMT"
        const val SERVER_NOW_MILLIS = 1_789_648_491_000L
        const val WALLET_ID = "7CE25DC32EF792CFC32380007A4172F5B64F67E4F91D37F14B351A76DAFA33DA"
        const val BUILDER_CODE = "0x0000000000000000000000000000000000000000000000000000000000000001"
        const val DW = "0xDEf0000000000000000000000000000000000002"
        val HEADERS = PolymarketL1Headers(address = "0xabc", signature = "0xsig", timestamp = "1700", nonce = "0")
        fun quoteRequest() = PredictionOrderQuoteRequest(
            marketId = "2944989",
            assetId = "1116047",
            side = PredictionOrderSide.BUY,
            amount = BigDecimal("2"),
            slippagePercent = BigDecimal("3"),
        )

        fun quoteResponse(
            shares: String = "40.81632",
            status: String = "FULL",
            notional: String = "2.00",
            worstCasePrice: String = "0.049",
            total: String = "2.05000",
        ) = PolymarketOrderQuoteResponse(
            status = status,
            side = "BUY",
            shares = shares,
            notional = notional,
            expectedExecutionAmount = "41.66666",
            averagePrice = "0.048",
            worstCasePrice = worstCasePrice,
            fees = PolymarketOrderQuoteFeesResponse(market = "0.00000", builder = "0.05000", total = "0.05000"),
            total = total,
            builderCode = "0xbuilder",
            minOrderSize = "5",
            minOrderAmount = "1",
            tickSize = "0.001",
            isLive = false,
        )

        fun standardExchangeSignature(): String = "0x" + "11".repeat(n = 65) +
            PolymarketOrderTypedDataBuilder.domainSeparator(PolymarketExchangeDomain.CTF)
                .joinToString(separator = "") { byte -> "%02x".format(byte) }

        fun sessionSignature(sessionKey: String = SESSION_KEY): String = PolymarketSessionKeyEnvelope
            .wrap(depositWalletSignature = standardExchangeSignature(), sessionKeyAddress = sessionKey)
            .getOrNull()!!

        fun signedOrder(
            signature: String = standardExchangeSignature(),
            salt: Long = 1_234_567_890L,
            domain: PolymarketExchangeDomain = PolymarketExchangeDomain.CTF,
        ): PredictionSignedOrder =
            PredictionSignedOrder(
            order = PredictionOrder(
                salt = salt,
                maker = "0x5a057dc6394196fba51d84457da3fb8fa241fc20",
                signer = "0x5a057dc6394196fba51d84457da3fb8fa241fc20",
                tokenId = BigInteger("1116017998421700000000000000000000000000000000000000000000000000047"),
                makerAmount = BigInteger("72000000"),
                takerAmount = BigInteger("97959180"),
                side = PredictionOrderSide.BUY,
                signatureType = 3,
                timestampMillis = 1_787_300_000_000L,
                metadata = "0x0000000000000000000000000000000000000000000000000000000000000000",
                builder = "0x00000000000000000000000000000000000000000000000000000000000000aa",
            ),
            signature = signature,
            domain = domain,
        )

        fun placeOrderResponse(
            status: String? = "live",
            makingAmount: String? = null,
            takingAmount: String? = null,
            isSuccess: Boolean = true,
            errorMessage: String? = null,
        ): PolymarketPlaceOrderResponse = PolymarketPlaceOrderResponse(
            isSuccess = isSuccess,
            orderId = "0xorder",
            status = status,
            makingAmount = makingAmount,
            takingAmount = takingAmount,
            transactionHashes = listOf("0xtx"),
            errorMessage = errorMessage,
        )

        const val SDK_ORDER_HASH = "0xa7fea8aa10e918a92ce2cc90c2c02715659dd5e75514be976d33b86fb434955a"

        val SYNC_CREDENTIALS = PolymarketApiCredentials(
            apiKey = "k",
            secret = "AAECAwQFBgcICQoLDA0ODxAREhMUFRYXGBkaGxwdHh8=",
            passphrase = "p",
        )
        val OWNER_IDENTITY = PolymarketClobIdentity.Owner(address = OWNER, credentials = SYNC_CREDENTIALS)
        val SESSION_IDENTITY = PolymarketClobIdentity.Session(
            address = SESSION_KEY,
            credentials = SYNC_CREDENTIALS.copy(apiKey = "session-k"),
        )

        val EVENT_DTO = PolymarketEventDto(
            eventId = "event-id",
            slug = "event-slug",
            title = "Event title",
            description = "Event description",
            polymarketRulesUrl = "https://polymarket.com/rules",
            icon = null,
            image = null,
            status = "active",
            startDate = null,
            endDate = null,
            volume = null,
            volume24hr = null,
            liquidity = null,
            totalMarketsCount = 0,
            isNegRisk = false,
            isLive = false,
            displayMode = "plain_markets",
            markets = emptyList(),
        )
    }
}