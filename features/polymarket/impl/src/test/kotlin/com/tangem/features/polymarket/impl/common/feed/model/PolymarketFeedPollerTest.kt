package com.tangem.features.polymarket.impl.common.feed.model

import com.google.common.truth.Truth.assertThat
import com.tangem.domain.polymarket.model.PolymarketDisplayMode
import com.tangem.domain.polymarket.model.PolymarketEvent
import com.tangem.domain.polymarket.model.PolymarketEventsBatch
import com.tangem.domain.polymarket.model.PolymarketEventsBatchAction
import com.tangem.domain.polymarket.model.PolymarketEventsBatchFlow
import com.tangem.domain.polymarket.model.PolymarketEventsBatchListState
import com.tangem.domain.polymarket.model.PolymarketEventsListConfig
import com.tangem.domain.polymarket.model.PolymarketEventsUpdateRequest
import com.tangem.domain.polymarket.model.PolymarketStatus
import com.tangem.pagination.Batch
import com.tangem.pagination.BatchAction
import com.tangem.pagination.BatchUpdateResult
import com.tangem.pagination.PaginationStatus
import com.tangem.pagination.exception.OperationWIthTheSameIdInProgress
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

@OptIn(ExperimentalCoroutinesApi::class)
internal class PolymarketFeedPollerTest {

    private val batchState = MutableStateFlow(
        PolymarketEventsBatchListState(data = emptyList(), status = PaginationStatus.InitialLoading),
    )

    private val refreshResults =
        MutableSharedFlow<Pair<PolymarketEventsUpdateRequest, BatchUpdateResult<Int, PolymarketEventsBatch>>>(
            extraBufferCapacity = REPLAY_CAPACITY,
        )

    private val actionsFlow = MutableSharedFlow<PolymarketEventsBatchAction>(replay = REPLAY_CAPACITY)

    private val batchFlow = object : PolymarketEventsBatchFlow {
        override val state = batchState
        override val updateResults = refreshResults
    }

    private var staleDataReports = 0

    @Test
    fun `GIVEN a visible page older than the poll interval WHEN the tick fires THEN it is refreshed`() = runTest {
        // Arrange
        pollFeed(pages = arrayOf(page(key = 0, eventIds = arrayOf("event-1"), cursor = "cursor-0")))

        // Act
        passPollInterval()

        // Assert
        assertThat(refreshRequests())
            .containsExactly(PolymarketEventsUpdateRequest(batchKey = 0, config = CONFIG))
    }

    @Test
    fun `GIVEN a delayed initial response WHEN twenty seconds from load start pass THEN the page is refreshed`() =
        runTest {
            val poller = startPoller()
            poller.resume()
            poller.setVisibleEventIds(setOf("event-1"))
            runCurrent()

            advanceTimeBy(5.seconds)
            batchState.value = PolymarketEventsBatchListState(
                data = listOf(page(key = 0, eventIds = arrayOf("event-1"))),
                status = PaginationStatus.EndOfPagination,
            )
            runCurrent()
            advanceTimeBy(15.seconds - 1.milliseconds)
            runCurrent()
            assertThat(refreshRequests()).isEmpty()

            advanceTimeBy(1.milliseconds)
            runCurrent()
            assertThat(refreshedKeys()).containsExactly(0)
        }

    @Test
    fun `GIVEN an active ticker WHEN feed reloads between ticks THEN the first refresh uses the new load start`() =
        runTest {
            val poller = pollFeed(pages = arrayOf(page(key = 0, eventIds = arrayOf("event-1"))))
            advanceTimeBy(7.seconds)
            poller.onFeedReloaded(CONFIG)
            batchState.value = PolymarketEventsBatchListState(
                data = emptyList(),
                status = PaginationStatus.InitialLoading,
            )
            runCurrent()
            advanceTimeBy(5.seconds)
            batchState.value = PolymarketEventsBatchListState(
                data = listOf(page(key = 0, eventIds = arrayOf("event-1"))),
                status = PaginationStatus.EndOfPagination,
            )
            runCurrent()

            advanceTimeBy(15.seconds - 1.milliseconds)
            runCurrent()
            assertThat(refreshRequests()).isEmpty()
            advanceTimeBy(1.milliseconds)
            runCurrent()
            assertThat(refreshedKeys()).containsExactly(0)
        }

    @Test
    fun `GIVEN a paused feed WHEN it reloads THEN polling stays paused until resume`() = runTest {
        val poller = pollFeed(pages = arrayOf(page(key = 0, eventIds = arrayOf("event-1"))))
        poller.pause()
        advanceTimeBy(7.seconds)
        poller.onFeedReloaded(CONFIG)
        batchState.value = PolymarketEventsBatchListState(
            data = emptyList(),
            status = PaginationStatus.InitialLoading,
        )
        runCurrent()
        advanceTimeBy(5.seconds)
        batchState.value = PolymarketEventsBatchListState(
            data = listOf(page(key = 0, eventIds = arrayOf("event-1"))),
            status = PaginationStatus.EndOfPagination,
        )
        runCurrent()
        passPollInterval()
        assertThat(refreshRequests()).isEmpty()

        poller.resume()
        runCurrent()
        assertThat(refreshedKeys()).containsExactly(0)
    }

    @Test
    fun `GIVEN another page loaded later WHEN the first interval ends THEN only the first page is stale`() = runTest {
        val firstPage = page(key = 0, eventIds = arrayOf("event-1"))
        val poller = pollFeed(pages = arrayOf(firstPage))
        advanceTimeBy(15.seconds)
        batchState.value = PolymarketEventsBatchListState(
            data = listOf(firstPage, page(key = 1, eventIds = arrayOf("event-2"))),
            status = PaginationStatus.EndOfPagination,
        )
        poller.setVisibleEventIds(setOf("event-1", "event-2"))
        runCurrent()

        advanceTimeBy(5.seconds)
        runCurrent()
        assertThat(refreshedKeys()).containsExactly(0)
    }

    @Test
    fun `GIVEN a page loaded a moment ago WHEN scrolling stops THEN nothing is requested`() = runTest {
        // Arrange
        val poller = pollFeed(pages = arrayOf(page(key = 0, eventIds = arrayOf("event-1"))))

        // Act
        poller.onScrollIdle()
        runCurrent()

        // Assert
        assertThat(refreshRequests()).isEmpty()
    }

    @Test
    fun `GIVEN a stale page WHEN scrolling stops THEN it is refreshed ahead of the schedule`() = runTest {
        // Arrange
        val poller = pollFeed(pages = arrayOf(page(key = 0, eventIds = arrayOf("event-1"))))
        advanceTimeBy(STALE_AFTER)

        // Act
        poller.onScrollIdle()
        runCurrent()

        // Assert
        assertThat(refreshedKeys()).containsExactly(0)
    }

    @Test
    fun `GIVEN the screen in the background WHEN the poll interval passes THEN nothing is requested`() = runTest {
        // Arrange
        val poller = pollFeed(pages = arrayOf(page(key = 0, eventIds = arrayOf("event-1"))))
        poller.pause()
        runCurrent()

        // Act
        passPollInterval()

        // Assert
        assertThat(refreshRequests()).isEmpty()
    }

    @Test
    fun `GIVEN a page gone stale in the background WHEN the screen returns THEN it is refreshed at once`() = runTest {
        // Arrange
        val poller = pollFeed(pages = arrayOf(page(key = 0, eventIds = arrayOf("event-1"))))
        poller.pause()
        runCurrent()
        advanceTimeBy(STALE_AFTER * 2)
        runCurrent()

        // Act
        poller.resume()
        runCurrent()

        // Assert
        assertThat(refreshedKeys()).containsExactly(0)
    }

    @Test
    fun `GIVEN a refresh still in flight WHEN the next tick fires THEN the page is not requested twice`() = runTest {
        // Arrange
        pollFeed(pages = arrayOf(page(key = 0, eventIds = arrayOf("event-1"))))
        passPollInterval()

        // Act
        passPollInterval()

        // Assert
        assertThat(refreshedKeys()).containsExactly(0)
    }

    @Test
    fun `GIVEN delayed successful responses WHEN ticks fire THEN requests stay twenty seconds apart`() = runTest {
        // Arrange
        pollFeed(pages = arrayOf(page(key = 0, eventIds = arrayOf("event-1"))))
        passPollInterval()

        listOf(1.seconds, 5.seconds, 19.seconds).forEachIndexed { index, responseDelay ->
            // Act
            advanceTimeBy(responseDelay)
            succeedRefresh(batchKey = 0)
            advanceTimeBy(POLL_INTERVAL - responseDelay - 1.milliseconds)
            runCurrent()

            // Assert
            assertThat(refreshRequests()).hasSize(index + 1)

            advanceTimeBy(1.milliseconds)
            runCurrent()
            assertThat(refreshRequests()).hasSize(index + 2)
        }
    }

    @Test
    fun `GIVEN a response slower than the interval WHEN it completes THEN polling resumes on the next tick`() = runTest {
        // Arrange
        pollFeed(pages = arrayOf(page(key = 0, eventIds = arrayOf("event-1"))))
        passPollInterval()
        passPollInterval()
        assertThat(refreshRequests()).hasSize(1)

        // Act
        advanceTimeBy(1.seconds)
        succeedRefresh(batchKey = 0)
        advanceTimeBy(POLL_INTERVAL - 1.seconds)
        runCurrent()

        // Assert
        assertThat(refreshedKeys()).containsExactly(0, 0)
    }

    @Test
    fun `GIVEN a page the user cannot see WHEN the tick fires THEN it is not refreshed`() = runTest {
        // Arrange
        pollFeed(
            pages = arrayOf(
                page(key = 0, eventIds = arrayOf("event-1")),
                page(key = 1, eventIds = arrayOf("event-2")),
            ),
            visibleEventIds = setOf("event-1"),
        )

        // Act
        passPollInterval()

        // Assert
        assertThat(refreshedKeys()).containsExactly(0)
    }

    @Test
    fun `GIVEN an event served on two pages WHEN it is visible THEN only the page showing it is refreshed`() =
        runTest {
            // Arrange
            pollFeed(
                pages = arrayOf(
                    page(key = 0, eventIds = arrayOf("event-1")),
                    page(key = 1, eventIds = arrayOf("event-1", "event-2")),
                ),
                visibleEventIds = setOf("event-1"),
            )

            // Act
            passPollInterval()

            // Assert
            assertThat(refreshedKeys()).containsExactly(0)
        }

    @Test
    fun `GIVEN a refreshed page WHEN scrolling stops right after THEN it is not requested again`() = runTest {
        // Arrange
        val poller = pollFeed(pages = arrayOf(page(key = 0, eventIds = arrayOf("event-1"))))
        passPollInterval()
        succeedRefresh(batchKey = 0)

        // Act
        poller.onScrollIdle()
        runCurrent()

        // Assert
        assertThat(refreshedKeys()).containsExactly(0)
    }

    @Test
    fun `GIVEN a failed refresh WHEN scrolling keeps stopping THEN the page is not asked again until the interval`() =
        runTest {
            // Arrange
            val poller = pollFeed(pages = arrayOf(page(key = 0, eventIds = arrayOf("event-1"))))
            passPollInterval()
            failRefresh(batchKey = 0)

            // Act
            repeat(times = 5) {
                poller.onScrollIdle()
                runCurrent()
            }

            // Assert
            assertThat(refreshedKeys()).containsExactly(0)
        }

    @Test
    fun `GIVEN a failed refresh WHEN the interval since it passes THEN the page is asked again`() = runTest {
        // Arrange
        val poller = pollFeed(pages = arrayOf(page(key = 0, eventIds = arrayOf("event-1"))))
        passPollInterval()
        failRefresh(batchKey = 0)

        // Act
        advanceTimeBy(POLL_INTERVAL)
        poller.onScrollIdle()
        runCurrent()

        // Assert
        assertThat(refreshedKeys()).containsExactly(0, 0)
    }

    @Test
    fun `GIVEN two failed refreshes of a visible page WHEN they fail THEN the user is not told anything`() = runTest {
        // Arrange
        pollFeed(pages = arrayOf(page(key = 0, eventIds = arrayOf("event-1"))))

        // Act
        repeat(times = 2) {
            passPollInterval()
            failRefresh(batchKey = 0)
        }

        // Assert
        assertThat(staleDataReports).isEqualTo(0)
    }

    @Test
    fun `GIVEN three failed refreshes of a visible page WHEN the last fails THEN stale data is reported`() = runTest {
        // Arrange
        pollFeed(pages = arrayOf(page(key = 0, eventIds = arrayOf("event-1"))))

        // Act
        repeat(times = 3) {
            passPollInterval()
            failRefresh(batchKey = 0)
        }

        // Assert
        assertThat(staleDataReports).isEqualTo(1)
    }

    @Test
    fun `GIVEN failures going on past the third WHEN each fails THEN every one is handed to the reporter`() = runTest {
        // Arrange
        pollFeed(pages = arrayOf(page(key = 0, eventIds = arrayOf("event-1"))))

        // Act
        repeat(times = 6) {
            passPollInterval()
            failRefresh(batchKey = 0)
        }

        // Assert
        assertThat(staleDataReports).isEqualTo(4)
    }

    @Test
    fun `GIVEN a refresh cancelled by the pagination WHEN its result arrives THEN it is not a failure`() = runTest {
        // Arrange
        pollFeed(pages = arrayOf(page(key = 0, eventIds = arrayOf("event-1"))))

        // Act
        repeat(times = 3) {
            passPollInterval()
            cancelRefresh(batchKey = 0)
        }

        // Assert
        assertThat(staleDataReports).isEqualTo(0)
        assertThat(refreshedKeys()).containsExactly(0, 0, 0)
    }

    @Test
    fun `GIVEN a refresh that succeeded in between WHEN two more fail THEN the failures start counting anew`() =
        runTest {
            // Arrange
            pollFeed(pages = arrayOf(page(key = 0, eventIds = arrayOf("event-1"))))
            repeat(times = 2) {
                passPollInterval()
                failRefresh(batchKey = 0)
            }
            passPollInterval()
            succeedRefresh(batchKey = 0)

            // Act
            repeat(times = 2) {
                passPollInterval()
                failRefresh(batchKey = 0)
            }

            // Assert
            assertThat(staleDataReports).isEqualTo(0)
        }

    @Test
    fun `GIVEN a duplicate operation reported by the pagination WHEN it arrives THEN it does not count as a failure`() =
        runTest {
            // Arrange
            pollFeed(pages = arrayOf(page(key = 0, eventIds = arrayOf("event-1"))))

            // Act
            repeat(times = 3) {
                passPollInterval()
                refreshResults.tryEmit(
                    PolymarketEventsUpdateRequest(batchKey = 0, config = CONFIG) to
                        BatchUpdateResult.Error(OperationWIthTheSameIdInProgress(operationId = "any")),
                )
                runCurrent()
            }

            // Assert
            assertThat(staleDataReports).isEqualTo(0)
        }

    @Test
    fun `GIVEN an empty feed WHEN the tick fires THEN nothing is requested`() = runTest {
        // Arrange
        val poller = startPoller()
        poller.resume()
        poller.setVisibleEventIds(setOf("event-1"))
        runCurrent()

        // Act
        passPollInterval()

        // Assert
        assertThat(refreshRequests()).isEmpty()
    }

    @Test
    fun `GIVEN refresh removes all events WHEN the next interval passes THEN the first page is refreshed again`() =
        runTest {
            // Arrange
            val poller = pollFeed(pages = arrayOf(page(key = 0, eventIds = arrayOf("event-1"))))
            passPollInterval()
            batchState.value = batchState.value.copy(data = listOf(page(key = 0, eventIds = emptyArray())))
            poller.setVisibleEventIds(emptySet())
            succeedRefresh(batchKey = 0)

            // Act
            passPollInterval()

            // Assert
            assertThat(refreshedKeys()).containsExactly(0, 0).inOrder()
        }

    @Test
    fun `GIVEN fresh loaded pages WHEN socket recovers THEN all pages refresh once including offscreen`() = runTest {
        // Arrange
        val poller = pollFeed(
            pages = arrayOf(page(0, arrayOf("event-1")), page(1, arrayOf("event-2"))),
            visibleEventIds = setOf("event-1"),
        )

        // Act
        poller.refreshLoadedPages()
        poller.refreshLoadedPages()
        runCurrent()

        // Assert
        assertThat(refreshedKeys()).containsExactly(0, 1)
    }

    @Test
    fun `GIVEN paused feed WHEN a queued reconnect arrives THEN no pages are refreshed`() = runTest {
        // Arrange
        val poller = pollFeed(pages = arrayOf(page(0, arrayOf("event-1"))))

        // Act
        poller.refreshLoadedPages()
        poller.pause()
        runCurrent()

        // Assert
        assertThat(refreshedKeys()).isEmpty()
    }

    @Test
    fun `GIVEN fresh loaded pages WHEN asked ahead THEN all pages refresh once including offscreen`() = runTest {
        // Arrange
        val poller = pollFeed(
            pages = arrayOf(page(key = 0, eventIds = arrayOf("visible")), page(key = 1, eventIds = arrayOf("offscreen"))),
            visibleEventIds = setOf("visible"),
        )

        // Act
        poller.refreshLoadedPagesAhead()
        runCurrent()

        // Assert
        assertThat(refreshedKeys()).containsExactly(0, 1).inOrder()
    }

    @Test
    fun `GIVEN paused feed WHEN asked ahead THEN no pages are refreshed`() = runTest {
        // Arrange
        val poller = pollFeed(pages = arrayOf(page(key = 0, eventIds = arrayOf("event"))))
        poller.pause()
        runCurrent()

        // Act
        poller.refreshLoadedPagesAhead()
        runCurrent()

        // Assert
        assertThat(refreshedKeys()).isEmpty()
    }

    @Test
    fun `GIVEN two failed polls of a visible page WHEN asks ahead fail too THEN only a third failed poll is reported`() =
        runTest {
            // Arrange
            val poller = pollFeed(pages = arrayOf(page(key = 0, eventIds = arrayOf("event"))))
            repeat(times = 2) {
                passPollInterval()
                failRefresh(batchKey = 0)
            }

            // Act
            repeat(times = 3) {
                poller.refreshLoadedPagesAhead()
                runCurrent()
                failRefresh(batchKey = 0)
            }
            val reportsAfterAsksAhead = staleDataReports
            passPollInterval()
            failRefresh(batchKey = 0)

            // Assert
            assertThat(reportsAfterAsksAhead).isEqualTo(0)
            assertThat(staleDataReports).isEqualTo(1)
        }

    @Test
    fun `GIVEN a refresh in flight WHEN asked ahead THEN the page is asked again once that refresh answers`() = runTest {
        // Arrange
        val poller = pollFeed(pages = arrayOf(page(key = 0, eventIds = arrayOf("event"))))
        repeat(times = 2) {
            passPollInterval()
            failRefresh(batchKey = 0)
        }
        passPollInterval()

        // Act
        poller.refreshLoadedPagesAhead()
        runCurrent()
        val askedWhileInFlight = refreshedKeys()
        failRefresh(batchKey = 0)
        val reportsForThePoll = staleDataReports
        failRefresh(batchKey = 0)

        // Assert
        assertThat(askedWhileInFlight).containsExactly(0, 0, 0)
        assertThat(refreshedKeys()).containsExactly(0, 0, 0, 0)
        assertThat(reportsForThePoll).isEqualTo(1)
        assertThat(staleDataReports).isEqualTo(1)
    }

    private fun TestScope.startPoller(): PolymarketFeedPoller {
        val poller = PolymarketFeedPoller(
            scope = backgroundScope,
            batchFlow = batchFlow,
            actionsFlow = actionsFlow,
            onStaleData = { staleDataReports++ },
            timeSource = testScheduler.timeSource,
        )
        poller.start()
        poller.onFeedReloaded(CONFIG)
        return poller
    }

    private fun TestScope.pollFeed(
        pages: Array<Batch<Int, PolymarketEventsBatch>>,
        visibleEventIds: Set<String> = pages.flatMap { it.data.events.map(PolymarketEvent::id) }.toSet(),
    ): PolymarketFeedPoller {
        val poller = startPoller()

        poller.resume()
        poller.setVisibleEventIds(visibleEventIds)
        batchState.value = PolymarketEventsBatchListState(
            data = pages.toList(),
            status = PaginationStatus.EndOfPagination,
        )
        runCurrent()

        return poller
    }

    /** The scheduler runs a task planned for exactly the new time only on the [runCurrent] that follows. */
    private fun TestScope.passPollInterval() {
        advanceTimeBy(POLL_INTERVAL)
        runCurrent()
    }

    private fun TestScope.failRefresh(batchKey: Int) {
        refreshResults.tryEmit(
            PolymarketEventsUpdateRequest(batchKey = batchKey, config = CONFIG) to
                BatchUpdateResult.Error(IllegalStateException("boom")),
        )
        runCurrent()
    }

    private fun TestScope.cancelRefresh(batchKey: Int) {
        refreshResults.tryEmit(
            PolymarketEventsUpdateRequest(batchKey = batchKey, config = CONFIG) to
                BatchUpdateResult.Error(CancellationException("reloaded")),
        )
        runCurrent()
    }

    private fun TestScope.succeedRefresh(batchKey: Int) {
        refreshResults.tryEmit(
            PolymarketEventsUpdateRequest(batchKey = batchKey, config = CONFIG) to
                BatchUpdateResult.Success(data = emptyList()),
        )
        runCurrent()
    }

    private fun refreshRequests(): List<PolymarketEventsUpdateRequest> = actionsFlow.replayCache
        .filterIsInstance<BatchAction.UpdateBatches<*, *>>()
        .mapNotNull { it.updateRequest as? PolymarketEventsUpdateRequest }

    private fun refreshedKeys(): List<Int> = refreshRequests().map(PolymarketEventsUpdateRequest::batchKey)

    private fun page(key: Int, eventIds: Array<String>, cursor: String? = null) = Batch(
        key = key,
        data = PolymarketEventsBatch(events = eventIds.map(::createEvent), requestCursor = cursor),
    )

    private fun createEvent(id: String) = PolymarketEvent(
        id = id,
        slug = "$id-slug",
        title = "Event title",
        description = "Event description",
        rulesUrl = "https://polymarket.com/rules",
        iconUrl = null,
        imageUrl = null,
        status = PolymarketStatus.ACTIVE,
        startDate = null,
        endDate = null,
        volume = null,
        volume24h = null,
        liquidity = null,
        totalMarketsCount = 1,
        isNegRisk = false,
        isLive = false,
        displayMode = PolymarketDisplayMode.PLAIN_MARKETS,
        markets = emptyList(),
    )

    private companion object {
        val CONFIG = PolymarketEventsListConfig(category = 7)

        val POLL_INTERVAL: Duration = 20.seconds
        val STALE_AFTER: Duration = 20.seconds

        const val REPLAY_CAPACITY = 32
    }
}