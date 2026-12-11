@file:RemoveWithToggle(
    toggleName = "TWI_2020_ALL_SERVICES_PHASE_TWO_ENABLED",
    description = "The locked-type Earn list is replaced by the Earn tab of the shtorka",
)

package com.tangem.features.feed.earn.earntype.list

import arrow.core.right
import com.arkivanov.decompose.router.slot.SlotNavigation
import com.google.common.truth.Truth.assertThat
import com.tangem.core.decompose.model.MutableParamsContainer
import com.tangem.core.navigation.Router
import com.tangem.core.ui.ds2.filter.TangemFilterItemUM
import com.tangem.domain.earn.model.EarnFilterNetwork
import com.tangem.domain.earn.model.EarnTokensBatchFlow
import com.tangem.domain.earn.model.EarnTokensBatchingContext
import com.tangem.domain.earn.model.EarnTokensListConfig
import com.tangem.domain.earn.usecase.*
import com.tangem.domain.models.earn.EarnNetworks
import com.tangem.domain.models.earn.EarnTokenWithCurrency
import com.tangem.domain.models.earn.EarnTopToken
import com.tangem.domain.models.earn.EarnType
import com.tangem.domain.models.earn.PreselectedEarnType
import com.tangem.features.feed.earn.*
import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.features.feed.earn.components.EarnBottomSheetRoute
import com.tangem.features.feed.earn.model.analytics.EarnAnalyticsEvent
import com.tangem.features.feed.earn.model.state.EarnStateController
import com.tangem.features.feed.earn.ui.state.EarnListUM
import com.tangem.pagination.*
import com.tangem.test.core.createTestingCoroutineDispatcherProvider
import com.tangem.utils.annotations.RemoveWithToggle
import io.mockk.*
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.test.*
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test

/** Driven through the same faked sources as `EarnFeedTabModelTest`, with the type locked by the params. */
internal class EarnTypeModelTest {

    private val fetchEarnNetworksUseCase: FetchEarnNetworksUseCase = mockk()
    private val getEarnNetworksUseCase: GetEarnNetworksUseCase = mockk()
    private val getEarnTokensBatchFlowUseCase: GetEarnTokensBatchFlowUseCase = mockk()
    private val getTopEarnTokensUseCase: GetTopEarnTokensUseCase = mockk()
    private val fetchTopEarnTokensUseCase: FetchTopEarnTokensUseCase = mockk()
    private val router: Router = mockk(relaxed = true)
    private val analyticsEventHandler: AnalyticsEventHandler = mockk(relaxed = true)

    private val networksFlow = MutableStateFlow<EarnNetworks?>(null)
    private val topTokensFlow = MutableStateFlow<EarnTopToken?>(null)
    private val batchState = MutableStateFlow(
        BatchListState<Int, List<EarnTokenWithCurrency>>(data = emptyList(), status = PaginationStatus.None),
    )
    private val contextSlot = slot<EarnTokensBatchingContext>()
    private val dispatchedActions = mutableListOf<BatchAction<Int, EarnTokensListConfig, Nothing>>()

    private var model: EarnTypeModel? = null

    @AfterEach
    fun destroyModel() {
        model?.onDestroy()
        model = null
    }

    @Test
    fun `GIVEN staking mode WHEN created THEN the list is requested for staking only`() = runTest {
        // Act
        createModel(testScope = this, type = PreselectedEarnType.Staking)
        networksFlow.value = loadedNetworks
        advanceUntilIdle()

        // Assert
        assertThat(dispatchedActions.filterIsInstance<BatchAction.Reload<EarnTokensListConfig>>()).containsExactly(
            BatchAction.Reload(requestParams = listConfig(type = EarnType.STAKING)),
        )
    }

    @Test
    fun `GIVEN yield mode WHEN created THEN only the network chip is shown`() = runTest {
        // Act
        val underTest = createModel(testScope = this, type = PreselectedEarnType.Yield)
        networksFlow.value = loadedNetworks
        advanceUntilIdle()

        // Assert
        assertThat(underTest.state.value.filters.map(TangemFilterItemUM::id)).containsExactly("network")
    }

    @Test
    fun `GIVEN the list WHEN it opens THEN the Earn page opened event is sent once`() = runTest {
        // Act
        createModel(testScope = this, type = PreselectedEarnType.Staking)
        advanceUntilIdle()

        // Assert
        verify(exactly = 1) { analyticsEventHandler.send(ofType<EarnAnalyticsEvent.EarnOpened>()) }
    }

    @Test
    fun `GIVEN cached top tokens WHEN the list opens THEN Featured shows them instead of loading`() = runTest {
        // Arrange — a refresh returning the same tokens would not re-emit, so a late Loading would stick
        topTokensFlow.value = listOf(topToken(currencyId = "usdc", type = EarnType.YIELD)).right()

        // Act
        val underTest = createModel(testScope = this, type = PreselectedEarnType.Yield)
        advanceUntilIdle()

        // Assert
        val featured = underTest.state.value.mostlyUsed as EarnListUM.Content
        assertThat(featured.items.map { it.id }).containsExactly("usdc_YIELD")
    }

    @Test
    fun `GIVEN top tokens of both types WHEN yield mode loads THEN Featured holds only yield tokens`() = runTest {
        // Arrange
        val underTest = createModel(testScope = this, type = PreselectedEarnType.Yield)

        // Act
        topTokensFlow.value = listOf(
            topToken(currencyId = "sol", type = EarnType.STAKING),
            topToken(currencyId = "usdc", type = EarnType.YIELD),
        ).right()
        advanceUntilIdle()

        // Assert
        val featured = underTest.state.value.mostlyUsed as EarnListUM.Content
        assertThat(featured.items.map { it.id }).containsExactly("usdc_YIELD")
    }

    @Test
    fun `GIVEN no top tokens of the type WHEN staking mode loads THEN Featured is hidden`() = runTest {
        // Arrange
        val underTest = createModel(testScope = this, type = PreselectedEarnType.Staking)

        // Act
        topTokensFlow.value = listOf(topToken(currencyId = "usdc", type = EarnType.YIELD)).right()
        advanceUntilIdle()

        // Assert
        assertThat(underTest.state.value.mostlyUsed).isEqualTo(EarnListUM.Empty)
    }

    @Test
    fun `GIVEN a network picked in the sheet WHEN applied THEN the list is reloaded for that network and type`() =
        runTest {
            // Arrange
            val underTest = createModel(testScope = this, type = PreselectedEarnType.Staking)
            val sheets = underTest.bottomSheetNavigation.trackSlot()
            networksFlow.value = loadedNetworks
            advanceUntilIdle()
            underTest.state.value.filters.single().clickable().onClick()
            val sheet = sheets.last() as EarnBottomSheetRoute.NetworkFilter

            // Act
            sheet.params.onFilterSelected(specificNetwork)
            advanceUntilIdle()

            // Assert
            assertThat(dispatchedActions.last()).isEqualTo(
                BatchAction.Reload(requestParams = listConfig(type = EarnType.STAKING, networks = listOf("ethereum"))),
            )
        }

    @Test
    fun `GIVEN the list screen WHEN close is clicked THEN the route is popped`() = runTest {
        // Arrange
        val underTest = createModel(testScope = this, type = PreselectedEarnType.Yield)

        // Act
        underTest.onCloseClick()

        // Assert
        verify(exactly = 1) { router.pop() }
    }

    private fun TangemFilterItemUM.clickable(): TangemFilterItemUM.Inactive = this as TangemFilterItemUM.Inactive

    /** Mirrors what a real `childSlot` would track, since bare `SlotNavigation` only relays events */
    private fun SlotNavigation<EarnBottomSheetRoute>.trackSlot(): List<EarnBottomSheetRoute> {
        val tracked = mutableListOf<EarnBottomSheetRoute>()
        subscribe { event -> event.transformer(tracked.lastOrNull())?.let(tracked::add) }
        return tracked
    }

    private fun topToken(currencyId: String, type: EarnType): EarnTokenWithCurrency = createEarnTokenWithCurrency(
        earnToken = createEarnToken(tokenId = currencyId, type = type),
        cryptoCurrency = createEarnCurrency(currencyId = currencyId),
    )

    private fun listConfig(type: EarnType, networks: List<String>? = null) = EarnTokensListConfig(
        type = type,
        networks = networks,
        isForEarn = false,
        isVaultsIncluded = true,
    )

    private fun createModel(testScope: TestScope, type: PreselectedEarnType): EarnTypeModel {
        coEvery { fetchEarnNetworksUseCase() } returns Unit.right()
        coEvery { fetchTopEarnTokensUseCase(any()) } returns Unit.right()
        every { getEarnNetworksUseCase() } returns networksFlow
        every { getTopEarnTokensUseCase(isVaultsIncluded = any()) } returns topTokensFlow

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

        return EarnTypeModel(
            dispatchers = testScope.createTestingCoroutineDispatcherProvider(),
            paramsContainer = MutableParamsContainer(value = EarnTypeComponent.Params(type = type, source = null)),
            fetchEarnNetworksUseCase = fetchEarnNetworksUseCase,
            getEarnNetworksUseCase = getEarnNetworksUseCase,
            getEarnTokensBatchFlowUseCase = getEarnTokensBatchFlowUseCase,
            getTopEarnTokensUseCase = getTopEarnTokensUseCase,
            fetchTopEarnTokensUseCase = fetchTopEarnTokensUseCase,
            router = router,
            stateController = EarnStateController(),
            analyticsEventHandler = analyticsEventHandler,
            addToPortfolioManagerFactory = mockk(relaxed = true),
            portfolioSelectorBridgeFactory = mockk(relaxed = true),
            getStakingAvailabilityUseCase = mockk(),
            yieldSupplyGetAvailabilityUseCase = mockk(),
        ).also { model = it }
    }

    private companion object {

        val loadedNetworks: EarnNetworks = listOf(createEarnNetwork(isAdded = true)).right()

        val specificNetwork = EarnFilterNetwork.Specific(
            isSelected = true,
            id = "ethereum",
            symbol = "ETH",
            fullName = "Ethereum",
        )
    }
}