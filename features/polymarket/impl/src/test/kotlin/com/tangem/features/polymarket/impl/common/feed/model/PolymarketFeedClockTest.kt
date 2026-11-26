package com.tangem.features.polymarket.impl.common.feed.model

import com.google.common.truth.Truth.assertThat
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
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test

@OptIn(ExperimentalCoroutinesApi::class)
internal class PolymarketFeedClockTest {

    private val batches = MutableStateFlow(batchState(emptyList()))
    private val resumed = MutableStateFlow(true)
    private val received = mutableListOf<Long>()

    @Test
    fun `GIVEN no clock WHEN observing a feed with a window on screen THEN the time stands still`() = runTest {
        // Arrange
        batches.value = batchState(listOf(createCryptoEvent(index = 0)))
        val feed = createFeed(visibleIds = setOf("w0"))

        // Act
        val values = PolymarketFeedClock(clock = null).observe(flowOf(feed), resumed).toList()

        // Assert
        assertThat(values).containsExactly(0L)
    }

    @Test
    fun `GIVEN a feed without windows WHEN time passes THEN the time is told once`() = runTest {
        // Arrange
        batches.value = batchState(listOf(createPolymarketEvent(id = "plain")))
        collect(startMillis = SERVER_START, visibleIds = setOf("plain"))

        // Act
        advanceTimeBy(5 * SECOND)
        runCurrent()

        // Assert
        assertThat(received).containsExactly(SERVER_START)
    }

    @Test
    fun `GIVEN a window on screen that is not over WHEN time passes THEN the time ticks on whole seconds up to its end`() =
        runTest {
            // Arrange
            val endMillis = cryptoWindowStart(index = 1)
            batches.value = batchState(listOf(createCryptoEvent(index = 0)))
            collect(startMillis = endMillis - 2_400, visibleIds = setOf("w0"))

            // Act
            advanceTimeBy(10 * SECOND)
            runCurrent()

            // Assert
            assertThat(received)
                .containsExactly(endMillis - 2_400, endMillis - 2_000, endMillis - 1_000, endMillis)
                .inOrder()
        }

    @Test
    fun `GIVEN a window far below the screen WHEN it is scrolled near THEN the time ticks only from then on`() = runTest {
        // Arrange
        val plain = (0..6).map { createPolymarketEvent(id = "plain-$it") }
        batches.value = batchState(plain + createCryptoEvent(index = 0))
        val feed = collect(startMillis = SERVER_START, visibleIds = setOf("plain-0", "plain-1"))
        advanceTimeBy(3 * SECOND)
        runCurrent()
        val whileFar = received.toList()

        // Act
        feed.visibleEventIds.value = setOf("plain-1", "plain-2")
        runCurrent()
        advanceTimeBy(SECOND)
        runCurrent()

        // Assert
        assertThat(whileFar).containsExactly(SERVER_START)
        assertThat(received.drop(1)).containsExactly(SERVER_START + 3_000, SERVER_START + 4_000).inOrder()
    }

    @Test
    fun `GIVEN ticking stopped at the last end WHEN a later window is loaded THEN the time ticks again`() = runTest {
        // Arrange
        val endMillis = cryptoWindowStart(index = 1)
        batches.value = batchState(listOf(createCryptoEvent(index = 0)))
        collect(startMillis = endMillis - SECOND, visibleIds = setOf("w0"))
        advanceTimeBy(5 * SECOND)
        runCurrent()
        received.clear()

        // Act
        batches.value = batchState(listOf(createCryptoEvent(index = 0), createCryptoEvent(index = 1)))
        advanceTimeBy(2 * SECOND)
        runCurrent()

        // Assert
        assertThat(received).containsExactly(endMillis + 4_000, endMillis + 5_000, endMillis + 6_000).inOrder()
    }

    @Test
    fun `GIVEN a ticking feed WHEN it leaves the screen and returns THEN ticks stop and go on from the current time`() =
        runTest {
            // Arrange
            batches.value = batchState(listOf(createCryptoEvent(index = 0)))
            collect(startMillis = SERVER_START, visibleIds = setOf("w0"))

            // Act
            resumed.value = false
            runCurrent()
            advanceTimeBy(5 * SECOND)
            runCurrent()
            val whilePaused = received.toList()
            resumed.value = true
            runCurrent()
            advanceTimeBy(SECOND)
            runCurrent()

            // Assert
            assertThat(whilePaused).containsExactly(SERVER_START, SERVER_START).inOrder()
            assertThat(received.drop(whilePaused.size))
                .containsExactly(SERVER_START + 5_000, SERVER_START + 6_000)
                .inOrder()
        }

    private fun TestScope.collect(startMillis: Long, visibleIds: Set<String>): PolymarketCategoryFeed {
        val clock = PolymarketFeedClock(clock = { startMillis + testScheduler.currentTime })
        val feed = createFeed(visibleIds)
        backgroundScope.launch { clock.observe(flowOf(feed), resumed).toList(received) }
        runCurrent()
        return feed
    }

    private fun TestScope.createFeed(visibleIds: Set<String>): PolymarketCategoryFeed {
        val flow = mockk<PolymarketEventsBatchFlow> { every { state } returns batches }
        val actions = MutableSharedFlow<PolymarketEventsBatchAction>()
        return PolymarketCategoryFeed(
            config = PolymarketEventsListConfig(category = 1),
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
        const val SERVER_START = 60_000L
    }
}