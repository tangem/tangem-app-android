package com.tangem.data.polymarket.pagination

import com.google.common.truth.Truth.assertThat
import com.tangem.domain.polymarket.model.PolymarketEvent
import com.tangem.domain.polymarket.model.PolymarketSearchConfig
import com.tangem.domain.polymarket.model.PolymarketSearchUpdateRequest
import com.tangem.pagination.Batch
import com.tangem.pagination.BatchUpdateFetcher
import com.tangem.pagination.BatchUpdateResult
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource

internal class PolymarketSearchUpdateFetcherTest {

    private val config = PolymarketSearchConfig(query = "bitcoin")
    private val requestedPages = mutableListOf<Int>()

    @Test
    fun `GIVEN two loaded pages WHEN refreshed THEN the fresh events go to the first page and the second is emptied`() =
        runTest {
            // Arrange
            val fresh = listOf(event("a"), event("b"), event("c"))

            // Act
            val context = refresh(
                pages = listOf(batch(key = 0, event("stale-a"), event("stale-b")), batch(key = 1, event("stale-c"))),
                response = { page -> page(page, listOf(fresh[page - 1])) },
            )

            // Assert
            assertThat(requestedPages).containsExactly(1, 2, 3).inOrder()
            assertThat(context.eventsOf(key = 0)).containsExactlyElementsIn(fresh).inOrder()
            assertThat(context.eventsOf(key = 1)).isEmpty()
        }

    @Test
    fun `GIVEN an answer naming a later page than asked WHEN refreshed THEN the read goes on from the page it names`() =
        runTest {
            // Arrange
            val first = event("a")
            val ninth = event("i")

            // Act
            val context = refresh(
                pages = listOf(batch(key = 0, event("stale-a"), event("stale-i"))),
                response = { page ->
                    when (page) {
                        1 -> page(page = 1, events = listOf(first))
                        2 -> page(page = 8, events = emptyList())
                        else -> page(page = page, events = listOf(ninth))
                    }
                },
            )

            // Assert
            assertThat(requestedPages).containsExactly(1, 2, 9).inOrder()
            assertThat(context.eventsOf(key = 0)).containsExactly(first, ninth).inOrder()
        }

    @Test
    fun `GIVEN a page repeating events already read WHEN refreshed THEN they are kept once and the read goes on`() =
        runTest {
            // Arrange
            val first = event("a")
            val second = event("b")

            // Act
            val context = refresh(
                pages = listOf(batch(key = 0, event("stale-a"), event("stale-b"))),
                response = { page -> page(page, listOf(if (page < 3) first else second)) },
            )

            // Assert
            assertThat(requestedPages).containsExactly(1, 2, 3).inOrder()
            assertThat(context.eventsOf(key = 0)).containsExactly(first, second).inOrder()
        }

    @Test
    fun `GIVEN nothing new on page after page WHEN refreshed THEN the read stops and keeps what it has`() = runTest {
        // Arrange
        val first = event("a")

        // Act
        val context = refresh(
            pages = listOf(batch(key = 0, event("stale-a"), event("stale-b"))),
            response = { page -> page(page, listOf(first).filter { page == 1 }) },
        )

        // Assert
        assertThat(requestedPages).containsExactly(1, 2, 3, 4, 5, 6, 7).inOrder()
        assertThat(context.eventsOf(key = 0)).containsExactly(first)
    }

    @Test
    fun `GIVEN an answer naming an earlier page than asked WHEN refreshed THEN the read still moves forward`() = runTest {
        // Arrange
        val first = event("a")
        val second = event("b")

        val third = event("c")

        // Act
        val context = refresh(
            pages = listOf(batch(key = 0, event("stale-a"), event("stale-b"), event("stale-c"))),
            response = { page ->
                when (page) {
                    1 -> page(page = 1, events = listOf(first))
                    2 -> page(page = 1, events = listOf(second))
                    else -> page(page = page, events = listOf(third), hasNext = false)
                }
            },
        )

        // Assert
        assertThat(requestedPages).containsExactly(1, 2, 3).inOrder()
        assertThat(context.eventsOf(key = 0)).containsExactly(first, second, third).inOrder()
    }

    @Test
    fun `GIVEN empty pages between pages with events WHEN refreshed THEN only empty pages in a row count to the limit`() =
        runTest {
            // Arrange
            val fresh = mapOf(1 to event("a"), 5 to event("b"), 9 to event("c"))

            // Act
            val context = refresh(
                pages = listOf(batch(key = 0, event("stale-a"))),
                isListComplete = true,
                response = { page -> page(page, listOfNotNull(fresh[page]), hasNext = page < 9) },
            )

            // Assert
            assertThat(requestedPages).containsExactlyElementsIn(1..9).inOrder()
            assertThat(context.eventsOf(key = 0)).containsExactlyElementsIn(fresh.values).inOrder()
        }

    @Test
    fun `GIVEN loaded events behind more empty pages than are read WHEN refreshed THEN they stay after the fresh ones`() =
        runTest {
            // Arrange
            val near = event("a")
            val far = event("far")
            val freshNear = event("a")

            // Act
            val context = refresh(
                pages = listOf(batch(key = 0, near), batch(key = 1, far)),
                response = { page -> page(page, listOf(freshNear).filter { page == 1 }) },
            )

            // Assert
            assertThat(requestedPages).containsExactly(1, 2, 3, 4, 5, 6, 7).inOrder()
            assertThat(context.eventsOf(key = 0)).containsExactly(freshNear, far).inOrder()
            assertThat(context.eventsOf(key = 1)).isEmpty()
        }

    @Test
    fun `GIVEN a loaded event gone from the pages read again WHEN refreshed THEN it is dropped and the tail is kept`() =
        runTest {
            // Arrange
            val ended = event("ended")
            val kept = event("b")
            val tail = event("c")
            val next = event("next")
            val freshKept = event("b")

            // Act
            val context = refresh(
                pages = listOf(batch(key = 0, ended, kept), batch(key = 1, tail, event("d"))),
                response = { page -> page(page, listOf(next, freshKept).filter { page == 1 }) },
            )

            // Assert
            assertThat(context.eventsOf(key = 0).map { it.id }).containsExactly("next", "b", "c", "d").inOrder()
        }

    @ParameterizedTest
    @ValueSource(booleans = [true, false])
    fun `GIVEN results grown past what was loaded WHEN refreshed THEN only a complete list is read to its end`(
        isListComplete: Boolean,
    ) = runTest {
        // Arrange
        val first = event("a")
        val grown = event("b")

        // Act
        val context = refresh(
            pages = listOf(batch(key = 0, event("stale-a"))),
            isListComplete = isListComplete,
            response = { page -> page(page, listOf(if (page == 1) first else grown), hasNext = page == 1) },
        )

        // Assert
        assertThat(requestedPages).isEqualTo(if (isListComplete) listOf(1, 2) else listOf(1))
        assertThat(context.eventsOf(key = 0)).isEqualTo(if (isListComplete) listOf(first, grown) else listOf(first))
    }

    @Test
    fun `GIVEN results that shrank WHEN refreshed THEN the read stops at the last page and the rest is dropped`() =
        runTest {
            // Arrange
            val remaining = event("a")

            // Act
            val context = refresh(
                pages = listOf(batch(key = 0, event("a")), batch(key = 1, event("gone"))),
                response = { page -> page(page, listOf(remaining), hasNext = false) },
            )

            // Assert
            assertThat(requestedPages).containsExactly(1)
            assertThat(context.eventsOf(key = 0)).containsExactly(remaining)
            assertThat(context.eventsOf(key = 1)).isEmpty()
        }

    @Test
    fun `GIVEN a page loaded while the search was read again WHEN the pages are replaced THEN that page is left alone`() =
        runTest {
            // Arrange
            val fresh = event("a")
            val loadedMeanwhile = event("late")
            val asked = listOf(batch(key = 0, event("stale-a")))
            val context = FakeUpdateContext(asked + batch(key = 1, loadedMeanwhile))
            val fetcher = PolymarketSearchUpdateFetcher(batchSize = BATCH_SIZE) { _, page, _ -> page(page, listOf(fresh)) }

            // Act
            with(fetcher) {
                context.fetchUpdateAsync(asked, PolymarketSearchUpdateRequest(config, isListComplete = false))
            }

            // Assert
            assertThat(context.eventsOf(key = 0)).containsExactly(fresh)
            assertThat(context.eventsOf(key = 1)).containsExactly(loadedMeanwhile)
        }

    @Test
    fun `GIVEN the second page fails WHEN refreshed THEN the failure propagates and every page keeps its events`() =
        runTest {
            // Arrange
            val staleFirst = event("stale-a")
            val staleSecond = event("stale-b")
            val failure = IllegalStateException("boom")
            val context = FakeUpdateContext(listOf(batch(key = 0, staleFirst), batch(key = 1, staleSecond)))
            val fetcher = PolymarketSearchUpdateFetcher(batchSize = BATCH_SIZE) { _, page, _ ->
                requestedPages += page
                if (page == 1) page(page, listOf(event("a"))) else throw failure
            }

            // Act
            val thrown = runCatching {
                with(fetcher) {
                    context.fetchUpdateAsync(context.batches, PolymarketSearchUpdateRequest(config, isListComplete = false))
                }
            }.exceptionOrNull()

            // Assert
            assertThat(thrown).isSameInstanceAs(failure)
            assertThat(requestedPages).containsExactly(1, 2).inOrder()
            assertThat(context.eventsOf(key = 0)).containsExactly(staleFirst)
            assertThat(context.eventsOf(key = 1)).containsExactly(staleSecond)
        }

    private suspend fun refresh(
        pages: List<Batch<Int, List<PolymarketEvent>>>,
        isListComplete: Boolean = false,
        response: (page: Int) -> PolymarketSearchPage,
    ): FakeUpdateContext {
        val fetcher = PolymarketSearchUpdateFetcher(batchSize = BATCH_SIZE) { requested, page, limit ->
            assertThat(requested).isEqualTo(config)
            assertThat(limit).isEqualTo(BATCH_SIZE)
            requestedPages += page
            response(page)
        }
        val context = FakeUpdateContext(pages)

        with(fetcher) {
            context.fetchUpdateAsync(
                toUpdate = context.batches.reversed(),
                updateRequest = PolymarketSearchUpdateRequest(config, isListComplete),
            )
        }

        return context
    }

    private fun page(page: Int, events: List<PolymarketEvent>, hasNext: Boolean = true) =
        PolymarketSearchPage(events = events, page = page, hasNext = hasNext)

    private fun batch(key: Int, vararg events: PolymarketEvent) = Batch(key = key, data = events.toList())

    private fun event(id: String): PolymarketEvent = mockk { every { this@mockk.id } returns id }

    /** Applies updates the way [com.tangem.pagination.BatchListSource] does: by key, over the current batches. */
    private class FakeUpdateContext(
        batches: List<Batch<Int, List<PolymarketEvent>>>,
    ) : BatchUpdateFetcher.UpdateContext<Int, List<PolymarketEvent>> {

        var batches: List<Batch<Int, List<PolymarketEvent>>> = batches
            private set

        override suspend fun update(
            update: List<Batch<Int, List<PolymarketEvent>>>.() -> BatchUpdateResult<Int, List<PolymarketEvent>>,
        ) {
            val result = batches.update()
            if (result !is BatchUpdateResult.Success) return

            val updated = result.data.associateBy { it.key }
            batches = batches.map { updated[it.key] ?: it }
        }

        fun eventsOf(key: Int): List<PolymarketEvent> = batches.first { it.key == key }.data
    }

    private companion object {
        const val BATCH_SIZE = 20
    }
}