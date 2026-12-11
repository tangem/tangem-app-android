package com.tangem.features.collectibles.impl.discovery.model

import com.tangem.core.analytics.api.AnalyticsEventHandler
import arrow.core.left
import arrow.core.right
import com.google.common.truth.Truth.assertThat
import com.tangem.core.decompose.model.MutableParamsContainer
import com.tangem.features.collectibles.impl.common.analytics.CollectiblesAnalyticsEvent
import com.tangem.features.collectibles.impl.discovery.CollectiblesDiscoveryComponent
import com.tangem.core.ui.ds2.tabnavigation.TangemTabItemUM
import com.tangem.domain.collectibles.CollectibleGachaMachinesBatchAction
import com.tangem.domain.collectibles.CollectibleGachaMachinesBatchFlow
import com.tangem.domain.collectibles.CollectibleGachaMachinesBatchListState
import com.tangem.domain.collectibles.CollectibleGachaMachinesBatchingContext
import com.tangem.domain.collectibles.models.CollectibleGachaMachinesBatch
import com.tangem.domain.collectibles.models.CollectibleGachaMachinesListConfig
import com.tangem.domain.collectibles.models.CollectiblesError
import com.tangem.domain.collectibles.usecase.ClearCollectibleGachaMachinesCacheUseCase
import com.tangem.domain.collectibles.usecase.GetCollectibleGachaMachineCategoriesUseCase
import com.tangem.domain.collectibles.usecase.GetCollectibleGachaMachinesBatchFlowUseCase
import com.tangem.features.collectibles.impl.createBatchListState
import com.tangem.features.collectibles.impl.createCategories
import com.tangem.features.collectibles.impl.createCategory
import com.tangem.features.collectibles.impl.createMachine
import com.tangem.features.collectibles.impl.discovery.ui.state.CollectiblesDiscoveryUM
import com.tangem.pagination.BatchAction
import com.tangem.pagination.BatchFetchResult
import com.tangem.pagination.BatchUpdateResult
import com.tangem.pagination.PaginationStatus
import com.tangem.test.core.createTestingCoroutineDispatcherProvider
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

@OptIn(ExperimentalCoroutinesApi::class)
internal class CollectiblesDiscoveryModelTest {

    private val analyticsEventHandler: AnalyticsEventHandler = mockk(relaxed = true)

    private val getCategoriesUseCase: GetCollectibleGachaMachineCategoriesUseCase = mockk()
    private val modelCallbacks: CollectiblesDiscoveryComponent.ModelCallbacks = mockk(relaxed = true)
    private val getMachinesBatchFlowUseCase: GetCollectibleGachaMachinesBatchFlowUseCase = mockk()
    private val clearMachinesCacheUseCase: ClearCollectibleGachaMachinesCacheUseCase = mockk(relaxed = true)

    private val batchListState = MutableStateFlow(
        createBatchListState(batches = emptyList(), status = PaginationStatus.None),
    )

    /**
     * The production flow is built by `core/pagination` from a live source; here the state is driven by hand so
     * every [PaginationStatus] can be reproduced deterministically.
     */
    private val batchFlow = object : CollectibleGachaMachinesBatchFlow {
        override val state: StateFlow<CollectibleGachaMachinesBatchListState> = batchListState
        override val updateResults: SharedFlow<Pair<Nothing, BatchUpdateResult<Int, CollectibleGachaMachinesBatch>>> =
            MutableSharedFlow()
    }

    private val batchingContextSlot = slot<CollectibleGachaMachinesBatchingContext>()

    private var model: CollectiblesDiscoveryModel? = null

    @BeforeEach
    fun setUp() {
        clearMocks(getCategoriesUseCase, getMachinesBatchFlowUseCase, clearMachinesCacheUseCase, analyticsEventHandler)
        batchListState.value = createBatchListState(batches = emptyList(), status = PaginationStatus.None)
        coEvery { getCategoriesUseCase() } returns createCategories().right()
        every {
            getMachinesBatchFlowUseCase(context = capture(batchingContextSlot), batchSize = any())
        } returns batchFlow
    }

    @AfterEach
    fun tearDown() {
        model?.onDestroy()
        model = null
    }

    @Test
    fun `GIVEN categories load WHEN model created THEN tabs are built and the catalogue is requested unfiltered`() =
        runTest {
            // Act
            val fixture = startModel()

            // Assert
            assertThat(fixture.model.tabIds()).containsExactly("all", "sports", "anime").inOrder()
            assertThat(fixture.actions).containsExactly(reload())
        }

    @Test
    fun `GIVEN categories fail WHEN model created THEN the screen reports an error and asks for no packs`() =
        runTest {
            // Act
            val fixture = startModelWithFailedCategories()

            // Assert
            val state = fixture.model.uiState.value
            assertThat(state.tabs).isEqualTo(CollectiblesDiscoveryUM.TabsUM.Hidden)
            assertThat(state.content).isInstanceOf(CollectiblesDiscoveryUM.ContentUM.Error::class.java)
            assertThat(fixture.actions).isEmpty()
        }

    @Test
    fun `GIVEN a non-empty catalogue WHEN categories load THEN it is searchable`() = runTest {
        // Arrange
        coEvery { getCategoriesUseCase() } returns createCategories(totalMachinesQuantity = 19).right()

        // Act
        val fixture = startModel()

        // Assert
        assertThat(fixture.model.uiState.value.hasSearchableCatalogue).isTrue()
    }

    @Test
    fun `GIVEN an empty catalogue WHEN categories load THEN it is not searchable`() = runTest {
        // Arrange
        coEvery { getCategoriesUseCase() } returns createCategories(totalMachinesQuantity = 0).right()

        // Act
        val fixture = startModel()

        // Assert
        assertThat(fixture.model.uiState.value.hasSearchableCatalogue).isFalse()
    }

    @Test
    fun `GIVEN categories fail WHEN model created THEN the catalogue is not searchable`() = runTest {
        // Arrange
        coEvery { getCategoriesUseCase() } returns CollectiblesError.Api(IllegalStateException("boom")).left()

        // Act
        val fixture = startModel()

        // Assert
        assertThat(fixture.model.uiState.value.hasSearchableCatalogue).isFalse()
    }

    @Test
    fun `GIVEN a category tab WHEN it is clicked THEN it is highlighted before its packs arrive`() = runTest {
        // Arrange
        val fixture = startModel()

        // Act
        fixture.model.clickTab(id = "sports")

        // Assert
        assertThat(fixture.model.selectedTabIds()).containsExactly("sports")
    }

    @Test
    fun `GIVEN a category tab WHEN it is clicked THEN the catalogue reloads filtered by it`() = runTest {
        // Arrange
        val fixture = startModel()

        // Act
        fixture.model.clickTab(id = "sports")
        advanceUntilIdle()

        // Assert
        assertThat(fixture.actions).containsExactly(reload(), reload(categoryId = "sports")).inOrder()
    }

    @Test
    fun `GIVEN a selected category WHEN it is clicked again THEN the catalogue is not requested again`() = runTest {
        // Arrange
        val fixture = startModel()
        fixture.model.clickTab(id = "sports")
        advanceUntilIdle()

        // Act
        fixture.model.clickTab(id = "sports")
        advanceUntilIdle()

        // Assert
        assertThat(fixture.actions).containsExactly(reload(), reload(categoryId = "sports")).inOrder()
    }

    @Test
    fun `GIVEN the All tab is selected WHEN it is clicked THEN the catalogue is not requested again`() = runTest {
        // Arrange
        val fixture = startModel()

        // Act
        fixture.model.clickTab(id = "all")
        advanceUntilIdle()

        // Assert
        assertThat(fixture.actions).containsExactly(reload())
    }

    @Test
    fun `GIVEN a category tab WHEN it is clicked THEN the chosen category is reported by id`() = runTest {
        // Arrange
        val fixture = startModel()

        // Act
        fixture.model.clickTab(id = "sports")

        // Assert
        verify(exactly = 1) {
            analyticsEventHandler.send(CollectiblesAnalyticsEvent.PacksCategoryChosen(categoryId = "sports"))
        }
    }

    @Test
    fun `GIVEN a selected category WHEN the All tab is clicked THEN all packs are reported`() = runTest {
        // Arrange
        val fixture = startModel()
        fixture.model.clickTab(id = "sports")

        // Act
        fixture.model.clickTab(id = "all")

        // Assert
        verify(exactly = 1) {
            analyticsEventHandler.send(CollectiblesAnalyticsEvent.PacksCategoryChosen(categoryId = null))
        }
    }

    @Test
    fun `GIVEN a selected category WHEN it is clicked again THEN the choice is not reported again`() = runTest {
        // Arrange
        val fixture = startModel()
        fixture.model.clickTab(id = "sports")

        // Act
        fixture.model.clickTab(id = "sports")

        // Assert
        verify(exactly = 1) { analyticsEventHandler.send(ofType<CollectiblesAnalyticsEvent.PacksCategoryChosen>()) }
    }

    @Test
    fun `GIVEN the All tab is selected WHEN it is clicked THEN nothing is reported`() = runTest {
        // Arrange
        val fixture = startModel()

        // Act
        fixture.model.clickTab(id = "all")

        // Assert
        verify(exactly = 0) { analyticsEventHandler.send(ofType<CollectiblesAnalyticsEvent.PacksCategoryChosen>()) }
    }

    @Test
    fun `GIVEN a query WHEN the debounce has not elapsed THEN the catalogue is not requested`() = runTest {
        // Arrange
        val fixture = startModel()

        // Act
        fixture.model.uiState.value.search.onQueryChange("pokemon")
        advanceTimeBy(QUERY_DEBOUNCE_MILLIS - 1)
        runCurrent()

        // Assert
        assertThat(fixture.actions).containsExactly(reload())
    }

    @Test
    fun `GIVEN a padded query WHEN the debounce elapses THEN the catalogue reloads with it trimmed`() = runTest {
        // Arrange
        val fixture = startModel()

        // Act
        fixture.model.uiState.value.search.onQueryChange("  pokemon  ")
        advanceUntilIdle()

        // Assert
        assertThat(fixture.actions).containsExactly(reload(), reload(search = "pokemon")).inOrder()
    }

    @Test
    fun `GIVEN a query WHEN it is emptied THEN the catalogue reloads unfiltered`() = runTest {
        // Arrange
        val fixture = startModel()
        fixture.model.uiState.value.search.onQueryChange("pokemon")
        advanceUntilIdle()

        // Act
        fixture.model.uiState.value.search.onQueryChange("")
        advanceUntilIdle()

        // Assert
        assertThat(fixture.actions)
            .containsExactly(reload(), reload(search = "pokemon"), reload(search = null))
            .inOrder()
    }

    @Test
    fun `GIVEN pages are left WHEN load more is requested THEN the next page is requested`() = runTest {
        // Arrange
        val fixture = startModel()
        batchListState.value = paginating(last = false)

        // Act
        fixture.model.onLoadMore()
        advanceUntilIdle()

        // Assert
        assertThat(fixture.actions).containsExactly(reload(), loadMore()).inOrder()
    }

    @Test
    fun `GIVEN the last page loaded WHEN load more is requested THEN nothing is requested`() = runTest {
        // Arrange
        val fixture = startModel()
        batchListState.value = paginating(last = true)

        // Act
        fixture.model.onLoadMore()
        advanceUntilIdle()

        // Assert
        assertThat(fixture.actions).containsExactly(reload())
    }

    @Test
    fun `GIVEN the last page failed WHEN load more is requested THEN it is retried`() = runTest {
        // Arrange
        val fixture = startModel()
        batchListState.value = createBatchListState(
            status = PaginationStatus.Paginating(
                lastResult = BatchFetchResult.Error(throwable = IllegalStateException("boom")),
            ),
        )

        // Act
        fixture.model.onLoadMore()
        advanceUntilIdle()

        // Assert
        assertThat(fixture.actions).containsExactly(reload(), loadMore()).inOrder()
    }

    @Test
    fun `GIVEN a page already on its way WHEN load more is requested THEN nothing is requested`() = runTest {
        // Arrange
        val fixture = startModel()
        batchListState.value = createBatchListState(status = PaginationStatus.NextBatchLoading)

        // Act
        fixture.model.onLoadMore()
        advanceUntilIdle()

        // Assert
        assertThat(fixture.actions).containsExactly(reload())
    }

    @Test
    fun `GIVEN the catalogue ended WHEN load more is requested THEN nothing is requested`() = runTest {
        // Arrange
        val fixture = startModel()
        batchListState.value = createBatchListState(status = PaginationStatus.EndOfPagination)

        // Act
        fixture.model.onLoadMore()
        advanceUntilIdle()

        // Assert
        assertThat(fixture.actions).containsExactly(reload())
    }

    @Test
    fun `GIVEN categories never loaded WHEN reload is clicked THEN only they are retried`() = runTest {
        // Arrange
        val fixture = startModelWithFailedCategories()

        // Act
        fixture.model.clickReload()
        advanceUntilIdle()

        // Assert
        coVerify(exactly = 2) { getCategoriesUseCase() }
        assertThat(fixture.actions).isEmpty()
    }

    @Test
    fun `GIVEN categories failed WHEN reload is clicked THEN tabs and packs show loading`() = runTest {
        // Arrange
        val fixture = startModelWithFailedCategories()
        coEvery { getCategoriesUseCase() } coAnswers { awaitCancellation() }

        // Act
        fixture.model.clickReload()
        advanceUntilIdle()

        // Assert
        val state = fixture.model.uiState.value
        assertThat(state.tabs).isEqualTo(CollectiblesDiscoveryUM.TabsUM.Loading)
        assertThat(state.content).isEqualTo(CollectiblesDiscoveryUM.ContentUM.Loading)
    }

    @Test
    fun `GIVEN categories loaded WHEN reload is clicked THEN only the catalogue is retried`() = runTest {
        // Arrange
        val fixture = startModel()
        batchListState.value = createBatchListState(
            status = PaginationStatus.InitialLoadingError(throwable = IllegalStateException("boom")),
        )
        advanceUntilIdle()

        // Act
        fixture.model.clickReload()
        advanceUntilIdle()

        // Assert
        coVerify(exactly = 1) { getCategoriesUseCase() }
        assertThat(fixture.actions).containsExactly(reload(), reload()).inOrder()
    }

    @Test
    fun `GIVEN categories loaded WHEN refreshed THEN categories are requested again and tabs rebuilt`() = runTest {
        // Arrange
        val fixture = startModel()
        coEvery { getCategoriesUseCase() } returns createCategories(
            categories = listOf(createCategory(id = "sports"), createCategory(id = "retro")),
        ).right()

        // Act
        fixture.model.onRefresh()
        advanceUntilIdle()

        // Assert
        coVerify(exactly = 2) { getCategoriesUseCase() }
        assertThat(fixture.model.tabIds()).containsExactly("all", "sports", "retro").inOrder()
        assertThat(fixture.actions).containsExactly(reload(), reload()).inOrder()
    }

    @Test
    fun `GIVEN a selected category WHEN refreshed THEN it stays selected and filters the catalogue`() = runTest {
        // Arrange
        val fixture = startModel()
        fixture.model.clickTab(id = "sports")
        advanceUntilIdle()

        // Act
        fixture.model.onRefresh()
        advanceUntilIdle()

        // Assert
        assertThat(fixture.model.selectedTabIds()).containsExactly("sports")
        assertThat(fixture.actions)
            .containsExactly(reload(), reload(categoryId = "sports"), reload(categoryId = "sports"))
            .inOrder()
    }

    @Test
    fun `GIVEN the selected category is gone WHEN refreshed THEN All is selected and the catalogue is unfiltered`() =
        runTest {
            // Arrange
            val fixture = startModel()
            fixture.model.clickTab(id = "sports")
            advanceUntilIdle()
            coEvery { getCategoriesUseCase() } returns createCategories(
                categories = listOf(createCategory(id = "anime")),
            ).right()

            // Act
            fixture.model.onRefresh()
            advanceUntilIdle()

            // Assert
            assertThat(fixture.model.selectedTabIds()).containsExactly("all")
            // Dropping the gone category reloads the catalogue by itself, and the refresh reloads it once more.
            assertThat(fixture.actions)
                .containsExactly(reload(), reload(categoryId = "sports"), reload(), reload())
                .inOrder()
        }

    @Test
    fun `GIVEN categories loaded WHEN the refresh fails THEN the screen is kept and packs are not requested`() =
        runTest {
            // Arrange
            val fixture = startModel()
            batchListState.value = paginating(last = true)
            advanceUntilIdle()
            val stateBefore = fixture.model.uiState.value
            coEvery { getCategoriesUseCase() } returns CollectiblesError.Api(IllegalStateException("boom")).left()

            // Act
            fixture.model.onRefresh()
            advanceUntilIdle()

            // Assert
            assertThat(fixture.model.uiState.value).isEqualTo(stateBefore)
            assertThat(fixture.actions).containsExactly(reload())
        }

    @Test
    fun `GIVEN categories never loaded WHEN refreshed THEN the screen loads from scratch`() = runTest {
        // Arrange
        coEvery { getCategoriesUseCase() } returns CollectiblesError.Api(IllegalStateException("boom")).left()
        val fixture = startModel()
        coEvery { getCategoriesUseCase() } returns createCategories().right()

        // Act
        fixture.model.onRefresh()
        advanceUntilIdle()

        // Assert
        assertThat(fixture.model.tabIds()).containsExactly("all", "sports", "anime").inOrder()
        assertThat(fixture.actions).containsExactly(reload())
    }

    @Test
    fun `GIVEN an active search WHEN it is closed THEN the query is cleared and search is deactivated`() = runTest {
        // Arrange
        val fixture = startModel()
        fixture.model.uiState.value.search.onActiveChange(true)
        fixture.model.uiState.value.search.onQueryChange("pokemon")

        // Act
        fixture.model.uiState.value.search.onCloseClick?.invoke()

        // Assert
        val search = fixture.model.uiState.value.search
        assertThat(search.query).isEmpty()
        assertThat(search.isActive).isFalse()
    }

    @Test
    fun `GIVEN an active search WHEN the query is cleared THEN search stays active`() = runTest {
        // Arrange
        val fixture = startModel()
        fixture.model.uiState.value.search.onActiveChange(true)
        fixture.model.uiState.value.search.onQueryChange("pokemon")

        // Act
        fixture.model.uiState.value.search.onClearClick()

        // Assert
        val search = fixture.model.uiState.value.search
        assertThat(search.query).isEmpty()
        assertThat(search.isActive).isTrue()
    }

    @Test
    fun `GIVEN a selected category WHEN search is activated THEN the catalogue reloads across all categories`() =
        runTest {
            // Arrange
            val fixture = startModel()
            fixture.model.clickTab(id = "sports")
            advanceUntilIdle()

            // Act
            fixture.model.uiState.value.search.onActiveChange(true)
            advanceUntilIdle()

            // Assert
            assertThat(fixture.model.selectedTabIds()).containsExactly("sports")
            assertThat(fixture.actions)
                .containsExactly(reload(), reload(categoryId = "sports"), reload())
                .inOrder()
        }

    @Test
    fun `GIVEN the All tab is selected WHEN search is activated THEN the catalogue is not requested again`() =
        runTest {
            // Arrange
            val fixture = startModel()

            // Act
            fixture.model.uiState.value.search.onActiveChange(true)
            advanceUntilIdle()

            // Assert
            assertThat(fixture.actions).containsExactly(reload())
        }

    @Test
    fun `GIVEN a selected category WHEN a query is searched THEN it is searched across all categories`() = runTest {
        // Arrange
        val fixture = startModel()
        fixture.model.clickTab(id = "sports")
        advanceUntilIdle()
        fixture.model.uiState.value.search.onActiveChange(true)
        advanceUntilIdle()

        // Act
        fixture.model.uiState.value.search.onQueryChange("pokemon")
        advanceUntilIdle()

        // Assert
        assertThat(fixture.actions)
            .containsExactly(reload(), reload(categoryId = "sports"), reload(), reload(search = "pokemon"))
            .inOrder()
    }

    @Test
    fun `GIVEN a search over a selected category WHEN it is closed THEN the catalogue is filtered by it again`() =
        runTest {
            // Arrange
            val fixture = startModel()
            fixture.model.clickTab(id = "sports")
            advanceUntilIdle()
            fixture.model.uiState.value.search.onActiveChange(true)
            advanceUntilIdle()

            // Act
            fixture.model.uiState.value.search.onCloseClick?.invoke()
            advanceUntilIdle()

            // Assert
            assertThat(fixture.actions)
                .containsExactly(reload(), reload(categoryId = "sports"), reload(), reload(categoryId = "sports"))
                .inOrder()
        }

    @Test
    fun `GIVEN a query over a selected category WHEN search is closed THEN the catalogue reloads once`() = runTest {
        // Arrange
        val fixture = startModel()
        fixture.model.clickTab(id = "sports")
        advanceUntilIdle()
        fixture.model.uiState.value.search.onActiveChange(true)
        fixture.model.uiState.value.search.onQueryChange("pokemon")
        advanceUntilIdle()

        // Act
        fixture.model.uiState.value.search.onCloseClick?.invoke()
        advanceUntilIdle()

        // Assert
        assertThat(fixture.actions)
            .containsExactly(
                reload(),
                reload(categoryId = "sports"),
                reload(search = "pokemon"),
                reload(categoryId = "sports"),
            )
            .inOrder()
    }

    @Test
    fun `GIVEN a typed query WHEN the field loses focus THEN search stays across all categories`() = runTest {
        // Arrange
        val fixture = startModel()
        fixture.model.clickTab(id = "sports")
        advanceUntilIdle()
        fixture.model.uiState.value.search.onActiveChange(true)
        fixture.model.uiState.value.search.onQueryChange("pokemon")
        advanceUntilIdle()

        // Act
        fixture.model.uiState.value.search.onActiveChange(false)
        advanceUntilIdle()

        // Assert
        assertThat(fixture.model.uiState.value.isSearchMode).isTrue()
        assertThat(fixture.actions)
            .containsExactly(reload(), reload(categoryId = "sports"), reload(search = "pokemon"))
            .inOrder()
    }

    @Test
    fun `GIVEN an empty query WHEN the field loses focus THEN search ends and the category is restored`() = runTest {
        // Arrange
        val fixture = startModel()
        fixture.model.clickTab(id = "sports")
        advanceUntilIdle()
        fixture.model.uiState.value.search.onActiveChange(true)
        advanceUntilIdle()

        // Act
        fixture.model.uiState.value.search.onActiveChange(false)
        advanceUntilIdle()

        // Assert
        assertThat(fixture.model.uiState.value.isSearchMode).isFalse()
        assertThat(fixture.actions)
            .containsExactly(reload(), reload(categoryId = "sports"), reload(), reload(categoryId = "sports"))
            .inOrder()
    }

    @Test
    fun `GIVEN an active search WHEN search is closed by back THEN it is closed and back is consumed`() = runTest {
        // Arrange
        val fixture = startModel()
        fixture.model.uiState.value.search.onActiveChange(true)
        fixture.model.uiState.value.search.onQueryChange("pokemon")

        // Act
        val isConsumed = fixture.model.closeSearch()

        // Assert
        val search = fixture.model.uiState.value.search
        assertThat(isConsumed).isTrue()
        assertThat(search.query).isEmpty()
        assertThat(search.isActive).isFalse()
    }

    @Test
    fun `GIVEN no active search WHEN search is closed by back THEN back is not consumed`() = runTest {
        // Arrange
        val fixture = startModel()

        // Act
        val isConsumed = fixture.model.closeSearch()

        // Assert
        assertThat(isConsumed).isFalse()
    }

    @Test
    fun `GIVEN packs on screen WHEN the catalogue reloads THEN the reloading state is held for 500 ms`() = runTest {
        // Arrange
        val fixture = startModel()
        batchListState.value = createBatchListState(batches = listOf(listOf(createMachine(id = "old"))))
        advanceUntilIdle()
        batchListState.value = createBatchListState(
            batches = listOf(listOf(createMachine(id = "old"))),
            status = PaginationStatus.InitialLoading,
        )
        runCurrent()

        // Act
        batchListState.value = createBatchListState(batches = listOf(listOf(createMachine(id = "new"))))
        // The hold is measured on the real clock, so stop short of it by a margin the test itself cannot eat up.
        advanceTimeBy(RELOADING_HOLD_MILLIS - HOLD_MARGIN_MILLIS)
        val heldContent = fixture.model.uiState.value.content
        advanceTimeBy(HOLD_MARGIN_MILLIS)
        runCurrent()

        // Assert
        assertThat((heldContent as CollectiblesDiscoveryUM.ContentUM.Content).isReloading).isTrue()
        val content = fixture.model.uiState.value.content as CollectiblesDiscoveryUM.ContentUM.Content
        assertThat(content.isReloading).isFalse()
    }

    @Test
    fun `GIVEN a loaded pack WHEN it is clicked THEN the host gets its external id`() = runTest {
        // Arrange
        val fixture = startModel()
        batchListState.value = createBatchListState(
            batches = listOf(listOf(createMachine(id = "machine_42", externalId = "pokemon_50"))),
        )
        advanceUntilIdle()

        // Act
        val content = fixture.model.uiState.value.content as CollectiblesDiscoveryUM.ContentUM.Content
        content.rows.first().packs.first().onClick()

        // Assert
        verify(exactly = 1) { modelCallbacks.onPackClick("pokemon_50") }
    }

    /**
     * Builds the model and starts recording the actions it dispatches to the pagination.
     *
     * The recorder subscribes after construction, so the first `Reload` — emitted by `init` before anything can
     * subscribe — is only observable because the model's actions flow keeps a replay cache of one.
     *
     * The recorder is *unconfined* so that it resumes inside the emitter's call stack: a recorder on the
     * standard test dispatcher only observes that replayed first action, and silently misses every later one.
     */
    /**
     * Fails the categories only after the model has started, as a network answer does: the pagination's initial
     * state is applied by then, so it cannot overwrite the error.
     */
    private fun TestScope.startModelWithFailedCategories(): Fixture {
        val categoriesAnswer = CompletableDeferred<Unit>()
        coEvery { getCategoriesUseCase() } coAnswers {
            categoriesAnswer.await()
            CollectiblesError.Api(IllegalStateException("boom")).left()
        }
        val fixture = startModel()
        categoriesAnswer.complete(Unit)
        advanceUntilIdle()
        return fixture
    }

    private fun TestScope.startModel(): Fixture {
        val model = CollectiblesDiscoveryModel(
            analyticsEventHandler = analyticsEventHandler,
            dispatchers = createTestingCoroutineDispatcherProvider(),
            getCategoriesUseCase = getCategoriesUseCase,
            clearMachinesCacheUseCase = clearMachinesCacheUseCase,
            paramsContainer = MutableParamsContainer(CollectiblesDiscoveryComponent.Params(modelCallbacks = modelCallbacks)),
            getMachinesBatchFlowUseCase = getMachinesBatchFlowUseCase,
        ).also { this@CollectiblesDiscoveryModelTest.model = it }

        val actions = mutableListOf<CollectibleGachaMachinesBatchAction>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            batchingContextSlot.captured.actionsFlow.toList(actions)
        }
        advanceUntilIdle()

        return Fixture(model = model, actions = actions)
    }

    private fun reload(
        categoryId: String? = null,
        search: String? = null,
    ): CollectibleGachaMachinesBatchAction = BatchAction.Reload(
        requestParams = CollectibleGachaMachinesListConfig(categoryId = categoryId, search = search),
    )

    private fun loadMore(): CollectibleGachaMachinesBatchAction = BatchAction.LoadMore()

    private fun paginating(last: Boolean): CollectibleGachaMachinesBatchListState = createBatchListState(
        status = PaginationStatus.Paginating(
            lastResult = BatchFetchResult.Success(
                data = CollectibleGachaMachinesBatch(
                    collectibleGachaMachines = listOf(createMachine()),
                    requestCursor = null,
                ),
                isEmpty = false,
                isLast = last,
            ),
        ),
    )

    private fun CollectiblesDiscoveryModel.tabItems(): List<TangemTabItemUM> =
        (uiState.value.tabs as CollectiblesDiscoveryUM.TabsUM.Content).tabs

    private fun CollectiblesDiscoveryModel.tabIds(): List<String> = tabItems().map { it.id }

    private fun CollectiblesDiscoveryModel.selectedTabIds(): List<String> = tabItems()
        .filterIsInstance<TangemTabItemUM.Content>()
        .filter { it.isSelected }
        .map { it.id }

    private fun CollectiblesDiscoveryModel.clickTab(id: String) {
        tabItems().filterIsInstance<TangemTabItemUM.Content>().single { it.id == id }.onClick()
    }

    private fun CollectiblesDiscoveryModel.clickReload() {
        (uiState.value.content as CollectiblesDiscoveryUM.ContentUM.Error).onReloadClick()
    }

    private class Fixture(
        val model: CollectiblesDiscoveryModel,
        val actions: List<CollectibleGachaMachinesBatchAction>,
    )

    private companion object {

        const val QUERY_DEBOUNCE_MILLIS = 500L
        const val RELOADING_HOLD_MILLIS = 500L
        const val HOLD_MARGIN_MILLIS = 100L
    }
}