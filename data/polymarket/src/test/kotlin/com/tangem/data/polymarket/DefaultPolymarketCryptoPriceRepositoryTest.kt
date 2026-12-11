package com.tangem.data.polymarket

import com.google.common.truth.Truth.assertThat
import com.tangem.core.remote.response.ApiResponse
import com.tangem.core.remote.response.ApiResponseError
import com.tangem.core.socket.SocketState
import com.tangem.data.polymarket.price.DefaultPolymarketPriceCredentialsSource
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.polymarket.PolymarketCredentialsStore
import com.tangem.domain.polymarket.model.PolymarketApiCredentials
import com.tangem.domain.polymarket.model.PolymarketCryptoPriceFeed
import com.tangem.domain.polymarket.model.PolymarketCryptoPricePoint
import com.tangem.domain.polymarket.model.PolymarketCryptoPriceSeries
import com.tangem.domain.polymarket.model.PolymarketCryptoPriceSeries.Status
import com.tangem.grow.datasource.polymarket.PolymarketApi
import com.tangem.grow.datasource.polymarket.models.PolymarketConfigurationResponse
import com.tangem.grow.datasource.polymarket.socket.PolymarketPriceAuthDto
import com.tangem.grow.datasource.polymarket.socket.PolymarketPriceFeedKey
import com.tangem.grow.datasource.polymarket.socket.PolymarketPriceMessageDto
import com.tangem.grow.datasource.polymarket.socket.PolymarketPriceSubscriptions
import com.tangem.test.core.ProvideTestModels
import com.tangem.test.core.TestAppCoroutineScope
import com.tangem.test.core.createTestingCoroutineDispatcherProvider
import io.mockk.Called
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import java.math.BigDecimal

@OptIn(ExperimentalCoroutinesApi::class)
internal class DefaultPolymarketCryptoPriceRepositoryTest {

    private val subscriptions: PolymarketPriceSubscriptions = mockk(relaxUnitFun = true)
    private val credentialsStore: PolymarketCredentialsStore = mockk()
    private val polymarketApi: PolymarketApi = mockk()
    private val messages = MutableSharedFlow<PolymarketPriceMessageDto>()
    private val states = MutableStateFlow<SocketState>(SocketState.Idle)
    private val isStored = MutableStateFlow(true)

    @BeforeEach
    fun setup() {
        every { subscriptions.observe(any()) } returns messages
        every { subscriptions.observeState(any()) } returns states
        every { credentialsStore.hasCredentials(WALLET) } returns isStored
        coEvery { credentialsStore.get(WALLET) } returns PolymarketApiCredentials("key", "secret", "pass")
        coEvery { polymarketApi.getConfiguration(WALLET.stringValue) } returns configSuccess(CHAINLINK_KEY)
    }

    @Test
    fun `GIVEN stored credentials WHEN prices are collected THEN the socket is authorized and the series grows`() =
        runTest {
            // Arrange
            val configurationSource = createConfigurationSource()
            val credentialsSource = createCredentialsSource(configurationSource)
            val repository = createRepository(credentialsSource, configurationSource)
            val values = mutableListOf<PolymarketCryptoPriceSeries>()
            backgroundScope.launch { repository.observePrices(WALLET, FEED).toList(values) }
            runCurrent()
            val authorization = credentialsSource.authorization.value

            // Act
            messages.emit(snapshot(1_000.0 to "1.5", 2_000.0 to "2.5"))
            runCurrent()
            messages.emit(tick(timestamp = 3_000.0, value = "3.5"))
            runCurrent()
            messages.emit(tick(timestamp = 3_000.0, value = "9.9"))
            runCurrent()

            // Assert
            assertThat(authorization).isEqualTo(
                PolymarketPriceAuthDto.Authorization(
                    credentials = PolymarketPriceAuthDto.Credentials("key", "secret", "pass"),
                    chainlinkApiKey = CHAINLINK_KEY,
                ),
            )
            assertThat(values).containsExactly(
                PolymarketCryptoPriceSeries(),
                live(point(1_000, "1.5"), point(2_000, "2.5")),
                live(point(1_000, "1.5"), point(2_000, "2.5"), point(3_000, "3.5")),
            ).inOrder()
            verify(exactly = 0) { subscriptions.resubscribe(any()) }
        }

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN feed WHEN prices are collected THEN its stream is observed`(model: FeedModel) = runTest {
        // Act
        backgroundScope.launch { createRepository().observePrices(WALLET, model.feed).collect {} }
        runCurrent()

        // Assert
        verify(exactly = 1) { subscriptions.observe(model.expected) }
        verify(exactly = 1) { subscriptions.observeState(model.expected) }
    }

    @Test
    fun `GIVEN stream that is already observed WHEN prices are collected THEN its snapshot is asked for once`() =
        runTest {
            // Arrange
            val values = mutableListOf<PolymarketCryptoPriceSeries>()
            backgroundScope.launch { createRepository().observePrices(WALLET, FEED).toList(values) }
            runCurrent()

            // Act
            messages.emit(tick(timestamp = 1_000.0, value = "unreadable"))
            runCurrent()
            messages.emit(tick(timestamp = 2_000.0, value = "2.5"))
            runCurrent()
            messages.emit(tick(timestamp = 3_000.0, value = "3.5"))
            runCurrent()
            messages.emit(snapshot(1_000.0 to "1.0", 2_000.0 to "2.0", 3_000.0 to "3.0"))
            runCurrent()

            // Assert
            verify(exactly = 1) { subscriptions.resubscribe(KEY) }
            assertThat(values.last()).isEqualTo(live(point(1_000, "1.0"), point(2_000, "2.0"), point(3_000, "3.0")))
        }

    @Test
    fun `GIVEN no credentials WHEN prices are collected THEN the series is unavailable and the socket untouched`() =
        runTest {
            // Arrange
            isStored.value = false
            val configurationSource = createConfigurationSource()
            val credentialsSource = createCredentialsSource(configurationSource)
            val repository = createRepository(credentialsSource, configurationSource)
            val values = mutableListOf<PolymarketCryptoPriceSeries>()

            // Act
            backgroundScope.launch { repository.observePrices(WALLET, FEED).toList(values) }
            runCurrent()

            // Assert
            assertThat(values).containsExactly(PolymarketCryptoPriceSeries(status = Status.UNAVAILABLE))
            assertThat(credentialsSource.authorization.value).isNull()
            verify { subscriptions wasNot Called }
        }

    @Test
    fun `GIVEN disabled Chainlink key WHEN Chainlink TWAP, mixed-case Chainlink, or TWAP non-Chainlink is collected THEN socket is not opened`() =
        runTest {
            // Arrange
            coEvery { polymarketApi.getConfiguration(WALLET.stringValue) } returns configSuccess(null)
            val legacySpot = PolymarketCryptoPriceFeed(
                channel = "price.crypto",
                symbol = "ethusd",
                provider = "Chainlink",
                windowSeconds = null,
            )
            val twapNonChainlink = PolymarketCryptoPriceFeed(
                channel = "price.crypto.twap",
                symbol = "btcusd",
                provider = "other",
                windowSeconds = 60,
            )
            val twapValues = mutableListOf<PolymarketCryptoPriceSeries>()
            val spotValues = mutableListOf<PolymarketCryptoPriceSeries>()
            val otherTwapValues = mutableListOf<PolymarketCryptoPriceSeries>()
            val repository = createRepository()

            // Act
            backgroundScope.launch { repository.observePrices(WALLET, FEED).toList(twapValues) }
            backgroundScope.launch { repository.observePrices(WALLET, legacySpot).toList(spotValues) }
            backgroundScope.launch { repository.observePrices(WALLET, twapNonChainlink).toList(otherTwapValues) }
            runCurrent()

            // Assert
            assertThat(twapValues).containsExactly(PolymarketCryptoPriceSeries(status = Status.UNAVAILABLE))
            assertThat(spotValues).containsExactly(PolymarketCryptoPriceSeries(status = Status.UNAVAILABLE))
            assertThat(otherTwapValues).containsExactly(PolymarketCryptoPriceSeries(status = Status.UNAVAILABLE))
            verify { subscriptions wasNot Called }
        }

    @Test
    fun `GIVEN enabled Chainlink key WHEN Binance feed is collected THEN first authorization includes Chainlink key`() =
        runTest {
            // Arrange
            val configurationSource = createConfigurationSource()
            val credentialsSource = createCredentialsSource(configurationSource)
            val repository = createRepository(credentialsSource, configurationSource)

            // Act
            backgroundScope.launch { repository.observePrices(WALLET, BINANCE_FEED).collect {} }
            runCurrent()

            // Assert
            assertThat(credentialsSource.authorization.value).isEqualTo(
                PolymarketPriceAuthDto.Authorization(
                    credentials = PolymarketPriceAuthDto.Credentials("key", "secret", "pass"),
                    chainlinkApiKey = CHAINLINK_KEY,
                ),
            )
            verify(exactly = 1) { subscriptions.observe(BINANCE_KEY) }
        }

    @Test
    fun `GIVEN failing configuration WHEN Binance feed is collected THEN socket opens without Chainlink key`() =
        runTest {
            // Arrange
            coEvery { polymarketApi.getConfiguration(WALLET.stringValue) } returns networkError()
            val configurationSource = createConfigurationSource()
            val credentialsSource = createCredentialsSource(configurationSource)
            val repository = createRepository(credentialsSource, configurationSource)

            // Act
            backgroundScope.launch { repository.observePrices(WALLET, BINANCE_FEED).collect {} }
            runCurrent()

            // Assert
            assertThat(credentialsSource.authorization.value).isEqualTo(
                PolymarketPriceAuthDto.Authorization(
                    credentials = PolymarketPriceAuthDto.Credentials("key", "secret", "pass"),
                    chainlinkApiKey = null,
                ),
            )
            verify(exactly = 1) { subscriptions.observe(BINANCE_KEY) }
        }

    @Test
    fun `GIVEN chainlink_key_required error WHEN refresh returns a new key THEN series stays connecting and turns live on snapshot`() =
        runTest {
            // Arrange
            coEvery { polymarketApi.getConfiguration(WALLET.stringValue) } returnsMany listOf(
                configSuccess(CHAINLINK_KEY),
                configSuccess("cl-key-rotated"),
            )
            val configurationSource = createConfigurationSource()
            val credentialsSource = createCredentialsSource(configurationSource)
            val repository = createRepository(credentialsSource, configurationSource)
            val values = mutableListOf<PolymarketCryptoPriceSeries>()
            backgroundScope.launch { repository.observePrices(WALLET, FEED).toList(values) }
            runCurrent()

            // Act
            messages.emit(chainlinkKeyRequired(FEED.channel))
            runCurrent()
            messages.emit(snapshot(1_000.0 to "2.5"))
            runCurrent()

            // Assert
            assertThat(credentialsSource.authorization.value?.chainlinkApiKey).isEqualTo("cl-key-rotated")
            assertThat(values).containsExactly(
                PolymarketCryptoPriceSeries(),
                live(point(1_000, "2.5")),
            ).inOrder()
            coVerify(exactly = 2) { polymarketApi.getConfiguration(WALLET.stringValue) }
        }

    @Test
    fun `GIVEN chainlink_key_required error WHEN refresh returns same key THEN series becomes unavailable`() =
        runTest {
            // Arrange
            coEvery { polymarketApi.getConfiguration(WALLET.stringValue) } returnsMany listOf(
                configSuccess(CHAINLINK_KEY),
                configSuccess(CHAINLINK_KEY),
            )
            val values = mutableListOf<PolymarketCryptoPriceSeries>()
            backgroundScope.launch { createRepository().observePrices(WALLET, FEED).toList(values) }
            runCurrent()

            // Act
            messages.emit(chainlinkKeyRequired(FEED.channel))
            runCurrent()

            // Assert
            assertThat(values.last()).isEqualTo(PolymarketCryptoPriceSeries(status = Status.UNAVAILABLE))
            coVerify(exactly = 2) { polymarketApi.getConfiguration(WALLET.stringValue) }
        }

    @Test
    fun `GIVEN rotated key still rejected WHEN second chainlink_key_required arrives THEN no extra refresh and series is unavailable`() =
        runTest {
            // Arrange
            coEvery { polymarketApi.getConfiguration(WALLET.stringValue) } returnsMany listOf(
                configSuccess(CHAINLINK_KEY),
                configSuccess("cl-key-rotated"),
            )
            val values = mutableListOf<PolymarketCryptoPriceSeries>()
            backgroundScope.launch { createRepository().observePrices(WALLET, FEED).toList(values) }
            runCurrent()

            // Act
            messages.emit(chainlinkKeyRequired(FEED.channel))
            runCurrent()
            messages.emit(chainlinkKeyRequired(FEED.channel))
            runCurrent()

            // Assert
            assertThat(values).containsExactly(
                PolymarketCryptoPriceSeries(),
                PolymarketCryptoPriceSeries(status = Status.UNAVAILABLE),
            ).inOrder()
            coVerify(exactly = 2) { polymarketApi.getConfiguration(WALLET.stringValue) }
        }

    @Test
    fun `GIVEN chainlink_key_required error WHEN refresh returns null kill-switch THEN collector unsubscribes and becomes unavailable`() =
        runTest {
            // Arrange
            coEvery { polymarketApi.getConfiguration(WALLET.stringValue) } returnsMany listOf(
                configSuccess(CHAINLINK_KEY),
                configSuccess(null),
            )
            val configurationSource = createConfigurationSource()
            val credentialsSource = createCredentialsSource(configurationSource)
            val repository = createRepository(credentialsSource, configurationSource)
            val values = mutableListOf<PolymarketCryptoPriceSeries>()
            backgroundScope.launch { repository.observePrices(WALLET, FEED).toList(values) }
            runCurrent()

            // Act
            messages.emit(chainlinkKeyRequired(FEED.channel))
            runCurrent()

            // Assert
            assertThat(values.last()).isEqualTo(PolymarketCryptoPriceSeries(status = Status.UNAVAILABLE))
            assertThat(messages.subscriptionCount.value).isEqualTo(0)
            coVerify(exactly = 2) { polymarketApi.getConfiguration(WALLET.stringValue) }
        }

    @Test
    fun `GIVEN chainlink_key_required error WHEN refresh fails with network error THEN series becomes unavailable`() =
        runTest {
            // Arrange
            coEvery { polymarketApi.getConfiguration(WALLET.stringValue) } returnsMany listOf(
                configSuccess(CHAINLINK_KEY),
                networkError(),
            )
            val values = mutableListOf<PolymarketCryptoPriceSeries>()
            backgroundScope.launch { createRepository().observePrices(WALLET, FEED).toList(values) }
            runCurrent()

            // Act
            messages.emit(chainlinkKeyRequired(FEED.channel))
            runCurrent()

            // Assert
            assertThat(values.last()).isEqualTo(PolymarketCryptoPriceSeries(status = Status.UNAVAILABLE))
            coVerify(exactly = 2) { polymarketApi.getConfiguration(WALLET.stringValue) }
        }

    @Test
    fun `GIVEN Binance feed on shared channel WHEN chainlink_key_required arrives THEN error is ignored without refresh`() =
        runTest {
            // Arrange
            val values = mutableListOf<PolymarketCryptoPriceSeries>()
            backgroundScope.launch { createRepository().observePrices(WALLET, BINANCE_FEED).toList(values) }
            runCurrent()
            messages.emit(snapshot(1_000.0 to "1.5"))
            runCurrent()

            // Act
            messages.emit(chainlinkKeyRequired(BINANCE_FEED.channel))
            runCurrent()

            // Assert
            assertThat(values).containsExactly(
                PolymarketCryptoPriceSeries(),
                live(point(1_000, "1.5")),
            ).inOrder()
            coVerify(exactly = 1) { polymarketApi.getConfiguration(WALLET.stringValue) }
        }

    @Test
    fun `GIVEN two concurrent Chainlink collectors WHEN chainlink_key_required arrives THEN refresh runs once and neither flickers`() =
        runTest {
            // Arrange
            coEvery { polymarketApi.getConfiguration(WALLET.stringValue) } returnsMany listOf(
                configSuccess(CHAINLINK_KEY),
                configSuccess("cl-key-rotated"),
            )
            val configurationSource = createConfigurationSource()
            val credentialsSource = createCredentialsSource(configurationSource)
            val repository = createRepository(credentialsSource, configurationSource)
            val firstValues = mutableListOf<PolymarketCryptoPriceSeries>()
            val secondValues = mutableListOf<PolymarketCryptoPriceSeries>()
            backgroundScope.launch { repository.observePrices(WALLET, FEED).toList(firstValues) }
            backgroundScope.launch { repository.observePrices(WALLET, FEED).toList(secondValues) }
            runCurrent()

            // Act
            messages.emit(chainlinkKeyRequired(FEED.channel))
            runCurrent()

            // Assert
            assertThat(firstValues).containsExactly(PolymarketCryptoPriceSeries())
            assertThat(secondValues).containsExactly(PolymarketCryptoPriceSeries())
            assertThat(credentialsSource.authorization.value?.chainlinkApiKey).isEqualTo("cl-key-rotated")
            coVerify(exactly = 2) { polymarketApi.getConfiguration(WALLET.stringValue) }
        }

    @Test
    fun `GIVEN Chainlink collector waiting on disabled key WHEN key is later enabled THEN collector opens socket`() =
        runTest {
            // Arrange
            coEvery { polymarketApi.getConfiguration(WALLET.stringValue) } returnsMany listOf(
                configSuccess(null),
                configSuccess(CHAINLINK_KEY),
            )
            val configurationSource = createConfigurationSource()
            val credentialsSource = createCredentialsSource(configurationSource)
            val repository = createRepository(credentialsSource, configurationSource)
            val values = mutableListOf<PolymarketCryptoPriceSeries>()
            backgroundScope.launch { repository.observePrices(WALLET, FEED).toList(values) }
            runCurrent()

            // Act
            configurationSource.refresh(WALLET.stringValue, rejectedKey = null)
            runCurrent()

            // Assert
            assertThat(values).containsExactly(
                PolymarketCryptoPriceSeries(status = Status.UNAVAILABLE),
                PolymarketCryptoPriceSeries(),
            ).inOrder()
            verify(exactly = 1) { subscriptions.observe(KEY) }
        }

    @Test
    fun `GIVEN credentials that cannot be read WHEN prices are collected THEN the series is unavailable`() =
        runTest {
            // Arrange
            coEvery { credentialsStore.get(WALLET) } throws IllegalStateException("keystore")
            val values = mutableListOf<PolymarketCryptoPriceSeries>()

            // Act
            backgroundScope.launch { createRepository().observePrices(WALLET, FEED).toList(values) }
            runCurrent()

            // Assert
            assertThat(values).containsExactly(PolymarketCryptoPriceSeries(status = Status.UNAVAILABLE))
            verify { subscriptions wasNot Called }
        }

    @Test
    fun `GIVEN collected prices WHEN the credentials are removed and stored again THEN the series restarts`() =
        runTest {
            // Arrange
            val values = mutableListOf<PolymarketCryptoPriceSeries>()
            backgroundScope.launch { createRepository().observePrices(WALLET, FEED).toList(values) }
            runCurrent()
            messages.emit(snapshot(1_000.0 to "1.5"))
            runCurrent()

            // Act
            isStored.value = false
            runCurrent()
            isStored.value = true
            runCurrent()

            // Assert
            assertThat(values).containsExactly(
                PolymarketCryptoPriceSeries(),
                live(point(1_000, "1.5")),
                PolymarketCryptoPriceSeries(status = Status.UNAVAILABLE),
                PolymarketCryptoPriceSeries(),
            ).inOrder()
        }

    @Test
    fun `GIVEN collected prices WHEN the socket is stopped THEN the series is unavailable and keeps its points`() =
        runTest {
            // Arrange
            val values = mutableListOf<PolymarketCryptoPriceSeries>()
            backgroundScope.launch { createRepository().observePrices(WALLET, FEED).toList(values) }
            runCurrent()
            messages.emit(snapshot(1_000.0 to "1.5"))
            runCurrent()

            // Act
            states.value = SocketState.Stopped(code = 4001, reason = "")
            runCurrent()

            // Assert
            assertThat(values.last()).isEqualTo(live(point(1_000, "1.5")).copy(status = Status.UNAVAILABLE))
        }

    @Test
    fun `GIVEN collected prices WHEN the server refuses the subscription THEN the series is unavailable`() =
        runTest {
            // Arrange
            val values = mutableListOf<PolymarketCryptoPriceSeries>()
            backgroundScope.launch { createRepository().observePrices(WALLET, FEED).toList(values) }
            runCurrent()

            // Act
            messages.emit(PolymarketPriceMessageDto(op = "error", code = "provider_required", channel = FEED.channel))
            runCurrent()

            // Assert
            assertThat(values.last()).isEqualTo(PolymarketCryptoPriceSeries(status = Status.UNAVAILABLE))
        }

    @Test
    fun `GIVEN live series WHEN network is lost and returns THEN status turns stale and recovers on snapshot`() =
        runTest {
            // Arrange
            val values = mutableListOf<PolymarketCryptoPriceSeries>()
            backgroundScope.launch { createRepository().observePrices(WALLET, FEED).toList(values) }
            runCurrent()
            states.value = SocketState.Connected
            messages.emit(snapshot(1_000.0 to "1.5"))
            runCurrent()

            // Act
            states.value = SocketState.Paused(SocketState.PauseReason.NoNetwork)
            runCurrent()
            val whileOffline = values.last()
            states.value = SocketState.Connected
            messages.emit(snapshot(2_000.0 to "2.0"))
            runCurrent()

            // Assert
            assertThat(whileOffline).isEqualTo(live(point(1_000, "1.5")).copy(status = Status.STALE))
            assertThat(values.last()).isEqualTo(live(point(1_000, "1.5"), point(2_000, "2.0")))
        }

    @Test
    fun `GIVEN live connected stream WHEN silent for ten seconds THEN it resubscribes and turns stale until ticks resume`() =
        runTest {
            // Arrange
            val values = mutableListOf<PolymarketCryptoPriceSeries>()
            backgroundScope.launch { createRepository().observePrices(WALLET, FEED).toList(values) }
            runCurrent()
            states.value = SocketState.Connected
            messages.emit(snapshot(1_000.0 to "1.5"))
            runCurrent()

            // Act
            advanceTimeBy(9_999)
            runCurrent()
            val beforeThreshold = values.last()
            advanceTimeBy(1)
            runCurrent()
            val atThreshold = values.last()
            messages.emit(tick(timestamp = 12_000.0, value = "1.8"))
            runCurrent()

            // Assert
            assertThat(beforeThreshold).isEqualTo(live(point(1_000, "1.5")))
            assertThat(atThreshold).isEqualTo(live(point(1_000, "1.5")).copy(status = Status.STALE))
            assertThat(values.last()).isEqualTo(live(point(1_000, "1.5"), point(12_000, "1.8")))
            verify(exactly = 1) { subscriptions.resubscribe(KEY) }
        }

    @Test
    fun `GIVEN fresh stream WHEN no frame arrives for sixty seconds THEN series turns unavailable`() = runTest {
        // Arrange
        val values = mutableListOf<PolymarketCryptoPriceSeries>()
        backgroundScope.launch { createRepository().observePrices(WALLET, FEED).toList(values) }
        runCurrent()

        // Act
        advanceTimeBy(59_999)
        runCurrent()
        val beforeTimeout = values.last()
        advanceTimeBy(1)
        runCurrent()

        // Assert
        assertThat(beforeTimeout.status).isEqualTo(Status.STALE)
        assertThat(values.last()).isEqualTo(PolymarketCryptoPriceSeries(status = Status.UNAVAILABLE))
    }

    @Test
    fun `GIVEN live stream WHEN auth_invalid arrives once THEN it reconnects once and recovers on snapshot`() =
        runTest {
            // Arrange
            val values = mutableListOf<PolymarketCryptoPriceSeries>()
            backgroundScope.launch { createRepository().observePrices(WALLET, FEED).toList(values) }
            runCurrent()
            messages.emit(snapshot(1_000.0 to "1.5"))
            runCurrent()

            // Act
            messages.emit(PolymarketPriceMessageDto(op = "error", code = "auth_invalid"))
            runCurrent()
            val afterFirstAuthError = values.last()
            messages.emit(snapshot(2_000.0 to "2.5"))
            runCurrent()

            // Assert
            assertThat(afterFirstAuthError).isEqualTo(live(point(1_000, "1.5")))
            assertThat(values.last()).isEqualTo(live(point(1_000, "1.5"), point(2_000, "2.5")))
            verify(exactly = 1) { subscriptions.reconnect() }
            verify(exactly = 0) { subscriptions.invalidateAuth() }
        }

    @Test
    fun `GIVEN live stream WHEN auth retry also fails THEN connection is invalidated, collection stops, and points stay stale`() =
        runTest {
            // Arrange
            val values = mutableListOf<PolymarketCryptoPriceSeries>()
            backgroundScope.launch { createRepository().observePrices(WALLET, FEED).toList(values) }
            runCurrent()
            messages.emit(snapshot(1_000.0 to "1.5"))
            runCurrent()

            // Act
            messages.emit(PolymarketPriceMessageDto(op = "error", code = "auth_invalid"))
            runCurrent()
            messages.emit(PolymarketPriceMessageDto(op = "error", code = "auth_required", channel = FEED.channel))
            runCurrent()

            // Assert
            assertThat(values.last()).isEqualTo(live(point(1_000, "1.5")).copy(status = Status.STALE))
            assertThat(messages.subscriptionCount.value).isEqualTo(0)
            verify(exactly = 1) { subscriptions.reconnect() }
            verify(exactly = 1) { subscriptions.invalidateAuth() }
        }

    @Test
    fun `GIVEN no prices yet WHEN auth retry fails THEN connection is invalidated and series turns unavailable`() =
        runTest {
            // Arrange
            val values = mutableListOf<PolymarketCryptoPriceSeries>()
            backgroundScope.launch { createRepository().observePrices(WALLET, FEED).toList(values) }
            runCurrent()

            // Act
            messages.emit(PolymarketPriceMessageDto(op = "error", code = "auth_invalid"))
            runCurrent()
            messages.emit(PolymarketPriceMessageDto(op = "error", code = "auth_invalid"))
            runCurrent()

            // Assert
            assertThat(values.last()).isEqualTo(PolymarketCryptoPriceSeries(status = Status.UNAVAILABLE))
            assertThat(messages.subscriptionCount.value).isEqualTo(0)
            verify(exactly = 1) { subscriptions.reconnect() }
            verify(exactly = 1) { subscriptions.invalidateAuth() }
        }

    @Test
    fun `GIVEN stale connected stream WHEN resubscribe returns unchanged snapshot THEN it stays stale and escalates to reconnect`() =
        runTest {
            // Arrange
            val values = mutableListOf<PolymarketCryptoPriceSeries>()
            backgroundScope.launch { createRepository().observePrices(WALLET, FEED).toList(values) }
            runCurrent()
            states.value = SocketState.Connected
            messages.emit(snapshot(1_000.0 to "1.5"))
            runCurrent()

            // Act
            advanceTimeBy(10_000)
            runCurrent()
            messages.emit(snapshot(1_000.0 to "1.5"))
            runCurrent()
            val afterUnchangedSnapshot = values.last()
            advanceTimeBy(10_000)
            runCurrent()
            advanceTimeBy(20_000)
            runCurrent()

            // Assert
            assertThat(afterUnchangedSnapshot).isEqualTo(live(point(1_000, "1.5")).copy(status = Status.STALE))
            assertThat(values.last()).isEqualTo(live(point(1_000, "1.5")).copy(status = Status.STALE))
            verify(exactly = 1) { subscriptions.resubscribe(KEY) }
            verify(exactly = 2) { subscriptions.reconnect() }
        }

    @Test
    fun `GIVEN disconnected silent stream WHEN ten seconds pass THEN it turns stale without resubscribe`() = runTest {
        // Arrange
        val values = mutableListOf<PolymarketCryptoPriceSeries>()
        backgroundScope.launch { createRepository().observePrices(WALLET, FEED).toList(values) }
        runCurrent()
        states.value = SocketState.Connected
        messages.emit(snapshot(1_000.0 to "1.5"))
        runCurrent()
        states.value = SocketState.Connecting(attempt = 1)
        runCurrent()

        // Act
        advanceTimeBy(10_000)
        runCurrent()

        // Assert
        assertThat(values.last()).isEqualTo(live(point(1_000, "1.5")).copy(status = Status.STALE))
        verify(exactly = 0) { subscriptions.resubscribe(any()) }
        verify(exactly = 0) { subscriptions.reconnect() }
    }

    @Test
    fun `GIVEN socket stopped with policy violation WHEN reduced THEN auth is not invalidated`() = runTest {
        // Arrange
        val values = mutableListOf<PolymarketCryptoPriceSeries>()
        backgroundScope.launch { createRepository().observePrices(WALLET, FEED).toList(values) }
        runCurrent()

        // Act
        states.value = SocketState.Stopped(code = 4008, reason = "policy")
        runCurrent()

        // Assert
        assertThat(values.last()).isEqualTo(PolymarketCryptoPriceSeries(status = Status.UNAVAILABLE))
        verify(exactly = 0) { subscriptions.invalidateAuth() }
    }

    private fun TestScope.createConfigurationSource() = PolymarketConfigurationSource(
        polymarketApi = polymarketApi,
        dispatchers = createTestingCoroutineDispatcherProvider(),
    )

    private fun TestScope.createRepository(
        credentialsSource: DefaultPolymarketPriceCredentialsSource? = null,
        configurationSource: PolymarketConfigurationSource = createConfigurationSource(),
    ) = DefaultPolymarketCryptoPriceRepository(
        subscriptions = subscriptions,
        credentialsSource = credentialsSource ?: createCredentialsSource(configurationSource),
        credentialsStore = credentialsStore,
        configurationSource = configurationSource,
        dispatchers = createTestingCoroutineDispatcherProvider(),
    )

    /** Watched the way the socket watches its credentials while it has collectors. */
    private fun TestScope.createCredentialsSource(
        configurationSource: PolymarketConfigurationSource,
    ): DefaultPolymarketPriceCredentialsSource {
        val source = DefaultPolymarketPriceCredentialsSource(
            appScope = TestAppCoroutineScope(backgroundScope.coroutineContext),
            configurationSource = configurationSource,
        )
        backgroundScope.launch { source.authorization.collect {} }
        return source
    }

    private fun configSuccess(chainlinkApiKey: String?): ApiResponse<PolymarketConfigurationResponse> =
        ApiResponse.Success(
            PolymarketConfigurationResponse(builderCode = "0x01", chainlinkApiKey = chainlinkApiKey),
        )

    @Suppress("UNCHECKED_CAST")
    private fun networkError(): ApiResponse<PolymarketConfigurationResponse> =
        ApiResponse.Error(ApiResponseError.NetworkException()) as ApiResponse<PolymarketConfigurationResponse>

    private fun chainlinkKeyRequired(channel: String) = PolymarketPriceMessageDto(
        op = PolymarketPriceMessageDto.OP_ERROR,
        code = PolymarketPriceMessageDto.CODE_CHAINLINK_KEY_REQUIRED,
        channel = channel,
    )

    private fun snapshot(vararg points: Pair<Double, String>) = PolymarketPriceMessageDto(
        channel = FEED.channel,
        payload = PolymarketPriceMessageDto.Payload(
            symbol = FEED.symbol,
            points = points.map { (timestamp, value) ->
                PolymarketPriceMessageDto.Point(timestamp = timestamp, fullAccuracyValue = value)
            },
        ),
    )

    private fun tick(timestamp: Double, value: String) = PolymarketPriceMessageDto(
        channel = FEED.channel,
        payload = PolymarketPriceMessageDto.Payload(
            symbol = FEED.symbol,
            timestamp = timestamp,
            fullAccuracyValue = value,
        ),
    )

    private fun point(timestampMillis: Long, price: String) =
        PolymarketCryptoPricePoint(timestampMillis, BigDecimal(price))

    private fun live(vararg points: PolymarketCryptoPricePoint) =
        PolymarketCryptoPriceSeries(points.toList(), Status.LIVE)

    data class FeedModel(val feed: PolymarketCryptoPriceFeed, val expected: PolymarketPriceFeedKey)

    private companion object {
        const val CHAINLINK_KEY = "cl-key"
        val WALLET = UserWalletId("7CE25DC32EF792CFC32380007A4172F5B64F67E4F91D37F14B351A76DAFA33DA")
        val FEED = PolymarketCryptoPriceFeed(
            channel = "price.crypto.twap",
            symbol = "coinusd",
            provider = "chainlink",
            windowSeconds = 60,
        )
        val KEY = PolymarketPriceFeedKey(
            channel = "price.crypto.twap",
            symbol = "coinusd",
            provider = "chainlink",
            windowSeconds = 60,
        )
        val BINANCE_FEED = PolymarketCryptoPriceFeed(
            channel = "price.crypto",
            symbol = "coinusd",
            provider = "binance",
            windowSeconds = null,
        )
        val BINANCE_KEY = PolymarketPriceFeedKey(
            channel = "price.crypto",
            symbol = "coinusd",
            provider = "binance",
        )

        @JvmStatic
        fun provideTestModels() = listOf(
            FeedModel(feed = FEED, expected = KEY),
            FeedModel(feed = BINANCE_FEED, expected = BINANCE_KEY),
        )
    }
}