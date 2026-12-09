package com.tangem.features.feed.earn.model

import arrow.core.left
import arrow.core.right
import com.google.common.truth.Truth.assertThat
import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.arkivanov.decompose.router.slot.SlotNavigation
import com.tangem.core.navigation.Router
import com.tangem.core.remote.response.ApiResponseError
import com.tangem.domain.earn.model.*
import com.tangem.domain.earn.usecase.*
import com.tangem.domain.models.earn.EarnNetwork
import com.tangem.domain.models.earn.EarnNetworks
import com.tangem.domain.models.earn.EarnTokenWithCurrency
import com.tangem.domain.models.earn.EarnTopToken
import com.tangem.domain.models.earn.EarnType
import com.tangem.domain.models.earn.PreselectedEarnType
import com.tangem.features.commonfeatures.api.addtoportfolio.AddToPortfolioManager
import com.tangem.features.feed.earn.*
import com.tangem.features.feed.earn.components.EarnBottomSheetRoute
import com.tangem.features.feed.earn.model.analytics.EarnAnalyticsEvent
import com.tangem.features.feed.earn.model.state.EarnStateController
import com.tangem.features.feed.earn.ui.state.EarnBestOpportunitiesUM
import com.tangem.features.feed.earn.ui.state.EarnListUM
import com.tangem.features.feed.nav.FeedTabId
import com.tangem.features.feed.v2.FeedEntryController
import com.tangem.features.feed.v2.FeedEntryFilter
import com.tangem.features.feed.v2.FeedEntryRequest
import com.tangem.features.feed.v2.FeedFilterSheet
import com.tangem.pagination.*
import com.tangem.utils.coroutines.TestingCoroutineDispatcherProvider
import io.mockk.*
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.test.*
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test

/**
 * The tab wires seven sources into one state, so the model is built with a real [EarnStateController] and
 * driven through those sources. The paginated list is faked through the `BatchFlow` its use case returns,
 * which also makes the reload the filters trigger observable.
 */
@OptIn(ExperimentalCoroutinesApi::class)
internal class EarnFeedTabModelTest {

    private val fetchEarnNetworksUseCase: FetchEarnNetworksUseCase = mockk()
    private val getEarnNetworksUseCase: GetEarnNetworksUseCase = mockk()
    private val getEarnTokensBatchFlowUseCase: GetEarnTokensBatchFlowUseCase = mockk()
    private val getTopEarnTokensUseCase: GetTopEarnTokensUseCase = mockk()
    private val fetchTopEarnTokensUseCase: FetchTopEarnTokensUseCase = mockk()
    private val getEarnFilterUseCase: GetEarnFilterUseCase = mockk()
    private val setEarnFilterUseCase: SetEarnFilterUseCase = mockk()
    private val router: Router = mockk(relaxed = true)
    private val analyticsEventHandler: AnalyticsEventHandler = mockk(relaxed = true)
    private val addToPortfolioManagerFactory: AddToPortfolioManager.Factory = mockk(relaxed = true)

    private val specificNetwork = EarnFilterNetwork.Specific(
        isSelected = true,
        id = "ethereum",
        symbol = "ETH",
        fullName = "Ethereum",
    )

    private val networksFlow = MutableStateFlow<EarnNetworks?>(null)
    private val topTokensFlow = MutableStateFlow<EarnTopToken?>(null)
    private val filterFlow = MutableSharedFlow<EarnFilter>(replay = 1)
    private val pendingFilter = MutableStateFlow<FeedEntryFilter?>(null)
    private val feedEntryController = FakeFeedEntryController(pendingFilter)

    private val batchState = MutableStateFlow(
        BatchListState<Int, List<EarnTokenWithCurrency>>(data = emptyList(), status = PaginationStatus.None),
    )
    private val contextSlot = slot<EarnTokensBatchingContext>()
    private val dispatchedActions = mutableListOf<BatchAction<Int, EarnTokensListConfig, Nothing>>()

    private var model: EarnFeedTabModel? = null

    @AfterEach
    fun destroyModel() {
        model?.onDestroy()
        model = null
    }

    @Test
    fun `GIVEN a fresh model WHEN it is created THEN the networks and the top tokens are fetched`() = runTest {
        // Act
        createModel(testScope = this)
        advanceUntilIdle()

        // Assert
        coVerify(exactly = 1) { fetchEarnNetworksUseCase() }
        coVerify(exactly = 1) { fetchTopEarnTokensUseCase(any()) }
    }

    @Test
    fun `GIVEN a model that was never shown WHEN the tab appears twice THEN the page open is reported once`() =
        runTest {
            // Arrange — the tab page stays created while unselected, so init must stay silent
            val underTest = createModel(testScope = this)
            advanceUntilIdle()
            verify(exactly = 0) { analyticsEventHandler.send(ofType<EarnAnalyticsEvent.EarnOpened>()) }

            // Act
            underTest.onTabShown()
            underTest.onTabShown()

            // Assert
            verify(exactly = 1) { analyticsEventHandler.send(ofType<EarnAnalyticsEvent.EarnOpened>()) }
        }

    @Test
    fun `GIVEN a stored filter WHEN it arrives THEN the list is reloaded with the matching query`() = runTest {
        // Arrange
        val underTest = createModel(testScope = this)
        networksFlow.value = loadedNetworks

        // Act
        filterFlow.emit(createEarnFilter(type = EarnFilterType.YIELD))
        advanceUntilIdle()

        // Assert
        assertThat(dispatchedActions.last()).isEqualTo(
            BatchAction.Reload(
                requestParams = EarnTokensListConfig(
                    type = EarnType.YIELD,
                    networks = null,
                    isForEarn = false,
                    isVaultsIncluded = true,
                ),
            ),
        )
        assertThat(underTest.state.value).isNotNull()
    }

    @Test
    fun `GIVEN a filter that ignores networks WHEN the networks arrive THEN the list is requested once`() = runTest {
        // Arrange — the default filter is AllNetworks, so the request config does not read the networks at all
        createModel(testScope = this)
        filterFlow.emit(createEarnFilter())
        advanceUntilIdle()

        // Act
        networksFlow.value = loadedNetworks
        advanceUntilIdle()

        // Assert
        assertThat(dispatchedActions.filterIsInstance<BatchAction.Reload<EarnTokensListConfig>>()).hasSize(1)
    }

    @Test
    fun `GIVEN a filter scoped to my networks WHEN the networks arrive THEN the list is requested again`() = runTest {
        // Arrange — here the networks do change the config, so the second request is the point
        createModel(testScope = this)
        filterFlow.emit(createEarnFilter(network = EarnFilterNetwork.MyNetworks(isSelected = true)))
        advanceUntilIdle()

        // Act
        networksFlow.value = loadedNetworks
        advanceUntilIdle()

        // Assert
        assertThat(dispatchedActions.filterIsInstance<BatchAction.Reload<EarnTokensListConfig>>())
            .containsExactly(
                BatchAction.Reload(
                    requestParams = EarnTokensListConfig(
                        type = null,
                        networks = listOf("-1"),
                        isForEarn = false,
                        isVaultsIncluded = true,
                    ),
                ),
                BatchAction.Reload(
                    requestParams = EarnTokensListConfig(
                        type = null,
                        networks = listOf("ethereum"),
                        isForEarn = false,
                        isVaultsIncluded = true,
                    ),
                ),
            )
            .inOrder()
    }

    @Test
    fun `GIVEN the top tokens have not arrived WHEN the tab loads THEN the carousel shimmers`() = runTest {
        // Act
        val underTest = createModel(testScope = this)
        advanceUntilIdle()

        // Assert
        assertThat(underTest.state.value.mostlyUsed).isEqualTo(EarnListUM.Loading)
    }

    @Test
    fun `GIVEN top tokens arrive WHEN the tab loads THEN the carousel shows them`() = runTest {
        // Arrange
        val underTest = createModel(testScope = this)

        // Act
        topTokensFlow.value = listOf(
            createEarnTokenWithCurrency(
                earnToken = createEarnToken(tokenId = "btc"),
                cryptoCurrency = createEarnCurrency(currencyId = "btc"),
            ),
        ).right()
        advanceUntilIdle()

        // Assert — the carousel keeps the currency-based id; only the row converter was hardened
        val content = underTest.state.value.mostlyUsed as EarnListUM.Content
        assertThat(content.items.map { it.id }).containsExactly("btc_STAKING")
    }

    @Test
    fun `GIVEN the top tokens fail WHEN the tab loads THEN the carousel offers a retry`() = runTest {
        // Arrange
        val underTest = createModel(testScope = this)

        // Act
        topTokensFlow.value = createEarnHttpError().left()
        advanceUntilIdle()

        // Assert
        assertThat(underTest.state.value.mostlyUsed).isInstanceOf(EarnListUM.Error::class.java)
    }

    @Test
    fun `GIVEN the list loads WHEN its first page arrives THEN the best opportunities show it`() = runTest {
        // Arrange
        val underTest = createModel(testScope = this)
        advanceUntilIdle()

        // Act
        batchState.value = paginating(currencyId = "btc")
        advanceUntilIdle()

        // Assert
        val content = underTest.state.value.bestOpportunities as EarnBestOpportunitiesUM.Content
        assertThat(content.items.map { it.id }).containsExactly("btc_ethereum_STAKING")
    }

    @Test
    fun `GIVEN the list fails WHEN the error arrives THEN it is reported with its http code`() = runTest {
        // Arrange
        val underTest = createModel(testScope = this)
        advanceUntilIdle()

        // Act
        batchState.value = initialLoadingError(
            ApiResponseError.HttpException(
                code = ApiResponseError.HttpException.Code.INTERNAL_SERVER_ERROR,
                message = "boom",
                errorBody = null,
            ),
        )
        advanceUntilIdle()

        // Assert
        assertThat(underTest.state.value.bestOpportunities).isInstanceOf(EarnBestOpportunitiesUM.Error::class.java)
        verify(exactly = 1) {
            analyticsEventHandler.send(EarnAnalyticsEvent.BestOpportunitiesLoadError(code = 500, message = "boom"))
        }
    }

    @Test
    fun `GIVEN a failure that is not http WHEN the error arrives THEN it is reported without a code`() = runTest {
        // Arrange
        createModel(testScope = this)
        advanceUntilIdle()

        // Act
        batchState.value = initialLoadingError(IllegalStateException("boom"))
        advanceUntilIdle()

        // Assert
        verify(exactly = 1) {
            analyticsEventHandler.send(EarnAnalyticsEvent.BestOpportunitiesLoadError(code = null, message = ""))
        }
    }

    @Test
    fun `GIVEN the list already failed WHEN it fails again THEN the failure is reported once`() = runTest {
        // Arrange — a retry that fails again must not report a second time while the tab still shows the error
        createModel(testScope = this)
        advanceUntilIdle()
        batchState.value = initialLoadingError(IllegalStateException("first"))
        advanceUntilIdle()

        // Act
        batchState.value = initialLoadingError(IllegalStateException("second"))
        advanceUntilIdle()

        // Assert
        verify(exactly = 1) {
            analyticsEventHandler.send(ofType<EarnAnalyticsEvent.BestOpportunitiesLoadError>())
        }
    }

    @Test
    fun `GIVEN a deeplink type WHEN the stored filter is known THEN only the type changes`() = runTest {
        // Arrange
        val stored = createEarnFilter(network = specificNetwork, type = EarnFilterType.ALL)
        createModel(testScope = this)
        filterFlow.emit(stored)
        advanceUntilIdle()

        // Act
        pendingFilter.value = FeedEntryFilter(tabId = FeedTabId.Earn, earnType = PreselectedEarnType.Staking)
        advanceUntilIdle()

        // Assert
        coVerify(exactly = 1) { setEarnFilterUseCase(stored.copy(earnFilterType = EarnFilterType.STAKING)) }
        assertThat(pendingFilter.value).isNull()
    }

    @Test
    fun `GIVEN a type request resetting the network WHEN it lands THEN the type is set on all networks`() = runTest {
        // Arrange
        val stored = createEarnFilter(network = specificNetwork, type = EarnFilterType.ALL)
        createModel(testScope = this)
        filterFlow.emit(stored)
        advanceUntilIdle()

        // Act
        pendingFilter.value = FeedEntryFilter(
            tabId = FeedTabId.Earn,
            earnType = PreselectedEarnType.Yield,
            shouldResetFilters = true,
        )
        advanceUntilIdle()

        // Assert
        coVerify(exactly = 1) {
            setEarnFilterUseCase(createEarnFilter(type = EarnFilterType.YIELD))
        }
        assertThat(pendingFilter.value).isNull()
    }

    @Test
    fun `GIVEN a deeplink type before the stored filter arrives WHEN it does THEN the network is kept`() = runTest {
        // Arrange
        pendingFilter.value = FeedEntryFilter(tabId = FeedTabId.Earn, earnType = PreselectedEarnType.Yield)
        createModel(testScope = this)
        advanceUntilIdle()

        // Assert - writing now would fall back to the default filter and drop the user's network
        coVerify(exactly = 0) { setEarnFilterUseCase(any()) }

        // Act
        val stored = createEarnFilter(network = specificNetwork, type = EarnFilterType.ALL)
        filterFlow.emit(stored)
        advanceUntilIdle()

        // Assert
        coVerify(exactly = 1) { setEarnFilterUseCase(stored.copy(earnFilterType = EarnFilterType.YIELD)) }
    }

    @Test
    fun `GIVEN a deeplink for another tab WHEN it lands THEN the filter is left for that tab`() = runTest {
        // Arrange
        pendingFilter.value = FeedEntryFilter(tabId = FeedTabId.Crypto, categoryId = "layer-1")
        createModel(testScope = this)
        filterFlow.emit(createEarnFilter())
        advanceUntilIdle()

        // Assert
        coVerify(exactly = 0) { setEarnFilterUseCase(any()) }
        assertThat(pendingFilter.value).isNotNull()
    }

    @Test
    fun `GIVEN a type sheet deeplink WHEN the host handled the entry THEN the type sheet opens on that type`() =
        runTest {
            // Arrange
            val stored = createEarnFilter(network = specificNetwork, type = EarnFilterType.ALL)
            feedEntryController.pendingEntry.value = FeedEntryRequest()
            pendingFilter.value = FeedEntryFilter(
                tabId = FeedTabId.Earn,
                earnType = PreselectedEarnType.Staking,
                sheet = FeedFilterSheet.Type,
            )
            val underTest = createModel(testScope = this)
            val sheets = underTest.bottomSheetNavigation.trackSlot()
            filterFlow.emit(stored)
            advanceUntilIdle()
            assertThat(sheets).isEmpty()

            // Act
            feedEntryController.consumeEntry()
            advanceUntilIdle()

            // Assert
            coVerify(exactly = 1) { setEarnFilterUseCase(stored.copy(earnFilterType = EarnFilterType.STAKING)) }
            val sheet = sheets.single() as EarnBottomSheetRoute.TypeFilter
            assertThat(sheet.params.selectedFilter.value).isEqualTo(EarnFilterType.STAKING)
        }

    @Test
    fun `GIVEN an open type sheet WHEN another type sheet deeplink lands THEN the same sheet moves its tick`() =
        runTest {
            // Arrange
            val stored = createEarnFilter(type = EarnFilterType.ALL)
            val underTest = createModel(testScope = this)
            val sheets = underTest.bottomSheetNavigation.trackSlot()
            filterFlow.emit(stored)
            pendingFilter.value = FeedEntryFilter(
                tabId = FeedTabId.Earn,
                earnType = PreselectedEarnType.Staking,
                sheet = FeedFilterSheet.Type,
            )
            advanceUntilIdle()
            val opened = sheets.single() as EarnBottomSheetRoute.TypeFilter

            // Act
            pendingFilter.value = FeedEntryFilter(
                tabId = FeedTabId.Earn,
                earnType = PreselectedEarnType.Yield,
                sheet = FeedFilterSheet.Type,
            )
            advanceUntilIdle()

            // Assert - a rebuilt config would make the slot close the sheet and open a new one
            assertThat(sheets.last()).isSameInstanceAs(opened)
            assertThat(opened.params.selectedFilter.value).isEqualTo(EarnFilterType.YIELD)
            coVerify(exactly = 1) { setEarnFilterUseCase(stored.copy(earnFilterType = EarnFilterType.YIELD)) }
        }

    @Test
    fun `GIVEN a type sheet deeplink without a type WHEN it lands THEN the sheet opens on the stored type`() =
        runTest {
            // Arrange
            val underTest = createModel(testScope = this)
            val sheets = underTest.bottomSheetNavigation.trackSlot()
            filterFlow.emit(createEarnFilter(type = EarnFilterType.YIELD))
            advanceUntilIdle()

            // Act
            pendingFilter.value = FeedEntryFilter(tabId = FeedTabId.Earn, sheet = FeedFilterSheet.Type)
            advanceUntilIdle()

            // Assert
            coVerify(exactly = 0) { setEarnFilterUseCase(any()) }
            val sheet = sheets.single() as EarnBottomSheetRoute.TypeFilter
            assertThat(sheet.params.selectedFilter.value).isEqualTo(EarnFilterType.YIELD)
        }

    @Test
    fun `GIVEN a type sheet deeplink WHEN networks beat the store echo THEN the tick keeps its type`() = runTest {
        // Arrange
        val underTest = createModel(testScope = this)
        val sheets = underTest.bottomSheetNavigation.trackSlot()
        filterFlow.emit(createEarnFilter(type = EarnFilterType.ALL))
        pendingFilter.value = FeedEntryFilter(
            tabId = FeedTabId.Earn,
            earnType = PreselectedEarnType.Staking,
            sheet = FeedFilterSheet.Type,
        )
        advanceUntilIdle()
        val sheet = sheets.single() as EarnBottomSheetRoute.TypeFilter

        // Act
        networksFlow.value = loadedNetworks
        advanceUntilIdle()

        // Assert
        assertThat(sheet.params.selectedFilter.value).isEqualTo(EarnFilterType.STAKING)
    }

    @Test
    fun `GIVEN a network sheet deeplink WHEN the networks load THEN the network sheet opens with them`() = runTest {
        // Arrange
        val underTest = createModel(testScope = this)
        val sheets = underTest.bottomSheetNavigation.trackSlot()
        filterFlow.emit(createEarnFilter())
        pendingFilter.value = FeedEntryFilter(tabId = FeedTabId.Earn, sheet = FeedFilterSheet.Network)
        advanceUntilIdle()
        assertThat(sheets).isEmpty()

        // Act
        networksFlow.value = loadedNetworks
        advanceUntilIdle()

        // Assert
        val sheet = sheets.single() as EarnBottomSheetRoute.NetworkFilter
        assertThat(sheet.params.networks).isEqualTo(loadedNetworks.getOrNull())
    }

    @Test
    fun `GIVEN a network sheet awaiting networks WHEN a type sheet deeplink lands THEN it opens without waiting`() =
        runTest {
            // Arrange
            val stored = createEarnFilter(type = EarnFilterType.ALL)
            val underTest = createModel(testScope = this)
            val sheets = underTest.bottomSheetNavigation.trackSlot()
            filterFlow.emit(stored)
            pendingFilter.value = FeedEntryFilter(tabId = FeedTabId.Earn, sheet = FeedFilterSheet.Network)
            advanceUntilIdle()

            // Act
            pendingFilter.value = FeedEntryFilter(
                tabId = FeedTabId.Earn,
                earnType = PreselectedEarnType.Yield,
                sheet = FeedFilterSheet.Type,
            )
            advanceUntilIdle()

            // Assert
            coVerify(exactly = 1) { setEarnFilterUseCase(stored.copy(earnFilterType = EarnFilterType.YIELD)) }
            assertThat(sheets.single()).isInstanceOf(EarnBottomSheetRoute.TypeFilter::class.java)

            // Act - the superseded network sheet must not replace it once the networks arrive
            networksFlow.value = loadedNetworks
            advanceUntilIdle()

            // Assert
            assertThat(sheets.single()).isInstanceOf(EarnBottomSheetRoute.TypeFilter::class.java)
        }

    @Test
    fun `GIVEN a network sheet awaiting networks WHEN a newer request lands THEN no sheet opens`() = runTest {
        // Arrange
        val underTest = createModel(testScope = this)
        val sheets = underTest.bottomSheetNavigation.trackSlot()
        filterFlow.emit(createEarnFilter())
        pendingFilter.value = FeedEntryFilter(tabId = FeedTabId.Earn, sheet = FeedFilterSheet.Network)
        advanceUntilIdle()

        // Act
        feedEntryController.request(FeedEntryRequest(isForYou = true))
        feedEntryController.consumeEntry()
        networksFlow.value = loadedNetworks
        advanceUntilIdle()

        // Assert
        assertThat(sheets).isEmpty()
    }

    @Test
    fun `GIVEN a network sheet deeplink WHEN no networks are available THEN no sheet opens`() = runTest {
        // Arrange
        val underTest = createModel(testScope = this)
        val sheets = underTest.bottomSheetNavigation.trackSlot()
        filterFlow.emit(createEarnFilter())
        pendingFilter.value = FeedEntryFilter(tabId = FeedTabId.Earn, sheet = FeedFilterSheet.Network)

        // Act
        networksFlow.value = emptyList<EarnNetwork>().right()
        advanceUntilIdle()

        // Assert
        assertThat(sheets).isEmpty()
        assertThat(pendingFilter.value).isNull()
    }

    /** Mirrors what a real `childSlot` would track, since bare `SlotNavigation` only relays events */
    private fun SlotNavigation<EarnBottomSheetRoute>.trackSlot(): List<EarnBottomSheetRoute> {
        val tracked = mutableListOf<EarnBottomSheetRoute>()
        subscribe { event -> event.transformer(tracked.lastOrNull())?.let(tracked::add) }
        return tracked
    }

    private fun createModel(testScope: TestScope): EarnFeedTabModel {
        coEvery { fetchEarnNetworksUseCase() } returns Unit.right()
        coEvery { fetchTopEarnTokensUseCase(any()) } returns Unit.right()
        coEvery { setEarnFilterUseCase(any()) } returns Unit
        every { getEarnNetworksUseCase() } returns networksFlow
        every { getTopEarnTokensUseCase(isVaultsIncluded = any()) } returns topTokensFlow
        every { getEarnFilterUseCase() } returns filterFlow

        every { getEarnTokensBatchFlowUseCase(capture(contextSlot), any()) } answers {
            contextSlot.captured.actionsFlow
                .onEach { dispatchedActions += it }
                .launchIn(
                    CoroutineScope(
                        testScope.backgroundScope.coroutineContext +
                            UnconfinedTestDispatcher(testScope.testScheduler),
                    ),
                )

            object : EarnTokensBatchFlow {
                override val state: StateFlow<BatchListState<Int, List<EarnTokenWithCurrency>>> = batchState
                override val updateResults:
                    SharedFlow<Pair<Nothing, BatchUpdateResult<Int, List<EarnTokenWithCurrency>>>> =
                    MutableSharedFlow()
            }
        }

        val testDispatcher = StandardTestDispatcher(testScope.testScheduler)
        return EarnFeedTabModel(
            dispatchers = TestingCoroutineDispatcherProvider(
                main = testDispatcher,
                mainImmediate = testDispatcher,
                io = testDispatcher,
                default = testDispatcher,
                single = testDispatcher,
            ),
            fetchEarnNetworksUseCase = fetchEarnNetworksUseCase,
            getEarnNetworksUseCase = getEarnNetworksUseCase,
            getEarnTokensBatchFlowUseCase = getEarnTokensBatchFlowUseCase,
            getTopEarnTokensUseCase = getTopEarnTokensUseCase,
            fetchTopEarnTokensUseCase = fetchTopEarnTokensUseCase,
            getEarnFilterUseCase = getEarnFilterUseCase,
            setEarnFilterUseCase = setEarnFilterUseCase,
            router = router,
            stateController = EarnStateController(),
            analyticsEventHandler = analyticsEventHandler,
            addToPortfolioManagerFactory = addToPortfolioManagerFactory,
            portfolioSelectorBridgeFactory = mockk(relaxed = true),
            getStakingAvailabilityUseCase = mockk(),
            yieldSupplyGetAvailabilityUseCase = mockk(),
            feedEntryController = feedEntryController,
        ).also { model = it }
    }

    private class FakeFeedEntryController(
        override val pendingFilter: MutableStateFlow<FeedEntryFilter?>,
    ) : FeedEntryController {

        override val pendingEntry = MutableStateFlow<FeedEntryRequest?>(null)

        /** Every filter published before a later [request] is superseded by it. */
        private var isSuperseded = false

        override fun request(request: FeedEntryRequest) {
            isSuperseded = true
            pendingEntry.value = request
        }

        override fun consumeEntry() {
            pendingEntry.value = null
        }

        override fun consumeFilter() {
            pendingFilter.value = null
        }

        override fun isLatest(filter: FeedEntryFilter): Boolean = !isSuperseded
    }

    private fun paginating(currencyId: String): BatchListState<Int, List<EarnTokenWithCurrency>> = BatchListState(
        data = listOf(
            Batch(
                key = 0,
                data = listOf(
                    createEarnTokenWithCurrency(
                        earnToken = createEarnToken(tokenId = currencyId),
                        cryptoCurrency = createEarnCurrency(currencyId = currencyId),
                    ),
                ),
            ),
        ),
        status = PaginationStatus.Paginating(
            lastResult = BatchFetchResult.Success(data = emptyList<Nothing>(), isEmpty = false, isLast = false),
        ),
    )

    private fun initialLoadingError(throwable: Throwable): BatchListState<Int, List<EarnTokenWithCurrency>> =
        BatchListState(data = emptyList(), status = PaginationStatus.InitialLoadingError(throwable = throwable))

    private companion object {

        val loadedNetworks: EarnNetworks = listOf(createEarnNetwork(isAdded = true)).right()
    }
}