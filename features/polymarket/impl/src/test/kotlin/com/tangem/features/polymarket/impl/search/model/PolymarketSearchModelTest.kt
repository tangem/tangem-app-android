package com.tangem.features.polymarket.impl.search.model

import com.google.common.truth.Truth.assertThat
import com.tangem.core.decompose.model.MutableParamsContainer
import com.tangem.core.navigation.Router
import com.tangem.core.decompose.ui.UiMessageSender
import com.tangem.core.ui.message.EventMessage
import com.tangem.core.ui.message.ModalMessage
import com.tangem.core.ui.extensions.stringReference
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.polymarket.model.PolymarketEvent
import com.tangem.domain.polymarket.model.PolymarketSearchBatchFlow
import com.tangem.domain.polymarket.model.PolymarketSearchBatchingContext
import com.tangem.domain.polymarket.model.PolymarketSearchConfig
import com.tangem.domain.polymarket.model.PolymarketLiveQuote
import com.tangem.domain.polymarket.model.PolymarketSportsState
import com.tangem.domain.polymarket.model.PolymarketTeam
import com.tangem.domain.polymarket.usecase.ObservePolymarketLiveQuotesUseCase
import com.tangem.domain.polymarket.usecase.ObservePolymarketSportsStateUseCase
import com.tangem.domain.polymarket.usecase.SearchPolymarketEventsUseCase
import com.tangem.features.polymarket.impl.common.analytics.PredictionsAnalytics
import com.tangem.features.polymarket.impl.createPolymarketMarket
import com.tangem.features.polymarket.impl.createPolymarketOutcome
import java.math.BigDecimal
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.onCompletion
import kotlinx.coroutines.flow.onStart
import com.tangem.features.polymarket.impl.common.region.PredictionRegionAccess
import com.tangem.features.polymarket.impl.common.region.createPredictionRegionAccess
import com.tangem.features.polymarket.impl.common.region.regionRestrictionsMessage
import com.tangem.features.polymarket.impl.createPolymarketEvent
import com.tangem.features.polymarket.impl.common.FakeSlotHost
import com.tangem.features.polymarket.impl.common.PolymarketOutcomeAccent
import com.tangem.features.polymarket.impl.common.PolymarketOutcomePresentation
import com.tangem.features.polymarket.impl.placeprediction.PlacePredictionComponent
import com.tangem.features.polymarket.impl.quickorder.PolymarketQuickOrderConfig
import com.tangem.features.polymarket.impl.common.feed.ui.state.PolymarketFeedFooterUM
import com.tangem.features.polymarket.impl.navigation.PolymarketEventKind
import com.tangem.features.polymarket.impl.navigation.PolymarketRoute
import com.tangem.features.polymarket.impl.search.PolymarketSearchComponent
import com.tangem.features.polymarket.impl.search.ui.state.PolymarketSearchUM
import com.tangem.pagination.Batch
import com.tangem.pagination.BatchAction
import com.tangem.pagination.BatchFetchResult
import com.tangem.pagination.BatchListState
import com.tangem.pagination.BatchUpdateResult
import com.tangem.pagination.PaginationStatus
import com.tangem.test.core.createTestingCoroutineDispatcherProvider
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.flow.Flow
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import com.tangem.core.res.R
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.wrappedList
import com.tangem.features.polymarket.impl.crypto.model.createCryptoEvent
import com.tangem.features.polymarket.impl.crypto.model.duringCryptoWindow
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import com.tangem.domain.polymarket.model.PolymarketSearchBatchAction
import com.tangem.domain.polymarket.model.PolymarketSearchUpdateRequest
import com.tangem.features.polymarket.impl.crypto.model.cryptoWindowStart

@OptIn(ExperimentalCoroutinesApi::class)
internal class PolymarketSearchModelTest {

    private val router: Router = mockk(relaxed = true)
    private val searchEventsUseCase: SearchPolymarketEventsUseCase = mockk()
    private val messageSender: UiMessageSender = mockk(relaxed = true)
    private val sportsState = MutableStateFlow(PolymarketSportsState(emptyMap()))
    private val sportsResumed = mutableListOf<StateFlow<Boolean>>()
    private val sportsEvents = mutableListOf<Flow<List<PolymarketEvent>>>()
    private val observeSports: ObservePolymarketSportsStateUseCase = mockk {
        every { this@mockk.invoke(any(), any()) } answers {
            sportsEvents += firstArg<Flow<List<PolymarketEvent>>>()
            sportsResumed += secondArg<StateFlow<Boolean>>()
            sportsState
        }
    }
    private val followedQuotes = mutableListOf<Set<String>>()
    private var activeQuoteCollectors = 0
    private val observeQuotes: ObservePolymarketLiveQuotesUseCase = mockk {
        every { this@mockk.invoke(any()) } answers {
            followedQuotes += firstArg<Set<String>>()
            flow<Map<String, PolymarketLiveQuote>> { awaitCancellation() }
                .onStart { activeQuoteCollectors++ }
                .onCompletion { activeQuoteCollectors-- }
        }
    }

    private val batchState = MutableStateFlow(
        BatchListState<Int, List<PolymarketEvent>>(data = emptyList(), status = PaginationStatus.None),
    )
    private val contextSlot = slot<PolymarketSearchBatchingContext>()
    private val dispatchedActions = mutableListOf<PolymarketSearchBatchAction>()

    private var model: PolymarketSearchModel? = null

    @AfterEach
    fun tearDown() {
        model?.onDestroy()
        model = null
        dispatchedActions.clear()
    }

    @Test
    fun `GIVEN a settled query WHEN the debounce passes THEN the trimmed query is searched`() = runTest {
        // Arrange
        val model = createModel(testScope = this)

        // Act
        model.uiState.value.onQueryChange(" uzb ")
        advanceUntilIdle()

        // Assert
        assertThat(reloads()).containsExactly(PolymarketSearchConfig(query = "uzb"))
    }

    @Test
    fun `GIVEN a query below the minimum WHEN the debounce passes THEN nothing is searched`() = runTest {
        // Arrange
        val model = createModel(testScope = this)

        // Act
        model.uiState.value.onQueryChange("uz")
        advanceUntilIdle()

        // Assert
        assertThat(reloads()).isEmpty()
        assertThat(model.uiState.value.content).isEqualTo(PolymarketSearchUM.ContentUM.Initial)
    }

    @Test
    fun `GIVEN rapid typing WHEN it settles THEN only the last query is searched`() = runTest {
        // Arrange
        val model = createModel(testScope = this)

        // Act
        model.uiState.value.onQueryChange("uz")
        advanceTimeBy(200)
        model.uiState.value.onQueryChange("uzb")
        advanceUntilIdle()

        // Assert
        assertThat(reloads()).containsExactly(PolymarketSearchConfig(query = "uzb"))
    }

    @Test
    fun `GIVEN results shown WHEN the query is cleared THEN the search resets to the prompt`() = runTest {
        // Arrange
        val model = createModel(testScope = this)
        model.uiState.value.onQueryChange("uzb")
        advanceUntilIdle()
        batchState.value = BatchListState(
            data = listOf(Batch(key = 0, data = listOf(createEvent()))),
            status = PaginationStatus.Paginating(lastResult = successResult(last = true)),
        )
        advanceUntilIdle()
        assertThat(model.uiState.value.content).isInstanceOf(PolymarketSearchUM.ContentUM.Results::class.java)

        // Act
        model.uiState.value.onQueryChange("")
        advanceUntilIdle()

        // Assert
        assertThat(dispatchedActions.filterIsInstance<BatchAction.Reset>()).isNotEmpty()
        assertThat(model.uiState.value.content).isEqualTo(PolymarketSearchUM.ContentUM.Initial)
    }

    @Test
    fun `GIVEN the search failed WHEN the reload prompt is tapped THEN the same query is searched again`() =
        runTest {
            // Arrange
            val model = createModel(testScope = this)
            model.uiState.value.onQueryChange("uzb")
            advanceUntilIdle()
            batchState.value = BatchListState(
                data = emptyList(),
                status = PaginationStatus.InitialLoadingError(throwable = IllegalStateException("boom")),
            )
            advanceUntilIdle()

            // Act
            (model.uiState.value.content as PolymarketSearchUM.ContentUM.Error).onReloadClick()
            advanceUntilIdle()

            // Assert
            assertThat(reloads()).containsExactly(
                PolymarketSearchConfig(query = "uzb"),
                PolymarketSearchConfig(query = "uzb"),
            )
        }

    @Test
    fun `GIVEN more pages ahead WHEN scrolled near the end THEN the next page is requested`() = runTest {
        // Arrange
        val model = createModel(testScope = this)
        batchState.value = BatchListState(
            data = listOf(Batch(key = 0, data = listOf(createEvent()))),
            status = PaginationStatus.Paginating(lastResult = successResult(last = false)),
        )

        // Act
        model.onLoadMore()
        advanceUntilIdle()

        // Assert
        assertThat(dispatchedActions.filterIsInstance<BatchAction.LoadMore<PolymarketSearchConfig>>())
            .hasSize(1)
    }

    @Test
    fun `GIVEN a failed next page WHEN scrolled near the end THEN that page is retried`() = runTest {
        // Arrange
        val model = createModel(testScope = this)
        model.uiState.value.onQueryChange("trump")
        advanceUntilIdle()
        batchState.value = BatchListState(
            data = listOf(Batch(key = 0, data = listOf(createEvent()))),
            status = PaginationStatus.Paginating(
                lastResult = BatchFetchResult.Error(IllegalStateException("HTTP 500")),
            ),
        )
        advanceUntilIdle()
        dispatchedActions.clear()

        // Act
        model.onLoadMore()
        advanceUntilIdle()

        // Assert
        assertThat(dispatchedActions).hasSize(1)
        assertThat(dispatchedActions.single()).isInstanceOf(BatchAction.LoadMore::class.java)
    }

    @Test
    fun `GIVEN a failed next page WHEN retry is tapped THEN only that page is requested`() = runTest {
        // Arrange
        val model = createModel(testScope = this)
        model.uiState.value.onQueryChange("trump")
        advanceUntilIdle()
        batchState.value = BatchListState(
            data = listOf(Batch(key = 0, data = listOf(createEvent()))),
            status = PaginationStatus.Paginating(
                lastResult = BatchFetchResult.Error(IllegalStateException("HTTP 500")),
            ),
        )
        advanceUntilIdle()
        dispatchedActions.clear()

        // Act
        val content = model.uiState.value.content as PolymarketSearchUM.ContentUM.Results
        (content.footer as PolymarketFeedFooterUM.Error).onRetryClick()
        advanceUntilIdle()

        // Assert
        assertThat(dispatchedActions).hasSize(1)
        assertThat(dispatchedActions.single()).isInstanceOf(BatchAction.LoadMore::class.java)
        assertThat(content.events.map { it.id }).containsExactly("event-1")
    }

    @Test
    fun `GIVEN the last page WHEN scrolled near the end THEN nothing is requested`() = runTest {
        // Arrange
        val model = createModel(testScope = this)
        batchState.value = BatchListState(
            data = listOf(Batch(key = 0, data = listOf(createEvent()))),
            status = PaginationStatus.Paginating(lastResult = successResult(last = true)),
        )

        // Act
        model.onLoadMore()
        advanceUntilIdle()

        // Assert
        assertThat(dispatchedActions.filterIsInstance<BatchAction.LoadMore<PolymarketSearchConfig>>())
            .isEmpty()
    }

    @Test
    fun `GIVEN a soccer event without teams WHEN its card is clicked THEN the details route opens it as no match`() = runTest {
        // Arrange
        val model = createModel(testScope = this)
        model.uiState.value.onQueryChange("uzb")
        advanceUntilIdle()
        batchState.value = BatchListState(
            data = listOf(Batch(key = 0, data = listOf(createEvent(id = "event-1").copy(eventType = "soccer")))),
            status = PaginationStatus.Paginating(lastResult = successResult(last = true)),
        )
        advanceUntilIdle()

        // Act
        (model.uiState.value.content as PolymarketSearchUM.ContentUM.Results).events.single().onClick()

        // Assert
        verify {
            router.push(
                PolymarketRoute.EventDetails(
                    eventId = "event-1",
                    userWalletId = userWalletId,
                    kind = PolymarketEventKind.Event,
                    analyticsOrigin = PredictionsAnalytics.Origin.Search,
                    analyticsEvent = PredictionsAnalytics.EventProperties(
                        id = "event-1",
                        slug = "event-1-slug",
                        type = "soccer",
                    ),
                ),
                any(),
            )
        }
    }

    @Test
    fun `GIVEN results WHEN an outcome is clicked THEN place prediction route is pushed with selected outcome`() = runTest {
        // Arrange
        val model = createModel(testScope = this)
        model.uiState.value.onQueryChange("uzb")
        advanceUntilIdle()
        val event = createEvent(id = "event-1")
        batchState.value = BatchListState(
            data = listOf(Batch(key = 0, data = listOf(event))),
            status = PaginationStatus.Paginating(lastResult = successResult(last = true)),
        )
        advanceUntilIdle()

        // Act
        (model.uiState.value.content as PolymarketSearchUM.ContentUM.Results)
            .events.single()
            .rows.single()
            .outcomes.single()
            .onClick()

        // Assert
        verify {
            router.push(
                PolymarketRoute.PlacePrediction(
                    eventId = "event-1",
                    userWalletId = userWalletId,
                    marketId = "market-1",
                    assetId = "asset-1",
                    orderOrigin = PredictionsAnalytics.Origin.Search,
                    analyticsEvent = PredictionsAnalytics.EventProperties.from(event),
                ),
                any(),
            )
        }
    }

    @Test
    fun `GIVEN a blocked region WHEN an outcome is clicked THEN the restriction is explained AND no order opens`() =
        runTest {
            // Arrange
            val model = createModel(testScope = this, regionAccess = createPredictionRegionAccess(isBlocked = true))
            model.uiState.value.onQueryChange("uzb")
            advanceUntilIdle()
            batchState.value = BatchListState(
                data = listOf(Batch(key = 0, data = listOf(createEvent(id = "event-1")))),
                status = PaginationStatus.Paginating(lastResult = successResult(last = true)),
            )
            advanceUntilIdle()
            val message = slot<EventMessage>()
            every { messageSender.send(capture(message)) } returns Unit

            // Act
            (model.uiState.value.content as PolymarketSearchUM.ContentUM.Results)
                .events.single()
                .rows.single()
                .outcomes.single()
                .onClick()

            // Assert
            verify(exactly = 0) { router.push(any<PolymarketRoute.PlacePrediction>(), any()) }
            assertThat((message.captured as ModalMessage).messageModalUM.content)
                .isEqualTo(regionRestrictionsMessage().messageModalUM.content)
        }

    @Test
    fun `WHEN close is clicked THEN the router pops`() = runTest {
        // Arrange
        val model = createModel(testScope = this)

        // Act
        model.uiState.value.onCloseClick()

        // Assert
        verify { router.pop(any()) }
    }

    private fun reloads(): List<PolymarketSearchConfig> = dispatchedActions
        .filterIsInstance<BatchAction.Reload<PolymarketSearchConfig>>()
        .map { it.requestParams }

    private val userWalletId = UserWalletId("011")

    @ParameterizedTest
    @ValueSource(booleans = [true, false])
    fun `GIVEN a crypto window among the results WHEN shown THEN it is a window card only with the crypto toggle on`(
        isCryptoUpDownEnabled: Boolean,
    ) = runTest {
        // Arrange
        val model = createModel(testScope = this, isCryptoUpDownEnabled = isCryptoUpDownEnabled)
        model.uiState.value.onQueryChange("bitcoin")
        advanceUntilIdle()

        // Act
        batchState.value = resultsOf(createCryptoEvent(index = 1))
        advanceUntilIdle()

        // Assert
        val card = (model.uiState.value.content as PolymarketSearchUM.ContentUM.Results).events.single()
        assertThat(card.cryptoWindow != null).isEqualTo(isCryptoUpDownEnabled)
        assertThat(card.rows.isEmpty()).isEqualTo(isCryptoUpDownEnabled)
    }

    @ParameterizedTest
    @ValueSource(booleans = [true, false])
    fun `GIVEN a crypto window among the results WHEN its outcome tapped THEN quick order opens with the toggle on`(
        isCryptoUpDownEnabled: Boolean,
    ) = runTest {
        // Arrange
        val model = createModel(testScope = this, isCryptoUpDownEnabled = isCryptoUpDownEnabled)
        val quickOrders = FakeSlotHost(model.quickOrderNavigation)
        val event = createCryptoEvent(index = 1)
        val windowEndMillis = event.cryptoWindow?.end?.toEpochMilli()
        model.uiState.value.onQueryChange("bitcoin")
        advanceUntilIdle()
        batchState.value = resultsOf(event)
        advanceUntilIdle()
        val card = (model.uiState.value.content as PolymarketSearchUM.ContentUM.Results).events.single()

        // Act
        val outcomes = card.cryptoWindow?.outcomes ?: card.rows.single().outcomes
        outcomes.first().onClick()

        // Assert
        val expectedEvent = PredictionsAnalytics.EventProperties.from(event)
        if (isCryptoUpDownEnabled) {
            assertThat(quickOrders.configuration).isEqualTo(
                PolymarketQuickOrderConfig(
                    order = PlacePredictionComponent.Params.Buy(
                        userWalletId = userWalletId,
                        eventId = "w1",
                        marketId = "market-1",
                        assetId = "up-1",
                        closesAtMillis = windowEndMillis,
                        orderOrigin = PredictionsAnalytics.Origin.Search,
                        analyticsEvent = expectedEvent,
                    ),
                    eventTitle = "Bitcoin Up or Down 1",
                    windowEndMillis = windowEndMillis,
                ),
            )
            verify(exactly = 0) { router.push(any(), any()) }
        } else {
            assertThat(quickOrders.configuration).isNull()
            verify {
                router.push(
                    PolymarketRoute.PlacePrediction(
                        userWalletId = userWalletId,
                        eventId = "w1",
                        marketId = "market-1",
                        assetId = "up-1",
                        orderOrigin = PredictionsAnalytics.Origin.Search,
                        analyticsEvent = expectedEvent,
                    ),
                    any(),
                )
            }
        }
    }

    @Test
    fun `GIVEN a live window on the search screen WHEN seconds pass THEN it counts down until the screen is left`() =
        runTest {
            // Arrange
            val model = createModel(testScope = this, isCryptoUpDownEnabled = true)
            model.uiState.value.onQueryChange("bitcoin")
            advanceUntilIdle()
            batchState.value = resultsOf(createCryptoEvent(index = 1))
            model.onVisibleEventsChange(setOf("w1"))
            model.onResume()
            runCurrent()
            val shown = model.countdown()

            // Act
            advanceTimeBy(1_000)
            runCurrent()
            val afterSecond = model.countdown()
            model.onPause()
            advanceTimeBy(5_000)
            runCurrent()

            // Assert
            assertThat(shown).isEqualTo(timeLeft("4:00"))
            assertThat(afterSecond).isEqualTo(timeLeft("3:59"))
            assertThat(model.countdown()).isEqualTo(timeLeft("3:59"))
        }

    @Test
    fun `GIVEN a live window far below the shown results WHEN seconds pass THEN the results are not redrawn`() =
        runTest {
            // Arrange
            val model = createModel(testScope = this, isCryptoUpDownEnabled = true)
            model.uiState.value.onQueryChange("bitcoin")
            advanceUntilIdle()
            val plain = (0..6).map { createPolymarketEvent(id = "plain-$it") }
            batchState.value = resultsOf(*plain.toTypedArray(), createCryptoEvent(index = 1))
            model.onVisibleEventsChange(setOf("plain-0", "plain-1"))
            model.onResume()
            runCurrent()
            val shown = model.uiState.value.content

            // Act
            advanceTimeBy(5_000)
            runCurrent()

            // Assert
            assertThat(model.uiState.value.content).isSameInstanceAs(shown)
        }

    @Test
    fun `GIVEN a window counting down WHEN the query is cut below the minimum THEN the prompt stays over the ticks`() =
        runTest {
            // Arrange
            val model = createModel(testScope = this, isCryptoUpDownEnabled = true)
            model.uiState.value.onQueryChange("bitcoin")
            advanceUntilIdle()
            batchState.value = resultsOf(createCryptoEvent(index = 1))
            model.onVisibleEventsChange(setOf("w1"))
            model.onResume()
            runCurrent()

            // Act
            model.uiState.value.onQueryChange("bi")
            advanceTimeBy(3_000)
            runCurrent()

            // Assert
            assertThat(model.uiState.value.content).isEqualTo(PolymarketSearchUM.ContentUM.Initial)
            model.onPause()
        }

    @Test
    fun `GIVEN the crypto toggle off WHEN a live window is among the shown results THEN they are not redrawn`() =
        runTest {
            // Arrange
            val model = createModel(testScope = this, isCryptoUpDownEnabled = false)
            model.uiState.value.onQueryChange("bitcoin")
            advanceUntilIdle()
            batchState.value = resultsOf(createCryptoEvent(index = 1))
            model.onVisibleEventsChange(setOf("w1"))
            model.onResume()
            runCurrent()
            val shown = model.uiState.value.content

            // Act
            advanceTimeBy(5_000)
            runCurrent()

            // Assert
            assertThat(model.uiState.value.content).isSameInstanceAs(shown)
        }

    @Test
    fun `GIVEN results on screen WHEN another query is searched THEN the ids of the old results stop counting`() =
        runTest {
            // Arrange
            val model = createModel(testScope = this, isCryptoUpDownEnabled = true)
            model.uiState.value.onQueryChange("bitcoin")
            advanceUntilIdle()
            val plain = (0..6).map { createPolymarketEvent(id = "plain-$it") }
            batchState.value = resultsOf(createCryptoEvent(index = 1), *plain.toTypedArray())
            model.onVisibleEventsChange(setOf("w1"))
            model.onResume()
            runCurrent()

            // Act
            model.uiState.value.onQueryChange("bitcoin up")
            advanceTimeBy(600)
            runCurrent()
            val shown = model.uiState.value.content
            advanceTimeBy(5_000)
            runCurrent()

            // Assert
            assertThat(model.uiState.value.content).isSameInstanceAs(shown)
            model.onPause()
        }

    @ParameterizedTest
    @ValueSource(booleans = [true, false])
    fun `GIVEN a window among the shown results WHEN it ends THEN the loaded pages are asked again with the toggle on`(
        isCryptoUpDownEnabled: Boolean,
    ) = runTest {
        // Arrange
        val model = createModel(testScope = this, isCryptoUpDownEnabled = isCryptoUpDownEnabled)
        model.uiState.value.onQueryChange("bitcoin")
        advanceUntilIdle()
        batchState.value = BatchListState(
            data = listOf(
                Batch(key = 0, data = listOf(createCryptoEvent(index = 1))),
                Batch(key = 1, data = listOf(createPolymarketEvent(id = "plain"))),
            ),
            status = PaginationStatus.EndOfPagination,
        )
        model.onVisibleEventsChange(setOf("w1"))
        model.onResume()
        runCurrent()

        // Act
        val untilReload = cryptoWindowStart(index = 2) + 2_000 - (duringCryptoWindow(index = 1) + currentTime)
        advanceTimeBy(untilReload - 1)
        runCurrent()
        val askedBeforeTheMoment = refreshes()
        advanceTimeBy(1)
        runCurrent()
        model.onPause()

        // Assert
        assertThat(askedBeforeTheMoment).isEmpty()
        assertThat(refreshes().map { it.keys }).isEqualTo(if (isCryptoUpDownEnabled) listOf(setOf(0, 1)) else emptyList())
        assertThat(refreshes().map { it.updateRequest }).isEqualTo(
            if (isCryptoUpDownEnabled) {
                listOf(PolymarketSearchUpdateRequest(PolymarketSearchConfig(query = "bitcoin"), isListComplete = true))
            } else {
                emptyList()
            },
        )
        assertThat(refreshes().map { it.isAsync }).isEqualTo(if (isCryptoUpDownEnabled) listOf(true) else emptyList())
    }

    @Test
    fun `GIVEN results that have more pages behind them WHEN a window ends THEN the ask says the list is not complete`() =
        runTest {
            // Arrange
            val model = createModel(testScope = this, isCryptoUpDownEnabled = true)
            model.uiState.value.onQueryChange("bitcoin")
            advanceUntilIdle()
            batchState.value = BatchListState(
                data = listOf(Batch(key = 0, data = listOf(createCryptoEvent(index = 1)))),
                status = PaginationStatus.Paginating(
                    lastResult = BatchFetchResult.Success(data = emptyList(), isEmpty = false, isLast = false),
                ),
            )
            model.onVisibleEventsChange(setOf("w1"))
            model.onResume()
            runCurrent()

            // Act
            advanceTimeBy(cryptoWindowStart(index = 2) + 2_000 - (duringCryptoWindow(index = 1) + currentTime))
            runCurrent()
            model.onPause()

            // Assert
            assertThat(refreshes().map { it.updateRequest }).containsExactly(
                PolymarketSearchUpdateRequest(PolymarketSearchConfig(query = "bitcoin"), isListComplete = false),
            )
        }

    @Test
    fun `GIVEN a window about to end WHEN a longer query is searched THEN its results are asked with the new query`() =
        runTest {
            // Arrange
            val model = createModel(testScope = this, isCryptoUpDownEnabled = true)
            model.uiState.value.onQueryChange("bitcoin")
            advanceUntilIdle()
            batchState.value = resultsOf(createCryptoEvent(index = 1))
            model.onVisibleEventsChange(setOf("w1"))
            model.onResume()
            runCurrent()

            // Act
            model.uiState.value.onQueryChange("bitcoin up")
            advanceTimeBy(600)
            runCurrent()
            model.onVisibleEventsChange(setOf("w1"))
            advanceTimeBy(cryptoWindowStart(index = 2) + 60_000 - (duringCryptoWindow(index = 1) + currentTime))
            runCurrent()
            model.onPause()

            // Assert
            assertThat(refreshes().map { it.updateRequest }).containsExactly(
                PolymarketSearchUpdateRequest(PolymarketSearchConfig(query = "bitcoin up"), isListComplete = true),
            )
        }

    @Test
    fun `GIVEN a window about to end WHEN another query is searched THEN the results of the old one are not asked`() =
        runTest {
            // Arrange
            val model = createModel(testScope = this, isCryptoUpDownEnabled = true)
            model.uiState.value.onQueryChange("bitcoin")
            advanceUntilIdle()
            batchState.value = resultsOf(createCryptoEvent(index = 1))
            model.onVisibleEventsChange(setOf("w1"))
            model.onResume()
            runCurrent()

            // Act
            model.uiState.value.onQueryChange("bi")
            advanceTimeBy(600)
            runCurrent()
            model.onVisibleEventsChange(setOf("w1"))
            advanceTimeBy(cryptoWindowStart(index = 2) - duringCryptoWindow(index = 1) + 60_000)
            runCurrent()
            model.onPause()

            // Assert
            assertThat(refreshes()).isEmpty()
        }

    @Test
    fun `GIVEN sports on and the screen resumed WHEN a live game is found THEN its score is shown and its quotes followed`() =
        runTest {
            // Arrange
            val model = createModel(testScope = this, isSportsEnabled = true)
            model.uiState.value.onQueryChange("warriors")
            advanceUntilIdle()

            // Act
            batchState.value = resultsOf(liveMatch())
            sportsState.value = PolymarketSportsState(mapOf(MATCH_ID to liveGame()))
            model.onVisibleEventsChange(setOf(MATCH_ID))
            model.onResume()
            runCurrent()

            // Assert
            val card = (model.uiState.value.content as PolymarketSearchUM.ContentUM.Results).events.single()
            assertThat(card.sports?.let { listOf(it.homeScore, it.awayScore) }).isEqualTo(listOf("1", "2"))
            assertThat(sportsResumed.single().value).isTrue()
            assertThat(followedQuotes).containsExactly(setOf("away", "home"))
            model.onPause()
        }

    @Test
    fun `GIVEN a live game followed WHEN the query is cleared THEN the scores socket follows no games`() = runTest {
        // Arrange
        val model = createModel(testScope = this, isSportsEnabled = true)
        model.uiState.value.onQueryChange("warriors")
        advanceUntilIdle()
        batchState.value = resultsOf(liveMatch())
        model.onResume()
        runCurrent()
        val followedGames = mutableListOf<List<PolymarketEvent>>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            sportsEvents.single().collect { followedGames += it }
        }

        // Act
        model.uiState.value.onQueryChange("")
        advanceUntilIdle()
        batchState.value = BatchListState(data = emptyList(), status = PaginationStatus.None)
        runCurrent()

        // Assert
        assertThat(followedGames.first()).isNotEmpty()
        assertThat(followedGames.last()).isEmpty()
        model.onPause()
    }

    @Test
    fun `GIVEN live games followed WHEN a new query loads or fails THEN previous query games are no longer followed`() =
        runTest {
            // Arrange
            val model = createModel(testScope = this, isSportsEnabled = true)
            model.uiState.value.onQueryChange("warriors")
            advanceUntilIdle()
            batchState.value = resultsOf(liveMatch())
            model.onResume()
            runCurrent()
            val followedGames = mutableListOf<List<PolymarketEvent>>()
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
                sportsEvents.single().collect { followedGames += it }
            }

            // Act
            batchState.value = BatchListState(data = emptyList(), status = PaginationStatus.InitialLoading)
            runCurrent()
            val whileLoading = followedGames.last()
            batchState.value = BatchListState(
                data = emptyList(),
                status = PaginationStatus.InitialLoadingError(RuntimeException("network")),
            )
            runCurrent()

            // Assert
            assertThat(followedGames.first()).isNotEmpty()
            assertThat(whileLoading).isEmpty()
            assertThat(followedGames.last()).isEmpty()
            model.onPause()
        }

    @Test
    fun `GIVEN sports and crypto Up Down off WHEN results are shown THEN neither scores nor quotes are observed`() =
        runTest {
            // Arrange
            val model = createModel(testScope = this, isSportsEnabled = false)
            model.uiState.value.onQueryChange("warriors")
            advanceUntilIdle()

            // Act
            batchState.value = resultsOf(liveMatch().copy(isLive = true), createCryptoEvent(index = 1))
            model.onVisibleEventsChange(setOf(MATCH_ID, "w1"))
            model.onResume()
            runCurrent()

            // Assert
            verify(exactly = 0) { observeSports.invoke(any(), any()) }
            verify(exactly = 0) { observeQuotes.invoke(any()) }
            assertThat((model.uiState.value.content as PolymarketSearchUM.ContentUM.Results).events.first().sports)
                .isNull()
            model.onPause()
        }

    @Test
    fun `GIVEN live data followed WHEN the screen pauses THEN the scores and quotes subscriptions stop`() = runTest {
        // Arrange
        val model = createModel(testScope = this, isSportsEnabled = true)
        model.uiState.value.onQueryChange("warriors")
        advanceUntilIdle()
        batchState.value = resultsOf(liveMatch())
        sportsState.value = PolymarketSportsState(mapOf(MATCH_ID to liveGame()))
        model.onVisibleEventsChange(setOf(MATCH_ID))
        model.onResume()
        runCurrent()
        val collectorsWhileResumed = activeQuoteCollectors

        // Act
        model.onPause()
        runCurrent()

        // Assert
        assertThat(collectorsWhileResumed).isEqualTo(1)
        assertThat(activeQuoteCollectors).isEqualTo(0)
        assertThat(sportsResumed.single().value).isFalse()
    }

    @Test
    fun `GIVEN results shown WHEN the scores socket resnapshots THEN the shown results are asked again`() = runTest {
        // Arrange
        val model = createModel(testScope = this, isSportsEnabled = true)
        model.uiState.value.onQueryChange("warriors")
        advanceUntilIdle()
        batchState.value = resultsOf(liveMatch())
        model.onResume()
        runCurrent()

        // Act
        sportsState.value = PolymarketSportsState(mapOf(MATCH_ID to liveGame()), resnapshotRevision = 1)
        runCurrent()

        // Assert
        assertThat(refreshes().map { it.updateRequest }).containsExactly(
            PolymarketSearchUpdateRequest(PolymarketSearchConfig(query = "warriors"), isListComplete = true),
        )
        model.onPause()
    }

    @Test
    fun `GIVEN fast orders and sports on WHEN a live game outcome is tapped THEN the quick order opens`() = runTest {
        // Arrange
        val model = createModel(testScope = this, isSportsEnabled = true, isFastOrdersEnabled = true)
        val quickOrders = FakeSlotHost(model.quickOrderNavigation)
        model.uiState.value.onQueryChange("warriors")
        advanceUntilIdle()
        batchState.value = resultsOf(liveMatch())
        sportsState.value = PolymarketSportsState(mapOf(MATCH_ID to liveGame()))
        runCurrent()
        val card = (model.uiState.value.content as PolymarketSearchUM.ContentUM.Results).events.single()

        // Act
        card.rows.single().outcomes.single { it.assetId == "home" }.onClick()

        // Assert
        assertThat(quickOrders.configuration).isEqualTo(
            PolymarketQuickOrderConfig(
                order = PlacePredictionComponent.Params.Buy(
                    userWalletId = userWalletId,
                    eventId = MATCH_ID,
                    marketId = "market-1",
                    assetId = "home",
                    outcomePresentation = PolymarketOutcomePresentation(
                        title = stringReference("Warriors"),
                        accent = PolymarketOutcomeAccent.Error,
                    ),
                    orderOrigin = PredictionsAnalytics.Origin.Search,
                    analyticsEvent = PredictionsAnalytics.EventProperties.from(liveMatch()),
                ),
                eventTitle = "Warriors vs Lions",
                windowEndMillis = null,
            ),
        )
        verify(exactly = 0) { router.push(any(), any()) }
    }

    @Test
    fun `GIVEN fast orders off and sports on WHEN a live game outcome is tapped THEN the order route is pushed`() =
        runTest {
            // Arrange
            val model = createModel(testScope = this, isSportsEnabled = true, isFastOrdersEnabled = false)
            val quickOrders = FakeSlotHost(model.quickOrderNavigation)
            model.uiState.value.onQueryChange("warriors")
            advanceUntilIdle()
            batchState.value = resultsOf(liveMatch())
            sportsState.value = PolymarketSportsState(mapOf(MATCH_ID to liveGame()))
            runCurrent()
            val card = (model.uiState.value.content as PolymarketSearchUM.ContentUM.Results).events.single()

            // Act
            card.rows.single().outcomes.single { it.assetId == "home" }.onClick()

            // Assert
            assertThat(card.sports).isNotNull()
            assertThat(quickOrders.configuration).isNull()
            verify {
                router.push(
                    PolymarketRoute.PlacePrediction(
                        userWalletId = userWalletId,
                        eventId = MATCH_ID,
                        marketId = "market-1",
                        assetId = "home",
                        outcomePresentation = PolymarketOutcomePresentation(
                            title = stringReference("Warriors"),
                            accent = PolymarketOutcomeAccent.Error,
                        ),
                        orderOrigin = PredictionsAnalytics.Origin.Search,
                        analyticsEvent = PredictionsAnalytics.EventProperties.from(liveMatch()),
                    ),
                    any(),
                )
            }
        }

    @Test
    fun `GIVEN sports off WHEN a live game outcome is tapped THEN the order route is pushed`() = runTest {
        // Arrange
        val model = createModel(testScope = this, isSportsEnabled = false, isFastOrdersEnabled = true)
        val quickOrders = FakeSlotHost(model.quickOrderNavigation)
        model.uiState.value.onQueryChange("warriors")
        advanceUntilIdle()
        batchState.value = resultsOf(liveMatch())
        sportsState.value = PolymarketSportsState(mapOf(MATCH_ID to liveGame()))
        runCurrent()
        val card = (model.uiState.value.content as PolymarketSearchUM.ContentUM.Results).events.single()

        // Act
        card.rows.single().outcomes.single { it.assetId == "home" }.onClick()

        // Assert
        assertThat(quickOrders.configuration).isNull()
        verify {
            router.push(
                PolymarketRoute.PlacePrediction(
                    userWalletId = userWalletId,
                    eventId = MATCH_ID,
                    marketId = "market-1",
                    assetId = "home",
                    orderOrigin = PredictionsAnalytics.Origin.Search,
                    analyticsEvent = PredictionsAnalytics.EventProperties.from(liveMatch()),
                ),
                any(),
            )
        }
    }

    @Test
    fun `GIVEN only the crypto toggle on WHEN a live window is shown THEN its quotes are followed without scores`() =
        runTest {
            // Arrange
            val model = createModel(testScope = this, isCryptoUpDownEnabled = true, isSportsEnabled = false)
            model.uiState.value.onQueryChange("bitcoin")
            advanceUntilIdle()

            // Act
            batchState.value = resultsOf(createCryptoEvent(index = 1), liveMatch())
            model.onVisibleEventsChange(setOf("w1"))
            model.onResume()
            runCurrent()

            // Assert
            assertThat(followedQuotes).containsExactly(setOf("up-1", "down-1"))
            verify(exactly = 0) { observeSports.invoke(any(), any()) }
            model.onPause()
        }

    private fun liveMatch(): PolymarketEvent = createPolymarketEvent(
        id = MATCH_ID,
        title = "Warriors vs Lions",
        markets = listOf(
            createPolymarketMarket(
                title = "Warriors vs Lions",
                outcomes = listOf(
                    createPolymarketOutcome(assetId = "away", title = "Lions", probability = BigDecimal("0.4")),
                    createPolymarketOutcome(assetId = "home", title = "Warriors", probability = BigDecimal("0.6")),
                ),
            ),
        ),
    ).copy(gameId = "11", teams = listOf(AWAY, HOME))

    private fun liveGame() = PolymarketSportsState.Game(
        gameId = "11", score = PolymarketSportsState.Score(2, 1), period = "Q3", isLive = true, isEnded = false,
        home = PolymarketSportsState.Team(HOME, 1), away = PolymarketSportsState.Team(AWAY, 0), isStale = false,
    )

    private fun refreshes() =
        dispatchedActions.filterIsInstance<BatchAction.UpdateBatches<Int, PolymarketSearchUpdateRequest>>()

    private fun resultsOf(vararg events: PolymarketEvent) = BatchListState(
        data = listOf(Batch(key = 0, data = events.toList())),
        status = PaginationStatus.EndOfPagination,
    )

    private fun timeLeft(time: String) = resourceReference(R.string.prediction_crypto_time_left, wrappedList(time))

    private fun PolymarketSearchModel.countdown() =
        (uiState.value.content as PolymarketSearchUM.ContentUM.Results).events.single().cryptoWindow?.countdown

    private fun createModel(
        testScope: TestScope,
        regionAccess: PredictionRegionAccess = createPredictionRegionAccess(),
        isCryptoUpDownEnabled: Boolean = false,
        isSportsEnabled: Boolean = false,
        isFastOrdersEnabled: Boolean = false,
    ): PolymarketSearchModel {
        every { searchEventsUseCase(any(), capture(contextSlot), any()) } answers {
            // The model owns the actions flow; collecting it here is what makes the dispatched actions assertable.
            contextSlot.captured.actionsFlow
                .onEach { dispatchedActions += it }
                // Unconfined so an action lands in [dispatchedActions] as soon as the model emits it.
                .launchIn(
                    CoroutineScope(
                        testScope.backgroundScope.coroutineContext +
                            UnconfinedTestDispatcher(testScope.testScheduler),
                    ),
                )

            object : PolymarketSearchBatchFlow {
                override val state: StateFlow<BatchListState<Int, List<PolymarketEvent>>> = batchState
                override val updateResults:
                    SharedFlow<Pair<PolymarketSearchUpdateRequest, BatchUpdateResult<Int, List<PolymarketEvent>>>> =
                    MutableSharedFlow()
            }
        }

        return PolymarketSearchModel(
            paramsContainer = MutableParamsContainer(
                value = PolymarketSearchComponent.Params(userWalletId = userWalletId),
            ),
            router = router,
            dispatchers = testScope.createTestingCoroutineDispatcherProvider(),
            messageSender = messageSender,
            regionAccess = regionAccess,
            searchPolymarketEventsUseCase = searchEventsUseCase,
            polymarketFeatureToggles = mockk {
                every { this@mockk.isPolymarketPhaseTwoEnabled } returns false
                every { this@mockk.isPolymarketSportsEnabled } returns isSportsEnabled
                every { this@mockk.isPolymarketCryptoUpDownEnabled } returns isCryptoUpDownEnabled
                every { this@mockk.isPolymarketFastOrdersEnabled } returns isFastOrdersEnabled
                every { this@mockk.isPolymarketSoccerMatchEnabled } returns false
                every { this@mockk.isPolymarketAmericanFootballMatchEnabled } returns false
            },
            serverClock = { duringCryptoWindow(index = 1) + testScope.currentTime },
            observeSports = observeSports,
            observeQuotes = observeQuotes,
        ).also { created ->
            model = created
            testScope.backgroundScope.launch {
                try {
                    awaitCancellation()
                } finally {
                    created.onDestroy()
                }
            }
        }
    }

    private fun successResult(last: Boolean) = BatchFetchResult.Success(
        data = listOf(createEvent()),
        isEmpty = false,
        isLast = last,
    )

    private fun createEvent(id: String = "event-1"): PolymarketEvent = createPolymarketEvent(
        id = id,
        slug = "$id-slug",
    )

    private companion object {
        const val MATCH_ID = "match"
        val HOME = PolymarketTeam("Warriors", "gsw", null, null, "home")
        val AWAY = PolymarketTeam("Detroit Lions", "det", "Lions", null, "away")
    }
}