package com.tangem.features.polymarket.impl.positiondetails.model

import arrow.core.left
import arrow.core.right
import com.google.common.truth.Truth.assertThat
import com.tangem.core.decompose.model.MutableParamsContainer
import com.tangem.core.navigation.Router
import com.tangem.core.decompose.ui.UiMessageSender
import com.tangem.core.ui.components.containers.pullToRefresh.PullToRefreshConfig
import com.tangem.core.ui.ds2.util.TangemPriceChange
import com.tangem.core.ui.extensions.stringReference
import com.tangem.core.ui.message.EventMessage
import com.tangem.core.ui.message.ModalMessage
import com.tangem.domain.balancehiding.GetBalanceHidingSettingsUseCase
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.polymarket.PolymarketPositionsRepository
import com.tangem.domain.polymarket.model.PolymarketAddresses
import com.tangem.domain.polymarket.model.PolymarketPosition
import com.tangem.domain.polymarket.model.PolymarketEvent
import com.tangem.domain.polymarket.model.PolymarketEventError
import com.tangem.domain.polymarket.model.PolymarketMarket
import com.tangem.domain.polymarket.model.PolymarketMatchSport
import com.tangem.domain.polymarket.model.PolymarketSoccerCard
import com.tangem.domain.polymarket.model.PolymarketPositionId
import com.tangem.domain.polymarket.model.PolymarketOutcome
import com.tangem.domain.polymarket.model.PolymarketPositionsError
import com.tangem.domain.polymarket.model.PolymarketResolutionStatus
import com.tangem.domain.polymarket.usecase.DerivePolymarketAddressesUseCase
import com.tangem.domain.polymarket.usecase.GetPolymarketEventUseCase
import com.tangem.domain.polymarket.usecase.GetPolymarketSoccerEventUseCase
import com.tangem.features.polymarket.api.PolymarketFeatureToggles
import com.tangem.features.polymarket.impl.common.PolymarketConst
import com.tangem.features.polymarket.impl.common.PolymarketOutcomeAccent
import com.tangem.features.polymarket.impl.common.PolymarketOutcomePresentation
import com.tangem.features.polymarket.impl.common.analytics.PredictionsAnalytics
import com.tangem.features.polymarket.impl.common.region.PredictionRegionAccess
import com.tangem.features.polymarket.impl.common.region.createPredictionRegionAccess
import com.tangem.features.polymarket.impl.common.region.regionRestrictionsMessage
import com.tangem.features.polymarket.impl.createPolymarketEvent
import com.tangem.features.polymarket.impl.createPolymarketMarket
import com.tangem.features.polymarket.impl.createPolymarketOutcome
import com.tangem.features.polymarket.impl.crypto.model.createCryptoEvent
import com.tangem.features.polymarket.impl.navigation.PolymarketRoute
import com.tangem.features.polymarket.impl.common.formatPolymarketVolume
import com.tangem.features.polymarket.impl.positiondetails.PolymarketPositionDetailsComponent
import com.tangem.features.polymarket.impl.positiondetails.ui.state.PolymarketPositionDetailsUM.Content
import com.tangem.features.polymarket.impl.positions.model.createPolymarketPosition
import com.tangem.features.polymarket.impl.soccer.model.soccerEvent
import com.tangem.features.polymarket.impl.soccer.model.soccerPickerCard
import com.tangem.features.polymarket.impl.soccer.model.threeWayCard
import com.tangem.test.core.ProvideTestModels
import com.tangem.utils.coroutines.TestingCoroutineDispatcherProvider
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.slot
import io.mockk.unmockkStatic
import io.mockk.verify
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource
import org.junit.jupiter.params.provider.MethodSource
import org.junit.jupiter.params.provider.ValueSource
import java.math.BigDecimal

@OptIn(ExperimentalCoroutinesApi::class)
internal class PolymarketPositionDetailsModelTest {
    private val repository: PolymarketPositionsRepository = mockk()
    private val deriveAddresses: DerivePolymarketAddressesUseCase = mockk()
    private val getEvent: GetPolymarketEventUseCase = mockk()
    private val getMatch: GetPolymarketSoccerEventUseCase = mockk()
    private val router: Router = mockk(relaxed = true)
    private val messageSender: UiMessageSender = mockk(relaxed = true)
    private val addresses: PolymarketAddresses = mockk()
    private val wallet = UserWalletId("022")
    private val isBalanceHidden = MutableStateFlow(false)
    private val getBalanceHidingSettingsUseCase: GetBalanceHidingSettingsUseCase = mockk {
        every { isBalanceHidden() } returns this@PolymarketPositionDetailsModelTest.isBalanceHidden
    }
    private val position = createPolymarketPosition()
    private val models = mutableListOf<PolymarketPositionDetailsModel>()

    @BeforeEach
    fun setUp() {
        // Compact volume formatting uses Android ICU, unavailable in JVM model tests.
        mockkStatic(BigDecimal?::formatPolymarketVolume)
        every { BigDecimal("6300000").formatPolymarketVolume() } returns "$6.3M"
        coEvery { deriveAddresses.stored(wallet) } returns addresses
        coEvery { repository.getPosition(addresses, position.id) } returns position.right()
        coEvery { getEvent(any(), any()) } returns PolymarketEventError.Network.left()
        coEvery { getMatch(any(), any()) } returns PolymarketEventError.NotFound.left()
    }

    @AfterEach
    fun tearDown() {
        unmockkStatic(BigDecimal?::formatPolymarketVolume)
    }

    @Test
    fun `GIVEN balances shown WHEN the user hides them THEN the position details is marked hidden`() = runTest {
        // Arrange
        val model = createModel()
        runCurrent()
        val wasHidden = model.uiState.value.isBalanceHidden

        // Act
        isBalanceHidden.value = true
        runCurrent()

        // Assert
        assertThat(wasHidden).isFalse()
        assertThat(model.uiState.value.isBalanceHidden).isTrue()
    }

    @Test
    fun `GIVEN pnl crossing zero WHEN position refreshes THEN amount and direction update together`() = runModelTest {
        // Arrange
        val amounts = listOf("0.02", "-0.0049", "-0.005", "0.0049", "0.005")
        coEvery { repository.getPosition(addresses, position.id) } returnsMany amounts.map {
            position.copy(cashPnl = it.toBigDecimal()).right()
        }
        val model = createModel()

        // Act
        val actual = amounts.map {
            model.onResume()
            runCurrent()
            model.data().metrics.unrealizedPnl.also { model.onPause() }
        }

        // Assert
        assertThat(actual).containsExactly(
            TangemPriceChange.State(stringReference("+$0.02"), TangemPriceChange.Direction.Up),
            TangemPriceChange.State(stringReference("$0.00"), TangemPriceChange.Direction.Neutral),
            TangemPriceChange.State(stringReference("-$0.01"), TangemPriceChange.Direction.Down),
            TangemPriceChange.State(stringReference("$0.00"), TangemPriceChange.Direction.Neutral),
            TangemPriceChange.State(stringReference("+$0.01"), TangemPriceChange.Direction.Up),
        ).inOrder()
    }

    @Test
    fun `GIVEN selected outcome WHEN resumed twice THEN reads only stored wallet addresses and that outcome`() = runModelTest {
        // Arrange
        val model = createModel()
        coVerify(exactly = 0) { repository.getPosition(any(), any()) }

        // Act
        model.onResume()
        model.onResume()
        runCurrent()
        advanceTimeBy(120_000)
        runCurrent()

        // Assert
        assertThat(model.uiState.value.content).isInstanceOf(Content.Data::class.java)
        coVerify(exactly = 1) { deriveAddresses.stored(wallet) }
        coVerify(exactly = 1) { repository.getPosition(addresses, position.id) }
        coVerify(exactly = 1) { getEvent(any(), "event") }
        coVerify(exactly = 0) { deriveAddresses.invoke(any()) }
    }

    @Test
    fun `GIVEN failed read WHEN manually retried THEN loads details without automatic retries`() = runModelTest {
        // Arrange
        coEvery { repository.getPosition(addresses, position.id) } returnsMany listOf(
            PolymarketPositionsError.Network.left(), position.right(),
        )
        val model = createModel()
        model.onResume()
        runCurrent()
        val error = model.uiState.value.content as Content.Error

        // Act
        advanceTimeBy(120_000)
        runCurrent()
        assertThat(model.uiState.value.content).isSameInstanceAs(error)
        coVerify(exactly = 1) { repository.getPosition(addresses, position.id) }
        error.onRetry()
        runCurrent()

        // Assert
        assertThat(model.uiState.value.content).isInstanceOf(Content.Data::class.java)
        coVerify(exactly = 2) { repository.getPosition(addresses, position.id) }
    }

    @Test
    fun `GIVEN missing stored addresses WHEN retry succeeds THEN initial error becomes details`() = runModelTest {
        // Arrange
        coEvery { deriveAddresses.stored(wallet) } returnsMany listOf(null, addresses)
        val model = createModel()
        model.onResume()
        runCurrent()

        // Act
        (model.uiState.value.content as Content.Error).onRetry()
        runCurrent()

        // Assert
        assertThat(model.uiState.value.content).isInstanceOf(Content.Data::class.java)
        coVerify(exactly = 1) { repository.getPosition(addresses, position.id) }
        coVerify(exactly = 0) { deriveAddresses.invoke(any()) }
    }

    @Test
    fun `GIVEN absent outcome WHEN opened THEN shows unavailable without loading event`() = runModelTest {
        // Arrange
        coEvery { repository.getPosition(addresses, position.id) } returns null.right()
        val model = createModel()

        // Act
        model.onResume()
        runCurrent()

        // Assert
        assertThat(model.uiState.value.content).isEqualTo(Content.Unavailable)
        coVerify(exactly = 1) { repository.getPosition(addresses, position.id) }
        coVerify(exactly = 0) { getEvent(any(), any()) }
    }

    @Test
    fun `GIVEN resolved holding WHEN opened THEN shows details without entering claim flow`() = runModelTest {
        // Arrange
        coEvery { repository.getPosition(addresses, position.id) } returns
            position.copy(resolutionStatus = PolymarketResolutionStatus.RESOLVED).right()
        val model = createModel()

        // Act
        model.onResume()
        runCurrent()

        // Assert
        assertThat(model.uiState.value.content).isInstanceOf(Content.Data::class.java)
        verify(exactly = 0) { router.push(any(), any()) }
    }

    @ParameterizedTest
    @MethodSource("provideClosedMarketModels")
    fun `GIVEN a market closed for trading WHEN close or buy tapped THEN market closed sheet is shown without routing`(
        model: ClosedMarketModel,
    ) = runModelTest {
        // Arrange
        coEvery { repository.getPosition(addresses, position.id) } returns model.position.right()
        coEvery { getEvent(any(), "event") } returns
            createEvent(markets = listOf(createMarket(isAcceptingOrders = false))).right()
        val details = createModel()
        details.onResume()
        runCurrent()

        // Act
        requireNotNull(details.data().onClosePositionClick).invoke()
        val isShownAfterClose = details.uiState.value.isMarketClosedSheetShown
        details.uiState.value.onMarketClosedSheetDismiss()
        val isShownAfterDismiss = details.uiState.value.isMarketClosedSheetShown
        requireNotNull(details.data().onBuyMoreClick).invoke()

        // Assert
        assertThat(isShownAfterClose).isTrue()
        assertThat(isShownAfterDismiss).isFalse()
        assertThat(details.uiState.value.isMarketClosedSheetShown).isTrue()
        verify(exactly = 0) { router.push(any(), any()) }
    }

    @Test
    fun `GIVEN failed request WHEN paused and old retry tapped THEN no reads until resume`() = runModelTest {
        // Arrange
        coEvery { repository.getPosition(addresses, position.id) } returns PolymarketPositionsError.Network.left()
        val model = createModel()
        model.onResume()
        runCurrent()
        val retry = (model.uiState.value.content as Content.Error).onRetry

        // Act
        model.onPause()
        retry()
        advanceTimeBy(60_000)
        runCurrent()

        // Assert
        coVerify(exactly = 1) { repository.getPosition(any(), any()) }

        // Act
        model.onResume()
        runCurrent()

        // Assert
        coVerify(exactly = 2) { repository.getPosition(addresses, position.id) }
    }

    @Test
    fun `GIVEN cancelled slow read WHEN old response arrives after resume THEN keeps newer value`() = runModelTest {
        // Arrange
        val release = CompletableDeferred<Unit>()
        coEvery { repository.getPosition(addresses, position.id) } coAnswers {
            withContext(NonCancellable) { release.await() }
            position.copy(currentValue = BigDecimal("100")).right()
        }
        val model = createModel()
        model.onResume()
        runCurrent()
        model.onPause()
        coEvery { repository.getPosition(addresses, position.id) } returns position.right()
        model.onResume()
        runCurrent()

        // Act
        release.complete(Unit)
        runCurrent()

        // Assert
        assertThat(model.data().summary.currentValue).isEqualTo(stringReference("$9.97"))
    }

    @Test
    fun `GIVEN slow event WHEN metadata arrives THEN enriches already displayed position without another read`() = runModelTest {
        // Arrange
        val event = CompletableDeferred<PolymarketEvent>()
        coEvery { getEvent(any(), "event") } coAnswers { event.await().right() }
        val model = createModel()
        model.onResume()
        runCurrent()
        assertThat(model.data().event?.volume).isNull()
        advanceTimeBy(120_000)
        runCurrent()

        // Act
        event.complete(createEvent())
        runCurrent()

        // Assert
        assertThat(model.data().event?.title).isEqualTo(stringReference("Loaded event"))
        assertThat(model.data().event?.iconUrl).isEqualTo("https://example.com/event.png")
        assertThat(model.data().event?.volume).isEqualTo(stringReference("$6.3M"))
        coVerify(exactly = 1) { repository.getPosition(addresses, position.id) }
        coVerify(exactly = 1) { getEvent(any(), "event") }
    }

    @Test
    fun `GIVEN optional event fails WHEN event and close are tapped THEN routes with the selected wallet and outcome`() = runModelTest {
        // Arrange
        val model = createModel()
        model.onResume()
        runCurrent()

        // Act
        requireNotNull(model.data().event?.onClick).invoke()
        model.uiState.value.onCloseClick()

        // Assert
        verify(exactly = 1) {
            router.push(
                PolymarketRoute.EventDetails(
                    eventId = "event",
                    userWalletId = wallet,
                    marketId = "market",
                    assetId = position.id.assetId,
                    analyticsOrigin = PredictionsAnalytics.Origin.PositionDetails,
                    analyticsEvent = PredictionsAnalytics.EventProperties(id = "event", slug = null, type = null),
                ),
                any(),
            )
        }
        verify(exactly = 1) { router.pop() }
    }

    @Test
    fun `GIVEN a sellable position WHEN close tapped THEN the close-position route carries wallet, position and market`() =
        runModelTest {
            // Arrange
            val model = createModel()
            model.onResume()
            runCurrent()

            // Act
            requireNotNull(model.data().onClosePositionClick).invoke()

            // Assert
            verify(exactly = 1) {
                router.push(
                    PolymarketRoute.ClosePosition(
                        userWalletId = wallet,
                        positionId = position.id,
                        marketId = "market",
                        orderOrigin = PredictionsAnalytics.Origin.PositionDetails,
                        analyticsEvent = PredictionsAnalytics.EventProperties(id = "event", slug = null, type = null),
                        shouldReturnToMainOnFullClose = true,
                    ),
                    any(),
                )
            }
        }

    @Test
    fun `GIVEN the position's event is a crypto window WHEN close tapped THEN the route carries the window's end`() =
        runModelTest {
            // Arrange
            val window = requireNotNull(createCryptoEvent(index = 1).cryptoWindow)
            coEvery { getEvent(any(), "event") } returns createEvent().copy(cryptoWindow = window).right()
            val model = createModel()
            model.onResume()
            runCurrent()

            // Act
            requireNotNull(model.data().onClosePositionClick).invoke()

            // Assert
            verify(exactly = 1) {
                router.push(
                    PolymarketRoute.ClosePosition(
                        userWalletId = wallet,
                        positionId = position.id,
                        marketId = "market",
                        closesAtMillis = window.end.toEpochMilli(),
                        orderOrigin = PredictionsAnalytics.Origin.PositionDetails,
                        analyticsEvent = PredictionsAnalytics.EventProperties(
                            id = "event",
                            slug = "event",
                            type = null,
                        ),
                        shouldReturnToMainOnFullClose = true,
                    ),
                    any(),
                )
            }
        }

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN a position that cannot be sold WHEN close tapped THEN market closed sheet is shown`(
        model: UnsellableModel,
    ) = runModelTest {
        // Arrange
        coEvery { repository.getPosition(addresses, position.id) } returns model.position.right()
        val details = createModel()
        details.onResume()
        runCurrent()

        // Act
        requireNotNull(details.data().onClosePositionClick).invoke()

        // Assert
        assertThat(details.uiState.value.isMarketClosedSheetShown).isTrue()
        verify(exactly = 0) { router.push(any(), any()) }
    }

    @Test
    fun `GIVEN a position without a market WHEN buy tapped THEN market closed sheet is shown`() = runModelTest {
        // Arrange
        coEvery { repository.getPosition(addresses, position.id) } returns position.copy(marketId = null).right()
        coEvery { getEvent(any(), "event") } returns createEvent(markets = listOf(createMarket())).right()
        val model = createModel()
        model.onResume()
        runCurrent()

        // Act
        requireNotNull(model.data().onBuyMoreClick).invoke()

        // Assert
        assertThat(model.uiState.value.isMarketClosedSheetShown).isTrue()
        verify(exactly = 0) { router.push(any(), any()) }
    }

    @Test
    fun `GIVEN a position without an event WHEN close and buy tapped THEN both show market closed`() =
        runModelTest {
            // Arrange
            coEvery { repository.getPosition(addresses, position.id) } returns position.copy(eventId = null).right()
            val model = createModel()
            model.onResume()
            runCurrent()

            // Act
            requireNotNull(model.data().onClosePositionClick).invoke()
            val isShownAfterClose = model.uiState.value.isMarketClosedSheetShown
            model.uiState.value.onMarketClosedSheetDismiss()
            requireNotNull(model.data().onBuyMoreClick).invoke()

            // Assert
            assertThat(isShownAfterClose).isTrue()
            assertThat(model.uiState.value.isMarketClosedSheetShown).isTrue()
            verify(exactly = 0) { router.push(any(), any()) }
            assertThat(model.data().event?.onClick).isNull()
            coVerify(exactly = 0) { getEvent(any(), any()) }
        }

    @Test
    fun `GIVEN the event is still loading WHEN buy tapped THEN nothing happens until the event arrives`() =
        runModelTest {
            // Arrange
            val event = CompletableDeferred<PolymarketEvent>()
            coEvery { repository.getPosition(addresses, position.id) } returns
                position.copy(isAcceptingOrders = false).right()
            coEvery { getEvent(any(), "event") } coAnswers { event.await().right() }
            val model = createModel()
            model.onResume()
            runCurrent()

            // Act
            requireNotNull(model.data().onBuyMoreClick).invoke()
            val isShownWhileLoading = model.uiState.value.isMarketClosedSheetShown
            event.complete(createEvent(markets = listOf(createMarket())))
            runCurrent()
            requireNotNull(model.data().onBuyMoreClick).invoke()

            // Assert
            assertThat(isShownWhileLoading).isFalse()
            verify(exactly = 1) { router.push(any<PolymarketRoute.PlacePrediction>(), any()) }
        }

    @Test
    fun `GIVEN a shown position WHEN it is briefly missing after a sell THEN the read is repeated before giving up`() =
        runModelTest {
            // Arrange
            val model = createModel()
            model.onResume()
            runCurrent()
            coEvery { repository.getPosition(addresses, position.id) } returnsMany listOf(
                null.right(),
                null.right(),
                position.copy(size = BigDecimal("10")).right(),
            )
            model.onPause()

            // Act
            model.onResume()
            runCurrent()
            val whileIndexing = model.uiState.value.content
            advanceTimeBy(PolymarketConst.POSITION_INDEXING_RETRY_MILLIS * 2 + 1)

            // Assert
            assertThat(whileIndexing).isEqualTo(Content.Loading)
            assertThat(model.data().metrics.quantity).isEqualTo(stringReference("10"))
            coVerify(exactly = 4) { repository.getPosition(addresses, position.id) }
        }

    @Test
    fun `GIVEN a loaded event WHEN the position size changes while indexing THEN the event is not read again`() =
        runModelTest {
            // Arrange
            coEvery { getEvent(any(), "event") } returns createEvent(markets = listOf(createMarket())).right()
            val model = createModel()
            model.onResume()
            runCurrent()
            coEvery { repository.getPosition(addresses, position.id) } returnsMany listOf(
                position.right(),
                position.copy(size = BigDecimal("10")).right(),
            )
            model.onPause()

            // Act
            model.onResume()
            runCurrent()
            advanceTimeBy(PolymarketConst.POSITION_INDEXING_RETRY_MILLIS + 1)

            // Assert
            assertThat(model.data().metrics.quantity).isEqualTo(stringReference("10"))
            coVerify(exactly = 2) { getEvent(any(), "event") }
        }

    @Test
    fun `GIVEN a shown position WHEN it comes back unchanged THEN it is shown at once AND re-read until it changes`() =
        runModelTest {
            // Arrange
            val model = createModel()
            model.onResume()
            runCurrent()
            coEvery { repository.getPosition(addresses, position.id) } returnsMany listOf(
                position.right(),
                position.right(),
                position.copy(size = BigDecimal("10")).right(),
            )
            model.onPause()

            // Act
            model.onResume()
            runCurrent()
            val atOnce = model.data().metrics.quantity
            advanceTimeBy(PolymarketConst.POSITION_INDEXING_RETRY_MILLIS * 2 + 1)

            // Assert
            assertThat(atOnce).isEqualTo(stringReference("28.08"))
            assertThat(model.data().metrics.quantity).isEqualTo(stringReference("10"))
            coVerify(exactly = 4) { repository.getPosition(addresses, position.id) }
        }

    @Test
    fun `GIVEN a shown position WHEN it comes back changed THEN no further reads are made`() = runModelTest {
        // Arrange
        val model = createModel()
        model.onResume()
        runCurrent()
        coEvery { repository.getPosition(addresses, position.id) } returns position.copy(size = BigDecimal("10")).right()
        model.onPause()

        // Act
        model.onResume()
        advanceTimeBy(PolymarketConst.POSITION_INDEXING_RETRY_MILLIS * PolymarketConst.POSITION_INDEXING_READS + 1)

        // Assert
        assertThat(model.data().metrics.quantity).isEqualTo(stringReference("10"))
        coVerify(exactly = 2) { repository.getPosition(addresses, position.id) }
    }

    @Test
    fun `GIVEN a shown position WHEN it stays missing THEN the reads stop AND the screen closes`() =
        runModelTest {
            // Arrange
            val model = createModel()
            model.onResume()
            runCurrent()
            coEvery { repository.getPosition(addresses, position.id) } returns null.right()
            model.onPause()

            // Act
            model.onResume()
            advanceTimeBy(PolymarketConst.POSITION_INDEXING_RETRY_MILLIS * PolymarketConst.POSITION_INDEXING_READS + 1)

            // Assert
            verify(exactly = 1) { router.pop() }
            assertThat(model.uiState.value.content).isEqualTo(Content.Loading)
            coVerify(exactly = 1 + PolymarketConst.POSITION_INDEXING_READS) {
                repository.getPosition(addresses, position.id)
            }
        }

    @Test
    fun `GIVEN two wallets WHEN details load THEN requests and values stay isolated`() = runModelTest {
        // Arrange
        val otherWallet = UserWalletId("033")
        val otherAddresses = mockk<PolymarketAddresses>()
        coEvery { deriveAddresses.stored(otherWallet) } returns otherAddresses
        coEvery { repository.getPosition(otherAddresses, position.id) } returns
            position.copy(currentValue = BigDecimal("42")).right()
        val first = createModel()
        val second = createModel(otherWallet)

        // Act
        first.onResume()
        second.onResume()
        runCurrent()

        // Assert
        assertThat(first.data().summary.currentValue).isEqualTo(stringReference("$9.97"))
        assertThat(second.data().summary.currentValue).isEqualTo(stringReference("$42.00"))
    }

    @Test
    fun `GIVEN a tradable market WHEN buy tapped THEN the buy route carries wallet, event, market and outcome`() =
        runModelTest {
            // Arrange
            coEvery { getEvent(any(), "event") } returns createEvent(markets = listOf(createMarket())).right()
            val model = createModel()
            model.onResume()
            runCurrent()

            // Act
            requireNotNull(model.data().onBuyMoreClick).invoke()

            // Assert
            verify(exactly = 1) {
                router.push(
                    PolymarketRoute.PlacePrediction(
                        userWalletId = wallet,
                        eventId = "event",
                        marketId = "market-from-event",
                        assetId = position.id.assetId,
                        orderOrigin = PredictionsAnalytics.Origin.PositionDetails,
                        analyticsEvent = PredictionsAnalytics.EventProperties(
                            id = "event",
                            slug = "event",
                            type = null,
                        ),
                    ),
                    any(),
                )
            }
        }

    @Test
    fun `GIVEN a blocked region WHEN buy tapped THEN the restriction is explained AND no order opens`() = runModelTest {
        // Arrange
        coEvery { getEvent(any(), "event") } returns createEvent(markets = listOf(createMarket())).right()
        val model = createModel(regionAccess = createPredictionRegionAccess(isBlocked = true))
        model.onResume()
        runCurrent()
        val message = slot<EventMessage>()
        every { messageSender.send(capture(message)) } returns Unit

        // Act
        requireNotNull(model.data().onBuyMoreClick).invoke()

        // Assert
        verify(exactly = 0) { router.push(any<PolymarketRoute.PlacePrediction>(), any()) }
        assertThat((message.captured as ModalMessage).messageModalUM.content)
            .isEqualTo(regionRestrictionsMessage().messageModalUM.content)
    }

    @Test
    fun `GIVEN a blocked region WHEN close tapped THEN the restriction is explained AND no close opens`() =
        runModelTest {
            // Arrange
            val model = createModel(regionAccess = createPredictionRegionAccess(isBlocked = true))
            model.onResume()
            runCurrent()
            val message = slot<EventMessage>()
            every { messageSender.send(capture(message)) } returns Unit

            // Act
            requireNotNull(model.data().onClosePositionClick).invoke()

            // Assert
            verify(exactly = 0) { router.push(any<PolymarketRoute.ClosePosition>(), any()) }
            assertThat((message.captured as ModalMessage).messageModalUM.content)
                .isEqualTo(regionRestrictionsMessage().messageModalUM.content)
        }

    @Test
    fun `GIVEN an event market that refuses orders WHEN buy tapped THEN market closed sheet is shown`() = runModelTest {
        // Arrange
        coEvery { getEvent(any(), "event") } returns
            createEvent(markets = listOf(createMarket(isAcceptingOrders = false))).right()
        val model = createModel()
        model.onResume()
        runCurrent()

        // Act
        requireNotNull(model.data().onBuyMoreClick).invoke()

        // Assert
        assertThat(model.uiState.value.isMarketClosedSheetShown).isTrue()
        verify(exactly = 0) { router.push(any(), any()) }
    }

    @Test
    fun `GIVEN a market closed for trading and an unread event WHEN buy tapped THEN market closed sheet is shown`() =
        runModelTest {
            // Arrange
            coEvery { repository.getPosition(addresses, position.id) } returns
                position.copy(resolutionStatus = PolymarketResolutionStatus.DISPUTED).right()
            val model = createModel()
            model.onResume()
            runCurrent()

            // Act
            requireNotNull(model.data().onBuyMoreClick).invoke()

            // Assert
            assertThat(model.uiState.value.isMarketClosedSheetShown).isTrue()
        }

    @Test
    fun `GIVEN no event market holds the outcome WHEN buy tapped THEN market closed sheet is shown`() = runModelTest {
        // Arrange
        coEvery { getEvent(any(), "event") } returns createEvent(markets = listOf(createMarket(assetId = "other"))).right()
        val model = createModel()

        model.onResume()
        runCurrent()

        // Act
        requireNotNull(model.data().onBuyMoreClick).invoke()

        // Assert
        assertThat(model.uiState.value.isMarketClosedSheetShown).isTrue()
        verify(exactly = 0) { router.push(any(), any()) }
    }

    @Test
    fun `GIVEN a position held in the legacy token of a V2 market WHEN buy tapped THEN it buys the current token`() =
        runModelTest {
            // Arrange
            val legacy = position.copy(isAcceptingOrders = false)
            val market = createMarket(
                conditionId = position.id.conditionId.uppercase(),
                outcomes = listOf(createPolymarketOutcome(assetId = "asset-v2", legacyAssetId = position.id.assetId)),
            )
            coEvery { repository.getPosition(addresses, position.id) } returns legacy.right()
            coEvery { getEvent(any(), "event") } returns createEvent(markets = listOf(market)).right()
            val model = createModel()
            model.onResume()
            runCurrent()

            // Act
            requireNotNull(model.data().onBuyMoreClick).invoke()

            // Assert
            assertThat(model.uiState.value.isMarketClosedSheetShown).isFalse()
            verify(exactly = 1) {
                router.push(
                    PolymarketRoute.PlacePrediction(
                        userWalletId = wallet,
                        eventId = "event",
                        marketId = "market-from-event",
                        assetId = "asset-v2",
                        orderOrigin = PredictionsAnalytics.Origin.PositionDetails,
                        analyticsEvent = PredictionsAnalytics.EventProperties(
                            id = "event",
                            slug = "event",
                            type = null,
                        ),
                    ),
                    any(),
                )
            }
            coVerify(exactly = 0) { getMatch(any(), any()) }
        }

    @Test
    fun `GIVEN a position that accepts no orders on a market that does WHEN close tapped THEN market closed sheet is shown`() =
        runModelTest {
            // Arrange
            coEvery { repository.getPosition(addresses, position.id) } returns
                position.copy(isAcceptingOrders = false).right()
            coEvery { getEvent(any(), "event") } returns createEvent(markets = listOf(createMarket())).right()
            val model = createModel()
            model.onResume()
            runCurrent()

            // Act
            requireNotNull(model.data().onClosePositionClick).invoke()

            // Assert
            assertThat(model.uiState.value.isMarketClosedSheetShown).isTrue()
            verify(exactly = 0) { router.push(any(), any()) }
        }

    @Test
    fun `GIVEN a position with an outcome index WHEN buy tapped THEN the outcome at that index is bought`() =
        runModelTest {
            // Arrange
            val indexed = position.copy(outcomeIndex = 1)
            val market = createMarket(
                conditionId = position.id.conditionId,
                outcomes = listOf(
                    createPolymarketOutcome(assetId = "yes-v2"),
                    createPolymarketOutcome(assetId = "no-v2"),
                ),
            )
            coEvery { repository.getPosition(addresses, position.id) } returns indexed.right()
            coEvery { getEvent(any(), "event") } returns createEvent(markets = listOf(market)).right()
            val model = createModel()
            model.onResume()
            runCurrent()

            // Act
            requireNotNull(model.data().onBuyMoreClick).invoke()

            // Assert
            verify(exactly = 1) {
                router.push(
                    PolymarketRoute.PlacePrediction(
                        userWalletId = wallet,
                        eventId = "event",
                        marketId = "market-from-event",
                        assetId = "no-v2",
                        orderOrigin = PredictionsAnalytics.Origin.PositionDetails,
                        analyticsEvent = PredictionsAnalytics.EventProperties(
                            id = "event",
                            slug = "event",
                            type = null,
                        ),
                    ),
                    any(),
                )
            }
        }

    @Test
    fun `GIVEN empty asset ids on both sides WHEN buy tapped THEN market closed sheet is shown`() = runModelTest {
        // Arrange
        val blank = position.copy(id = position.id.copy(assetId = ""))
        coEvery { repository.getPosition(addresses, blank.id) } returns blank.right()
        coEvery { getEvent(any(), "event") } returns createEvent(markets = listOf(createMarket(assetId = ""))).right()
        val model = createModel(positionId = blank.id)

        model.onResume()
        runCurrent()

        // Act
        requireNotNull(model.data().onBuyMoreClick).invoke()

        // Assert
        assertThat(model.uiState.value.isMarketClosedSheetShown).isTrue()
        verify(exactly = 0) { router.push(any(), any()) }
    }

    @Test
    fun `GIVEN a position of a match's child event WHEN buy, close and event tapped THEN they follow the match`() =
        runModelTest {
            // Arrange
            val child = position.copy(parentEventId = "match")
            val market = createMarket().copy(id = "market")
            coEvery { repository.getPosition(addresses, position.id) } returns child.right()
            coEvery { getMatch(wallet, "match") } returns
                soccerEvent(listOf(threeWayCard().copy(markets = listOf(market)))).right()
            val model = createModel()
            model.onResume()
            runCurrent()

            // Act
            requireNotNull(model.data().onBuyMoreClick).invoke()
            requireNotNull(model.data().onClosePositionClick).invoke()
            requireNotNull(model.data().event?.onClick).invoke()

            // Assert
            val assetId = position.id.assetId
            assertThat(model.data().event?.title).isEqualTo(stringReference("Home vs Away"))
            assertThat(model.data().event?.iconUrl).isEqualTo("match.png")
            verify(exactly = 1) {
                router.push(
                    PolymarketRoute.PlacePrediction(
                        userWalletId = wallet,
                        eventId = "event",
                        marketId = "market",
                        assetId = assetId,
                        market = market.copy(iconUrl = "match.png"),
                        orderOrigin = PredictionsAnalytics.Origin.PositionDetails,
                        analyticsEvent = PredictionsAnalytics.EventProperties(id = "match", slug = null, type = null),
                    ),
                    any(),
                )
            }
            verify(exactly = 1) {
                router.push(
                    PolymarketRoute.ClosePosition(
                        userWalletId = wallet,
                        positionId = position.id,
                        marketId = "market",
                        orderOrigin = PredictionsAnalytics.Origin.PositionDetails,
                        analyticsEvent = PredictionsAnalytics.EventProperties(id = "match", slug = null, type = null),
                        shouldReturnToMainOnFullClose = true,
                    ),
                    any(),
                )
            }
            verify(exactly = 1) {
                router.push(
                    PolymarketRoute.EventDetails(
                        eventId = "match",
                        userWalletId = wallet,
                        marketId = "market",
                        assetId = assetId,
                        analyticsOrigin = PredictionsAnalytics.Origin.PositionDetails,
                        analyticsEvent = PredictionsAnalytics.EventProperties(id = "match", slug = null, type = null),
                    ),
                    any(),
                )
            }
            coVerify(exactly = 0) { getEvent(any(), any()) }
        }

    @Test
    fun `GIVEN a child position with no icon WHEN match loads THEN summary and event card show the match icon`() =
        runModelTest {
            // Arrange
            val child = position.copy(
                parentEventId = "match",
                eventTitle = "Home vs Away - More Markets",
                iconUrl = null,
            )
            val match = soccerEvent(cards = emptyList()).copy(
                iconUrl = null,
                imageUrl = null,
                league = soccerEvent(cards = emptyList()).league.copy(imageUrl = "league.png"),
            )
            coEvery { repository.getPosition(addresses, position.id) } returns child.right()
            coEvery { getMatch(wallet, "match") } returns match.right()
            val model = createModel()

            // Act
            model.onResume()
            runCurrent()

            // Assert
            assertThat(model.data().summary.iconUrl).isEqualTo("league.png")
            assertThat(model.data().event?.title).isEqualTo(stringReference("Home vs Away"))
            assertThat(model.data().event?.iconUrl).isEqualTo("league.png")
        }

    @Test
    fun `GIVEN the match of a child event could not be read WHEN buy tapped THEN market closed sheet is shown`() =
        runModelTest {
            // Arrange
            coEvery { repository.getPosition(addresses, position.id) } returns
                position.copy(parentEventId = "match").right()
            coEvery { getMatch(wallet, "match") } returns PolymarketEventError.Network.left()
            val model = createModel()
            model.onResume()
            runCurrent()

            // Act
            requireNotNull(model.data().onBuyMoreClick).invoke()

            // Assert
            assertThat(model.uiState.value.isMarketClosedSheetShown).isTrue()
            verify(exactly = 0) { router.push(any(), any()) }
            coVerify(exactly = 1) { getMatch(wallet, "match") }
        }

    @Test
    fun `GIVEN NFL spread position omitted from event WHEN loaded THEN falls back to match for buy more and label`() =
        runModelTest {
            // Arrange
            val rawCard = soccerPickerCard(key = PolymarketSoccerCard.Key.SPREADS)
            val spreadsCard = rawCard.copy(
                markets = rawCard.markets.map { market ->
                    market.copy(
                        eventId = "main",
                        outcomes = listOf(
                            createPolymarketOutcome(assetId = "${market.id}-right", title = "Lions"),
                            createPolymarketOutcome(assetId = "${market.id}-left", title = "Titans"),
                        ),
                    )
                },
            )
            val nflMatch = soccerEvent(listOf(spreadsCard), sport = PolymarketMatchSport.AMERICAN_FOOTBALL)
            val spreadPosition = position.copy(
                id = PolymarketPositionId(conditionId = "cond", assetId = "p1-left"),
                eventId = "main",
                parentEventId = null,
                marketId = "p1",
                outcome = "Titans",
                outcomeIndex = 1,
            )
            coEvery { repository.getPosition(addresses, spreadPosition.id) } returns spreadPosition.right()
            coEvery { getEvent(wallet, "main") } returns createEvent(markets = emptyList()).copy(id = "main").right()
            coEvery { getMatch(wallet, "main") } returns nflMatch.right()
            val model = createModel(positionId = spreadPosition.id)
            model.onResume()
            runCurrent()

            // Act
            requireNotNull(model.data().onBuyMoreClick).invoke()
            requireNotNull(model.data().onClosePositionClick).invoke()

            // Assert
            val expectedMarket = spreadsCard.markets.first { it.id == "p1" }.copy(iconUrl = "match.png")
            val expectedPresentation = PolymarketOutcomePresentation(
                title = stringReference("HOM +1.5"),
                accent = PolymarketOutcomeAccent.Info,
            )
            assertThat(model.data().summary.outcomeLabel).isEqualTo(stringReference("Titans +1.5"))
            verify(exactly = 1) {
                router.push(
                    PolymarketRoute.PlacePrediction(
                        userWalletId = wallet,
                        eventId = "main",
                        marketId = "p1",
                        assetId = "p1-left",
                        market = expectedMarket,
                        outcomePresentation = expectedPresentation,
                        orderOrigin = PredictionsAnalytics.Origin.PositionDetails,
                        analyticsEvent = PredictionsAnalytics.EventProperties(
                            id = "main",
                            slug = "match",
                            type = "american_football",
                        ),
                    ),
                    any(),
                )
                router.push(
                    PolymarketRoute.ClosePosition(
                        userWalletId = wallet,
                        positionId = spreadPosition.id,
                        marketId = "p1",
                        closesAtMillis = null,
                        outcomePresentation = expectedPresentation,
                        orderOrigin = PredictionsAnalytics.Origin.PositionDetails,
                        analyticsEvent = PredictionsAnalytics.EventProperties(
                            id = "main",
                            slug = "match",
                            type = "american_football",
                        ),
                        shouldReturnToMainOnFullClose = true,
                    ),
                    any(),
                )
            }
        }

    @Test
    fun `GIVEN the event could not be read WHEN buy tapped THEN market closed sheet is shown`() = runModelTest {
        // Arrange
        val model = createModel()

        model.onResume()
        runCurrent()

        // Act
        requireNotNull(model.data().onBuyMoreClick).invoke()

        // Assert
        assertThat(model.uiState.value.isMarketClosedSheetShown).isTrue()
        verify(exactly = 0) { router.push(any(), any()) }
    }

    @Test
    fun `GIVEN a spreads child position WHEN buy more and close tapped THEN routes receive spread presentation`() =
        runModelTest {
            // Arrange
            val rawCard = soccerPickerCard()
            val spreadsCard = rawCard.copy(
                markets = rawCard.markets.map { market ->
                    market.copy(
                        outcomes = listOf(
                            createPolymarketOutcome(assetId = "${market.id}-right", title = "Nottingham Forest FC"),
                            createPolymarketOutcome(assetId = "${market.id}-left", title = "Hull City AFC"),
                        ),
                    )
                },
            )
            val spreadsPosition = position.copy(
                id = PolymarketPositionId(conditionId = "cond", assetId = "p1-left"),
                eventId = "child-p1",
                parentEventId = "match",
                marketId = "p1",
                outcome = "Hull City AFC",
                outcomeIndex = 1,
            )
            val expectedPresentation = PolymarketOutcomePresentation(
                title = stringReference("HOM +1.5"),
                accent = PolymarketOutcomeAccent.Info,
            )
            coEvery { repository.getPosition(addresses, spreadsPosition.id) } returns spreadsPosition.right()
            coEvery { getMatch(wallet, "match") } returns soccerEvent(listOf(spreadsCard)).right()
            val model = createModel(positionId = spreadsPosition.id)
            model.onResume()
            runCurrent()

            // Act
            requireNotNull(model.data().onBuyMoreClick).invoke()
            requireNotNull(model.data().onClosePositionClick).invoke()

            // Assert
            val expectedMarket = spreadsCard.markets.first { it.id == "p1" }.copy(iconUrl = "match.png")
            verify(exactly = 1) {
                router.push(
                    PolymarketRoute.PlacePrediction(
                        userWalletId = wallet,
                        eventId = "child-p1",
                        marketId = "p1",
                        assetId = "p1-left",
                        market = expectedMarket,
                        outcomePresentation = expectedPresentation,
                        orderOrigin = PredictionsAnalytics.Origin.PositionDetails,
                        analyticsEvent = PredictionsAnalytics.EventProperties(id = "match", slug = null, type = null),
                    ),
                    any(),
                )
            }
            verify(exactly = 1) {
                router.push(
                    PolymarketRoute.ClosePosition(
                        userWalletId = wallet,
                        positionId = spreadsPosition.id,
                        marketId = "p1",
                        outcomePresentation = expectedPresentation,
                        orderOrigin = PredictionsAnalytics.Origin.PositionDetails,
                        analyticsEvent = PredictionsAnalytics.EventProperties(id = "match", slug = null, type = null),
                        shouldReturnToMainOnFullClose = true,
                    ),
                    any(),
                )
            }
        }

    @Test
    fun `GIVEN position with event type when event fails WHEN routing THEN analytics event uses position eventType`() =
        runModelTest {
            // Arrange
            val typedPosition = position.copy(eventType = "binary")
            coEvery { repository.getPosition(addresses, position.id) } returns typedPosition.right()
            val model = createModel()
            model.onResume()
            runCurrent()

            // Act
            requireNotNull(model.data().event?.onClick).invoke()
            requireNotNull(model.data().onClosePositionClick).invoke()

            // Assert
            val expectedEvent = PredictionsAnalytics.EventProperties(id = "event", slug = null, type = "binary")
            verify(exactly = 1) {
                router.push(
                    PolymarketRoute.EventDetails(
                        eventId = "event",
                        userWalletId = wallet,
                        marketId = "market",
                        assetId = position.id.assetId,
                        analyticsOrigin = PredictionsAnalytics.Origin.PositionDetails,
                        analyticsEvent = expectedEvent,
                    ),
                    any(),
                )
                router.push(
                    PolymarketRoute.ClosePosition(
                        userWalletId = wallet,
                        positionId = position.id,
                        marketId = "market",
                        orderOrigin = PredictionsAnalytics.Origin.PositionDetails,
                        analyticsEvent = expectedEvent,
                        shouldReturnToMainOnFullClose = true,
                    ),
                    any(),
                )
            }
        }

    @ParameterizedTest
    @ValueSource(booleans = [true, false])
    fun `GIVEN phase two toggle WHEN model created THEN layout flag follows the toggle`(
        isPhaseTwoEnabled: Boolean,
    ) = runModelTest {
        // Act
        val model = createModel(isPhaseTwoEnabled = isPhaseTwoEnabled)

        // Assert
        assertThat(model.uiState.value.isPhaseTwoLayout).isEqualTo(isPhaseTwoEnabled)
    }

    @ParameterizedTest
    @EnumSource(
        value = PolymarketResolutionStatus::class,
        names = ["PENDING_RESOLUTION", "PROPOSED", "DISPUTED"],
    )
    fun `GIVEN phase two and notice status refusing orders WHEN loaded THEN Cash Out and Buy are disabled`(
        status: PolymarketResolutionStatus,
    ) = runModelTest {
        // Arrange
        coEvery { repository.getPosition(addresses, position.id) } returns
            position.copy(resolutionStatus = status, isAcceptingOrders = false).right()
        coEvery { getEvent(any(), "event") } returns
            createEvent(markets = listOf(createMarket(isAcceptingOrders = false))).right()
        val model = createModel(isPhaseTwoEnabled = true)

        // Act
        model.onResume()
        runCurrent()

        // Assert
        assertThat(model.data().notice).isNotNull()
        assertThat(model.data().onClosePositionClick).isNull()
        assertThat(model.data().onBuyMoreClick).isNull()
    }

    @ParameterizedTest
    @EnumSource(
        value = PolymarketResolutionStatus::class,
        names = ["PENDING_RESOLUTION", "PROPOSED", "DISPUTED"],
    )
    fun `GIVEN notice status while market accepts orders WHEN close and buy tapped THEN both open orders`(
        status: PolymarketResolutionStatus,
    ) = runModelTest {
        // Arrange
        coEvery { repository.getPosition(addresses, position.id) } returns
            position.copy(resolutionStatus = status, isAcceptingOrders = true).right()
        coEvery { getEvent(any(), "event") } returns
            createEvent(markets = listOf(createMarket(isAcceptingOrders = true))).right()
        val model = createModel(isPhaseTwoEnabled = true)
        model.onResume()
        runCurrent()

        // Act
        requireNotNull(model.data().onClosePositionClick).invoke()
        requireNotNull(model.data().onBuyMoreClick).invoke()

        // Assert
        assertThat(model.data().notice).isNotNull()
        assertThat(model.uiState.value.isMarketClosedSheetShown).isFalse()
        verify(exactly = 1) { router.push(any<PolymarketRoute.ClosePosition>(), any()) }
        verify(exactly = 1) { router.push(any<PolymarketRoute.PlacePrediction>(), any()) }
    }

    @Test
    fun `GIVEN phase two and notice status refusing orders while event loads WHEN loaded THEN Buy stays disabled`() =
        runModelTest {
            // Arrange
            val event = CompletableDeferred<PolymarketEvent>()
            coEvery { repository.getPosition(addresses, position.id) } returns
                position.copy(resolutionStatus = PolymarketResolutionStatus.DISPUTED, isAcceptingOrders = false).right()
            coEvery { getEvent(any(), "event") } coAnswers { event.await().right() }
            val model = createModel(isPhaseTwoEnabled = true)

            // Act
            model.onResume()
            runCurrent()
            val buyWhileLoading = model.data().onBuyMoreClick
            event.complete(createEvent(markets = listOf(createMarket(isAcceptingOrders = false))))
            runCurrent()

            // Assert
            assertThat(buyWhileLoading).isNull()
            assertThat(model.data().onBuyMoreClick).isNull()
            assertThat(model.data().onClosePositionClick).isNull()
        }

    @ParameterizedTest
    @EnumSource(
        value = PolymarketResolutionStatus::class,
        names = ["RESOLVED", "UNKNOWN"],
    )
    fun `GIVEN phase two and non-notice status refusing orders WHEN tapped THEN market closed sheet opens`(
        status: PolymarketResolutionStatus,
    ) = runModelTest {
        // Arrange
        coEvery { repository.getPosition(addresses, position.id) } returns
            position.copy(resolutionStatus = status, isAcceptingOrders = false).right()
        coEvery { getEvent(any(), "event") } returns
            createEvent(markets = listOf(createMarket(isAcceptingOrders = false))).right()
        val model = createModel(isPhaseTwoEnabled = true)
        model.onResume()
        runCurrent()

        // Act
        requireNotNull(model.data().onClosePositionClick).invoke()
        val isShownAfterClose = model.uiState.value.isMarketClosedSheetShown
        model.uiState.value.onMarketClosedSheetDismiss()
        requireNotNull(model.data().onBuyMoreClick).invoke()

        // Assert
        assertThat(isShownAfterClose).isTrue()
        assertThat(model.uiState.value.isMarketClosedSheetShown).isTrue()
    }

    @Test
    fun `GIVEN loaded position WHEN pulled to refresh THEN updates content in place and clears indicator`() =
        runModelTest {
            // Arrange
            val refreshed = position.copy(currentValue = BigDecimal("15.50"))
            coEvery { repository.getPosition(addresses, position.id) } returnsMany listOf(
                position.right(),
                refreshed.right(),
            )
            val model = createModel(isPhaseTwoEnabled = true)
            model.onResume()
            runCurrent()

            // Act
            model.uiState.value.pullToRefreshConfig.onRefresh(PullToRefreshConfig.ShowRefreshState())
            runCurrent()

            // Assert
            assertThat(model.data().summary.currentValue).isEqualTo(stringReference("$15.50"))
            assertThat(model.uiState.value.pullToRefreshConfig.isRefreshing).isFalse()
            coVerify(exactly = 2) { repository.getPosition(addresses, position.id) }
        }

    @Test
    fun `GIVEN loaded position WHEN pull to refresh fails THEN keeps shown position and clears indicator`() =
        runModelTest {
            // Arrange
            coEvery { repository.getPosition(addresses, position.id) } returnsMany listOf(
                position.right(),
                PolymarketPositionsError.Network.left(),
            )
            val model = createModel(isPhaseTwoEnabled = true)
            model.onResume()
            runCurrent()

            // Act
            model.uiState.value.pullToRefreshConfig.onRefresh(PullToRefreshConfig.ShowRefreshState())
            runCurrent()

            // Assert
            assertThat(model.data().summary.currentValue).isEqualTo(stringReference("$9.97"))
            assertThat(model.uiState.value.pullToRefreshConfig.isRefreshing).isFalse()
        }

    @Test
    fun `GIVEN phase two off WHEN pull to refresh invoked THEN no extra read happens`() = runModelTest {
        // Arrange
        val model = createModel(isPhaseTwoEnabled = false)
        model.onResume()
        runCurrent()

        // Act
        model.uiState.value.pullToRefreshConfig.onRefresh(PullToRefreshConfig.ShowRefreshState())
        runCurrent()

        // Assert
        coVerify(exactly = 1) { repository.getPosition(addresses, position.id) }
        assertThat(model.uiState.value.pullToRefreshConfig.isRefreshing).isFalse()
    }

    @Test
    fun `GIVEN loaded position WHEN pull to refresh returns null persistently THEN reloads and pops screen`() =
        runModelTest {
            // Arrange
            coEvery { repository.getPosition(addresses, position.id) } returnsMany listOf(
                position.right(),
                null.right(),
                null.right(),
                null.right(),
                null.right(),
                null.right(),
                null.right(),
            )
            val model = createModel(isPhaseTwoEnabled = true)
            model.onResume()
            runCurrent()

            // Act
            model.uiState.value.pullToRefreshConfig.onRefresh(PullToRefreshConfig.ShowRefreshState())
            advanceUntilIdle()

            // Assert
            verify(exactly = 1) { router.pop() }
            assertThat(model.uiState.value.pullToRefreshConfig.isRefreshing).isFalse()
        }

    @Test
    fun `GIVEN loaded position WHEN pull to refresh returns null briefly THEN reload recovers position`() =
        runModelTest {
            // Arrange
            val updated = position.copy(size = BigDecimal("10"))
            coEvery { repository.getPosition(addresses, position.id) } returnsMany listOf(
                position.right(),
                null.right(),
                null.right(),
                updated.right(),
            )
            val model = createModel(isPhaseTwoEnabled = true)
            model.onResume()
            runCurrent()

            // Act
            model.uiState.value.pullToRefreshConfig.onRefresh(PullToRefreshConfig.ShowRefreshState())
            advanceUntilIdle()

            // Assert
            verify(exactly = 0) { router.pop() }
            assertThat(model.data().metrics.quantity).isEqualTo(stringReference("10"))
            assertThat(model.uiState.value.pullToRefreshConfig.isRefreshing).isFalse()
        }

    @Test
    fun `GIVEN pull to refresh already in flight WHEN pulled again THEN ignores duplicate refresh`() =
        runModelTest {
            // Arrange
            val release = CompletableDeferred<Unit>()
            coEvery { repository.getPosition(addresses, position.id) } returns position.right()
            val model = createModel(isPhaseTwoEnabled = true)
            model.onResume()
            runCurrent()
            coEvery { repository.getPosition(addresses, position.id) } coAnswers {
                release.await()
                position.copy(currentValue = BigDecimal("12.00")).right()
            }

            // Act
            model.uiState.value.pullToRefreshConfig.onRefresh(PullToRefreshConfig.ShowRefreshState())
            runCurrent()
            model.uiState.value.pullToRefreshConfig.onRefresh(PullToRefreshConfig.ShowRefreshState())
            release.complete(Unit)
            runCurrent()

            // Assert
            coVerify(exactly = 2) { repository.getPosition(addresses, position.id) }
            assertThat(model.data().summary.currentValue).isEqualTo(stringReference("$12.00"))
            assertThat(model.uiState.value.pullToRefreshConfig.isRefreshing).isFalse()
        }

    @Test
    fun `GIVEN screen is loading WHEN pulled to refresh THEN ignores pull`() = runModelTest {
        // Arrange
        val release = CompletableDeferred<Unit>()
        coEvery { repository.getPosition(addresses, position.id) } coAnswers {
            release.await()
            position.right()
        }
        val model = createModel(isPhaseTwoEnabled = true)
        model.onResume()
        runCurrent()

        // Act
        model.uiState.value.pullToRefreshConfig.onRefresh(PullToRefreshConfig.ShowRefreshState())
        runCurrent()
        val refreshingWhileLoading = model.uiState.value.pullToRefreshConfig.isRefreshing
        release.complete(Unit)
        runCurrent()

        // Assert
        assertThat(refreshingWhileLoading).isFalse()
        coVerify(exactly = 1) { repository.getPosition(addresses, position.id) }
    }

    @Test
    fun `GIVEN indexing loop active after resume WHEN pulled to refresh THEN does not cancel indexing retries`() =
        runModelTest {
            // Arrange
            val model = createModel(isPhaseTwoEnabled = true)
            model.onResume()
            runCurrent()
            model.onPause()
            val updated = position.copy(size = BigDecimal("25"))
            coEvery { repository.getPosition(addresses, position.id) } returnsMany listOf(
                position.right(),
                updated.right(),
            )

            // Act
            model.onResume()
            runCurrent()
            model.uiState.value.pullToRefreshConfig.onRefresh(PullToRefreshConfig.ShowRefreshState())
            val refreshingDuringIndexing = model.uiState.value.pullToRefreshConfig.isRefreshing
            advanceTimeBy(PolymarketConst.POSITION_INDEXING_RETRY_MILLIS + 1)
            runCurrent()

            // Assert
            assertThat(refreshingDuringIndexing).isFalse()
            assertThat(model.data().metrics.quantity).isEqualTo(stringReference("25"))
            coVerify(exactly = 3) { repository.getPosition(addresses, position.id) }
        }

    @Test
    fun `GIVEN loaded position WHEN pull to refresh keeps same event THEN updates event and keeps buy routable`() =
        runModelTest {
            // Arrange
            val refreshedEvent = createEvent(markets = listOf(createMarket())).copy(title = "Refreshed event")
            coEvery { getEvent(wallet, "event") } returnsMany listOf(
                createEvent(markets = listOf(createMarket())).right(),
                refreshedEvent.right(),
            )
            val model = createModel(isPhaseTwoEnabled = true)
            model.onResume()
            runCurrent()

            // Act
            model.uiState.value.pullToRefreshConfig.onRefresh(PullToRefreshConfig.ShowRefreshState())
            runCurrent()
            requireNotNull(model.data().onBuyMoreClick).invoke()

            // Assert
            assertThat(model.data().event?.title).isEqualTo(stringReference("Refreshed event"))
            verify(exactly = 1) { router.push(any<PolymarketRoute.PlacePrediction>(), any()) }
        }

    @Test
    fun `GIVEN loaded position WHEN pull to refresh moves to another event THEN refreshes event metadata`() =
        runModelTest {
            // Arrange
            val updatedEvent = createEvent(markets = listOf(createMarket())).copy(
                id = "event-2",
                title = "Updated event",
            )
            coEvery { getEvent(wallet, "event") } returns createEvent(markets = listOf(createMarket())).right()
            coEvery { getEvent(wallet, "event-2") } returns updatedEvent.right()
            coEvery { repository.getPosition(addresses, position.id) } returnsMany listOf(
                position.right(),
                position.copy(eventId = "event-2", eventTitle = "Updated event").right(),
            )
            val model = createModel(isPhaseTwoEnabled = true)
            model.onResume()
            runCurrent()

            // Act
            model.uiState.value.pullToRefreshConfig.onRefresh(PullToRefreshConfig.ShowRefreshState())
            runCurrent()

            // Assert
            assertThat(model.data().event?.title).isEqualTo(stringReference("Updated event"))
            coVerify(exactly = 1) { getEvent(wallet, "event-2") }
        }

    @Test
    fun `GIVEN pull to refresh in flight WHEN paused THEN indicator clears`() = runModelTest {
        // Arrange
        val release = CompletableDeferred<Unit>()
        coEvery { repository.getPosition(addresses, position.id) } returns position.right()
        val model = createModel(isPhaseTwoEnabled = true)
        model.onResume()
        runCurrent()
        coEvery { repository.getPosition(addresses, position.id) } coAnswers {
            release.await()
            position.right()
        }

        // Act
        model.uiState.value.pullToRefreshConfig.onRefresh(PullToRefreshConfig.ShowRefreshState())
        runCurrent()
        val wasRefreshing = model.uiState.value.pullToRefreshConfig.isRefreshing
        model.onPause()
        runCurrent()

        // Assert
        assertThat(wasRefreshing).isTrue()
        assertThat(model.uiState.value.pullToRefreshConfig.isRefreshing).isFalse()
    }

    private fun runModelTest(block: suspend TestScope.() -> Unit) = runTest {
        try {
            block()
        } finally {
            models.forEach { it.onDestroy() }
        }
    }

    private fun PolymarketPositionDetailsModel.data() = uiState.value.content as Content.Data

    private fun TestScope.createModel(
        userWalletId: UserWalletId = wallet,
        positionId: PolymarketPositionId = position.id,
        regionAccess: PredictionRegionAccess = createPredictionRegionAccess(),
        isPhaseTwoEnabled: Boolean = false,
    ): PolymarketPositionDetailsModel {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val featureToggles = mockk<PolymarketFeatureToggles> {
            every { isPolymarketPhaseTwoEnabled } returns isPhaseTwoEnabled
        }
        return PolymarketPositionDetailsModel(
            paramsContainer = MutableParamsContainer(PolymarketPositionDetailsComponent.Params(userWalletId, positionId)),
            router = router,
            dispatchers = TestingCoroutineDispatcherProvider(dispatcher, dispatcher, dispatcher, dispatcher, dispatcher),
            repository = repository,
            deriveAddresses = deriveAddresses,
            getEvent = getEvent,
            getMatch = getMatch,
            messageSender = messageSender,
            regionAccess = regionAccess,
            urlOpener = mockk(relaxed = true),
            polymarketFeatureToggles = featureToggles,
            getBalanceHidingSettingsUseCase = getBalanceHidingSettingsUseCase,
        ).also(models::add)
    }

    private fun createEvent(markets: List<PolymarketMarket> = emptyList()) = createPolymarketEvent(
        id = "event",
        slug = "event",
        title = "Loaded event",
        description = "",
        rulesUrl = "",
        iconUrl = "https://example.com/event.png",
        volume = BigDecimal("6300000"),
        totalMarketsCount = 0,
        markets = markets,
    )

    private fun createMarket(
        assetId: String = position.id.assetId,
        isAcceptingOrders: Boolean = true,
        conditionId: String? = null,
        outcomes: List<PolymarketOutcome> = listOf(createPolymarketOutcome(assetId = assetId)),
    ) = createPolymarketMarket(
        id = "market-from-event",
        conditionId = conditionId,
        eventId = "event",
        title = "Will the event happen?",
        slug = "market",
        description = "",
        isAcceptingOrders = isAcceptingOrders,
        outcomes = outcomes,
    )

    internal data class UnsellableModel(val position: PolymarketPosition.Open)

    internal data class ClosedMarketModel(val position: PolymarketPosition.Open)

    private companion object {

        @JvmStatic
        fun provideClosedMarketModels() = listOf(
            ClosedMarketModel(
                position = createPolymarketPosition(resolutionStatus = PolymarketResolutionStatus.PENDING_RESOLUTION)
                    .copy(isAcceptingOrders = false),
            ),
            ClosedMarketModel(
                position = createPolymarketPosition(resolutionStatus = PolymarketResolutionStatus.PROPOSED)
                    .copy(isAcceptingOrders = false),
            ),
            ClosedMarketModel(
                position = createPolymarketPosition(resolutionStatus = PolymarketResolutionStatus.DISPUTED)
                    .copy(isAcceptingOrders = false),
            ),
            ClosedMarketModel(
                position = createPolymarketPosition(resolutionStatus = PolymarketResolutionStatus.UNKNOWN)
                    .copy(isAcceptingOrders = false),
            ),
            ClosedMarketModel(
                position = createPolymarketPosition(resolutionStatus = PolymarketResolutionStatus.RESOLVED)
                    .copy(isAcceptingOrders = false),
            ),
        )

        @JvmStatic
        fun provideTestModels() = listOf(
            UnsellableModel(position = createPolymarketPosition().copy(marketId = null)),
            UnsellableModel(position = createPolymarketPosition().copy(size = BigDecimal.ZERO)),
        )
    }
}