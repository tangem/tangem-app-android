package com.tangem.features.collectibles.impl.machinedetails.model

import com.tangem.core.analytics.api.AnalyticsEventHandler
import arrow.core.Either
import arrow.core.left
import arrow.core.right
import com.google.common.truth.Truth.assertThat
import com.tangem.core.decompose.model.MutableParamsContainer
import com.tangem.core.navigation.Router
import com.tangem.core.res.R
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.stringReference
import com.tangem.core.ui.extensions.wrappedList
import com.tangem.core.ui.format.bigdecimal.anyDecimals
import com.tangem.core.ui.format.bigdecimal.crypto
import com.tangem.core.ui.format.bigdecimal.format
import com.tangem.domain.collectibles.CollectibleGachaMachineNftsBatchAction
import com.tangem.domain.collectibles.CollectibleGachaMachineNftsBatchFlow
import com.tangem.domain.collectibles.CollectibleGachaMachineNftsBatchListState
import com.tangem.domain.collectibles.CollectibleGachaMachineNftsBatchingContext
import com.tangem.domain.collectibles.account.flow.CollectiblesAccountStatusSupplier
import com.tangem.domain.collectibles.models.CollectibleGachaMachine
import com.tangem.domain.collectibles.models.CollectibleGachaMachineNftsListConfig
import com.tangem.domain.collectibles.models.CollectibleNft
import com.tangem.domain.collectibles.models.CollectibleNftOwnership
import com.tangem.domain.collectibles.models.CollectibleRecentOpening
import com.tangem.domain.collectibles.models.CollectiblesError
import com.tangem.domain.collectibles.models.CollectiblesRegionStatus
import com.tangem.domain.collectibles.usecase.GetCollectiblesRegionStatusUseCase
import com.tangem.domain.collectibles.usecase.GetCollectibleGachaMachineNftsBatchFlowUseCase
import com.tangem.domain.collectibles.usecase.GetCollectibleGachaMachineUseCase
import com.tangem.domain.collectibles.usecase.GetCollectibleRecentOpeningsUseCase
import com.tangem.domain.models.StatusSource
import com.tangem.domain.models.account.CollectiblesAccountStatusValue
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.features.collectibles.api.CollectiblesFeatureToggles
import com.tangem.features.collectibles.impl.CollectiblesRoute
import com.tangem.features.collectibles.impl.common.analytics.CollectiblesAnalyticsEvent
import com.tangem.features.collectibles.impl.common.analytics.CollectiblesAnalyticsEvent.RegionRestrictionSource
import com.tangem.features.collectibles.impl.createMachine
import com.tangem.features.collectibles.impl.createNft
import com.tangem.features.collectibles.impl.createNftsBatchListState
import com.tangem.features.collectibles.impl.machinedetails.CollectiblesMachineDetailsBottomSheetConfig
import com.tangem.features.collectibles.impl.machinedetails.CollectiblesMachineDetailsComponent
import com.tangem.features.collectibles.impl.machinedetails.ui.state.CollectiblesMachineDetailsUM
import com.tangem.pagination.BatchAction
import com.tangem.pagination.BatchFetchResult
import com.tangem.pagination.BatchUpdateResult
import com.tangem.pagination.PaginationStatus
import com.tangem.test.core.createTestingCoroutineDispatcherProvider
import io.mockk.*
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import java.math.BigDecimal
import java.time.Instant

@OptIn(ExperimentalCoroutinesApi::class)
internal class CollectiblesMachineDetailsModelTest {

    private val analyticsEventHandler: AnalyticsEventHandler = mockk(relaxed = true)

    private val getMachineUseCase: GetCollectibleGachaMachineUseCase = mockk()
    private val getPrizePoolBatchFlowUseCase: GetCollectibleGachaMachineNftsBatchFlowUseCase = mockk()
    private val router: Router = mockk(relaxed = true)
    private val getRegionStatusUseCase: GetCollectiblesRegionStatusUseCase = mockk()
    private val accountStatusSupplier: CollectiblesAccountStatusSupplier = mockk()
    private val getRecentOpeningsUseCase: GetCollectibleRecentOpeningsUseCase = mockk()
    private val collectiblesFeatureToggles: CollectiblesFeatureToggles = mockk()

    private val statusFlow = MutableStateFlow<CollectiblesAccountStatusValue>(ONBOARDED)

    private val batchListState = MutableStateFlow(
        createNftsBatchListState(batches = emptyList(), status = PaginationStatus.None),
    )

    /** The production flow comes from `core/pagination`; here its state is driven by hand. */
    private val batchFlow = object : CollectibleGachaMachineNftsBatchFlow {
        override val state: StateFlow<CollectibleGachaMachineNftsBatchListState> = batchListState
        override val updateResults:
            SharedFlow<Pair<Nothing, BatchUpdateResult<Int, List<CollectibleNft>>>> = MutableSharedFlow()
    }

    private val batchingContextSlot = slot<CollectibleGachaMachineNftsBatchingContext>()
    private val dispatchedActions = mutableListOf<CollectibleGachaMachineNftsBatchAction>()

    private var model: CollectiblesMachineDetailsModel? = null

    @BeforeEach
    fun setUp() {
        clearMocks(
            getMachineUseCase,
            getPrizePoolBatchFlowUseCase,
            router,
            getRegionStatusUseCase,
            accountStatusSupplier,
            getRecentOpeningsUseCase,
            collectiblesFeatureToggles,
            analyticsEventHandler,
        )
        coEvery { getRecentOpeningsUseCase(EXTERNAL_ID) } returns listOf(createRecentOpening()).right()
        every { collectiblesFeatureToggles.isRecentOpeningsEnabled } returns true
        statusFlow.value = ONBOARDED
        every { accountStatusSupplier(USER_WALLET_ID) } returns statusFlow
        coEvery { getRegionStatusUseCase(any(), any()) } returns CollectiblesRegionStatus.Allowed
        batchListState.value = createNftsBatchListState(batches = emptyList(), status = PaginationStatus.None)
        dispatchedActions.clear()
        coEvery { getMachineUseCase(any(), any()) } returns createMachine().right()
        every {
            getPrizePoolBatchFlowUseCase(
                context = capture(batchingContextSlot),
                batchSize = any(),
            )
        } returns batchFlow
    }

    @AfterEach
    fun tearDown() {
        model?.onDestroy()
        model = null
    }

    @Test
    fun `GIVEN the machine loads WHEN model created THEN the pack is rendered`() = runModelTest {
        // Arrange & Act
        val model = startModel()

        // Assert
        val state = model.uiState.value
        assertThat(state).isInstanceOf(CollectiblesMachineDetailsUM.Content::class.java)
        assertThat((state as CollectiblesMachineDetailsUM.Content).tiers).hasSize(4)
        coVerify(exactly = 1) { getMachineUseCase(externalId = EXTERNAL_ID, skipCache = false) }
    }

    @Test
    fun `GIVEN recent openings load WHEN model created THEN they are shown`() = runModelTest {
        // Arrange & Act
        val model = startModel()

        // Assert
        val state = model.uiState.value as CollectiblesMachineDetailsUM.Content
        val recentOpenings = state.recentOpenings as CollectiblesMachineDetailsUM.RecentOpeningsUM.Content
        assertThat(recentOpenings.items.map { it.id }).containsExactly(RECENT_OPENING_NFT_ADDRESS)
    }

    @Test
    fun `GIVEN recent openings in flight WHEN the machine is shown THEN they are loading`() = runModelTest {
        // Arrange
        coEvery { getRecentOpeningsUseCase(EXTERNAL_ID) } coAnswers { awaitCancellation() }

        // Act
        val model = startModel()

        // Assert
        val state = model.uiState.value as CollectiblesMachineDetailsUM.Content
        assertThat(state.recentOpenings).isEqualTo(CollectiblesMachineDetailsUM.RecentOpeningsUM.Loading)
    }

    @Test
    fun `GIVEN no recent openings WHEN model created THEN an error is shown`() = runModelTest {
        // Arrange
        coEvery { getRecentOpeningsUseCase(EXTERNAL_ID) } returns emptyList<CollectibleRecentOpening>().right()

        // Act
        val model = startModel()

        // Assert
        val state = model.uiState.value as CollectiblesMachineDetailsUM.Content
        assertThat(state.recentOpenings).isInstanceOf(CollectiblesMachineDetailsUM.RecentOpeningsUM.Error::class.java)
    }

    @Test
    fun `GIVEN recent openings fail WHEN reload clicked THEN they are shown`() = runModelTest {
        // Arrange
        coEvery { getRecentOpeningsUseCase(EXTERNAL_ID) } returnsMany listOf(
            CollectiblesError.Api(IllegalStateException()).left(),
            listOf(createRecentOpening()).right(),
        )
        val model = startModel()
        val error = (model.uiState.value as CollectiblesMachineDetailsUM.Content).recentOpenings
            as CollectiblesMachineDetailsUM.RecentOpeningsUM.Error

        // Act
        error.onReloadClick()
        runCurrent()

        // Assert
        val state = model.uiState.value as CollectiblesMachineDetailsUM.Content
        assertThat(state.recentOpenings).isInstanceOf(CollectiblesMachineDetailsUM.RecentOpeningsUM.Content::class.java)
        coVerify(exactly = 2) { getRecentOpeningsUseCase(EXTERNAL_ID) }
    }

    @Test
    fun `GIVEN recent openings shown WHEN 5 seconds pass THEN the new openings are shown`() = runModelTest {
        // Arrange
        coEvery { getRecentOpeningsUseCase(EXTERNAL_ID) } returnsMany listOf(
            listOf(createRecentOpening()).right(),
            listOf(createRecentOpening(nftAddress = NEXT_RECENT_OPENING_NFT_ADDRESS)).right(),
        )
        val model = startModel()

        // Act
        advanceTimeBy(RECENT_OPENINGS_POLLING_DELAY_MS + 1)

        // Assert
        val state = model.uiState.value as CollectiblesMachineDetailsUM.Content
        val recentOpenings = state.recentOpenings as CollectiblesMachineDetailsUM.RecentOpeningsUM.Content
        assertThat(recentOpenings.items.map { it.id }).containsExactly(NEXT_RECENT_OPENING_NFT_ADDRESS)
    }

    @Test
    fun `GIVEN recent openings shown WHEN a refresh fails THEN the shown openings are kept`() = runModelTest {
        // Arrange
        coEvery { getRecentOpeningsUseCase(EXTERNAL_ID) } returnsMany listOf(
            listOf(createRecentOpening()).right(),
            CollectiblesError.Api(IllegalStateException()).left(),
        )
        val model = startModel()

        // Act
        advanceTimeBy(RECENT_OPENINGS_POLLING_DELAY_MS + 1)

        // Assert
        val state = model.uiState.value as CollectiblesMachineDetailsUM.Content
        val recentOpenings = state.recentOpenings as CollectiblesMachineDetailsUM.RecentOpeningsUM.Content
        assertThat(recentOpenings.items.map { it.id }).containsExactly(RECENT_OPENING_NFT_ADDRESS)
        coVerify(exactly = 2) { getRecentOpeningsUseCase(EXTERNAL_ID) }
    }

    @Test
    fun `GIVEN recent openings toggled off WHEN model created THEN they are not requested`() = runModelTest {
        // Arrange
        every { collectiblesFeatureToggles.isRecentOpeningsEnabled } returns false

        // Act
        val model = startModel()

        // Assert
        val state = model.uiState.value as CollectiblesMachineDetailsUM.Content
        assertThat(state.recentOpenings).isEqualTo(CollectiblesMachineDetailsUM.RecentOpeningsUM.Hidden)
        coVerify(exactly = 0) { getRecentOpeningsUseCase(any()) }
    }

    @Test
    fun `GIVEN recent openings shown WHEN an opening is clicked THEN its details open`() = runModelTest {
        // Arrange
        val model = startModel()
        val recentOpenings = (model.uiState.value as CollectiblesMachineDetailsUM.Content).recentOpenings
        val opening = (recentOpenings as CollectiblesMachineDetailsUM.RecentOpeningsUM.Content).items.first()

        // Act
        opening.onClick()

        // Assert
        verify(exactly = 1) {
            router.push(
                CollectiblesRoute.NftDetails(
                    nftAddress = RECENT_OPENING_NFT_ADDRESS,
                    ownership = CollectibleNftOwnership.NotOwned,
                ),
            )
        }
    }

    @Test
    fun `GIVEN the machine fails WHEN model created THEN the whole screen reports the error`() = runModelTest {
        // Arrange
        coEvery { getMachineUseCase(any(), any()) } returns CollectiblesError.Api(IllegalStateException()).left()

        // Act
        val model = startModel()

        // Assert
        assertThat(model.uiState.value).isInstanceOf(CollectiblesMachineDetailsUM.Error::class.java)
    }

    @Test
    fun `GIVEN the machine failed WHEN reload clicked twice THEN one cache-bypassing retry runs with a spinner`() =
        runModelTest {
            // Arrange
            coEvery { getMachineUseCase(EXTERNAL_ID, false) } returns CollectiblesError.Api(IllegalStateException()).left()
            coEvery { getMachineUseCase(EXTERNAL_ID, true) } coAnswers { CompletableDeferred<MachineResult>().await() }
            val model = startModel()
            val error = model.uiState.value as CollectiblesMachineDetailsUM.Error

            // Act
            error.onReloadClick()
            error.onReloadClick()
            runCurrent()

            // Assert
            assertThat(model.uiState.value).isEqualTo(error.copy(isReloading = true))
            coVerify(exactly = 1) { getMachineUseCase(EXTERNAL_ID, true) }
        }

    @Test
    fun `GIVEN a retry in flight WHEN it succeeds THEN the pack is rendered`() = runModelTest {
        // Arrange
        val retry = CompletableDeferred<MachineResult>()
        coEvery { getMachineUseCase(EXTERNAL_ID, false) } returns CollectiblesError.Api(IllegalStateException()).left()
        coEvery { getMachineUseCase(EXTERNAL_ID, true) } coAnswers { retry.await() }
        val model = startModel()
        (model.uiState.value as CollectiblesMachineDetailsUM.Error).onReloadClick()
        runCurrent()

        // Act
        retry.complete(createMachine().right())
        runCurrent()

        // Assert
        assertThat(model.uiState.value).isInstanceOf(CollectiblesMachineDetailsUM.Content::class.java)
    }

    @Test
    fun `GIVEN a retry in flight WHEN it fails again THEN the error is shown without the spinner`() = runModelTest {
        // Arrange
        val retry = CompletableDeferred<MachineResult>()
        coEvery { getMachineUseCase(EXTERNAL_ID, false) } returns CollectiblesError.Api(IllegalStateException()).left()
        coEvery { getMachineUseCase(EXTERNAL_ID, true) } coAnswers { retry.await() }
        val model = startModel()
        val error = model.uiState.value as CollectiblesMachineDetailsUM.Error
        error.onReloadClick()
        runCurrent()

        // Act
        retry.complete(CollectiblesError.Api(IllegalStateException()).left())
        runCurrent()

        // Assert
        assertThat(model.uiState.value).isEqualTo(error)
    }

    @Test
    fun `GIVEN the pool loaded while the machine failed WHEN the retry succeeds THEN the pool is shown`() =
        runModelTest {
            // Arrange
            coEvery { getMachineUseCase(EXTERNAL_ID, false) } returns CollectiblesError.Api(IllegalStateException()).left()
            val model = startModel()
            batchListState.value = loadedPool()
            runCurrent()

            // Act
            (model.uiState.value as CollectiblesMachineDetailsUM.Error).onReloadClick()
            runCurrent()

            // Assert
            val content = model.uiState.value as CollectiblesMachineDetailsUM.Content
            assertThat(content.prizePool).isInstanceOf(CollectiblesMachineDetailsUM.PrizePoolUM.Content::class.java)
        }

    @Test
    fun `GIVEN a loaded pool WHEN a prize tapped THEN its details open as not owned`() = runModelTest {
        // Arrange
        val model = startModel()
        batchListState.value = loadedPool()
        runCurrent()
        val pool = (model.uiState.value as CollectiblesMachineDetailsUM.Content).prizePool
        val prize = (pool as CollectiblesMachineDetailsUM.PrizePoolUM.Content).rows.first().prizes.first()

        // Act
        prize.onClick()

        // Assert
        verify(exactly = 1) {
            router.push(
                CollectiblesRoute.NftDetails(
                    nftAddress = prize.id,
                    ownership = CollectibleNftOwnership.NotOwned,
                ),
            )
        }
    }

    @Test
    fun `GIVEN the pool loads before the machine WHEN the machine arrives THEN the pool is shown`() = runModelTest {
        // Arrange
        val machine = CompletableDeferred<MachineResult>()
        coEvery { getMachineUseCase(EXTERNAL_ID, false) } coAnswers { machine.await() }
        val model = startModel()
        batchListState.value = loadedPool()
        runCurrent()

        // Act
        machine.complete(createMachine().right())
        runCurrent()

        // Assert
        val content = model.uiState.value as CollectiblesMachineDetailsUM.Content
        assertThat(content.prizePool).isInstanceOf(CollectiblesMachineDetailsUM.PrizePoolUM.Content::class.java)
    }

    @Test
    fun `GIVEN the price and expected value WHEN model created THEN the footer reads them`() = runModelTest {
        // Arrange
        coEvery { getMachineUseCase(any(), any()) } returns createMachine(
            price = BigDecimal("50"),
            expectedValue = BigDecimal("53.95"),
        ).right()

        // Act
        val model = startModel()

        // Assert
        val footer = (model.uiState.value as CollectiblesMachineDetailsUM.Content).footer
        assertThat(footer.buyButton).isEqualTo(
            CollectiblesMachineDetailsUM.BuyButtonUM(
                textRef = resourceReference(R.string.collectibles_machine_open_button, wrappedList(usdc("50"))),
                isEnabled = true,
                isLoading = false,
            ),
        )
        assertThat(footer.expectedValue).isEqualTo(stringReference("$53.95"))
    }

    @Test
    fun `GIVEN the account needs a relink WHEN model created THEN the buy button is disabled and asks to relink`() =
        runModelTest {
            // Arrange
            statusFlow.value = UPDATE_REQUIRED

            // Act
            val model = startModel()

            // Assert
            val footer = (model.uiState.value as CollectiblesMachineDetailsUM.Content).footer
            assertThat(footer.buyButton).isEqualTo(RELINK_BUTTON)
        }

    @Test
    fun `GIVEN the pack is shown WHEN the account starts to need a relink THEN the buy button is disabled`() =
        runModelTest {
            // Arrange
            val model = startModel()

            // Act
            statusFlow.value = UPDATE_REQUIRED
            runCurrent()

            // Assert
            val footer = (model.uiState.value as CollectiblesMachineDetailsUM.Content).footer
            assertThat(footer.buyButton).isEqualTo(RELINK_BUTTON)
        }

    @Test
    fun `GIVEN the account needs a relink WHEN it is relinked THEN the open button comes back`() = runModelTest {
        // Arrange
        coEvery { getMachineUseCase(any(), any()) } returns createMachine(price = BigDecimal("50")).right()
        statusFlow.value = UPDATE_REQUIRED
        val model = startModel()

        // Act
        statusFlow.value = ONBOARDED
        runCurrent()

        // Assert
        val footer = (model.uiState.value as CollectiblesMachineDetailsUM.Content).footer
        assertThat(footer.buyButton).isEqualTo(
            CollectiblesMachineDetailsUM.BuyButtonUM(
                textRef = resourceReference(R.string.collectibles_machine_open_button, wrappedList(usdc("50"))),
                isEnabled = true,
                isLoading = false,
            ),
        )
    }

    @Test
    fun `GIVEN the account needs a relink WHEN a failed machine is retried successfully THEN the relink button is shown`() =
        runModelTest {
            // Arrange
            statusFlow.value = UPDATE_REQUIRED
            coEvery { getMachineUseCase(EXTERNAL_ID, false) } returns CollectiblesError.Api(IllegalStateException()).left()
            coEvery { getMachineUseCase(EXTERNAL_ID, true) } returns createMachine().right()
            val model = startModel()

            // Act
            (model.uiState.value as CollectiblesMachineDetailsUM.Error).onReloadClick()
            runCurrent()

            // Assert
            val footer = (model.uiState.value as CollectiblesMachineDetailsUM.Content).footer
            assertThat(footer.buyButton).isEqualTo(RELINK_BUTTON)
        }

    @Test
    fun `GIVEN the region check is in flight WHEN buy tapped THEN the open button spins`() = runModelTest {
        // Arrange
        coEvery { getMachineUseCase(any(), any()) } returns createMachine(price = BigDecimal("50")).right()
        coEvery { getRegionStatusUseCase(USER_WALLET_ID, any()) } coAnswers {
            CompletableDeferred<CollectiblesRegionStatus>().await()
        }
        val model = startModel()

        // Act
        (model.uiState.value as CollectiblesMachineDetailsUM.Content).footer.onBuyClick()
        runCurrent()

        // Assert
        val footer = (model.uiState.value as CollectiblesMachineDetailsUM.Content).footer
        assertThat(footer.buyButton).isEqualTo(
            CollectiblesMachineDetailsUM.BuyButtonUM(
                textRef = resourceReference(R.string.collectibles_machine_open_button, wrappedList(usdc("50"))),
                isEnabled = true,
                isLoading = true,
            ),
        )
    }

    @Test
    fun `GIVEN the screen is open WHEN model created THEN the prize pool is reloaded for this machine`() = runModelTest {
        // Arrange & Act
        startModel()

        // Assert
        assertThat(dispatchedActions).containsExactly(
            BatchAction.Reload(
                requestParams = CollectibleGachaMachineNftsListConfig(externalId = EXTERNAL_ID),
            ),
        )
    }

    @Test
    fun `GIVEN a loaded pool WHEN turbo toggled THEN only the flag changes`() = runModelTest {
        // Arrange
        val model = startModel()
        val before = model.uiState.value as CollectiblesMachineDetailsUM.Content

        // Act
        before.footer.onTurboCheckedChange(true)

        // Assert
        val after = model.uiState.value as CollectiblesMachineDetailsUM.Content
        assertThat(after.footer.isTurboEnabled).isTrue()
        assertThat(after.copy(footer = before.footer)).isEqualTo(before)
    }

    @ParameterizedTest
    @ValueSource(booleans = [true, false])
    fun `GIVEN turbo toggled WHEN buy tapped THEN the order is opened with the turbo state`(
        isTurboEnabled: Boolean,
    ) = runModelTest {
        // Arrange
        val model = startModel()
        (model.uiState.value as CollectiblesMachineDetailsUM.Content).footer.onTurboCheckedChange(isTurboEnabled)
        val content = model.uiState.value as CollectiblesMachineDetailsUM.Content

        // Act
        content.footer.onBuyClick()
        runCurrent()

        // Assert
        verify(exactly = 1) {
            router.push(CollectiblesRoute.ConfirmOrder(machineId = EXTERNAL_ID, isTurboEnabled = isTurboEnabled))
        }
    }

    @Test
    fun `GIVEN a restricted region WHEN buy tapped THEN the restriction is shown instead of the order`() =
        runModelTest {
            // Arrange
            coEvery { getRegionStatusUseCase(USER_WALLET_ID, any()) } returns CollectiblesRegionStatus.Restricted(countryCode = "US")
            val model = startModel()
            val content = model.uiState.value as CollectiblesMachineDetailsUM.Content
            var shownSheet: CollectiblesMachineDetailsBottomSheetConfig? = null
            model.bottomSheetNavigation.subscribe { event -> shownSheet = event.transformer(shownSheet) }

            // Act
            content.footer.onBuyClick()
            runCurrent()

            // Assert
            assertThat(shownSheet).isEqualTo(CollectiblesMachineDetailsBottomSheetConfig.RegionRestricted(countryCode = "US"))
            coVerify(exactly = 1) { getRegionStatusUseCase(USER_WALLET_ID, skipCache = false) }
            verify(inverse = true) { router.push(any<CollectiblesRoute.ConfirmOrder>()) }
            assertThat((model.uiState.value as CollectiblesMachineDetailsUM.Content).footer.buyButton.isLoading).isFalse()
        }

    @Test
    fun `GIVEN the region check fails WHEN buy tapped THEN the order is opened`() = runModelTest {
        // Arrange
        coEvery { getRegionStatusUseCase(USER_WALLET_ID, any()) } returns CollectiblesRegionStatus.Unknown(lastKnown = null)
        val model = startModel()
        val content = model.uiState.value as CollectiblesMachineDetailsUM.Content

        // Act
        content.footer.onBuyClick()
        runCurrent()

        // Assert
        verify(exactly = 1) { router.push(any<CollectiblesRoute.ConfirmOrder>()) }
    }

    @Test
    fun `GIVEN the machine is shown WHEN turbo info tapped THEN the turbo explainer opens`() = runModelTest {
        // Arrange
        val model = startModel()
        val content = model.uiState.value as CollectiblesMachineDetailsUM.Content
        var shownSheet: CollectiblesMachineDetailsBottomSheetConfig? = null
        model.bottomSheetNavigation.subscribe { event -> shownSheet = event.transformer(shownSheet) }

        // Act
        content.footer.onTurboInfoClick()

        // Assert
        assertThat(shownSheet).isEqualTo(CollectiblesMachineDetailsBottomSheetConfig.TurboInfo)
    }

    @Test
    fun `GIVEN the turbo explainer is open WHEN dismissed THEN it closes`() = runModelTest {
        // Arrange
        val model = startModel()
        val content = model.uiState.value as CollectiblesMachineDetailsUM.Content
        var shownSheet: CollectiblesMachineDetailsBottomSheetConfig? = null
        model.bottomSheetNavigation.subscribe { event -> shownSheet = event.transformer(shownSheet) }
        content.footer.onTurboInfoClick()

        // Act
        model.onDismissBottomSheet()

        // Assert
        assertThat(shownSheet).isNull()
    }

    @Test
    fun `GIVEN pages left WHEN onLoadMore THEN the next page is requested`() = runModelTest {
        // Arrange
        val model = startModel()
        batchListState.value = createNftsBatchListState(
            batches = listOf(listOf(createNft())),
            status = PaginationStatus.Paginating(
                BatchFetchResult.Success(data = listOf(createNft()), isEmpty = false, isLast = false),
            ),
        )
        runCurrent()

        // Act
        model.onLoadMore()
        runCurrent()

        // Assert
        assertThat(dispatchedActions.last()).isInstanceOf(BatchAction.LoadMore::class.java)
    }

    @Test
    fun `GIVEN the next page failed WHEN retry clicked THEN the next page is requested again`() = runModelTest {
        // Arrange
        val model = startModel()
        batchListState.value = createNftsBatchListState(
            status = PaginationStatus.Paginating(BatchFetchResult.Error(IllegalStateException("boom"))),
        )
        runCurrent()
        val prizePool = (model.uiState.value as CollectiblesMachineDetailsUM.Content).prizePool
        val nextPage = (prizePool as CollectiblesMachineDetailsUM.PrizePoolUM.Content).nextPage
        val before = dispatchedActions.size

        // Act
        (nextPage as CollectiblesMachineDetailsUM.NextPageUM.Error).onRetryClick()
        runCurrent()

        // Assert
        assertThat(dispatchedActions).hasSize(before + 1)
        assertThat(dispatchedActions.last()).isInstanceOf(BatchAction.LoadMore::class.java)
    }

    @Test
    fun `GIVEN the last page WHEN onLoadMore THEN nothing is requested`() = runModelTest {
        // Arrange
        val model = startModel()
        batchListState.value = createNftsBatchListState(
            status = PaginationStatus.Paginating(
                BatchFetchResult.Success(data = listOf(createNft()), isEmpty = false, isLast = true),
            ),
        )
        runCurrent()
        val before = dispatchedActions.size

        // Act
        model.onLoadMore()
        runCurrent()

        // Assert
        assertThat(dispatchedActions).hasSize(before)
    }

    @Test
    fun `GIVEN the pool is still loading WHEN onLoadMore THEN nothing is requested`() = runModelTest {
        // Arrange
        val model = startModel()
        batchListState.value = createNftsBatchListState(status = PaginationStatus.InitialLoading)
        runCurrent()
        val before = dispatchedActions.size

        // Act
        model.onLoadMore()
        runCurrent()

        // Assert
        assertThat(dispatchedActions).hasSize(before)
    }

    @Test
    fun `GIVEN the pack is open WHEN close clicked THEN the screen is popped`() = runModelTest {
        // Arrange
        val model = startModel()

        // Act
        model.uiState.value.onCloseClick()

        // Assert
        verify(exactly = 1) { router.pop() }
    }

    @Test
    fun `GIVEN the machine is shown WHEN 10 seconds pass THEN only the expected value is refreshed`() = runModelTest {
        // Arrange
        every { collectiblesFeatureToggles.isRecentOpeningsEnabled } returns false
        coEvery { getMachineUseCase(EXTERNAL_ID, true) } returns createMachine(
            expectedValue = BigDecimal("15"),
            price = BigDecimal("99"),
        ).right()
        val model = startModel()
        val before = model.uiState.value as CollectiblesMachineDetailsUM.Content

        // Act
        advanceTimeBy(POLLING_DELAY_MS + 1)

        // Assert
        val expected = before.copy(footer = before.footer.copy(expectedValue = stringReference("$15")))
        assertThat(model.uiState.value).isEqualTo(expected)
    }

    @Test
    fun `GIVEN the machine is shown WHEN less than 10 seconds pass THEN it is not polled`() = runModelTest {
        // Arrange
        startModel()

        // Act
        advanceTimeBy(POLLING_DELAY_MS - 1)

        // Assert
        coVerify(exactly = 0) { getMachineUseCase(EXTERNAL_ID, true) }
    }

    @Test
    fun `GIVEN polling runs WHEN several periods pass THEN the machine is polled once per period`() = runModelTest {
        // Arrange
        startModel()

        // Act
        advanceTimeBy(POLLING_DELAY_MS * 3 + 1)

        // Assert
        coVerify(exactly = 3) { getMachineUseCase(EXTERNAL_ID, true) }
    }

    @Test
    fun `GIVEN the screen is paused WHEN 10 seconds pass THEN it is not polled`() = runModelTest {
        // Arrange
        val model = startModel()

        // Act
        model.onPause()
        advanceTimeBy(POLLING_DELAY_MS * 2 + 1)

        // Assert
        coVerify(exactly = 0) { getMachineUseCase(EXTERNAL_ID, true) }
    }

    @Test
    fun `GIVEN the screen was paused WHEN resumed THEN polling continues`() = runModelTest {
        // Arrange
        val model = startModel()
        model.onPause()
        advanceTimeBy(POLLING_DELAY_MS * 2)

        // Act
        model.onResume()
        advanceTimeBy(POLLING_DELAY_MS + 1)

        // Assert
        coVerify(exactly = 1) { getMachineUseCase(EXTERNAL_ID, true) }
    }

    @Test
    fun `GIVEN the machine loads while the screen is paused WHEN 10 seconds pass THEN it is not polled`() =
        runModelTest {
            // Arrange
            startModel(isResumed = false)

            // Act
            advanceTimeBy(POLLING_DELAY_MS * 2 + 1)

            // Assert
            coVerify(exactly = 0) { getMachineUseCase(EXTERNAL_ID, true) }
        }

    @Test
    fun `GIVEN the machine loaded while paused WHEN resumed THEN polling starts`() = runModelTest {
        // Arrange
        val model = startModel(isResumed = false)

        // Act
        model.onResume()
        advanceTimeBy(POLLING_DELAY_MS + 1)

        // Assert
        coVerify(exactly = 1) { getMachineUseCase(EXTERNAL_ID, true) }
    }

    @Test
    fun `GIVEN the machine loads WHEN model created THEN the machine screen opening is reported`() = runModelTest {
        // Arrange & Act
        startModel()

        // Assert
        verify(exactly = 1) {
            analyticsEventHandler.send(CollectiblesAnalyticsEvent.MachineScreenOpened(createMachine()))
        }
    }

    @Test
    fun `GIVEN the machine is shown WHEN its expected value is polled THEN the screen opening is not reported again`() =
        runModelTest {
            // Arrange
            startModel()

            // Act
            advanceTimeBy(POLLING_DELAY_MS * 2 + 1)

            // Assert
            verify(exactly = 1) { analyticsEventHandler.send(ofType<CollectiblesAnalyticsEvent.MachineScreenOpened>()) }
        }

    @Test
    fun `GIVEN the machine fails WHEN model created THEN the screen opening is not reported`() = runModelTest {
        // Arrange
        coEvery { getMachineUseCase(any(), any()) } returns CollectiblesError.Api(IllegalStateException()).left()

        // Act
        startModel()

        // Assert
        verify(exactly = 0) { analyticsEventHandler.send(ofType<CollectiblesAnalyticsEvent.MachineScreenOpened>()) }
    }

    @Test
    fun `GIVEN the machine failed WHEN the retry succeeds THEN the screen opening is reported once`() = runModelTest {
        // Arrange
        coEvery { getMachineUseCase(EXTERNAL_ID, false) } returns CollectiblesError.Api(IllegalStateException()).left()
        val model = startModel()

        // Act
        (model.uiState.value as CollectiblesMachineDetailsUM.Error).onReloadClick()
        runCurrent()

        // Assert
        verify(exactly = 1) {
            analyticsEventHandler.send(CollectiblesAnalyticsEvent.MachineScreenOpened(createMachine()))
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = [true, false])
    fun `GIVEN the machine is shown WHEN turbo toggled THEN the toggle is reported`(isEnabled: Boolean) =
        runModelTest {
            // Arrange
            val model = startModel()

            // Act
            (model.uiState.value as CollectiblesMachineDetailsUM.Content).footer.onTurboCheckedChange(isEnabled)

            // Assert
            verify(exactly = 1) {
                analyticsEventHandler.send(CollectiblesAnalyticsEvent.TurboModeToggled(createMachine(), isEnabled))
            }
        }

    @Test
    fun `GIVEN the machine is shown WHEN turbo info tapped THEN the info opening is reported`() = runModelTest {
        // Arrange
        val model = startModel()

        // Act
        (model.uiState.value as CollectiblesMachineDetailsUM.Content).footer.onTurboInfoClick()

        // Assert
        verify(exactly = 1) { analyticsEventHandler.send(CollectiblesAnalyticsEvent.TurboModeInfoOpened()) }
    }

    @Test
    fun `GIVEN the machine is shown WHEN buy tapped THEN the open click is reported`() = runModelTest {
        // Arrange
        val model = startModel()

        // Act
        (model.uiState.value as CollectiblesMachineDetailsUM.Content).footer.onBuyClick()
        runCurrent()

        // Assert
        verify(exactly = 1) { analyticsEventHandler.send(CollectiblesAnalyticsEvent.OpenForClicked(createMachine())) }
        verify(exactly = 0) { analyticsEventHandler.send(ofType<CollectiblesAnalyticsEvent.RegionRestrictionsShown>()) }
    }

    @Test
    fun `GIVEN a restricted region WHEN buy tapped THEN the region restriction is reported`() = runModelTest {
        // Arrange
        coEvery { getRegionStatusUseCase(USER_WALLET_ID, any()) } returns
            CollectiblesRegionStatus.Restricted(countryCode = "US")
        val model = startModel()

        // Act
        (model.uiState.value as CollectiblesMachineDetailsUM.Content).footer.onBuyClick()
        runCurrent()

        // Assert
        verify(exactly = 1) {
            analyticsEventHandler.send(
                CollectiblesAnalyticsEvent.RegionRestrictionsShown(
                    countryCode = "US",
                    source = RegionRestrictionSource.OpenPack,
                ),
            )
        }
    }

    private fun loadedPool() = createNftsBatchListState(
        batches = listOf(listOf(createNft())),
        status = PaginationStatus.EndOfPagination,
    )

    private fun usdc(amount: String) =
        BigDecimal(amount).format { crypto(symbol = "USDC", decimals = 6, ignoreSymbolPosition = true).anyDecimals(minDecimals = 0) }

    /** The model is destroyed inside [runTest]: its closing advanceUntilIdle would spin on the never-idle polling. */
    private fun runModelTest(testBody: suspend TestScope.() -> Unit) = runTest {
        try {
            testBody()
        } finally {
            model?.onDestroy()
            model = null
        }
    }

    /**
     * Builds the model and starts recording the actions it dispatches to the pagination into [dispatchedActions].
     *
     * The recorder subscribes after construction, so the first `Reload` — emitted by `init` before anything can
     * subscribe — is only observable because the model's actions flow keeps a replay cache of one. The recorder
     * is *unconfined* so it resumes inside the emitter's call stack; on the standard test dispatcher it would
     * see only that replayed action and silently miss every later one.
     */
    private fun TestScope.startModel(isResumed: Boolean = true): CollectiblesMachineDetailsModel {
        val model = CollectiblesMachineDetailsModel(
            analyticsEventHandler = analyticsEventHandler,
            dispatchers = createTestingCoroutineDispatcherProvider(),
            getMachineUseCase = getMachineUseCase,
            router = router,
            getRegionStatusUseCase = getRegionStatusUseCase,
            accountStatusSupplier = accountStatusSupplier,
            getRecentOpeningsUseCase = getRecentOpeningsUseCase,
            collectiblesFeatureToggles = collectiblesFeatureToggles,
            paramsContainer = MutableParamsContainer(
                CollectiblesMachineDetailsComponent.Params(userWalletId = USER_WALLET_ID, externalId = EXTERNAL_ID),
            ),
            getPrizePoolBatchFlowUseCase = getPrizePoolBatchFlowUseCase,
        ).also { this@CollectiblesMachineDetailsModelTest.model = it }
        if (isResumed) model.onResume()

        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            batchingContextSlot.captured.actionsFlow.toList(dispatchedActions)
        }

        // Not advanceUntilIdle: the expected value polling never idles
        runCurrent()

        return model
    }

    private fun createRecentOpening(nftAddress: String = RECENT_OPENING_NFT_ADDRESS) = CollectibleRecentOpening(
        nft = createNft(nftAddress = nftAddress),
        ownerAddress = "DcKw9xK2pQ7vLmN4rT8sYbW3hJ6fGaF90",
        openedAt = Instant.parse("2026-12-03T12:00:00Z"),
    )

    private companion object {

        const val EXTERNAL_ID = "pokemon_50"
        const val RECENT_OPENING_NFT_ADDRESS = "3xYi4gjZ8HKp8N2yEHiYKjVrTKX3K9KcC33qYxWzbDFZ"
        const val NEXT_RECENT_OPENING_NFT_ADDRESS = "4ycYswb95r1CXx7PvrtXMAfGTXktAUAe2Q7KUNXMhE6p"
        val USER_WALLET_ID = UserWalletId("aa")
        const val POLLING_DELAY_MS = 10_000L
        const val RECENT_OPENINGS_POLLING_DELAY_MS = 5_000L
        val ONBOARDED = CollectiblesAccountStatusValue.Onboarded(source = StatusSource.ACTUAL)
        val UPDATE_REQUIRED = CollectiblesAccountStatusValue.UpdateRequired(source = StatusSource.ACTUAL)
        val RELINK_BUTTON = CollectiblesMachineDetailsUM.BuyButtonUM(
            textRef = resourceReference(R.string.collectibles_machine_relink_button),
            isEnabled = false,
            isLoading = false,
        )
    }
}

private typealias MachineResult = Either<CollectiblesError, CollectibleGachaMachine>