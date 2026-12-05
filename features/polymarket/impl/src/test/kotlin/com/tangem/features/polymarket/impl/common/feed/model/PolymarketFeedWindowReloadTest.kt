package com.tangem.features.polymarket.impl.common.feed.model

import com.google.common.truth.Truth.assertThat
import com.tangem.domain.polymarket.model.PolymarketCategoryFilter
import com.tangem.domain.polymarket.model.PolymarketCategoryFilter.CryptoPeriod
import com.tangem.domain.polymarket.model.PolymarketEvent
import com.tangem.domain.polymarket.model.PolymarketEventsBatch
import com.tangem.domain.polymarket.model.PolymarketEventsBatchAction
import com.tangem.domain.polymarket.model.PolymarketEventsBatchFlow
import com.tangem.domain.polymarket.model.PolymarketEventsBatchListState
import com.tangem.domain.polymarket.model.PolymarketEventsListConfig
import com.tangem.features.polymarket.impl.createPolymarketEvent
import com.tangem.features.polymarket.impl.crypto.model.createCryptoEvent
import com.tangem.features.polymarket.impl.crypto.model.cryptoWindowStart
import com.tangem.pagination.Batch
import com.tangem.pagination.PaginationStatus
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test

@OptIn(ExperimentalCoroutinesApi::class)
internal class PolymarketFeedWindowReloadTest {

    private val batches = MutableStateFlow(batchState(emptyList()))
    private val resumed = MutableStateFlow(true)
    private val reloads = mutableListOf<Long>()
    private var onReload: () -> Unit = {}

    @Test
    fun `GIVEN a window on screen WHEN it ends THEN the feed is reloaded once two seconds later`() = runTest {
        // Arrange
        batches.value = batchState(listOf(createCryptoEvent(index = 0), createPolymarketEvent(id = "plain")))
        watch(startMillis = END_0 - 3 * SECOND, visibleIds = setOf("w0"))

        // Act
        advanceTimeBy(5 * SECOND - 1)
        runCurrent()
        val beforeTheMoment = reloads.toList()
        advanceTimeBy(MINUTE)
        runCurrent()

        // Assert
        assertThat(beforeTheMoment).isEmpty()
        assertThat(reloads).containsExactly(END_0 + 2 * SECOND)
    }

    @Test
    fun `GIVEN a reload that changes the list but not its window ends WHEN time passes THEN it is not reloaded again`() =
        runTest {
            // Arrange
            batches.value = batchState(listOf(createCryptoEvent(index = 0)))
            onReload = { batches.value = batchState(listOf(createCryptoEvent(index = 0, title = "Renamed"))) }
            watch(startMillis = END_0 - SECOND, visibleIds = setOf("w0"))

            // Act
            advanceTimeBy(5 * MINUTE)
            runCurrent()

            // Assert
            assertThat(reloads).containsExactly(END_0 + 2 * SECOND)
        }

    @Test
    fun `GIVEN a feed left before a window ended WHEN it is watched again after the end THEN it is reloaded at once`() =
        runTest {
            // Arrange
            batches.value = batchState(listOf(createCryptoEvent(index = 0)))
            val clock = { END_0 - 10 * SECOND + testScheduler.currentTime }
            val feed = createFeed(visibleIds = setOf("w0"))
            val reload = PolymarketFeedWindowReload(clock = clock) { reloads += clock() }
            val firstWatch = backgroundScope.launch { reload.watch(flowOf(feed), resumed) }
            runCurrent()
            firstWatch.cancel()
            advanceTimeBy(13 * SECOND)
            runCurrent()
            val whileAway = reloads.toList()

            // Act
            backgroundScope.launch { reload.watch(flowOf(feed), resumed) }
            runCurrent()

            // Assert
            assertThat(whileAway).isEmpty()
            assertThat(reloads).containsExactly(END_0 + 3 * SECOND)
        }

    @Test
    fun `GIVEN windows on screen with different ends WHEN time passes THEN each end reloads the feed once`() = runTest {
        // Arrange
        batches.value = batchState(
            listOf(createCryptoEvent(index = 0), createCryptoEvent(index = 1), createCryptoEvent(index = 1, title = "x")),
        )
        watch(startMillis = END_0 - SECOND, visibleIds = setOf("w0", "w1"))

        // Act
        advanceTimeBy(END_1 - END_0 + MINUTE)
        runCurrent()

        // Assert
        assertThat(reloads).containsExactly(END_0 + 2 * SECOND, END_1 + 2 * SECOND).inOrder()
    }

    @Test
    fun `GIVEN a filter listing live windows WHEN the backend keeps the ended one THEN it is asked four more times`() =
        runTest {
            // Arrange
            batches.value = batchState(listOf(createCryptoEvent(index = 0)))
            watch(startMillis = END_0 - SECOND, visibleIds = setOf("w0"), filter = CryptoPeriod.FiveMinutes)

            // Act
            advanceTimeBy(5 * MINUTE)
            runCurrent()

            // Assert
            assertThat(reloads).containsExactly(
                END_0 + 2 * SECOND,
                END_0 + 7 * SECOND,
                END_0 + 12 * SECOND,
                END_0 + 17 * SECOND,
                END_0 + 22 * SECOND,
            ).inOrder()
        }

    @Test
    fun `GIVEN retries used up on a window the backend keeps WHEN the next one ends THEN it is asked afresh`() = runTest {
        // Arrange
        batches.value = batchState(listOf(createCryptoEvent(index = 0), createCryptoEvent(index = 1)))
        watch(startMillis = END_0 - SECOND, visibleIds = setOf("w0", "w1"), filter = CryptoPeriod.FiveMinutes)

        // Act
        advanceTimeBy(END_1 - END_0 + 5 * MINUTE)
        runCurrent()

        // Assert
        val afterEachEnd = listOf(2, 7, 12, 17, 22).map { it * SECOND }
        assertThat(reloads).containsExactlyElementsIn(afterEachEnd.map { END_0 + it } + afterEachEnd.map { END_1 + it })
            .inOrder()
    }

    @Test
    fun `GIVEN retries going on WHEN the feed leaves the screen and returns THEN they go on where they stopped`() =
        runTest {
            // Arrange
            batches.value = batchState(listOf(createCryptoEvent(index = 0)))
            watch(startMillis = END_0 - SECOND, visibleIds = setOf("w0"), filter = CryptoPeriod.FiveMinutes)
            advanceTimeBy(9 * SECOND)
            runCurrent()

            // Act
            resumed.value = false
            runCurrent()
            advanceTimeBy(MINUTE)
            runCurrent()
            val whileAway = reloads.toList()
            resumed.value = true
            runCurrent()
            advanceTimeBy(5 * MINUTE)
            runCurrent()

            // Assert
            assertThat(whileAway).containsExactly(END_0 + 2 * SECOND, END_0 + 7 * SECOND).inOrder()
            assertThat(reloads.drop(2))
                .containsExactly(END_0 + 68 * SECOND, END_0 + 73 * SECOND, END_0 + 78 * SECOND)
                .inOrder()
        }

    @Test
    fun `GIVEN the backend moving on after two retries WHEN the next window ends THEN the retries start afresh`() =
        runTest {
            // Arrange
            batches.value = batchState(listOf(createCryptoEvent(index = 0)))
            onReload = { if (reloads.size == 3) batches.value = batchState(listOf(createCryptoEvent(index = 1))) }
            val feed = watch(startMillis = END_0 - SECOND, visibleIds = setOf("w0"), filter = CryptoPeriod.FiveMinutes)

            // Act
            advanceTimeBy(MINUTE)
            runCurrent()
            feed.visibleEventIds.value = setOf("w1")
            advanceTimeBy(6 * MINUTE)
            runCurrent()

            // Assert
            assertThat(reloads).containsExactly(
                END_0 + 2 * SECOND,
                END_0 + 7 * SECOND,
                END_0 + 12 * SECOND,
                END_1 + 2 * SECOND,
                END_1 + 7 * SECOND,
                END_1 + 12 * SECOND,
                END_1 + 17 * SECOND,
                END_1 + 22 * SECOND,
            ).inOrder()
        }

    @Test
    fun `GIVEN a window far below the screen WHEN it has ended and is scrolled near THEN the feed is reloaded at once`() =
        runTest {
            // Arrange
            val plain = (0..6).map { createPolymarketEvent(id = "plain-$it") }
            batches.value = batchState(plain + createCryptoEvent(index = 0))
            val feed = watch(startMillis = END_0 - SECOND, visibleIds = setOf("plain-0", "plain-1"))
            advanceTimeBy(MINUTE)
            runCurrent()
            val whileFar = reloads.toList()

            // Act
            feed.visibleEventIds.value = setOf("plain-1", "plain-2")
            runCurrent()

            // Assert
            assertThat(whileFar).isEmpty()
            assertThat(reloads).containsExactly(END_0 - SECOND + MINUTE)
        }

    @Test
    fun `GIVEN a feed off screen WHEN a window ends and the feed returns THEN it is reloaded on the return`() = runTest {
        // Arrange
        batches.value = batchState(listOf(createCryptoEvent(index = 0)))
        watch(startMillis = END_0 - SECOND, visibleIds = setOf("w0"))
        resumed.value = false
        runCurrent()
        advanceTimeBy(MINUTE)
        runCurrent()
        val whileAway = reloads.toList()

        // Act
        resumed.value = true
        runCurrent()

        // Assert
        assertThat(whileAway).isEmpty()
        assertThat(reloads).containsExactly(END_0 - SECOND + MINUTE)
    }

    @Test
    fun `GIVEN a list read with an ended window and no live-only filter WHEN time passes THEN it is not reloaded`() =
        runTest {
            // Arrange
            batches.value = batchState(listOf(createCryptoEvent(index = 0)))
            watch(startMillis = END_0 + SECOND, visibleIds = setOf("w0"), filter = CryptoPeriod.Today)

            // Act
            advanceTimeBy(5 * MINUTE)
            runCurrent()

            // Assert
            assertThat(reloads).isEmpty()
        }

    private fun TestScope.watch(
        startMillis: Long,
        visibleIds: Set<String>,
        filter: PolymarketCategoryFilter? = null,
    ): PolymarketCategoryFeed {
        val clock = { startMillis + testScheduler.currentTime }
        val feed = createFeed(visibleIds, filter)
        val reload = PolymarketFeedWindowReload(clock = clock) {
            reloads += clock()
            onReload()
        }
        backgroundScope.launch { reload.watch(flowOf(feed), resumed) }
        runCurrent()
        return feed
    }

    private fun TestScope.createFeed(
        visibleIds: Set<String>,
        filter: PolymarketCategoryFilter? = null,
    ): PolymarketCategoryFeed {
        val flow = mockk<PolymarketEventsBatchFlow> { every { state } returns batches }
        val actions = MutableSharedFlow<PolymarketEventsBatchAction>()
        return PolymarketCategoryFeed(
            config = PolymarketEventsListConfig(category = 27, filter = filter),
            actionsFlow = actions,
            batchFlow = flow,
            poller = PolymarketFeedPoller(backgroundScope, flow, actions, {}, timeSource = testScheduler.timeSource),
        ).also { it.visibleEventIds.value = visibleIds }
    }

    private fun batchState(events: List<PolymarketEvent>) = PolymarketEventsBatchListState(
        data = listOf(Batch(0, PolymarketEventsBatch(events, requestCursor = null))),
        status = PaginationStatus.EndOfPagination,
    )

    private companion object {
        const val SECOND = 1_000L
        const val MINUTE = 60 * SECOND
        val END_0 = cryptoWindowStart(index = 1)
        val END_1 = cryptoWindowStart(index = 2)
    }
}