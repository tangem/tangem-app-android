package com.tangem.features.polymarket.impl.common.feed.model

import com.google.common.truth.Truth.assertThat
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.polymarket.model.PolymarketCategoryFilter
import com.tangem.domain.polymarket.model.PolymarketEventsBatch
import com.tangem.domain.polymarket.model.PolymarketEventsBatchAction
import com.tangem.domain.polymarket.model.PolymarketEventsBatchFlow
import com.tangem.domain.polymarket.model.PolymarketEventsBatchingContext
import com.tangem.domain.polymarket.model.PolymarketEventsListConfig
import com.tangem.domain.polymarket.model.PolymarketEventsUpdateRequest
import com.tangem.domain.polymarket.usecase.GetPolymarketEventsBatchFlowUseCase
import com.tangem.features.polymarket.impl.common.feed.ui.state.PolymarketFeedScrollPosition
import com.tangem.pagination.BatchAction
import com.tangem.pagination.BatchListState
import com.tangem.pagination.BatchUpdateResult
import com.tangem.pagination.PaginationStatus
import com.tangem.test.core.createTestingCoroutineDispatcherProvider
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test
import com.tangem.core.res.R
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.wrappedList
import com.tangem.features.polymarket.impl.common.feed.model.converter.PolymarketEventUMConverter
import com.tangem.features.polymarket.impl.common.feed.ui.state.PolymarketFeedContentUM
import com.tangem.features.polymarket.impl.crypto.model.createCryptoEvent
import com.tangem.features.polymarket.impl.crypto.model.duringCryptoWindow
import com.tangem.pagination.Batch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import com.tangem.core.ui.extensions.stringReference
import com.tangem.domain.polymarket.PolymarketLiveQuotesRepository
import com.tangem.domain.polymarket.model.PolymarketEvent
import com.tangem.domain.polymarket.model.PolymarketLiveQuote
import com.tangem.domain.polymarket.usecase.ObservePolymarketLiveQuotesUseCase
import com.tangem.features.polymarket.impl.common.feed.ui.state.PolymarketCryptoWindowUM
import com.tangem.features.polymarket.impl.crypto.model.cryptoWindowId
import com.tangem.features.polymarket.impl.crypto.model.cryptoWindowStart
import io.mockk.verify

@OptIn(ExperimentalCoroutinesApi::class)
internal class PolymarketFeedControllerTest {

    private val getEvents: GetPolymarketEventsBatchFlowUseCase = mockk()
    private val quotesRepository: PolymarketLiveQuotesRepository = mockk()
    private val quoteUpdates = MutableStateFlow(emptyMap<String, PolymarketLiveQuote>())
    private val feeds = mutableListOf<Feed>()
    private val games = PolymarketEventsListConfig(category = 14, filter = PolymarketCategoryFilter.Games)
    private val props = games.copy(filter = PolymarketCategoryFilter.Props)

    @Test
    fun `GIVEN uncached feeds WHEN filter changes and returns THEN each selection reloads and old scopes stop`() = runTest {
        // Arrange
        val controller = controller(shouldCache = false)
        controller.select(games)
        runCurrent()

        // Act
        controller.select(props)
        runCurrent()
        controller.select(games)
        runCurrent()

        // Assert
        assertThat(feeds.map { it.actions.single() }).containsExactly(
            BatchAction.Reload(requestParams = games),
            BatchAction.Reload(requestParams = props),
            BatchAction.Reload(requestParams = games),
        ).inOrder()
        assertThat(feeds.map { it.scope.coroutineContext[Job]?.isActive }).containsExactly(false, false, true).inOrder()
    }

    @Test
    fun `GIVEN cached filters WHEN returning to games THEN pages and scroll use a distinct cache key`() = runTest {
        // Arrange
        val controller = controller(shouldCache = true)
        controller.select(games)
        runCurrent()
        controller.onScrollIdle(index = 7, offset = 12)
        controller.select(props)
        runCurrent()
        controller.onScrollIdle(index = 3, offset = 4)

        // Act
        val restored = controller.select(games)
        runCurrent()

        // Assert
        assertThat(restored).isEqualTo(PolymarketFeedScrollPosition(7, 12))
        assertThat(feeds).hasSize(2)
        assertThat(feeds.map { it.actions.size }).containsExactly(1, 1)
        assertThat(feeds.map { it.scope.coroutineContext[Job]?.isActive }).containsExactly(true, true)
    }

    @Test
    fun `GIVEN a feed WHEN a background task fails THEN other tasks can still handle reload`() = runTest {
        // Arrange
        val controller = controller(shouldCache = false)
        controller.select(games)
        runCurrent()
        val feed = feeds.single()
        val failure = IllegalStateException("Background task failed")
        val errors = mutableListOf<Throwable>()

        // Act
        feed.scope.launch(CoroutineExceptionHandler { _, error -> errors += error }) { throw failure }
        runCurrent()
        controller.reload()
        runCurrent()

        // Assert
        assertThat(errors).containsExactly(failure)
        assertThat(feed.actions).containsExactly(
            BatchAction.Reload(requestParams = games),
            BatchAction.Reload(requestParams = games),
        )
    }

    @Test
    fun `GIVEN a live window on screen WHEN a second passes THEN its card counts down until the feed is paused`() =
        runTest {
            // Arrange
            val controller = showWindow(index = 1)
            val shown = controller.window()?.countdown

            // Act
            advanceTimeBy(1_000)
            runCurrent()
            val afterSecond = controller.window()?.countdown
            controller.pause()
            advanceTimeBy(5_000)
            runCurrent()

            // Assert
            assertThat(shown).isEqualTo(timeLeft("4:00"))
            assertThat(afterSecond).isEqualTo(timeLeft("3:59"))
            assertThat(controller.window()?.countdown).isEqualTo(timeLeft("3:59"))
        }

    @Test
    fun `GIVEN a live window on screen WHEN it ends THEN its quotes are dropped and the card is switched off`() =
        runTest {
            // Arrange
            val controller = showWindow(index = 1)
            val liveSubscribers = quoteUpdates.subscriptionCount.value
            val enabledWhileLive = controller.window()?.outcomes?.map { it.isEnabled }

            // Act
            advanceTimeBy(cryptoWindowStart(index = 2) - duringCryptoWindow(index = 1))
            runCurrent()

            // Assert
            verify(exactly = 1) { quotesRepository.observeLiveQuotes(setOf("up-1", "down-1")) }
            assertThat(liveSubscribers).isEqualTo(1)
            assertThat(quoteUpdates.subscriptionCount.value).isEqualTo(0)
            assertThat(enabledWhileLive).containsExactly(true, true)
            assertThat(controller.window()?.isLive).isFalse()
            assertThat(controller.window()?.countdown).isNull()
            assertThat(controller.window()?.outcomes?.map { it.isEnabled }).containsExactly(false, false)
        }

    @Test
    fun `GIVEN a counting feed WHEN another feed is selected THEN the windows of the new feed count down`() = runTest {
        // Arrange
        val controller = showWindow(index = 1)

        // Act
        controller.select(props)
        runCurrent()
        feeds.first().clear()
        feeds.last().load(createCryptoEvent(index = 2))
        controller.setVisibleEvents(setOf("w2"))
        runCurrent()
        val shown = controller.window()?.countdown
        advanceTimeBy(1_000)
        runCurrent()

        // Assert
        assertThat(shown).isEqualTo(startsIn("4:00"))
        assertThat(controller.window()?.countdown).isEqualTo(startsIn("3:59"))
        assertThat(quoteUpdates.subscriptionCount.value).isEqualTo(0)
    }

    @Test
    fun `GIVEN a counting feed WHEN it is refreshed THEN the windows of the refreshed feed count down`() = runTest {
        // Arrange
        val controller = showWindow(index = 1)

        // Act
        backgroundScope.launch { controller.refresh() }
        runCurrent()
        feeds.last().load(createCryptoEvent(index = 1, title = "Refreshed"))
        runCurrent()
        feeds.first().clear()
        advanceTimeBy(1_000)
        runCurrent()

        // Assert
        val card = (controller.content.value as PolymarketFeedContentUM.Content).events.single()
        assertThat(feeds).hasSize(2)
        assertThat(card.title).isEqualTo(stringReference("Refreshed"))
        assertThat(card.cryptoWindow?.countdown).isEqualTo(timeLeft("3:59"))
        assertThat(quoteUpdates.subscriptionCount.value).isEqualTo(1)
    }

    @Test
    fun `GIVEN a live window on screen WHEN it ends THEN the loaded page is asked again two seconds later`() = runTest {
        // Arrange
        showWindow(index = 1)
        val feed = feeds.single()
        advanceTimeBy(cryptoWindowStart(index = 2) - duringCryptoWindow(index = 1) + 1_999)
        runCurrent()
        val askedBeforeTheMoment = feed.actions.toList()

        // Act
        advanceTimeBy(1)
        runCurrent()

        // Assert
        val asked = feed.actions.last() as BatchAction.UpdateBatches<*, *>
        assertThat(askedBeforeTheMoment.filterIsInstance<BatchAction.UpdateBatches<*, *>>()).isEmpty()
        assertThat(asked.keys).containsExactly(0)
        assertThat(asked.isAsync).isTrue()
    }

    @Test
    fun `GIVEN no crypto clock WHEN a window on screen ends THEN the feed is not asked again`() = runTest {
        // Arrange
        val controller = controller(
            shouldCache = false,
            converter = PolymarketEventUMConverter(
                {}, { _, _, _ -> }, isPhaseTwoEnabled = false, isSportsEnabled = false,
            ),
        )
        controller.select(games)
        controller.resume()
        runCurrent()
        feeds.single().load(createCryptoEvent(index = 0))
        controller.setVisibleEvents(setOf("w0"))
        runCurrent()

        // Act
        advanceTimeBy(cryptoWindowStart(index = 1) + 60_000)
        runCurrent()

        // Assert
        assertThat(feeds.single().actions.filterIsInstance<BatchAction.UpdateBatches<*, *>>()).isEmpty()
    }

    /** A controller a minute into window `w1`, resumed, with window `w<index>` loaded and on screen. */
    private fun TestScope.showWindow(index: Int): PolymarketFeedController {
        every { quotesRepository.observeLiveQuotes(any()) } returns quoteUpdates
        val controller = controller(
            shouldCache = false,
            converter = PolymarketEventUMConverter(
                onEventClick = {},
                onOutcomeClick = { _, _, _ -> },
                isPhaseTwoEnabled = false,
                isSportsEnabled = false,
                cryptoWindowClock = { duringCryptoWindow(index = 1) + currentTime },
            ),
        )
        controller.select(games)
        controller.resume()
        runCurrent()
        feeds.single().load(createCryptoEvent(index = index))
        controller.setVisibleEvents(setOf(cryptoWindowId(index)))
        runCurrent()
        return controller
    }

    private fun timeLeft(time: String) = resourceReference(R.string.prediction_crypto_time_left, wrappedList(time))

    private fun startsIn(time: String) = resourceReference(R.string.prediction_crypto_starts_in, wrappedList(time))

    private fun PolymarketFeedController.window(): PolymarketCryptoWindowUM? =
        (content.value as PolymarketFeedContentUM.Content).events.single().cryptoWindow

    private fun TestScope.controller(
        shouldCache: Boolean,
        converter: PolymarketEventUMConverter = mockk { every { cryptoWindowClock } returns null },
    ): PolymarketFeedController {
        every { getEvents(any(), any(), any()) } answers {
            val context = secondArg<PolymarketEventsBatchingContext>()
            val feed = Feed(context.coroutineScope)
            feeds += feed
            context.actionsFlow.onEach { feed.actions += it }.launchIn(context.coroutineScope)
            feed.batches
        }
        return PolymarketFeedController(
            scope = backgroundScope,
            dispatchers = createTestingCoroutineDispatcherProvider(),
            userWalletId = UserWalletId("011"),
            getEvents = getEvents,
            observeSports = mockk(),
            observeQuotes = ObservePolymarketLiveQuotesUseCase(quotesRepository),
            isSportsEnabled = false,
            eventConverter = converter,
            onStaleData = {},
            shouldCacheFeeds = shouldCache,
        )
    }

    private class Feed(val scope: CoroutineScope) {
        val actions = mutableListOf<PolymarketEventsBatchAction>()
        val state = MutableStateFlow(
            BatchListState<Int, PolymarketEventsBatch>(emptyList(), PaginationStatus.InitialLoading),
        )
        val batches = object : PolymarketEventsBatchFlow {
            override val state = this@Feed.state
            override val updateResults =
                MutableSharedFlow<Pair<PolymarketEventsUpdateRequest, BatchUpdateResult<Int, PolymarketEventsBatch>>>()
        }

        fun clear() {
            state.value = BatchListState(data = emptyList(), status = PaginationStatus.EndOfPagination)
        }

        fun load(event: PolymarketEvent) {
            state.value = BatchListState(
                data = listOf(Batch(0, PolymarketEventsBatch(listOf(event), requestCursor = null))),
                status = PaginationStatus.EndOfPagination,
            )
        }
    }
}