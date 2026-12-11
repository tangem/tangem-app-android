package com.tangem.features.polymarket.impl.search.model.transformer

import com.google.common.truth.Truth.assertThat
import com.tangem.domain.polymarket.model.PolymarketEvent
import com.tangem.core.ui.extensions.stringReference
import com.tangem.domain.polymarket.model.PolymarketLiveQuote
import com.tangem.domain.polymarket.model.PolymarketSearchBatchListState
import com.tangem.domain.polymarket.model.PolymarketSportsState
import com.tangem.domain.polymarket.model.PolymarketTeam
import com.tangem.features.polymarket.impl.createPolymarketMarket
import com.tangem.features.polymarket.impl.createPolymarketOutcome
import java.math.BigDecimal
import com.tangem.features.polymarket.impl.createPolymarketEvent
import com.tangem.features.polymarket.impl.common.feed.model.converter.PolymarketEventUMConverter
import com.tangem.features.polymarket.impl.common.feed.ui.state.PolymarketFeedFooterUM
import com.tangem.features.polymarket.impl.search.ui.state.PolymarketSearchUM
import com.tangem.pagination.Batch
import com.tangem.pagination.BatchFetchResult
import com.tangem.pagination.PaginationStatus
import com.tangem.test.core.ProvideTestModels
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class PolymarketSearchContentTransformerTest {

    private var reloadClicks = 0
    private var nextPageRetryClicks = 0

    // The class is PER_CLASS, so the counter would leak between tests.
    @BeforeEach
    fun resetRecordedClicks() {
        reloadClicks = 0
        nextPageRetryClicks = 0
    }

    private fun transform(
        state: PolymarketSearchBatchListState,
        isQueryActive: Boolean = true,
        isSportsEnabled: Boolean = false,
        sports: PolymarketSportsState = PolymarketSportsState(emptyMap()),
        quotes: Map<String, PolymarketLiveQuote> = emptyMap(),
    ): PolymarketSearchUM = PolymarketSearchContentTransformer(
        batchListState = state,
        isQueryActive = isQueryActive,
        eventUMConverter = PolymarketEventUMConverter(
            onEventClick = {},
            onOutcomeClick = { _, _, _ -> },
            isPhaseTwoEnabled = false,
            isSportsEnabled = isSportsEnabled,
        ),
        onReloadClick = { reloadClicks++ },
        onNextPageRetryClick = { nextPageRetryClicks++ },
        sports = sports,
        quotes = quotes,
    ).transform(prevState = PREV_STATE)

    @Test
    fun `GIVEN a live game among the results WHEN transform THEN its card shows the score and the live price`() {
        // Arrange
        val state = PolymarketSearchBatchListState(
            data = listOf(Batch(key = 0, data = listOf(LIVE_MATCH))),
            status = PaginationStatus.EndOfPagination,
        )

        // Act
        val actual = transform(
            state = state,
            isSportsEnabled = true,
            sports = PolymarketSportsState(mapOf(LIVE_MATCH.id to LIVE_GAME)),
            quotes = mapOf(
                "home" to PolymarketLiveQuote(
                    assetId = "home",
                    bestAsk = BigDecimal("0.7"),
                    status = PolymarketLiveQuote.Status.LIVE,
                ),
            ),
        )

        // Assert
        val card = (actual.content as PolymarketSearchUM.ContentUM.Results).events.single()
        assertThat(card.sports?.let { listOf(it.homeScore, it.awayScore, it.period) })
            .isEqualTo(listOf("1", "2", "Q3"))
        assertThat(card.rows.single().outcomes.map { it.price })
            .containsExactly(stringReference("70¢"), stringReference("40¢"))
    }

    @Test
    fun `GIVEN sports off WHEN a live game is transformed THEN its card keeps the REST rows`() {
        // Arrange
        val state = PolymarketSearchBatchListState(
            data = listOf(Batch(key = 0, data = listOf(LIVE_MATCH))),
            status = PaginationStatus.EndOfPagination,
        )

        // Act
        val actual = transform(
            state = state,
            isSportsEnabled = false,
            sports = PolymarketSportsState(mapOf(LIVE_MATCH.id to LIVE_GAME)),
        )

        // Assert
        val card = (actual.content as PolymarketSearchUM.ContentUM.Results).events.single()
        assertThat(card.sports).isNull()
        assertThat(card.rows.single().outcomes.map { it.price })
            .containsExactly(stringReference("40¢"), stringReference("60¢"))
    }

    @Test
    fun `GIVEN an inactive query WHEN transform THEN the prompt hides whatever the pagination holds`() {
        // Arrange
        val state = PolymarketSearchBatchListState(
            data = listOf(Batch(key = 0, data = listOf(createEvent()))),
            status = PaginationStatus.EndOfPagination,
        )

        // Act
        val actual = transform(state, isQueryActive = false)

        // Assert
        assertThat(actual.content).isEqualTo(PolymarketSearchUM.ContentUM.Initial)
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class LoadingStates {

        @ParameterizedTest
        @ProvideTestModels
        fun transformLoading(model: LoadingModel) {
            // Act
            val actual = transform(PolymarketSearchBatchListState(data = emptyList(), status = model.status))

            // Assert
            assertThat(actual.content).isEqualTo(PolymarketSearchUM.ContentUM.Loading)
        }

        private fun provideTestModels(): List<LoadingModel> = listOf(
            LoadingModel(status = PaginationStatus.None),
            LoadingModel(status = PaginationStatus.InitialLoading),
        )
    }

    @Test
    fun `GIVEN loaded pages WHEN transform THEN their events are shown in order`() {
        // Arrange
        val state = PolymarketSearchBatchListState(
            data = listOf(
                Batch(key = 0, data = listOf(createEvent(id = "event-1"), createEvent(id = "event-2"))),
                Batch(key = 1, data = listOf(createEvent(id = "event-3"))),
            ),
            status = PaginationStatus.EndOfPagination,
        )

        // Act
        val actual = transform(state)

        // Assert
        assertThat((actual.content as PolymarketSearchUM.ContentUM.Results).events.map { it.id })
            .containsExactly("event-1", "event-2", "event-3")
            .inOrder()
    }

    @Test
    fun `GIVEN the same event on two pages WHEN transform THEN it is shown once`() {
        // Arrange
        val state = PolymarketSearchBatchListState(
            data = listOf(
                Batch(key = 0, data = listOf(createEvent(id = "event-1"), createEvent(id = "event-2"))),
                Batch(key = 1, data = listOf(createEvent(id = "event-2"), createEvent(id = "event-3"))),
            ),
            status = PaginationStatus.EndOfPagination,
        )

        // Act
        val actual = transform(state)

        // Assert
        assertThat((actual.content as PolymarketSearchUM.ContentUM.Results).events.map { it.id })
            .containsExactly("event-1", "event-2", "event-3")
            .inOrder()
    }

    @Test
    fun `GIVEN the next page on its way WHEN transform THEN the footer loader is shown`() {
        // Arrange
        val state = PolymarketSearchBatchListState(
            data = listOf(Batch(key = 0, data = listOf(createEvent()))),
            status = PaginationStatus.NextBatchLoading,
        )

        // Act
        val actual = transform(state)

        // Assert
        assertThat((actual.content as PolymarketSearchUM.ContentUM.Results).footer)
            .isEqualTo(PolymarketFeedFooterUM.Loading)
    }

    @Test
    fun `GIVEN a failed next page WHEN transform THEN loaded events stay with a retry footer`() {
        // Arrange
        val state = PolymarketSearchBatchListState(
            data = listOf(Batch(key = 0, data = listOf(createEvent()))),
            status = PaginationStatus.Paginating(
                lastResult = BatchFetchResult.Error(IllegalStateException("HTTP 500")),
            ),
        )

        // Act
        val content = transform(state).content as PolymarketSearchUM.ContentUM.Results
        (content.footer as PolymarketFeedFooterUM.Error).onRetryClick()

        // Assert
        assertThat(content.events.map { it.id }).containsExactly("event-1")
        assertThat(nextPageRetryClicks).isEqualTo(1)
        assertThat(reloadClicks).isEqualTo(0)
    }

    @Test
    fun `GIVEN successful pagination WHEN transform THEN no retry footer is shown`() {
        // Arrange
        val state = PolymarketSearchBatchListState(
            data = listOf(Batch(key = 0, data = listOf(createEvent()))),
            status = PaginationStatus.Paginating(
                lastResult = BatchFetchResult.Success(data = listOf(createEvent()), isEmpty = false, isLast = false),
            ),
        )

        // Act
        val content = transform(state).content as PolymarketSearchUM.ContentUM.Results

        // Assert
        assertThat(content.footer).isEqualTo(PolymarketFeedFooterUM.None)
    }

    @Test
    fun `GIVEN nothing matched WHEN transform THEN the nothing-found prompt is shown`() {
        // Act
        val actual = transform(
            PolymarketSearchBatchListState(data = emptyList(), status = PaginationStatus.EndOfPagination),
        )

        // Assert
        assertThat(actual.content).isEqualTo(PolymarketSearchUM.ContentUM.NothingFound)
    }

    @Test
    fun `GIVEN a failed first page WHEN the prompt is clicked THEN the reload is delegated`() {
        // Arrange
        val state = PolymarketSearchBatchListState(
            data = emptyList(),
            status = PaginationStatus.InitialLoadingError(throwable = IllegalStateException("boom")),
        )

        // Act
        (transform(state).content as PolymarketSearchUM.ContentUM.Error).onReloadClick()

        // Assert
        assertThat(reloadClicks).isEqualTo(1)
    }

    @Test
    fun `GIVEN previous state WHEN transform THEN its query is kept`() {
        // Act
        val actual = transform(PolymarketSearchBatchListState(data = emptyList(), status = PaginationStatus.None))

        // Assert
        assertThat(actual.query).isEqualTo(PREV_STATE.query)
    }

    internal data class LoadingModel(val status: PaginationStatus<List<PolymarketEvent>>)

    private fun createEvent(id: String = "event-1"): PolymarketEvent = createPolymarketEvent(
        id = id,
        slug = "$id-slug",
    )

    private companion object {
        val HOME = PolymarketTeam("Warriors", "gsw", null, null, "home")
        val AWAY = PolymarketTeam("Detroit Lions", "det", "Lions", null, "away")
        val LIVE_MATCH = createPolymarketEvent(
            id = "match",
            markets = listOf(
                createPolymarketMarket(
                    outcomes = listOf(
                        createPolymarketOutcome(assetId = "away", title = "Lions", probability = BigDecimal("0.4")),
                        createPolymarketOutcome(assetId = "home", title = "Warriors", probability = BigDecimal("0.6")),
                    ),
                ),
            ),
        ).copy(gameId = "11", teams = listOf(AWAY, HOME))
        val LIVE_GAME = PolymarketSportsState.Game(
            gameId = "11", score = PolymarketSportsState.Score(2, 1), period = "Q3", isLive = true, isEnded = false,
            home = PolymarketSportsState.Team(HOME, 1), away = PolymarketSportsState.Team(AWAY, 0), isStale = false,
        )
        val PREV_STATE = PolymarketSearchUM(
            query = "uzb",
            onQueryChange = {},
            onCloseClick = {},
            content = PolymarketSearchUM.ContentUM.Loading,
        )
    }
}