package com.tangem.features.polymarket.impl.main.model

import com.tangem.domain.balancehiding.GetBalanceHidingSettingsUseCase
import com.tangem.domain.polymarket.model.PolymarketMatchSport
import com.tangem.domain.polymarket.model.PolymarketGeoblock
import com.tangem.core.ui.extensions.stringReference
import com.tangem.domain.polymarket.PolymarketLiveQuotesRepository
import com.tangem.feature.usedesk.api.UsedeskFeatureEntry
import com.tangem.features.polymarket.api.PolymarketFeatureToggles
import com.tangem.domain.polymarket.sessionkey.PolymarketFastTradingBanner
import com.tangem.features.polymarket.impl.fasttrading.banner.FakeFastTradingBanner
import com.tangem.features.polymarket.impl.fasttrading.banner.ui.PolymarketFastTradingBannerUM
import com.tangem.features.polymarket.impl.main.addfunds.PolymarketReceiveSheetFactory
import com.tangem.domain.polymarket.model.PolymarketLiveQuote
import com.tangem.domain.polymarket.model.PolymarketSportsState
import com.tangem.domain.polymarket.usecase.ObservePolymarketLiveQuotesUseCase
import com.tangem.domain.polymarket.usecase.ObservePolymarketSportsStateUseCase
import com.tangem.features.swap.SwapFeatureEntry
import kotlinx.coroutines.test.advanceTimeBy
import arrow.core.left
import arrow.core.right
import com.google.common.truth.Truth.assertThat
import com.tangem.core.decompose.model.MutableParamsContainer
import com.tangem.core.navigation.Router
import com.tangem.core.decompose.ui.UiMessageSender
import com.tangem.core.ui.message.ModalMessage
import com.tangem.domain.core.error.DataError
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.polymarket.model.PolymarketCategory
import com.tangem.domain.polymarket.model.PolymarketCategoryFilter
import com.tangem.domain.polymarket.model.PolymarketEvent
import com.tangem.domain.polymarket.model.PolymarketEventsBatch
import com.tangem.domain.polymarket.model.PolymarketEventsBatchFlow
import com.tangem.domain.polymarket.model.PolymarketEventsBatchingContext
import com.tangem.domain.polymarket.model.PolymarketEventsListConfig
import com.tangem.domain.polymarket.model.PolymarketEventsUpdateRequest
import com.tangem.domain.polymarket.model.PolymarketOnboardingError
import com.tangem.domain.polymarket.approval.PolymarketContracts
import com.tangem.features.polymarket.impl.common.region.PredictionRegionAccess
import com.tangem.features.polymarket.impl.common.region.regionRestrictionsMessage
import com.tangem.features.polymarket.impl.common.walletlink.PolymarketWalletLinkGate
import com.tangem.features.polymarket.impl.createPolymarketEvent
import com.tangem.features.polymarket.impl.createSoccerMatchTeams
import com.tangem.features.polymarket.impl.main.addfunds.PolymarketFundingSheetConfig
import com.tangem.domain.polymarket.flow.PredictionAccountStatusSupplier
import com.tangem.domain.polymarket.flow.PredictionBalancePoller
import com.tangem.domain.polymarket.interactor.RefreshPredictionDepositRequisitesInteractor
import com.tangem.domain.polymarket.model.PolymarketChainFamily
import com.tangem.domain.polymarket.model.PolymarketDepositNetwork
import com.tangem.domain.polymarket.model.PolymarketDepositRequisites
import com.tangem.domain.polymarket.model.PolymarketDepositToken
import com.tangem.core.ui.components.containers.pullToRefresh.PullToRefreshConfig
import com.tangem.domain.polymarket.flow.PredictionAccountStatusFetcher
import com.tangem.domain.models.account.PredictionPositionsValue
import com.tangem.domain.polymarket.flow.PredictionFundingWindow
import com.tangem.domain.polymarket.usecase.CheckPolymarketGeoblockUseCase
import com.tangem.domain.polymarket.usecase.ObservePolymarketCredentialsPresenceUseCase
import com.tangem.domain.polymarket.usecase.GetPolymarketCategoriesUseCase
import com.tangem.domain.polymarket.usecase.GetPolymarketEventsBatchFlowUseCase
import com.tangem.features.polymarket.impl.common.feed.ui.state.PolymarketFeedFooterUM
import com.tangem.features.polymarket.impl.common.feed.ui.state.PolymarketFeedScrollPosition
import com.tangem.domain.polymarket.sessionkey.operation.PolymarketSessionKeyOperationRequest
import com.tangem.features.polymarket.impl.fasttrading.PolymarketFastTradingActivationComponent.Action as ActivationAction
import com.tangem.features.polymarket.impl.navigation.PolymarketEventKind
import com.tangem.features.polymarket.impl.navigation.PolymarketRoute
import com.tangem.features.polymarket.impl.onboarding.story.PolymarketRemoteOnboardingStory
import com.tangem.pagination.Batch
import com.tangem.pagination.BatchAction
import com.tangem.pagination.BatchFetchResult
import com.tangem.pagination.BatchListState
import com.tangem.pagination.BatchUpdateResult
import com.tangem.pagination.PaginationStatus
import com.tangem.test.core.createTestingCoroutineDispatcherProvider
import com.tangem.test.core.getEmittedValues
import io.mockk.Runs
import io.mockk.clearMocks
import io.mockk.just
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import io.mockk.verifyOrder
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.Arguments
import org.junit.jupiter.params.provider.MethodSource
import org.junit.jupiter.params.provider.ValueSource
import com.tangem.domain.models.account.PredictionAccountStatusValue
import java.math.BigDecimal
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.StatusSource
import com.tangem.core.res.R
import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.message.DialogMessage
import com.tangem.core.ui.message.EventMessage
import com.tangem.core.ui.message.SnackbarMessage
import com.tangem.features.polymarket.impl.common.FakeSlotHost
import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.core.analytics.models.AnalyticsParam
import com.tangem.features.polymarket.impl.common.analytics.PredictionsAnalytics
import com.tangem.features.polymarket.impl.common.analytics.PredictionsAnalyticsEvent
import com.tangem.features.polymarket.impl.common.analytics.PredictionsEntrySourceConsumer
import io.mockk.coVerify
import io.mockk.coVerifyOrder
import org.junit.jupiter.api.BeforeEach
import com.tangem.domain.feedback.models.WalletMetaInfo
import com.tangem.domain.feedback.GetWalletMetaInfoUseCase
import com.tangem.domain.polymarket.model.PolymarketBridgeError
import com.tangem.domain.polymarket.usecase.CheckPredictionWithdrawAvailabilityUseCase
import com.tangem.features.polymarket.impl.common.feed.ui.state.PolymarketFeedContentUM
import com.tangem.features.polymarket.impl.crypto.model.createCryptoEvent
import com.tangem.features.polymarket.impl.crypto.model.duringCryptoWindow
import kotlinx.coroutines.test.currentTime
import com.tangem.domain.polymarket.model.PolymarketCategoryIcon

@OptIn(ExperimentalCoroutinesApi::class)
internal class PolymarketMainModelTest {

    private val router: Router = mockk(relaxed = true)
    private val messageSender: UiMessageSender = mockk(relaxed = true)
    private val analyticsEventHandler: AnalyticsEventHandler = mockk(relaxed = true)
    private val isBalanceHidden = MutableStateFlow(false)
    private val getBalanceHidingSettingsUseCase: GetBalanceHidingSettingsUseCase = mockk {
        every { isBalanceHidden() } returns this@PolymarketMainModelTest.isBalanceHidden
    }
    private val getCategoriesUseCase: GetPolymarketCategoriesUseCase = mockk()
    private val predictionAccountStatusSupplier: PredictionAccountStatusSupplier = mockk(relaxed = true)
    private val getEventsBatchFlowUseCase: GetPolymarketEventsBatchFlowUseCase = mockk()
    private val refreshRequisites: RefreshPredictionDepositRequisitesInteractor = mockk()
    private val checkWithdrawAvailability: CheckPredictionWithdrawAvailabilityUseCase = mockk()
    private val checkGeoblock: CheckPolymarketGeoblockUseCase = mockk()
    private val accountStatusFetcher: PredictionAccountStatusFetcher = mockk(relaxed = true)
    private val balancePoller: PredictionBalancePoller = mockk()
    private val fundingWindow: PredictionFundingWindow = mockk(relaxed = true)
    private val hasCredentials = MutableStateFlow(value = true)
    private val observeCredentialsPresence: ObservePolymarketCredentialsPresenceUseCase = mockk {
        every { this@mockk.invoke(USER_WALLET_ID) } returns hasCredentials
    }
    private val getWalletMetaInfoUseCase: GetWalletMetaInfoUseCase = mockk()
    private val walletLinkGate: PolymarketWalletLinkGate = mockk()
    private val liveQuotes = MutableStateFlow(emptyMap<String, PolymarketLiveQuote>())
    private val quotesRepository: PolymarketLiveQuotesRepository = mockk {
        every { observeLiveQuotes(any()) } returns liveQuotes
    }
    private val sportsState = MutableStateFlow(PolymarketSportsState(emptyMap()))
    private val observeSports: ObservePolymarketSportsStateUseCase = mockk {
        every { this@mockk.invoke(any(), any()) } returns sportsState
    }


    private val fakeFastTradingBanner = FakeFastTradingBanner()
    private val fastTradingBanner = fakeFastTradingBanner.banner
    private val fastTradingRechecks = fakeFastTradingBanner.rechecks

    private val remoteOnboardingStory: PolymarketRemoteOnboardingStory = mockk()

    private val statusFlow = MutableStateFlow<PredictionAccountStatusValue>(
        value = activeStatus(depositAddress = DEPOSIT_ADDRESS),
    )

    private val awaitingFundsFlow = MutableStateFlow(false)

    private val batchState = MutableStateFlow(
        BatchListState<Int, PolymarketEventsBatch>(data = emptyList(), status = PaginationStatus.InitialLoading),
    )
    // One per pagination the model creates; the first feed reuses [batchState].
    private val statePerFeed = mutableListOf<MutableStateFlow<BatchListState<Int, PolymarketEventsBatch>>>()

    private val contextSlot = slot<PolymarketEventsBatchingContext>()
    private val dispatchedActions =
        mutableListOf<BatchAction<Int, PolymarketEventsListConfig, PolymarketEventsUpdateRequest>>()

    private val actionsPerFeed =
        mutableListOf<MutableList<BatchAction<Int, PolymarketEventsListConfig, PolymarketEventsUpdateRequest>>>()

    private var model: PolymarketMainModel? = null

    @BeforeEach
    fun allowTradingByDefault() {
        coEvery { checkGeoblock() } returns PolymarketGeoblock.ALLOWED.right()
        clearMocks(balancePoller)
        every { balancePoller.subscribe(any()) } returns emptyFlow()
        clearMocks(fundingWindow)
        awaitingFundsFlow.value = false
        every { fundingWindow.isAwaitingFunds(USER_WALLET_ID) } returns awaitingFundsFlow
        clearMocks(walletLinkGate)
        coEvery { walletLinkGate.ensureLinked(USER_WALLET_ID) } returns true
        clearMocks(analyticsEventHandler)
        fastTradingBanner.value = null
        clearMocks(remoteOnboardingStory)
        coEvery { remoteOnboardingStory.load() } returns false
        coEvery { remoteOnboardingStory.markLegacyStoryShown() } just Runs
    }

    init {
        coEvery { getCategoriesUseCase(any()) } returns categories().right()
        coEvery { refreshRequisites(any()) } returns REQUISITES.right()
        coEvery { checkWithdrawAvailability(any(), any()) } returns true
    }

    @AfterEach
    fun tearDown() {
        model?.onDestroy()
        model = null
        dispatchedActions.clear()
        actionsPerFeed.clear()
        statePerFeed.clear()
    }

    @Test
    fun `GIVEN categories pending WHEN model created THEN category loading ends before event loading`() = runTest {
        // Arrange
        val categoriesReady = CompletableDeferred<Unit>()
        coEvery { getCategoriesUseCase(any()) } coAnswers {
            categoriesReady.await()
            categories().right()
        }

        // Act
        val model = createModel(testScope = this)
        runCurrent()

        // Assert
        assertThat(model.uiState.value.isCategoriesLoading).isTrue()
        assertThat(model.uiState.value.categories).isEmpty()
        assertThat(model.uiState.value.content).isEqualTo(PolymarketFeedContentUM.Loading)

        categoriesReady.complete(Unit)
        advanceUntilIdle()
        assertThat(model.uiState.value.isCategoriesLoading).isFalse()
        assertThat(model.uiState.value.categories.map { it.id }).containsExactly(1, 2).inOrder()
        assertThat(model.uiState.value.content).isEqualTo(PolymarketFeedContentUM.Loading)
    }

    @Test
    fun `GIVEN categories load WHEN model created THEN tabs are built with the first one selected`() = runTest {
        // Arrange
        coEvery { getCategoriesUseCase(any()) } returns categories().right()

        // Act
        val model = createModel(testScope = this)
        advanceUntilIdle()

        // Assert
        assertThat(model.uiState.value.categories.map { it.id to it.isSelected })
            .containsExactly(1 to true, 2 to false)
            .inOrder()
        assertThat(dispatchedActions).containsExactly(
            BatchAction.Reload(requestParams = PolymarketEventsListConfig(category = 1)),
        )
    }

    @Test
    fun `GIVEN categories fail WHEN model created THEN the reload prompt is shown and no feed is requested`() = runTest {
        // Arrange
        coEvery { getCategoriesUseCase(any()) } returns DataError.NetworkError.NoInternetConnection().left()

        // Act
        val model = createModel(testScope = this)
        advanceUntilIdle()

        // Assert
        assertThat(model.uiState.value.categories).isEmpty()
        assertThat(model.uiState.value.isCategoriesLoading).isFalse()
        assertThat(model.uiState.value.content).isInstanceOf(PolymarketFeedContentUM.Error::class.java)
        assertThat(dispatchedActions).isEmpty()
        verify(exactly = 0) { getEventsBatchFlowUseCase(any(), any(), any()) }
    }

    @Test
    fun `GIVEN no categories served WHEN model created THEN the reload prompt is shown and no feed is requested`() =
        runTest {
            // Arrange
            coEvery { getCategoriesUseCase(any()) } returns emptyList<PolymarketCategory>().right()

            // Act
            val model = createModel(testScope = this)
            advanceUntilIdle()

            // Assert
            assertThat(model.uiState.value.categories).isEmpty()
            assertThat(model.uiState.value.content).isInstanceOf(PolymarketFeedContentUM.Error::class.java)
            assertThat(dispatchedActions).isEmpty()
            verify(exactly = 0) { getEventsBatchFlowUseCase(any(), any(), any()) }
        }

    @Test
    fun `GIVEN an empty category WHEN its feed ends without events THEN the empty prompt is shown`() = runTest {
        // Arrange
        coEvery { getCategoriesUseCase(any()) } returns categories().right()
        val model = createModel(testScope = this)
        advanceUntilIdle()

        // Act
        batchState.value = BatchListState(data = emptyList(), status = PaginationStatus.EndOfPagination)
        advanceUntilIdle()

        // Assert
        assertThat(model.uiState.value.content).isEqualTo(PolymarketFeedContentUM.Empty)
    }

    @Test
    fun `GIVEN pages loaded WHEN paginating THEN events of every page are shown`() = runTest {
        // Arrange
        coEvery { getCategoriesUseCase(any()) } returns categories().right()
        val model = createModel(testScope = this)
        advanceUntilIdle()

        // Act
        batchState.value = BatchListState(
            data = listOf(
                Batch(key = 0, data = batchOf(createEvent(id = "event-1"))),
                Batch(key = 1, data = batchOf(createEvent(id = "event-2"))),
            ),
            status = PaginationStatus.Paginating(lastResult = successResult(last = false)),
        )
        advanceUntilIdle()

        // Assert
        val content = model.uiState.value.content as PolymarketFeedContentUM.Content
        assertThat(content.events.map { it.id }).containsExactly("event-1", "event-2").inOrder()
        assertThat(content.footer).isEqualTo(PolymarketFeedFooterUM.None)
    }

    @Test
    fun `GIVEN the next page is on its way WHEN paginating THEN the footer loader is shown`() = runTest {
        // Arrange
        coEvery { getCategoriesUseCase(any()) } returns categories().right()
        val model = createModel(testScope = this)
        advanceUntilIdle()

        // Act
        batchState.value = BatchListState(
            data = listOf(Batch(key = 0, data = batchOf(createEvent()))),
            status = PaginationStatus.NextBatchLoading,
        )
        advanceUntilIdle()

        // Assert
        val content = model.uiState.value.content as PolymarketFeedContentUM.Content
        assertThat(content.footer).isEqualTo(PolymarketFeedFooterUM.Loading)
    }

    @Test
    fun `GIVEN the next page failed WHEN the footer retry is tapped THEN the page is requested again`() = runTest {
        // Arrange
        coEvery { getCategoriesUseCase(any()) } returns categories().right()
        val model = createModel(testScope = this)
        advanceUntilIdle()
        batchState.value = BatchListState(
            data = listOf(Batch(key = 0, data = batchOf(createEvent()))),
            status = PaginationStatus.Paginating(lastResult = BatchFetchResult.Error(IllegalStateException("boom"))),
        )
        advanceUntilIdle()
        dispatchedActions.clear()

        // Act
        val footer = (model.uiState.value.content as PolymarketFeedContentUM.Content).footer
        (footer as PolymarketFeedFooterUM.Error).onRetryClick()
        advanceUntilIdle()

        // Assert
        assertThat(dispatchedActions).containsExactly(BatchAction.LoadMore<PolymarketEventsListConfig>())
    }

    @Test
    fun `GIVEN the first page fails WHEN model created THEN the reload prompt is shown`() = runTest {
        // Arrange
        coEvery { getCategoriesUseCase(any()) } returns categories().right()
        val model = createModel(testScope = this)
        advanceUntilIdle()

        // Act
        batchState.value = BatchListState(
            data = emptyList(),
            status = PaginationStatus.InitialLoadingError(throwable = IllegalStateException("boom")),
        )
        advanceUntilIdle()

        // Assert
        assertThat(model.uiState.value.content).isInstanceOf(PolymarketFeedContentUM.Error::class.java)
    }

    @Test
    fun `GIVEN the feed failed WHEN reload tapped THEN the same category is requested again`() = runTest {
        // Arrange
        coEvery { getCategoriesUseCase(any()) } returns categories().right()
        val model = createModel(testScope = this)
        advanceUntilIdle()
        batchState.value = BatchListState(
            data = emptyList(),
            status = PaginationStatus.InitialLoadingError(throwable = IllegalStateException("boom")),
        )
        advanceUntilIdle()
        dispatchedActions.clear()
        val loadedCategories = model.uiState.value.categories

        // Act
        (model.uiState.value.content as PolymarketFeedContentUM.Error).onReloadClick()
        advanceUntilIdle()

        // Assert
        assertThat(model.uiState.value.isCategoriesLoading).isFalse()
        assertThat(model.uiState.value.categories).isEqualTo(loadedCategories)
        assertThat(dispatchedActions).containsExactly(
            BatchAction.Reload(requestParams = PolymarketEventsListConfig(category = 1)),
        )
    }

    @Test
    fun `GIVEN categories failed WHEN reload tapped THEN they are refetched and the first feed reloads`() = runTest {
        // Arrange
        coEvery { getCategoriesUseCase(any()) } returnsMany listOf(
            DataError.NetworkError.NoInternetConnection().left(),
            categories().right(),
        )
        val model = createModel(testScope = this)
        advanceUntilIdle()

        // Act
        (model.uiState.value.content as PolymarketFeedContentUM.Error).onReloadClick()
        advanceUntilIdle()

        // Assert
        assertThat(model.uiState.value.categories.map { it.id to it.isSelected })
            .containsExactly(1 to true, 2 to false)
            .inOrder()
        assertThat(dispatchedActions).containsExactly(
            BatchAction.Reload(requestParams = PolymarketEventsListConfig(category = 1)),
        )
    }

    @Test
    fun `GIVEN categories failed WHEN retry is awaiting categories THEN loading is shown immediately`() = runTest {
        // Arrange
        coEvery { getCategoriesUseCase(any()) } returns DataError.NetworkError.NoInternetConnection().left()
        val model = createModel(testScope = this)
        advanceUntilIdle()
        val categoriesReady = CompletableDeferred<Unit>()
        coEvery { getCategoriesUseCase(any()) } coAnswers {
            categoriesReady.await()
            categories().right()
        }
        dispatchedActions.clear()

        // Act
        (model.uiState.value.content as PolymarketFeedContentUM.Error).onReloadClick()

        // Assert
        assertThat(model.uiState.value.content).isEqualTo(PolymarketFeedContentUM.Loading)
        assertThat(model.uiState.value.isCategoriesLoading).isTrue()
        runCurrent()
        assertThat(model.uiState.value.content).isEqualTo(PolymarketFeedContentUM.Loading)
        assertThat(dispatchedActions).isEmpty()

        categoriesReady.complete(Unit)
        advanceUntilIdle()
        assertThat(model.uiState.value.isCategoriesLoading).isFalse()
        assertThat(model.uiState.value.categories.map { it.id }).containsExactly(1, 2).inOrder()
        assertThat(dispatchedActions).containsExactly(
            BatchAction.Reload(requestParams = PolymarketEventsListConfig(category = 1)),
        )
    }

    @Test
    fun `GIVEN tabs WHEN another category tapped THEN the feed reloads for it`() = runTest {
        // Arrange
        coEvery { getCategoriesUseCase(any()) } returns categories().right()
        val model = createModel(testScope = this)
        advanceUntilIdle()
        dispatchedActions.clear()

        // Act
        model.uiState.value.categories.single { it.id == 2 }.onClick()
        advanceUntilIdle()

        // Assert
        assertThat(model.uiState.value.categories.map { it.id to it.isSelected })
            .containsExactly(1 to false, 2 to true)
            .inOrder()
        assertThat(dispatchedActions).containsExactly(
            BatchAction.Reload(requestParams = PolymarketEventsListConfig(category = 2)),
        )
    }

    @Test
    fun `GIVEN the selected category WHEN tapped again THEN nothing is requested`() = runTest {
        // Arrange
        coEvery { getCategoriesUseCase(any()) } returns categories().right()
        val model = createModel(testScope = this)
        advanceUntilIdle()
        dispatchedActions.clear()

        // Act
        model.uiState.value.categories.single { it.id == 1 }.onClick()
        advanceUntilIdle()

        // Assert
        assertThat(dispatchedActions).isEmpty()
    }

    @Test
    fun `GIVEN a category visited before WHEN it is selected again THEN its feed is not reloaded`() = runTest {
        // Arrange
        coEvery { getCategoriesUseCase(any()) } returns categories().right()
        val model = createModel(testScope = this)
        advanceUntilIdle()
        model.uiState.value.categories.single { it.id == 2 }.onClick()
        advanceUntilIdle()
        dispatchedActions.clear()

        // Act
        model.uiState.value.categories.single { it.id == 1 }.onClick()
        advanceUntilIdle()

        // Assert
        assertThat(dispatchedActions).isEmpty()
        assertThat(actionsPerFeed).hasSize(2)
    }

    @Test
    fun `GIVEN two categories with pages of their own WHEN switching back THEN that category's events are shown`() =
        runTest {
            // Arrange
            coEvery { getCategoriesUseCase(any()) } returns categories().right()
            val model = createModel(testScope = this)
            advanceUntilIdle()
            statePerFeed[0].value = loadedState(eventId = "event-of-first")

            model.uiState.value.categories.single { it.id == 2 }.onClick()
            advanceUntilIdle()
            statePerFeed[1].value = loadedState(eventId = "event-of-second")
            advanceUntilIdle()
            assertThat(shownEventIds(model)).containsExactly("event-of-second")

            // Act
            model.uiState.value.categories.single { it.id == 1 }.onClick()
            advanceUntilIdle()

            // Assert
            assertThat(shownEventIds(model)).containsExactly("event-of-first")
        }

    @Test
    fun `GIVEN the categories keep failing WHEN reload tapped THEN the prompt stays and no feed is requested`() = runTest {
        // Arrange
        coEvery { getCategoriesUseCase(any()) } returns DataError.NetworkError.NoInternetConnection().left()
        val model = createModel(testScope = this)
        advanceUntilIdle()

        // Act
        (model.uiState.value.content as PolymarketFeedContentUM.Error).onReloadClick()
        advanceUntilIdle()

        // Assert
        assertThat(model.uiState.value.content).isInstanceOf(PolymarketFeedContentUM.Error::class.java)
        assertThat(dispatchedActions).isEmpty()
        coVerify(exactly = 2) { getCategoriesUseCase(any()) }
    }

    @Test
    fun `GIVEN a scrolled category WHEN it is returned to THEN the list is put back where it was left`() = runTest {
        // Arrange
        coEvery { getCategoriesUseCase(any()) } returns categories().right()
        val model = createModel(testScope = this)
        advanceUntilIdle()
        model.onScrollIdle(index = 7, offset = 24)

        // Act
        model.uiState.value.categories.single { it.id == 2 }.onClick()
        advanceUntilIdle()
        model.uiState.value.categories.single { it.id == 1 }.onClick()
        advanceUntilIdle()

        // Assert
        assertThat(model.uiState.value.pendingScrollPosition)
            .isEqualTo(PolymarketFeedScrollPosition(index = 7, offset = 24))
    }

    @Test
    fun `GIVEN a restored position WHEN the screen reports it applied THEN it is not offered again`() = runTest {
        // Arrange
        coEvery { getCategoriesUseCase(any()) } returns categories().right()
        val model = createModel(testScope = this)
        advanceUntilIdle()
        model.onScrollIdle(index = 7, offset = 24)
        model.uiState.value.categories.single { it.id == 2 }.onClick()
        advanceUntilIdle()
        model.uiState.value.categories.single { it.id == 1 }.onClick()
        advanceUntilIdle()

        // Act
        model.onScrollPositionRestore()

        // Assert
        assertThat(model.uiState.value.pendingScrollPosition).isNull()
    }

    @Test
    fun `GIVEN a category never opened WHEN it is selected THEN there is nothing to put back`() = runTest {
        // Arrange
        coEvery { getCategoriesUseCase(any()) } returns categories().right()
        val model = createModel(testScope = this)
        advanceUntilIdle()
        model.onScrollIdle(index = 7, offset = 24)

        // Act
        model.uiState.value.categories.single { it.id == 2 }.onClick()
        advanceUntilIdle()

        // Assert
        assertThat(model.uiState.value.pendingScrollPosition).isNull()
    }

    @Test
    fun `GIVEN more pages ahead WHEN scrolled near the end THEN the next page is requested`() = runTest {
        // Arrange
        coEvery { getCategoriesUseCase(any()) } returns categories().right()
        val model = createModel(testScope = this)
        advanceUntilIdle()
        batchState.value = BatchListState(
            data = listOf(Batch(key = 0, data = batchOf(createEvent()))),
            status = PaginationStatus.Paginating(lastResult = successResult(last = false)),
        )
        advanceUntilIdle()
        dispatchedActions.clear()

        // Act
        model.onLoadMore()
        advanceUntilIdle()

        // Assert
        assertThat(dispatchedActions).containsExactly(BatchAction.LoadMore<PolymarketEventsListConfig>())
    }

    @Test
    fun `GIVEN the last page WHEN scrolled near the end THEN nothing is requested`() = runTest {
        // Arrange
        coEvery { getCategoriesUseCase(any()) } returns categories().right()
        val model = createModel(testScope = this)
        advanceUntilIdle()
        batchState.value = BatchListState(
            data = listOf(Batch(key = 0, data = batchOf(createEvent()))),
            status = PaginationStatus.Paginating(lastResult = successResult(last = true)),
        )
        advanceUntilIdle()
        dispatchedActions.clear()

        // Act
        model.onLoadMore()
        advanceUntilIdle()

        // Assert
        assertThat(dispatchedActions).isEmpty()
    }

    @Test
    fun `GIVEN content WHEN event card clicked THEN details route carries the selected category`() = runTest {
        // Arrange
        coEvery { getCategoriesUseCase(any()) } returns categories().right()
        val model = createModel(testScope = this)
        advanceUntilIdle()
        batchState.value = BatchListState(
            data = listOf(Batch(key = 0, data = batchOf(createEvent().copy(eventType = "soccer", teams = createSoccerMatchTeams())))),
            status = PaginationStatus.Paginating(lastResult = successResult(last = true)),
        )
        advanceUntilIdle()

        // Act
        (model.uiState.value.content as PolymarketFeedContentUM.Content).events.single().onClick()

        // Assert
        verify {
            router.push(
                PolymarketRoute.EventDetails(
                    eventId = "event-1",
                    userWalletId = USER_WALLET_ID,
                    categoryLabel = "Trending",
                    analyticsOrigin = PredictionsAnalytics.Origin.discovery(PredictionsAnalytics.Category.Unknown),
                    analyticsEvent = PredictionsAnalytics.EventProperties(
                        id = "event-1",
                        slug = "event-1-slug",
                        type = "soccer",
                    ),
                    kind = PolymarketEventKind.Match(PolymarketMatchSport.SOCCER),
                ),
                any(),
            )
        }
    }

    @Test
    fun `GIVEN content WHEN outcome clicked THEN place prediction route pushed with selected outcome`() = runTest {
        // Arrange
        coEvery { getCategoriesUseCase(any()) } returns categories().right()
        val model = createModel(testScope = this)
        advanceUntilIdle()
        val event = createEvent()
        batchState.value = BatchListState(
            data = listOf(Batch(key = 0, data = batchOf(event))),
            status = PaginationStatus.Paginating(lastResult = successResult(last = true)),
        )
        advanceUntilIdle()

        // Act
        (model.uiState.value.content as PolymarketFeedContentUM.Content)
            .events.single()
            .rows.single()
            .outcomes.single()
            .onClick()

        // Assert
        verify {
            router.push(
                PolymarketRoute.PlacePrediction(
                    eventId = "event-1",
                    userWalletId = USER_WALLET_ID,
                    marketId = "market-1",
                    assetId = "asset-1",
                    orderOrigin = PredictionsAnalytics.Origin.discovery(PredictionsAnalytics.Category.Unknown),
                    analyticsEvent = PredictionsAnalytics.EventProperties.from(event),
                ),
                any(),
            )
        }
    }

    @Test
    fun `GIVEN category with icon WHEN event and outcome clicked THEN routes carry English analytics category`() =
        runTest {
            // Arrange
            coEvery { getCategoriesUseCase(any()) } returns listOf(
                PolymarketCategory(id = 1, label = "Крипто", icon = PolymarketCategoryIcon.CRYPTO),
            ).right()
            val model = createModel(testScope = this)
            advanceUntilIdle()
            val event = createEvent()
            batchState.value = BatchListState(
                data = listOf(Batch(key = 0, data = batchOf(event))),
                status = PaginationStatus.Paginating(lastResult = successResult(last = true)),
            )
            advanceUntilIdle()
            val card = (model.uiState.value.content as PolymarketFeedContentUM.Content).events.single()

            // Act
            card.onClick()
            card.rows.single().outcomes.single().onClick()

            // Assert
            val expectedOrigin = PredictionsAnalytics.Origin.discovery(
                PredictionsAnalytics.Category.from(PolymarketCategoryIcon.CRYPTO),
            )
            val expectedEvent = PredictionsAnalytics.EventProperties.from(event)
            verify {
                router.push(
                    PolymarketRoute.EventDetails(
                        eventId = "event-1",
                        userWalletId = USER_WALLET_ID,
                        categoryLabel = "Крипто",
                        analyticsOrigin = expectedOrigin,
                        analyticsEvent = expectedEvent,
                        kind = PolymarketEventKind.Event,
                    ),
                    any(),
                )
                router.push(
                    PolymarketRoute.PlacePrediction(
                        userWalletId = USER_WALLET_ID,
                        eventId = "event-1",
                        marketId = "market-1",
                        assetId = "asset-1",
                        orderOrigin = expectedOrigin,
                        analyticsEvent = expectedEvent,
                    ),
                    any(),
                )
            }
            model.onDestroy()
        }

    @Test
    fun `WHEN back clicked THEN router pops`() = runTest {
        // Arrange
        coEvery { getCategoriesUseCase(any()) } returns categories().right()
        val model = createModel(testScope = this)
        advanceUntilIdle()

        // Act
        model.onBackClick()

        // Assert
        verify { router.pop(any()) }
    }

    @Test
    fun `GIVEN wallet meta info WHEN support chat clicked THEN chat opens for Predictions`() = runTest {
        // Arrange
        coEvery { getCategoriesUseCase(any()) } returns categories().right()
        val metaInfo = WalletMetaInfo(userWalletId = USER_WALLET_ID)
        coEvery { getWalletMetaInfoUseCase(USER_WALLET_ID) } returns metaInfo.right()
        val route = slot<UsedeskFeatureEntry>()
        every { router.push(capture(route), any()) } returns Unit
        val model = createModel(testScope = this)
        advanceUntilIdle()

        // Act
        model.onSupportChatClick()
        advanceUntilIdle()

        // Assert
        assertThat(route.captured.walletMetaInfo).isEqualTo(metaInfo)
        assertThat(route.captured.source).isEqualTo(AnalyticsParam.ScreensSources.Predictions)
        model.onDestroy()
    }

    @Test
    fun `GIVEN wallet meta info fails WHEN support chat clicked THEN nothing opens`() = runTest {
        // Arrange
        coEvery { getCategoriesUseCase(any()) } returns categories().right()
        coEvery { getWalletMetaInfoUseCase(USER_WALLET_ID) } returns IllegalStateException("No wallet").left()
        val model = createModel(testScope = this)
        advanceUntilIdle()

        // Act
        model.onSupportChatClick()
        advanceUntilIdle()

        // Assert
        verify(exactly = 0) { router.push(any<UsedeskFeatureEntry>(), any()) }
        model.onDestroy()
    }

    @ParameterizedTest
    @ValueSource(booleans = [true, false])
    fun `GIVEN the remote onboarding story load WHEN the screen opens THEN how it works follows it`(isLoaded: Boolean) =
        runTest {
            // Arrange
            coEvery { remoteOnboardingStory.load() } returns isLoaded

            // Act
            val model = createModel(testScope = this)
            advanceUntilIdle()

            // Assert
            assertThat(model.uiState.value.isHowItWorksAvailable).isEqualTo(isLoaded)
            model.onDestroy()
        }

    @Test
    fun `GIVEN how it works is available WHEN clicked THEN the legacy story is marked shown before the story opens`() =
        runTest {
            // Arrange
            coEvery { remoteOnboardingStory.load() } returns true
            val model = createModel(testScope = this)
            advanceUntilIdle()

            // Act
            model.onHowItWorksClick()
            advanceUntilIdle()

            // Assert
            coVerifyOrder {
                remoteOnboardingStory.markLegacyStoryShown()
                router.push(PolymarketRoute.OnboardingStory, any())
            }
            model.onDestroy()
        }

    @ParameterizedTest
    @ValueSource(booleans = [true, false])
    fun `GIVEN the session keys toggle WHEN the screen opens THEN fast trading settings follow it`(
        isFastOrdersEnabled: Boolean,
    ) = runTest {
        // Arrange
        coEvery { getCategoriesUseCase(any()) } returns categories().right()

        // Act
        val model = createModel(testScope = this, isFastOrdersEnabled = isFastOrdersEnabled)
        advanceUntilIdle()

        // Assert
        assertThat(model.uiState.value.isFastTradingSettingsAvailable).isEqualTo(isFastOrdersEnabled)
        model.onDestroy()
    }

    @Test
    fun `WHEN fast trading settings clicked THEN its screen opens for the wallet`() = runTest {
        // Arrange
        coEvery { getCategoriesUseCase(any()) } returns categories().right()
        val model = createModel(testScope = this, isFastOrdersEnabled = true)
        advanceUntilIdle()

        // Act
        model.onFastTradingSettingsClick()

        // Assert
        verify(exactly = 1) {
            router.push(PolymarketRoute.FastTradingSettings(userWalletId = USER_WALLET_ID), any())
        }
        model.onDestroy()
    }

    @ParameterizedTest
    @MethodSource("bannerActivationActions")
    fun `GIVEN an actionable banner WHEN action clicked THEN activation screen opens with its action`(
        banner: PolymarketFastTradingBanner,
        action: ActivationAction,
    ) = runTest {
        // Arrange
        val model = createModel(testScope = this)
        fastTradingBanner.value = banner
        advanceUntilIdle()

        // Act
        model.uiState.value.fastTradingBanner!!.onActionClick()

        // Assert
        verify(exactly = 1) {
            router.push(PolymarketRoute.FastTradingActivation(userWalletId = USER_WALLET_ID, action = action), any())
        }
        model.onDestroy()
    }

    @Test
    fun `GIVEN unknown signers banner WHEN action clicked THEN fast trading settings open for the wallet`() =
        runTest {
            // Arrange
            val model = createModel(testScope = this)
            fastTradingBanner.value = PolymarketFastTradingBanner.UnknownSigners
            advanceUntilIdle()

            // Act
            model.uiState.value.fastTradingBanner!!.onActionClick()

            // Assert
            verify(exactly = 1) {
                router.push(PolymarketRoute.FastTradingSettings(userWalletId = USER_WALLET_ID), any())
            }
            model.onDestroy()
        }

    @ParameterizedTest
    @MethodSource("dismissibleBanners")
    fun `GIVEN a dismissible banner WHEN closed THEN its dismissal is stored`(banner: PolymarketFastTradingBanner) =
        runTest {
            // Arrange
            val model = createModel(testScope = this)
            fastTradingBanner.value = banner
            advanceUntilIdle()

            // Act
            when (val state = model.uiState.value.fastTradingBanner) {
                is PolymarketFastTradingBannerUM.Activate -> state.onCloseClick()
                is PolymarketFastTradingBannerUM.Reactivate -> state.onCloseClick()
                is PolymarketFastTradingBannerUM.Extend -> state.onCloseClick()
                is PolymarketFastTradingBannerUM.UnknownSigners,
                null,
                -> error("Banner $banner has no close button")
            }
            advanceUntilIdle()

            // Assert
            coVerify(exactly = 1) { fakeFastTradingBanner.dismiss(USER_WALLET_ID, banner) }
            model.onDestroy()
        }

    @Test
    fun `GIVEN extend banner WHEN shown THEN days left reach the UI`() = runTest {
        // Arrange
        val model = createModel(testScope = this)

        // Act
        fastTradingBanner.value = PolymarketFastTradingBanner.Extend(daysLeft = 7)
        advanceUntilIdle()

        // Assert
        assertThat((model.uiState.value.fastTradingBanner as PolymarketFastTradingBannerUM.Extend).daysLeft)
            .isEqualTo(7)
        model.onDestroy()
    }

    @Test
    fun `GIVEN a hot wallet WHEN activate and extend banners are shown THEN they carry the hot wallet`() = runTest {
        // Arrange
        every { fakeFastTradingBanner.getUserWallet(USER_WALLET_ID) } returns mockk<UserWallet.Hot>().right()
        val model = createModel(testScope = this)

        // Act
        fastTradingBanner.value = PolymarketFastTradingBanner.Activate
        advanceUntilIdle()
        val activate = model.uiState.value.fastTradingBanner
        fastTradingBanner.value = PolymarketFastTradingBanner.Extend(daysLeft = 7)
        advanceUntilIdle()
        val extend = model.uiState.value.fastTradingBanner

        // Assert
        assertThat((activate as PolymarketFastTradingBannerUM.Activate).isHotWallet).isTrue()
        assertThat((extend as PolymarketFastTradingBannerUM.Extend).isHotWallet).isTrue()
        model.onDestroy()
    }

    @Test
    fun `GIVEN shown banner WHEN source emits none THEN banner is removed`() = runTest {
        // Arrange
        val model = createModel(testScope = this)
        fastTradingBanner.value = PolymarketFastTradingBanner.Activate
        advanceUntilIdle()

        // Act
        fastTradingBanner.value = null
        advanceUntilIdle()

        // Assert
        assertThat(model.uiState.value.fastTradingBanner).isNull()
        model.onDestroy()
    }

    @Test
    fun `GIVEN model observing banner WHEN resumed THEN a recheck is emitted`() = runTest {
        // Arrange
        val model = createModel(testScope = this)
        advanceUntilIdle()
        val emissions = getEmittedValues(fastTradingRechecks.captured)
        val before = emissions.size

        // Act
        model.onResume()
        runCurrent()

        // Assert
        assertThat(emissions.size).isEqualTo(before + 1)
        model.onDestroy()
    }

    @Test
    fun `GIVEN model observing banner WHEN pulled to refresh THEN a recheck is emitted`() = runTest {
        // Arrange
        val model = createModel(testScope = this)
        advanceUntilIdle()
        val emissions = getEmittedValues(fastTradingRechecks.captured)
        val before = emissions.size

        // Act
        model.uiState.value.pullToRefreshConfig.onRefresh(PullToRefreshConfig.ShowRefreshState())
        runCurrent()

        // Assert
        assertThat(emissions.size).isEqualTo(before + 1)
        model.onDestroy()
    }

    @Test
    fun `GIVEN model observing banner WHEN pulled to refresh THEN fast trading banner source is refreshed for the wallet`() = runTest {
        // Arrange
        val model = createModel(testScope = this)
        advanceUntilIdle()

        // Act
        model.uiState.value.pullToRefreshConfig.onRefresh(PullToRefreshConfig.ShowRefreshState())
        advanceUntilIdle()

        // Assert
        coVerify(exactly = 1) { fakeFastTradingBanner.refresh(USER_WALLET_ID) }
        model.onDestroy()
    }

    @Test
    fun `GIVEN model observing banner WHEN resumed THEN fast trading banner source is refreshed for the wallet`() = runTest {
        // Arrange
        val model = createModel(testScope = this)
        advanceUntilIdle()

        // Act
        model.onResume()
        runCurrent()

        // Assert
        coVerify(exactly = 1) { fakeFastTradingBanner.refresh(USER_WALLET_ID) }
        model.onDestroy()
    }

    @Test
    fun `GIVEN the wallet link check pending WHEN resumed THEN fast trading banner source is neither observed nor refreshed`() = runTest {
        // Arrange
        val linkCheck = CompletableDeferred<Boolean>()
        coEvery { walletLinkGate.ensureLinked(USER_WALLET_ID) } coAnswers { linkCheck.await() }
        val model = createModel(testScope = this)
        runCurrent()

        // Act
        model.onResume()
        runCurrent()

        // Assert
        verify(exactly = 0) { fakeFastTradingBanner.observe(any(), any(), any()) }
        coVerify(exactly = 0) { fakeFastTradingBanner.refresh(any()) }
        linkCheck.complete(true)
        model.onDestroy()
    }

    @Test
    fun `GIVEN the wallet link check pending WHEN pulled to refresh THEN fast trading banner source is not refreshed`() = runTest {
        // Arrange
        val linkCheck = CompletableDeferred<Boolean>()
        coEvery { walletLinkGate.ensureLinked(USER_WALLET_ID) } coAnswers { linkCheck.await() }
        val model = createModel(testScope = this)
        runCurrent()

        // Act
        model.uiState.value.pullToRefreshConfig.onRefresh(PullToRefreshConfig.ShowRefreshState())
        runCurrent()

        // Assert
        coVerify(exactly = 0) { fakeFastTradingBanner.refresh(any()) }
        linkCheck.complete(true)
        model.onDestroy()
    }

    @Test
    fun `GIVEN model observing banner WHEN paused THEN the fast trading banner is no longer observed`() = runTest {
        // Arrange
        val model = createModel(testScope = this)
        advanceUntilIdle()
        model.onResume()
        runCurrent()

        // Act
        model.onPause()
        runCurrent()

        // Assert
        assertThat(fastTradingBanner.subscriptionCount.value).isEqualTo(0)
        model.onDestroy()
    }

    @Test
    fun `GIVEN a paused model WHEN resumed THEN the fast trading banner is observed again`() = runTest {
        // Arrange
        val model = createModel(testScope = this)
        advanceUntilIdle()
        model.onResume()
        runCurrent()
        model.onPause()
        runCurrent()

        // Act
        model.onResume()
        runCurrent()

        // Assert
        assertThat(fastTradingBanner.subscriptionCount.value).isEqualTo(1)
        model.onDestroy()
    }

    @Test
    fun `GIVEN the wallet is linked WHEN the screen opens THEN the fast trading banner is observed after the check`() = runTest {
        // Act
        val model = createModel(testScope = this)
        advanceUntilIdle()

        // Assert
        coVerifyOrder {
            walletLinkGate.ensureLinked(USER_WALLET_ID)
            fakeFastTradingBanner.observe(USER_WALLET_ID, any(), includesUnknownSigners = true)
        }
        model.onDestroy()
    }

    @Test
    fun `GIVEN the wallet is not linked WHEN the screen opens THEN the fast trading banner is not observed`() = runTest {
        // Arrange
        coEvery { walletLinkGate.ensureLinked(USER_WALLET_ID) } returns false
        every { router.popTo(PolymarketRoute.Main(userWalletId = USER_WALLET_ID), any()) } answers { secondArg<(Boolean) -> Unit>()(true) }

        // Act
        createModel(testScope = this)
        advanceUntilIdle()

        // Assert
        verify(exactly = 0) { fakeFastTradingBanner.observe(any(), any(), any()) }
    }

    @Test
    fun `GIVEN a blocked region WHEN the screen opens THEN the banner is shown AND add funds is dimmed`() = runTest {
        // Arrange
        coEvery { checkGeoblock() } returns PolymarketGeoblock.BLOCKED.right()
        statusFlow.value = activeStatus(depositAddress = DEPOSIT_ADDRESS)

        // Act
        val model = createModel(testScope = this)
        advanceUntilIdle()

        // Assert
        assertThat(model.uiState.value.isRegionRestricted).isTrue()
        assertThat(model.uiState.value.balance.addFunds.isEnabled).isTrue()
        assertThat(model.uiState.value.balance.addFunds.isDimmed).isTrue()
        coVerify(exactly = 1) { checkGeoblock() }
        model.onDestroy()
    }

    @Test
    fun `GIVEN a blocked region WHEN add funds clicked THEN the restriction is explained AND nothing opens`() = runTest {
        // Arrange
        coEvery { checkGeoblock() } returns PolymarketGeoblock.BLOCKED.right()
        statusFlow.value = activeStatus(depositAddress = DEPOSIT_ADDRESS)
        val model = createModel(testScope = this)
        val slot = FakeSlotHost(model.fundingSheetNavigation)
        advanceUntilIdle()
        val message = slot<EventMessage>()
        every { messageSender.send(capture(message)) } returns Unit

        // Act
        model.uiState.value.balance.addFunds.onClick()

        // Assert
        assertThat(slot.configuration).isNull()
        assertThat((message.captured as ModalMessage).messageModalUM.content)
            .isEqualTo(regionRestrictionsMessage().messageModalUM.content)
        model.onDestroy()
    }

    @Test
    fun `GIVEN an allowed region WHEN the screen opens THEN no restriction banner is shown`() = runTest {
        // Arrange
        statusFlow.value = activeStatus(depositAddress = DEPOSIT_ADDRESS)

        // Act
        val model = createModel(testScope = this)
        advanceUntilIdle()

        // Assert
        assertThat(model.uiState.value.isRegionRestricted).isFalse()
        model.onDestroy()
    }

    @Test
    fun `GIVEN the region cannot be read WHEN the screen opens THEN add funds stays available`() = runTest {
        // Arrange
        coEvery { checkGeoblock() } returns PolymarketOnboardingError.Network.left()
        statusFlow.value = activeStatus(depositAddress = DEPOSIT_ADDRESS)

        // Act
        val model = createModel(testScope = this)
        advanceUntilIdle()

        // Assert
        assertThat(model.uiState.value.balance.addFunds.isEnabled).isTrue()
    }

    @Test
    fun `GIVEN the region turned blocked WHEN pulled to refresh THEN the gate closes AND the account is refetched`() =
        runTest {
            // Arrange
            statusFlow.value = activeStatus(depositAddress = DEPOSIT_ADDRESS)
            val model = createModel(testScope = this)
            advanceUntilIdle()
            coEvery { checkGeoblock() } returns PolymarketGeoblock.BLOCKED.right()

            // Act
            model.uiState.value.pullToRefreshConfig.onRefresh(PullToRefreshConfig.ShowRefreshState())
            advanceUntilIdle()

            // Assert
            assertThat(model.uiState.value.isRegionRestricted).isTrue()
            assertThat(model.uiState.value.balance.addFunds.isDimmed).isTrue()
            assertThat(model.uiState.value.pullToRefreshConfig.isRefreshing).isFalse()
            coVerify(exactly = 1) {
                accountStatusFetcher(PredictionAccountStatusFetcher.Params(userWalletId = USER_WALLET_ID))
            }
        }

    @Test
    fun `GIVEN a slow block refresh WHEN pulled twice THEN one refresh runs and the indicator waits`() = runTest {
        // Arrange
        val blockRead = CompletableDeferred<Unit>()
        var blockRefreshes = 0
        val model = createModel(testScope = this)
        model.blocksRefresh.register {
            blockRefreshes++
            blockRead.await()
        }
        advanceUntilIdle()

        // Act
        model.uiState.value.pullToRefreshConfig.onRefresh(PullToRefreshConfig.ShowRefreshState())
        runCurrent()
        model.uiState.value.pullToRefreshConfig.onRefresh(PullToRefreshConfig.ShowRefreshState())
        runCurrent()

        // Assert
        assertThat(model.uiState.value.pullToRefreshConfig.isRefreshing).isTrue()
        assertThat(blockRefreshes).isEqualTo(1)

        // Act
        blockRead.complete(Unit)
        runCurrent()

        // Assert
        assertThat(model.uiState.value.pullToRefreshConfig.isRefreshing).isFalse()
        model.onDestroy()
    }

    @Test
    fun `GIVEN a manual refresh WHEN a block refresh is cancelled THEN the indicator stops`() = runTest {
        // Arrange
        val model = createModel(testScope = this)
        model.blocksRefresh.register { throw CancellationException() }
        advanceUntilIdle()

        // Act
        model.uiState.value.pullToRefreshConfig.onRefresh(PullToRefreshConfig.ShowRefreshState())
        runCurrent()

        // Assert
        assertThat(model.uiState.value.pullToRefreshConfig.isRefreshing).isFalse()
        coVerify(exactly = 1) { refreshRequisites(USER_WALLET_ID) }
        model.onDestroy()
    }

    @Test
    fun `GIVEN a pending refresh WHEN the model is destroyed before it starts THEN the indicator stops`() = runTest {
        // Arrange
        var blockRefreshes = 0
        val model = createModel(testScope = this)
        model.blocksRefresh.register { blockRefreshes++ }
        advanceUntilIdle()

        // Act
        model.uiState.value.pullToRefreshConfig.onRefresh(PullToRefreshConfig.ShowRefreshState())
        assertThat(model.uiState.value.pullToRefreshConfig.isRefreshing).isTrue()
        model.onDestroy()
        runCurrent()

        // Assert
        assertThat(model.uiState.value.pullToRefreshConfig.isRefreshing).isFalse()
        assertThat(blockRefreshes).isEqualTo(0)
    }

    @Test
    fun `GIVEN a running refresh WHEN the model is destroyed THEN the block refresh is cancelled and indicator stops`() =
        runTest {
            // Arrange
            val readCancelled = CompletableDeferred<Unit>()
            val model = createModel(testScope = this)
            model.blocksRefresh.register {
                try {
                    awaitCancellation()
                } finally {
                    readCancelled.complete(Unit)
                }
            }
            advanceUntilIdle()
            model.uiState.value.pullToRefreshConfig.onRefresh(PullToRefreshConfig.ShowRefreshState())
            runCurrent()
            assertThat(model.uiState.value.pullToRefreshConfig.isRefreshing).isTrue()

            // Act
            model.onDestroy()
            runCurrent()

            // Assert
            assertThat(readCancelled.isCompleted).isTrue()
            assertThat(model.uiState.value.pullToRefreshConfig.isRefreshing).isFalse()
            coVerify(exactly = 1) { refreshRequisites(USER_WALLET_ID) }
        }

    @Test
    fun `GIVEN a failed block refresh WHEN pulled again THEN refresh can complete`() = runTest {
        // Arrange
        var blockRefreshes = 0
        val model = createModel(testScope = this)
        model.blocksRefresh.register {
            blockRefreshes++
            if (blockRefreshes == 1) error("Failed")
        }
        advanceUntilIdle()

        // Act
        model.uiState.value.pullToRefreshConfig.onRefresh(PullToRefreshConfig.ShowRefreshState())
        runCurrent()

        // Assert
        assertThat(model.uiState.value.pullToRefreshConfig.isRefreshing).isFalse()
        coVerify(exactly = 1) { refreshRequisites(USER_WALLET_ID) }

        // Act
        model.uiState.value.pullToRefreshConfig.onRefresh(PullToRefreshConfig.ShowRefreshState())
        runCurrent()

        // Assert
        assertThat(model.uiState.value.pullToRefreshConfig.isRefreshing).isFalse()
        assertThat(blockRefreshes).isEqualTo(2)
        coVerify(exactly = 2) { refreshRequisites(USER_WALLET_ID) }
    }

    @Test
    fun `GIVEN a loaded feed WHEN pulled to refresh THEN the feed is requested again and the indicator waits for it`() =
        runTest {
            // Arrange
            val model = createModel(testScope = this)
            advanceUntilIdle()
            batchState.value = loadedState(eventId = "stale-event")
            advanceUntilIdle()

            // Act
            model.uiState.value.pullToRefreshConfig.onRefresh(PullToRefreshConfig.ShowRefreshState())
            advanceUntilIdle()

            // Assert
            assertThat(actionsPerFeed).hasSize(2)
            assertThat(actionsPerFeed[1]).containsExactly(
                BatchAction.Reload(requestParams = PolymarketEventsListConfig(category = 1)),
            )
            assertThat(model.uiState.value.pullToRefreshConfig.isRefreshing).isTrue()

            // Act
            statePerFeed[1].value = loadedState(eventId = "fresh-event")
            advanceUntilIdle()

            // Assert
            assertThat(model.uiState.value.pullToRefreshConfig.isRefreshing).isFalse()
            assertThat(shownEventIds(model)).containsExactly("fresh-event")
        }

    @Test
    fun `GIVEN a refresh in flight WHEN another category tapped THEN the indicator stops and the new category stays`() =
        runTest {
            // Arrange
            val model = createModel(testScope = this)
            advanceUntilIdle()
            batchState.value = loadedState(eventId = "first-category-event")
            advanceUntilIdle()
            model.uiState.value.pullToRefreshConfig.onRefresh(PullToRefreshConfig.ShowRefreshState())
            advanceUntilIdle()

            // Act
            model.uiState.value.categories.single { it.id == 2 }.onClick()
            advanceUntilIdle()
            statePerFeed[1].value = loadedState(eventId = "refreshed-first-category-event")
            statePerFeed[2].value = loadedState(eventId = "second-category-event")
            advanceUntilIdle()

            // Assert
            assertThat(model.uiState.value.pullToRefreshConfig.isRefreshing).isFalse()
            assertThat(model.uiState.value.selection).isEqualTo(PolymarketEventsListConfig(category = 2))
            assertThat(shownEventIds(model)).containsExactly("second-category-event")
        }

    @Test
    fun `GIVEN the first page in flight WHEN pulled to refresh THEN the feed is not requested again`() = runTest {
        // Arrange
        val model = createModel(testScope = this)
        advanceUntilIdle()

        // Act
        model.uiState.value.pullToRefreshConfig.onRefresh(PullToRefreshConfig.ShowRefreshState())
        advanceUntilIdle()

        // Assert
        assertThat(actionsPerFeed).hasSize(1)
        assertThat(model.uiState.value.pullToRefreshConfig.isRefreshing).isFalse()
    }

    @Test
    fun `GIVEN the first page failed WHEN pulled to refresh THEN the feed is requested again and shown`() = runTest {
        // Arrange
        val model = createModel(testScope = this)
        advanceUntilIdle()
        batchState.value = BatchListState(
            data = emptyList(),
            status = PaginationStatus.InitialLoadingError(throwable = IllegalStateException("boom")),
        )
        advanceUntilIdle()

        // Act
        model.uiState.value.pullToRefreshConfig.onRefresh(PullToRefreshConfig.ShowRefreshState())
        advanceUntilIdle()
        statePerFeed[1].value = loadedState(eventId = "fresh-event")
        advanceUntilIdle()

        // Assert
        assertThat(actionsPerFeed[1]).containsExactly(
            BatchAction.Reload(requestParams = PolymarketEventsListConfig(category = 1)),
        )
        assertThat(model.uiState.value.pullToRefreshConfig.isRefreshing).isFalse()
        assertThat(shownEventIds(model)).containsExactly("fresh-event")
    }

    @Test
    fun `GIVEN categories failed WHEN pulled to refresh THEN they are refetched and the first feed reloads`() =
        runTest {
            // Arrange
            coEvery { getCategoriesUseCase(any()) } returnsMany listOf(
                DataError.NetworkError.NoInternetConnection().left(),
                categories().right(),
            )
            val model = createModel(testScope = this)
            advanceUntilIdle()

            // Act
            model.uiState.value.pullToRefreshConfig.onRefresh(PullToRefreshConfig.ShowRefreshState())
            advanceUntilIdle()

            // Assert
            coVerify(exactly = 2) { getCategoriesUseCase(USER_WALLET_ID) }
            assertThat(model.uiState.value.categories.map { it.id to it.isSelected })
                .containsExactly(1 to true, 2 to false)
                .inOrder()
            assertThat(dispatchedActions).containsExactly(
                BatchAction.Reload(requestParams = PolymarketEventsListConfig(category = 1)),
            )
            assertThat(model.uiState.value.pullToRefreshConfig.isRefreshing).isFalse()
        }

    @Test
    fun `GIVEN an account with a confirmed address WHEN add funds tapped THEN the sheet opens`() =
        runTest {
            // Arrange
            statusFlow.value = activeStatus(depositAddress = DEPOSIT_ADDRESS)
            val model = createModel(testScope = this)
            val slot = FakeSlotHost(model.fundingSheetNavigation)
            advanceUntilIdle()

            // Act
            model.uiState.value.balance.addFunds.onClick()

            // Assert
            assertThat(slot.configuration).isEqualTo(PolymarketFundingSheetConfig.AddFunds)
            model.onDestroy()
        }

    @Test
    fun `GIVEN the address cannot be confirmed WHEN add funds tapped THEN nothing opens and it is reported`() =
        runTest {
            // Arrange
            statusFlow.value = activeStatus(depositAddress = null)
            val model = createModel(testScope = this)
            val slot = FakeSlotHost(model.fundingSheetNavigation)
            advanceUntilIdle()

            // Act
            model.uiState.value.balance.addFunds.onClick()

            // Assert
            assertThat(model.uiState.value.balance.addFunds.isEnabled).isFalse()
            assertThat(slot.configuration).isNull()
            verify { messageSender.send(SnackbarMessage(resourceReference(R.string.common_unknown_error))) }
            model.onDestroy()
        }

    @Test
    fun `GIVEN requisites ready WHEN swap row tapped THEN swap pushed as target in the top-up flow`() = runTest {
        // Arrange
        val model = createModel(testScope = this)
        advanceUntilIdle()
        val route = slot<SwapFeatureEntry>()
        every { router.push(capture(route), any()) } returns Unit

        // Act
        model.onSwapClick()

        // Assert
        assertThat(route.captured.fromCurrencyPosition).isEqualTo(SwapFeatureEntry.CurrencyPosition.TO)
        assertThat(route.captured.accountFlow).isEqualTo(SwapFeatureEntry.AccountFlow.PredictionTopUp)
        assertThat(route.captured.screenSource).isEqualTo(AnalyticsParam.ScreensSources.Predictions.value)
        verify { router.push(any<SwapFeatureEntry>(), any()) }
        model.onDestroy()
    }

    @Test
    fun `GIVEN an active prediction account WHEN withdraw is clicked THEN the swap opens with the collateral as the locked source`() =
        runTest {
            // Arrange
            val model = createModel(testScope = this)
            advanceUntilIdle()
            val route = slot<SwapFeatureEntry>()
            every { router.push(capture(route), any()) } returns Unit

            // Act
            model.uiState.value.balance.withdraw.onClick()

            // Assert
            assertThat(route.captured.userWalletId).isEqualTo(USER_WALLET_ID)
            assertThat(route.captured.fromCryptoCurrency).isEqualTo(COLLATERAL)
            assertThat(route.captured.fromCurrencyPosition).isEqualTo(SwapFeatureEntry.CurrencyPosition.FROM)
            assertThat(route.captured.screenSource).isEqualTo(AnalyticsParam.ScreensSources.Predictions.value)
            assertThat(route.captured.accountFlow).isEqualTo(SwapFeatureEntry.AccountFlow.PredictionWithdraw)
            model.onDestroy()
        }

    @Test
    fun `GIVEN no supported assets WHEN withdraw is clicked THEN nothing opens and the error alert is shown`() = runTest {
        // Arrange
        coEvery { refreshRequisites(USER_WALLET_ID) } returns PolymarketBridgeError.Network.left()
        coEvery { checkWithdrawAvailability(any(), any()) } returns false
        val model = createModel(testScope = this)
        advanceUntilIdle()
        val message = slot<EventMessage>()
        every { messageSender.send(capture(message)) } returns Unit

        // Act
        model.uiState.value.balance.withdraw.onClick()

        // Assert
        verify(exactly = 0) { router.push(any(), any()) }
        assertThat((message.captured as DialogMessage).message)
            .isEqualTo(resourceReference(R.string.prediction_add_funds_error_description))
        model.onDestroy()
    }

    @Test
    fun `GIVEN the deposit address request failed WHEN withdraw is clicked THEN the swap opens`() = runTest {
        // Arrange
        coEvery { refreshRequisites(USER_WALLET_ID) } returns PolymarketBridgeError.Network.left()
        val model = createModel(testScope = this)
        advanceUntilIdle()
        val route = slot<SwapFeatureEntry>()
        every { router.push(capture(route), any()) } returns Unit

        // Act
        model.uiState.value.balance.withdraw.onClick()

        // Assert
        assertThat(model.uiState.value.balance.withdraw.isEnabled).isTrue()
        assertThat(model.uiState.value.balance.withdraw.isDimmed).isFalse()
        assertThat(route.captured.accountFlow).isEqualTo(SwapFeatureEntry.AccountFlow.PredictionWithdraw)
        model.onDestroy()
    }

    @Test
    fun `GIVEN the default target has no minimum WHEN withdraw is clicked THEN the swap opens`() = runTest {
        // Arrange
        coEvery { refreshRequisites(USER_WALLET_ID) } returns REQUISITES_WITHOUT_MINIMUM.right()
        val model = createModel(testScope = this)
        advanceUntilIdle()

        // Act
        model.uiState.value.balance.withdraw.onClick()

        // Assert
        assertThat(model.uiState.value.balance.withdraw.isDimmed).isFalse()
        verify(exactly = 1) { router.push(any<SwapFeatureEntry>(), any()) }
        model.onDestroy()
    }

    @Test
    fun `GIVEN the deposit address request failed and withdraw unavailable WHEN loaded THEN withdraw is dimmed`() =
        runTest {
            // Arrange
            coEvery { refreshRequisites(USER_WALLET_ID) } returns PolymarketBridgeError.Network.left()
            coEvery { checkWithdrawAvailability(any(), any()) } returns false

            // Act
            val model = createModel(testScope = this)
            advanceUntilIdle()

            // Assert
            assertThat(model.uiState.value.balance.withdraw.isDimmed).isTrue()
            model.onDestroy()
        }

    @Test
    fun `GIVEN supported assets failed WHEN the withdraw error is dismissed THEN they are requested again`() =
        runTest {
            // Arrange
            coEvery { refreshRequisites(USER_WALLET_ID) } returns PolymarketBridgeError.Network.left()
            coEvery { checkWithdrawAvailability(any(), any()) } returns false
            val model = createModel(testScope = this)
            advanceUntilIdle()
            val message = slot<EventMessage>()
            every { messageSender.send(capture(message)) } returns Unit
            model.uiState.value.balance.withdraw.onClick()
            coEvery { checkWithdrawAvailability(any(), any()) } returns true

            // Act
            (message.captured as DialogMessage).onDismissRequest()
            advanceUntilIdle()

            // Assert
            coVerify(exactly = 2) { checkWithdrawAvailability(any(), any()) }
            coVerify(exactly = 2) { refreshRequisites(USER_WALLET_ID) }
            assertThat(model.uiState.value.balance.withdraw.isDimmed).isFalse()
            model.onDestroy()
        }

    @Test
    fun `GIVEN the deposit address request failed and no stored deposit address WHEN withdraw is clicked THEN the swap opens`() =
        runTest {
            // Arrange
            coEvery { refreshRequisites(USER_WALLET_ID) } returns PolymarketBridgeError.Network.left()
            statusFlow.value = activeStatus(depositAddress = null)
            val model = createModel(testScope = this)
            advanceUntilIdle()
            val route = slot<SwapFeatureEntry>()
            every { router.push(capture(route), any()) } returns Unit

            // Act
            model.uiState.value.balance.withdraw.onClick()

            // Assert
            coVerify(exactly = 1) { checkWithdrawAvailability(USER_WALLET_ID, activeStatus(depositAddress = null)) }
            assertThat(model.uiState.value.balance.withdraw.isEnabled).isTrue()
            assertThat(model.uiState.value.balance.withdraw.isDimmed).isFalse()
            assertThat(route.captured.fromCryptoCurrency).isEqualTo(COLLATERAL)
            assertThat(route.captured.fromCurrencyPosition).isEqualTo(SwapFeatureEntry.CurrencyPosition.FROM)
            assertThat(route.captured.accountFlow).isEqualTo(SwapFeatureEntry.AccountFlow.PredictionWithdraw)
            model.onDestroy()
        }

    @Test
    fun `GIVEN withdraw unavailable WHEN a pull refresh fails the requisites again THEN withdraw is checked again`() =
        runTest {
            // Arrange
            coEvery { refreshRequisites(USER_WALLET_ID) } returns PolymarketBridgeError.Network.left()
            coEvery { checkWithdrawAvailability(any(), any()) } returnsMany listOf(false, true)
            val model = createModel(testScope = this)
            advanceUntilIdle()

            // Act
            model.uiState.value.pullToRefreshConfig.onRefresh(PullToRefreshConfig.ShowRefreshState())
            advanceUntilIdle()

            // Assert
            coVerify(exactly = 2) { checkWithdrawAvailability(any(), any()) }
            assertThat(model.uiState.value.balance.withdraw.isDimmed).isFalse()
            model.onDestroy()
        }

    @Test
    fun `GIVEN requisites ready and the bridge refuses withdraw WHEN loaded THEN withdraw is dimmed`() = runTest {
        // Arrange
        coEvery { checkWithdrawAvailability(any(), any()) } returns false
        val model = createModel(testScope = this)

        // Act
        advanceUntilIdle()

        // Assert
        coVerify(exactly = 1) { checkWithdrawAvailability(any(), any()) }
        assertThat(model.uiState.value.balance.withdraw.isDimmed).isTrue()
        model.onDestroy()
    }

    @Test
    fun `GIVEN the deposit address request hangs WHEN loaded THEN withdraw opens`() = runTest {
        // Arrange
        coEvery { refreshRequisites(USER_WALLET_ID) } coAnswers { awaitCancellation() }
        statusFlow.value = activeStatus(depositAddress = null)
        val model = createModel(testScope = this)
        runCurrent()

        // Act
        model.uiState.value.balance.withdraw.onClick()

        // Assert
        assertThat(model.uiState.value.balance.withdraw.isEnabled).isTrue()
        assertThat(model.uiState.value.balance.withdraw.isDimmed).isFalse()
        verify(exactly = 1) { router.push(any<SwapFeatureEntry>(), any()) }
        model.onDestroy()
    }

    @Test
    fun `GIVEN requisites ready WHEN a pull refresh finds the bridge refusing withdraw THEN withdraw is dimmed`() =
        runTest {
            // Arrange
            coEvery { checkWithdrawAvailability(any(), any()) } returnsMany listOf(true, false)
            val model = createModel(testScope = this)
            advanceUntilIdle()

            // Act
            model.uiState.value.pullToRefreshConfig.onRefresh(PullToRefreshConfig.ShowRefreshState())
            advanceUntilIdle()

            // Assert
            coVerify(exactly = 2) { checkWithdrawAvailability(any(), any()) }
            assertThat(model.uiState.value.balance.addFunds.isDimmed).isFalse()
            assertThat(model.uiState.value.balance.withdraw.isDimmed).isTrue()
            model.onDestroy()
        }

    @Test
    fun `GIVEN requisites ready WHEN the screen resumes and the bridge refuses withdraw THEN withdraw is dimmed`() =
        runTest {
            // Arrange
            coEvery { checkWithdrawAvailability(any(), any()) } returnsMany listOf(true, false)
            val model = createModel(testScope = this)
            advanceUntilIdle()

            // Act
            model.onResume()
            runCurrent()

            // Assert
            coVerify(exactly = 2) { checkWithdrawAvailability(any(), any()) }
            assertThat(model.uiState.value.balance.withdraw.isDimmed).isTrue()
            model.onDestroy()
        }

    @Test
    fun `GIVEN funds are awaited WHEN state observed THEN awaiting funds banner shown and hidden with it`() =
        runTest {
            // Arrange
            val model = createModel(testScope = this)
            advanceUntilIdle()

            // Act
            awaitingFundsFlow.value = true
            advanceUntilIdle()
            val whileOpen = model.uiState.value.isAwaitingFunds
            awaitingFundsFlow.value = false
            advanceUntilIdle()

            // Assert
            assertThat(whileOpen).isTrue()
            assertThat(model.uiState.value.isAwaitingFunds).isFalse()
            model.onDestroy()
        }

    @Test
    fun `GIVEN requisites ready WHEN receive row tapped THEN limits notification states the minimum`() = runTest {
        // Arrange
        val model = createModel(testScope = this)
        val host = FakeSlotHost(model.fundingSheetNavigation)
        advanceUntilIdle()

        // Act
        model.onReceiveClick()

        // Assert
        val config = (host.configuration as PolymarketFundingSheetConfig.Receive).config
        assertThat(config.receiveAddress.single().value).isEqualTo(REQUISITES_ADDRESS)
        assertThat(config.tokenReceiveNotification.single().formatArgs).containsExactly("$2")
        model.onDestroy()
    }

    @Test
    fun `GIVEN phase two WHEN receive row tapped THEN the network is chosen before an address is shown`() = runTest {
        // Arrange
        val model = createModel(testScope = this, isPhaseTwoEnabled = true)
        val host = FakeSlotHost(model.fundingSheetNavigation)
        advanceUntilIdle()

        // Act
        model.onReceiveClick()

        // Assert
        val configs = (host.configuration as PolymarketFundingSheetConfig.ChooseNetwork).receiveConfigs
        assertThat(configs.map { it.receiveAddress.single().value }).containsExactly(REQUISITES_ADDRESS)
        model.onDestroy()
    }

    @Test
    fun `GIVEN receive replaced the sheet WHEN the add funds sheet reports its exit THEN receive stays open`() =
        runTest {
            // Arrange
            val model = createModel(testScope = this)
            val host = FakeSlotHost(model.fundingSheetNavigation)
            advanceUntilIdle()
            model.onReceiveClick()

            // Act
            model.onDismissAddFunds()

            // Assert
            assertThat(host.configuration).isInstanceOf(PolymarketFundingSheetConfig.Receive::class.java)
            model.onDestroy()
        }

    @Test
    fun `GIVEN requisites ready WHEN add funds clicked THEN no request is made`() = runTest {
        // Arrange
        val model = createModel(testScope = this)
        advanceUntilIdle()
        clearMocks(refreshRequisites, answers = false, recordedCalls = true, verificationMarks = true)

        // Act
        model.uiState.value.balance.addFunds.onClick()
        advanceUntilIdle()

        // Assert
        coVerify(exactly = 0) { refreshRequisites(any()) }
        model.onDestroy()
    }

    @Test
    fun `GIVEN a failed prefetch WHEN the screen opens THEN add funds is dimmed but tappable`() = runTest {
        // Arrange
        coEvery { refreshRequisites(USER_WALLET_ID) } returns PolymarketBridgeError.Network.left()

        // Act
        val model = createModel(testScope = this)
        advanceUntilIdle()

        // Assert
        assertThat(model.uiState.value.balance.addFunds.isEnabled).isTrue()
        assertThat(model.uiState.value.balance.addFunds.isDimmed).isTrue()
        model.onDestroy()
    }

    @Test
    fun `GIVEN a blocked region WHEN outcome clicked THEN the restriction is explained AND no order opens`() = runTest {
        // Arrange
        coEvery { checkGeoblock() } returns PolymarketGeoblock.BLOCKED.right()
        coEvery { getCategoriesUseCase(any()) } returns categories().right()
        val model = createModel(testScope = this)
        advanceUntilIdle()
        batchState.value = BatchListState(
            data = listOf(Batch(key = 0, data = batchOf(createEvent()))),
            status = PaginationStatus.Paginating(lastResult = successResult(last = true)),
        )
        advanceUntilIdle()
        val message = slot<EventMessage>()
        every { messageSender.send(capture(message)) } returns Unit

        // Act
        (model.uiState.value.content as PolymarketFeedContentUM.Content)
            .events.single()
            .rows.single()
            .outcomes.single()
            .onClick()

        // Assert
        verify(exactly = 0) { router.push(any<PolymarketRoute.PlacePrediction>(), any()) }
        assertThat((message.captured as ModalMessage).messageModalUM.content)
            .isEqualTo(regionRestrictionsMessage().messageModalUM.content)
        model.onDestroy()
    }

    @Test
    fun `GIVEN a failed prefetch WHEN add funds clicked THEN nothing opens and the error alert is shown`() = runTest {
        // Arrange
        coEvery { refreshRequisites(USER_WALLET_ID) } returns PolymarketBridgeError.Network.left()
        val model = createModel(testScope = this)
        val slot = FakeSlotHost(model.fundingSheetNavigation)
        advanceUntilIdle()
        val message = slot<EventMessage>()
        every { messageSender.send(capture(message)) } returns Unit

        // Act
        model.uiState.value.balance.addFunds.onClick()

        // Assert
        assertThat(slot.configuration).isNull()
        assertThat((message.captured as DialogMessage).message)
            .isEqualTo(resourceReference(R.string.prediction_add_funds_error_description))
        model.onDestroy()
    }

    @Test
    fun `GIVEN a failed prefetch WHEN add funds clicked THEN no request is made`() = runTest {
        // Arrange
        coEvery { refreshRequisites(USER_WALLET_ID) } returns PolymarketBridgeError.Network.left()
        val model = createModel(testScope = this)
        advanceUntilIdle()

        // Act
        model.uiState.value.balance.addFunds.onClick()
        advanceUntilIdle()

        // Assert
        coVerify(exactly = 1) { refreshRequisites(USER_WALLET_ID) }
        model.onDestroy()
    }

    @Test
    fun `GIVEN a failed prefetch WHEN the add funds error is dismissed THEN requisites are requested again`() =
        runTest {
            // Arrange
            coEvery { refreshRequisites(USER_WALLET_ID) } returns PolymarketBridgeError.Network.left()
            val model = createModel(testScope = this)
            advanceUntilIdle()
            val message = slot<EventMessage>()
            every { messageSender.send(capture(message)) } returns Unit
            model.uiState.value.balance.addFunds.onClick()

            // Act
            (message.captured as DialogMessage).onDismissRequest()
            advanceUntilIdle()

            // Assert
            coVerify(exactly = 2) { refreshRequisites(USER_WALLET_ID) }
            model.onDestroy()
        }

    @Test
    fun `GIVEN a failed prefetch WHEN the withdraw error is dismissed THEN requisites are requested again`() =
        runTest {
            // Arrange
            coEvery { checkWithdrawAvailability(any(), any()) } returns false
            coEvery { refreshRequisites(USER_WALLET_ID) } returns PolymarketBridgeError.Network.left()
            val model = createModel(testScope = this)
            advanceUntilIdle()
            val message = slot<EventMessage>()
            every { messageSender.send(capture(message)) } returns Unit
            model.uiState.value.balance.withdraw.onClick()

            // Act
            (message.captured as DialogMessage).onDismissRequest()
            advanceUntilIdle()

            // Assert
            coVerify(exactly = 2) { refreshRequisites(USER_WALLET_ID) }
            model.onDestroy()
        }

    @Test
    fun `GIVEN a successful prefetch WHEN pulled to refresh THEN requisites are requested again`() = runTest {
        // Arrange
        val model = createModel(testScope = this)
        advanceUntilIdle()

        // Act
        model.uiState.value.pullToRefreshConfig.onRefresh(PullToRefreshConfig.ShowRefreshState())
        advanceUntilIdle()

        // Assert
        coVerify(exactly = 2) { refreshRequisites(USER_WALLET_ID) }
        assertThat(model.uiState.value.balance.addFunds.isEnabled).isTrue()
        assertThat(model.uiState.value.balance.addFunds.isDimmed).isFalse()
        model.onDestroy()
    }

    @Test
    fun `GIVEN a failed prefetch WHEN pulled to refresh and the bridge recovers THEN add funds is enabled`() =
        runTest {
            // Arrange
            coEvery { refreshRequisites(USER_WALLET_ID) } returnsMany listOf(
                PolymarketBridgeError.Network.left(),
                REQUISITES.right(),
            )
            val model = createModel(testScope = this)
            advanceUntilIdle()

            // Act
            model.uiState.value.pullToRefreshConfig.onRefresh(PullToRefreshConfig.ShowRefreshState())
            advanceUntilIdle()

            // Assert
            coVerify(exactly = 2) { refreshRequisites(USER_WALLET_ID) }
            assertThat(model.uiState.value.balance.addFunds.isEnabled).isTrue()
            assertThat(model.uiState.value.balance.addFunds.isDimmed).isFalse()
            model.onDestroy()
        }

    @Test
    fun `GIVEN a successful prefetch WHEN a pull refresh fails THEN add funds and withdraw are dimmed`() = runTest {
        // Arrange
        coEvery { checkWithdrawAvailability(any(), any()) } returns false
        coEvery { refreshRequisites(USER_WALLET_ID) } returnsMany listOf(
            REQUISITES.right(),
            PolymarketBridgeError.Network.left(),
        )
        val model = createModel(testScope = this)
        advanceUntilIdle()

        // Act
        model.uiState.value.pullToRefreshConfig.onRefresh(PullToRefreshConfig.ShowRefreshState())
        advanceUntilIdle()

        // Assert
        coVerify(exactly = 2) { refreshRequisites(USER_WALLET_ID) }
        val balance = model.uiState.value.balance
        assertThat(balance.addFunds.isEnabled).isTrue()
        assertThat(balance.addFunds.isDimmed).isTrue()
        assertThat(balance.withdraw.isEnabled).isTrue()
        assertThat(balance.withdraw.isDimmed).isTrue()
        model.onDestroy()
    }

    @Test
    fun `GIVEN a successful prefetch WHEN a pull refresh fails and withdraw is clicked THEN nothing opens and the error alert is shown`() =
        runTest {
            // Arrange
            coEvery { checkWithdrawAvailability(any(), any()) } returns false
            coEvery { refreshRequisites(USER_WALLET_ID) } returnsMany listOf(
                REQUISITES.right(),
                PolymarketBridgeError.Network.left(),
            )
            val model = createModel(testScope = this)
            advanceUntilIdle()
            model.uiState.value.pullToRefreshConfig.onRefresh(PullToRefreshConfig.ShowRefreshState())
            advanceUntilIdle()
            val message = slot<EventMessage>()
            every { messageSender.send(capture(message)) } returns Unit

            // Act
            model.uiState.value.balance.withdraw.onClick()

            // Assert
            verify(exactly = 0) { router.push(any(), any()) }
            assertThat((message.captured as DialogMessage).message)
                .isEqualTo(resourceReference(R.string.prediction_add_funds_error_description))
            model.onDestroy()
        }

    @Test
    fun `GIVEN a pull refresh failed after a successful prefetch WHEN the error is dismissed and the bridge recovers THEN withdraw is ready again`() =
        runTest {
            // Arrange
            coEvery { checkWithdrawAvailability(any(), any()) } returns false
            coEvery { refreshRequisites(USER_WALLET_ID) } returnsMany listOf(
                REQUISITES.right(),
                PolymarketBridgeError.Network.left(),
                REQUISITES.right(),
            )
            val model = createModel(testScope = this)
            advanceUntilIdle()
            model.uiState.value.pullToRefreshConfig.onRefresh(PullToRefreshConfig.ShowRefreshState())
            advanceUntilIdle()
            val message = slot<EventMessage>()
            every { messageSender.send(capture(message)) } returns Unit
            model.uiState.value.balance.withdraw.onClick()
            coEvery { checkWithdrawAvailability(any(), any()) } returns true

            // Act
            (message.captured as DialogMessage).onDismissRequest()
            advanceUntilIdle()

            // Assert
            coVerify(exactly = 3) { refreshRequisites(USER_WALLET_ID) }
            assertThat(model.uiState.value.balance.withdraw.isEnabled).isTrue()
            assertThat(model.uiState.value.balance.withdraw.isDimmed).isFalse()
            model.onDestroy()
        }

    @Test
    fun `GIVEN the first prefetch is still in flight WHEN a pull refresh succeeds first THEN the stale failure is dropped`() =
        runTest {
            // Arrange
            val prefetchHangs = CompletableDeferred<Unit>()
            var calls = 0
            coEvery { refreshRequisites(USER_WALLET_ID) } coAnswers {
                if (++calls == 1) {
                    prefetchHangs.await()
                    PolymarketBridgeError.Network.left()
                } else {
                    REQUISITES.right()
                }
            }
            val model = createModel(testScope = this)
            advanceUntilIdle()

            // Act
            model.uiState.value.pullToRefreshConfig.onRefresh(PullToRefreshConfig.ShowRefreshState())
            advanceUntilIdle()
            prefetchHangs.complete(Unit)
            advanceUntilIdle()

            // Assert
            assertThat(model.uiState.value.balance.addFunds.isDimmed).isFalse()
            assertThat(model.uiState.value.balance.addFunds.isEnabled).isTrue()
            model.onDestroy()
        }

    @Test
    fun `GIVEN a slow account status fetch WHEN pulled to refresh THEN requisites are requested after it`() = runTest {
        // Arrange
        val model = createModel(testScope = this)
        advanceUntilIdle()
        coEvery { accountStatusFetcher(any()) } coAnswers {
            delay(STATUS_FETCH_MS)
            Unit.right()
        }
        var requisitesRequestedAt = -1L
        coEvery { refreshRequisites(USER_WALLET_ID) } coAnswers {
            requisitesRequestedAt = testScheduler.currentTime
            REQUISITES.right()
        }

        // Act
        model.uiState.value.pullToRefreshConfig.onRefresh(PullToRefreshConfig.ShowRefreshState())
        advanceUntilIdle()

        // Assert
        assertThat(requisitesRequestedAt).isEqualTo(STATUS_FETCH_MS)
        model.onDestroy()
    }

    @Test
    fun `GIVEN a refresh is still in flight from ready WHEN observed THEN add funds stays enabled`() = runTest {
        // Arrange
        val refreshHangs = CompletableDeferred<Unit>()
        var calls = 0
        coEvery { refreshRequisites(USER_WALLET_ID) } coAnswers {
            calls++
            if (calls == 1) REQUISITES.right() else { refreshHangs.await(); REQUISITES.right() }
        }
        val model = createModel(testScope = this)
        advanceUntilIdle()

        // Act
        model.uiState.value.pullToRefreshConfig.onRefresh(PullToRefreshConfig.ShowRefreshState())
        runCurrent()

        // Assert
        assertThat(model.uiState.value.balance.addFunds.isEnabled).isTrue()
        assertThat(model.uiState.value.balance.addFunds.isDimmed).isFalse()
        model.onDestroy()
    }

    @Test
    fun `GIVEN the account is active WHEN the screen opens THEN requisites are prefetched once`() = runTest {
        // Arrange
        val model = createModel(testScope = this)

        // Act
        advanceUntilIdle()

        // Assert
        coVerify(exactly = 1) { refreshRequisites(USER_WALLET_ID) }
        model.onDestroy()
    }

    @Test
    fun `GIVEN the account is not active WHEN the screen opens THEN nothing is prefetched`() = runTest {
        // Arrange
        statusFlow.value = PredictionAccountStatusValue.Loading
        val model = createModel(testScope = this)

        // Act
        advanceUntilIdle()

        // Assert
        coVerify(exactly = 0) { refreshRequisites(any()) }
        model.onDestroy()
    }

    @Test
    fun `GIVEN a failed prefetch WHEN the screen resumes THEN it is retried`() = runTest {
        // Arrange
        coEvery { refreshRequisites(USER_WALLET_ID) } returns PolymarketBridgeError.Network.left()
        val model = createModel(testScope = this)
        advanceUntilIdle()

        // Act
        model.onResume()
        runCurrent()
        model.onDestroy()

        // Assert
        coVerify(exactly = 2) { refreshRequisites(USER_WALLET_ID) }
    }

    @Test
    fun `GIVEN withdraw unavailable WHEN the screen resumes THEN withdraw is checked again`() = runTest {
        // Arrange
        coEvery { refreshRequisites(USER_WALLET_ID) } returns PolymarketBridgeError.Network.left()
        coEvery { checkWithdrawAvailability(any(), any()) } returnsMany listOf(false, true)
        val model = createModel(testScope = this)
        advanceUntilIdle()

        // Act
        model.onResume()
        runCurrent()

        // Assert
        coVerify(exactly = 2) { checkWithdrawAvailability(any(), any()) }
        assertThat(model.uiState.value.balance.withdraw.isDimmed).isFalse()
        model.onDestroy()
    }

    @Test
    fun `GIVEN withdraw available WHEN a resume recheck is in flight THEN withdraw stays enabled and opens`() = runTest {
        // Arrange
        coEvery { refreshRequisites(USER_WALLET_ID) } returns PolymarketBridgeError.Network.left()
        val model = createModel(testScope = this)
        advanceUntilIdle()
        coEvery { checkWithdrawAvailability(any(), any()) } coAnswers { CompletableDeferred<Boolean>().await() }

        // Act
        model.onResume()
        runCurrent()
        model.uiState.value.balance.withdraw.onClick()

        // Assert
        assertThat(model.uiState.value.balance.withdraw.isEnabled).isTrue()
        assertThat(model.uiState.value.balance.withdraw.isDimmed).isFalse()
        verify(exactly = 1) { router.push(any<SwapFeatureEntry>(), any()) }
        model.onDestroy()
    }

    @Test
    fun `GIVEN a successful prefetch WHEN a pull refresh fails THEN withdraw is checked again once`() = runTest {
        // Arrange
        coEvery { refreshRequisites(USER_WALLET_ID) } returnsMany listOf(
            REQUISITES.right(),
            PolymarketBridgeError.Network.left(),
        )
        val model = createModel(testScope = this)
        advanceUntilIdle()

        // Act
        model.uiState.value.pullToRefreshConfig.onRefresh(PullToRefreshConfig.ShowRefreshState())
        advanceUntilIdle()

        // Assert
        coVerify(exactly = 2) { checkWithdrawAvailability(any(), any()) }
        model.onDestroy()
    }

    @Test
    fun `GIVEN a retry is still in flight WHEN the screen resumes again THEN it is not repeated`() = runTest {
        // Arrange
        val retryHangs = CompletableDeferred<Unit>()
        var calls = 0
        coEvery { refreshRequisites(USER_WALLET_ID) } coAnswers {
            calls++
            if (calls == 1) {
                PolymarketBridgeError.Network.left()
            } else {
                retryHangs.await()
                REQUISITES.right()
            }
        }
        val model = createModel(testScope = this)
        advanceUntilIdle()

        // Act
        model.onResume()
        runCurrent()
        model.onResume()
        runCurrent()
        model.onDestroy()

        // Assert
        coVerify(exactly = 2) { refreshRequisites(USER_WALLET_ID) }
    }

    @Test
    fun `GIVEN requisites without a default target WHEN the screen opens THEN add funds is dimmed`() = runTest {
        // Arrange
        coEvery { refreshRequisites(USER_WALLET_ID) } returns REQUISITES_WITHOUT_DEFAULT.right()

        // Act
        val model = createModel(testScope = this)
        advanceUntilIdle()

        // Assert
        assertThat(model.uiState.value.balance.addFunds.isEnabled).isTrue()
        assertThat(model.uiState.value.balance.addFunds.isDimmed).isTrue()
        model.onDestroy()
    }

    @Test
    fun `GIVEN the default target has no minimum WHEN add funds clicked THEN the error alert is shown`() = runTest {
        // Arrange
        coEvery { refreshRequisites(USER_WALLET_ID) } returns REQUISITES_WITHOUT_MINIMUM.right()
        val model = createModel(testScope = this)
        val slot = FakeSlotHost(model.fundingSheetNavigation)
        advanceUntilIdle()
        val message = slot<EventMessage>()
        every { messageSender.send(capture(message)) } returns Unit

        // Act
        model.uiState.value.balance.addFunds.onClick()

        // Assert
        assertThat(model.uiState.value.balance.addFunds.isDimmed).isTrue()
        assertThat(slot.configuration).isNull()
        assertThat((message.captured as DialogMessage).message)
            .isEqualTo(resourceReference(R.string.prediction_add_funds_error_description))
        model.onDestroy()
    }

    @Test
    fun `GIVEN requisites without a default target WHEN the screen resumes THEN they are retried`() = runTest {
        // Arrange
        coEvery { refreshRequisites(USER_WALLET_ID) } returns REQUISITES_WITHOUT_DEFAULT.right()
        val model = createModel(testScope = this)
        advanceUntilIdle()

        // Act
        model.onResume()
        runCurrent()
        model.onDestroy()

        // Assert
        coVerify(exactly = 2) { refreshRequisites(USER_WALLET_ID) }
    }

    @Test
    fun `GIVEN the first prefetch is still in flight WHEN the screen resumes THEN it is not repeated`() = runTest {
        // Arrange
        val neverCompletes = CompletableDeferred<Unit>()
        coEvery { refreshRequisites(USER_WALLET_ID) } coAnswers {
            neverCompletes.await()
            REQUISITES.right()
        }
        val model = createModel(testScope = this)
        advanceUntilIdle()

        // Act
        model.onResume()
        runCurrent()
        model.onDestroy()

        // Assert
        coVerify(exactly = 1) { refreshRequisites(USER_WALLET_ID) }
    }

    @Test
    fun `GIVEN a failed prefetch WHEN the account status emits again THEN it is not prefetched again`() = runTest {
        // Arrange
        coEvery { refreshRequisites(USER_WALLET_ID) } returns PolymarketBridgeError.Network.left()
        val model = createModel(testScope = this)
        advanceUntilIdle()

        // Act
        statusFlow.value = activeStatus(depositAddress = DEPOSIT_ADDRESS, balance = "99.5")
        advanceUntilIdle()

        // Assert
        coVerify(exactly = 1) { refreshRequisites(USER_WALLET_ID) }
        model.onDestroy()
    }

    @Test
    fun `GIVEN a successful prefetch WHEN the screen resumes THEN it is not repeated`() = runTest {
        // Arrange
        val model = createModel(testScope = this)
        advanceUntilIdle()

        // Act
        model.onResume()
        runCurrent()
        model.onDestroy()

        // Assert
        coVerify(exactly = 1) { refreshRequisites(USER_WALLET_ID) }
    }

    @Test
    fun `GIVEN screen resumed WHEN paused THEN balance poll subscription is released`() = runTest {
        // Arrange
        val subscribers = MutableStateFlow(0)
        every { balancePoller.subscribe(USER_WALLET_ID) } returns flow {
            subscribers.update { it + 1 }
            try {
                awaitCancellation()
            } finally {
                subscribers.update { it - 1 }
            }
        }
        val model = createModel(testScope = this)
        advanceUntilIdle()

        // Act
        model.onResume()
        runCurrent()
        val whileResumed = subscribers.value
        model.onPause()
        runCurrent()

        // Assert
        assertThat(whileResumed).isEqualTo(1)
        assertThat(subscribers.value).isEqualTo(0)
        model.onDestroy()
    }

    @Test
    fun `GIVEN balances shown WHEN the user hides them THEN the state is marked hidden`() = runTest {
        // Arrange
        isBalanceHidden.value = false
        val model = createModel(testScope = this)
        advanceUntilIdle()
        val wasHidden = model.uiState.value.isBalanceHidden

        // Act
        isBalanceHidden.value = true
        advanceUntilIdle()

        // Assert
        assertThat(wasHidden).isFalse()
        assertThat(model.uiState.value.isBalanceHidden).isTrue()
    }

    @Test
    fun `GIVEN a known positions value WHEN the balance label is tapped THEN the header switches to total`() = runTest {
        // Arrange
        statusFlow.value = activeStatus(depositAddress = DEPOSIT_ADDRESS, positions = positions(amount = "2.5"))
        val model = createModel(testScope = this)
        advanceUntilIdle()

        // Act
        model.uiState.value.balance.onSwitchClick()
        advanceUntilIdle()

        // Assert
        assertThat(model.uiState.value.balance.label)
            .isEqualTo(resourceReference(R.string.prediction_main_total_balance))
        assertThat(model.uiState.value.balance.balance.plainText()).isEqualTo("$15.00")
    }

    @Test
    fun `GIVEN the header shows total WHEN the label is tapped again THEN it switches back to available`() = runTest {
        // Arrange
        statusFlow.value = activeStatus(depositAddress = DEPOSIT_ADDRESS, positions = positions(amount = "2.5"))
        val model = createModel(testScope = this)
        advanceUntilIdle()
        model.uiState.value.balance.onSwitchClick()
        advanceUntilIdle()

        // Act
        model.uiState.value.balance.onSwitchClick()
        advanceUntilIdle()

        // Assert
        assertThat(model.uiState.value.balance.label)
            .isEqualTo(resourceReference(R.string.prediction_main_available_balance))
        assertThat(model.uiState.value.balance.balance.plainText()).isEqualTo("$12.50")
    }

    @Test
    fun `GIVEN the header shows total WHEN the positions value is gone THEN it falls back to available`() =
        runTest {
            // Arrange
            statusFlow.value = activeStatus(depositAddress = DEPOSIT_ADDRESS, positions = positions(amount = "2.5"))
            val model = createModel(testScope = this)
            advanceUntilIdle()
            model.uiState.value.balance.onSwitchClick()
            advanceUntilIdle()

            // Act
            statusFlow.value = activeStatus(depositAddress = DEPOSIT_ADDRESS)
            advanceUntilIdle()

            // Assert
            assertThat(model.uiState.value.balance.label)
                .isEqualTo(resourceReference(R.string.prediction_main_available_balance))
            assertThat(model.uiState.value.balance.isSwitchEnabled).isFalse()
        }

    @Test
    fun `GIVEN the positions value was lost and returns WHEN the header shows total THEN total comes back`() =
        runTest {
            // Arrange
            statusFlow.value = activeStatus(depositAddress = DEPOSIT_ADDRESS, positions = positions(amount = "2.5"))
            val model = createModel(testScope = this)
            advanceUntilIdle()
            model.uiState.value.balance.onSwitchClick()
            advanceUntilIdle()
            statusFlow.value = activeStatus(depositAddress = DEPOSIT_ADDRESS)
            advanceUntilIdle()

            // Act
            statusFlow.value = activeStatus(depositAddress = DEPOSIT_ADDRESS, positions = positions(amount = "3"))
            advanceUntilIdle()

            // Assert
            assertThat(model.uiState.value.balance.label)
                .isEqualTo(resourceReference(R.string.prediction_main_total_balance))
            assertThat(model.uiState.value.balance.balance.plainText()).isEqualTo("$15.50")
        }

    @Test
    fun `GIVEN D2 enabled WHEN visible quotes arrive THEN the model renders them and releases subscriptions on pause`() = runTest {
        // Arrange
        val event = createPolymarketEvent(isLive = true)
        val outcome = event.markets.single().outcomes.single()
        batchState.value = BatchListState(
            data = listOf(Batch(0, PolymarketEventsBatch(listOf(event), requestCursor = null))),
            status = PaginationStatus.EndOfPagination,
        )
        val model = createModel(this, isPhaseTwoEnabled = true)
        runCurrent()
        model.onVisibleEventsChange(setOf(event.id))
        model.onResume()
        runCurrent()

        // Act
        liveQuotes.value = mapOf(outcome.assetId to PolymarketLiveQuote(
            assetId = outcome.assetId, bestAsk = BigDecimal("0.55"), status = PolymarketLiveQuote.Status.LIVE,
        ))
        advanceTimeBy(300)
        runCurrent()
        val content = model.uiState.value.content as PolymarketFeedContentUM.Content
        model.onPause()
        runCurrent()

        // Assert
        assertThat(content.events.single().rows.single().outcomes.single().price).isEqualTo(stringReference("55¢"))
        assertThat(liveQuotes.subscriptionCount.value).isEqualTo(0)
        verify(exactly = 1) { observeSports(any(), any()) }
    }

    @ParameterizedTest
    @ValueSource(booleans = [true, false])
    fun `GIVEN phase two in the opposite state WHEN a live event is on screen THEN scores and quotes follow sports alone`(
        isSportsEnabled: Boolean,
    ) = runTest {
        // Arrange
        val event = createPolymarketEvent(isLive = true)
        val outcome = event.markets.single().outcomes.single()
        batchState.value = BatchListState(
            data = listOf(Batch(0, PolymarketEventsBatch(listOf(event), requestCursor = null))),
            status = PaginationStatus.EndOfPagination,
        )
        val model = createModel(this, isPhaseTwoEnabled = !isSportsEnabled, isSportsEnabled = isSportsEnabled)
        runCurrent()
        model.onVisibleEventsChange(setOf(event.id))
        model.onResume()
        runCurrent()

        // Act
        liveQuotes.value = mapOf(outcome.assetId to PolymarketLiveQuote(
            assetId = outcome.assetId, bestAsk = BigDecimal("0.55"), status = PolymarketLiveQuote.Status.LIVE,
        ))
        advanceTimeBy(300)
        runCurrent()
        val content = model.uiState.value.content as PolymarketFeedContentUM.Content
        val quoteSubscriptions = liveQuotes.subscriptionCount.value
        model.onPause()
        runCurrent()

        // Assert
        val isLivePriceShown = content.events.single().rows.single().outcomes.single().price == stringReference("55¢")
        assertThat(isLivePriceShown).isEqualTo(isSportsEnabled)
        assertThat(quoteSubscriptions).isEqualTo(if (isSportsEnabled) 1 else 0)
        verify(exactly = if (isSportsEnabled) 1 else 0) { observeSports(any(), any()) }
    }

    private fun positions(amount: String) = PredictionPositionsValue.Known(amount = BigDecimal(amount), source = StatusSource.ACTUAL)

    private fun activeStatus(
        depositAddress: String?,
        balance: String = "12.5",
        positions: PredictionPositionsValue = PredictionPositionsValue.Unknown,
    ) = PredictionAccountStatusValue.Active(
        source = StatusSource.ACTUAL,
        balance = BigDecimal(balance),
        fiatRate = BigDecimal.ONE,
        depositCurrency = COLLATERAL,
        depositAddress = depositAddress,
        positions = positions,
    )

    @Test
    fun `GIVEN D2 and subcategories WHEN Sports is loaded THEN All and subcategories are shown without filters`() =
        runTest {
            // Arrange
            val categories = sportsCategories().map { category ->
                if (category.id == 6) {
                    category.copy(filters = listOf(PolymarketCategoryFilter.Props, PolymarketCategoryFilter.Games))
                } else {
                    category
                }
            }
            coEvery { getCategoriesUseCase(any()) } returns categories.right()

            // Act
            val model = createModel(this, isPhaseTwoEnabled = true)
            advanceUntilIdle()

            // Assert
            assertThat(model.uiState.value.subcategories.map { it.id }).containsExactly(6, 16, 14).inOrder()
            assertThat(model.uiState.value.subcategories.map { it.label }).containsExactly(
                resourceReference(R.string.common_all),
                stringReference("prediction_category_basketball"),
                stringReference("prediction_category_soccer"),
            ).inOrder()
            assertThat(model.uiState.value.subcategories.all { it.icon == null }).isTrue()
            assertThat(model.uiState.value.subcategories.map { it.isSelected }).containsExactly(true, false, false)
                .inOrder()
            assertThat(model.uiState.value.onSeeAllClick).isNotNull()
            assertThat(model.uiState.value.selection).isEqualTo(PolymarketEventsListConfig(category = 6))
            assertThat(dispatchedActions).containsExactly(
                BatchAction.Reload(requestParams = PolymarketEventsListConfig(category = 6)),
            )
        }

    @ParameterizedTest
    @ValueSource(booleans = [true, false])
    fun `GIVEN sports opposite to phase two WHEN Sports loads THEN subcategories and See all follow phase two`(
        isPhaseTwoEnabled: Boolean,
    ) = runTest {
        // Arrange
        coEvery { getCategoriesUseCase(any()) } returns sportsCategories().right()

        // Act
        val model = createModel(this, isPhaseTwoEnabled = isPhaseTwoEnabled, isSportsEnabled = !isPhaseTwoEnabled)
        advanceUntilIdle()

        // Assert
        assertThat(model.uiState.value.subcategories.isNotEmpty()).isEqualTo(isPhaseTwoEnabled)
        assertThat(model.uiState.value.onSeeAllClick != null).isEqualTo(isPhaseTwoEnabled)
    }

    @Test
    fun `GIVEN D2 off and sports subcategories WHEN loaded THEN no subcategories or filters appear`() = runTest {
        // Arrange
        coEvery { getCategoriesUseCase(any()) } returns sportsCategories().right()

        // Act
        val model = createModel(this)
        advanceUntilIdle()

        // Assert
        assertThat(model.uiState.value.subcategories).isEmpty()
        assertThat(model.uiState.value.onSeeAllClick).isNull()
        assertThat(model.uiState.value.categories.map { it.id }).containsExactly(6, 10, 2).inOrder()
        assertThat(dispatchedActions).containsExactly(
            BatchAction.Reload(requestParams = PolymarketEventsListConfig(category = 6)),
        )
    }

    @Test
    fun `GIVEN subcategory selected WHEN switching category THEN All resets and old callbacks are ignored`() = runTest {
        // Arrange
        coEvery { getCategoriesUseCase(any()) } returns sportsCategories().right()
        val model = createModel(this, isPhaseTwoEnabled = true)
        advanceUntilIdle()
        val soccerClick = model.uiState.value.subcategories.single { it.id == 14 }.onClick
        val allClick = model.uiState.value.subcategories.single { it.id == 6 }.onClick
        soccerClick()
        advanceUntilIdle()

        // Act
        model.uiState.value.categories.single { it.id == 10 }.onClick()
        advanceUntilIdle()
        soccerClick()
        allClick()
        advanceUntilIdle()

        // Assert
        assertThat(model.uiState.value.subcategories.map { it.id }).containsExactly(10, 21).inOrder()
        assertThat(model.uiState.value.subcategories.single { it.isSelected }.id).isEqualTo(10)
        assertThat(dispatchedActions).containsExactly(
            BatchAction.Reload(requestParams = PolymarketEventsListConfig(category = 6)),
            BatchAction.Reload(requestParams = PolymarketEventsListConfig(category = 14)),
            BatchAction.Reload(requestParams = PolymarketEventsListConfig(category = 10)),
        ).inOrder()
    }

    @Test
    fun `GIVEN visited All and subcategory WHEN switching back THEN pages and scroll remain independent`() = runTest {
        // Arrange
        coEvery { getCategoriesUseCase(any()) } returns sportsCategories().right()
        val model = createModel(this, isPhaseTwoEnabled = true)
        advanceUntilIdle()
        statePerFeed[0].value = loadedState(eventId = "all-event")
        model.onScrollIdle(index = 4, offset = 8)
        model.uiState.value.subcategories.single { it.id == 14 }.onClick()
        advanceUntilIdle()
        statePerFeed[1].value = loadedState(eventId = "soccer-event")
        advanceUntilIdle()
        model.onScrollIdle(index = 7, offset = 24)
        model.uiState.value.subcategories.single { it.id == 6 }.onClick()
        advanceUntilIdle()
        assertThat(shownEventIds(model)).containsExactly("all-event")
        assertThat(model.uiState.value.pendingScrollPosition).isEqualTo(PolymarketFeedScrollPosition(4, 8))
        dispatchedActions.clear()

        // Act
        model.uiState.value.subcategories.single { it.id == 14 }.onClick()
        advanceUntilIdle()
        model.uiState.value.subcategories.single { it.id == 14 }.onClick()
        advanceUntilIdle()
        (model.uiState.value.content as PolymarketFeedContentUM.Content).events.single().onClick()

        // Assert
        assertThat(shownEventIds(model)).containsExactly("soccer-event")
        assertThat(model.uiState.value.pendingScrollPosition).isEqualTo(PolymarketFeedScrollPosition(7, 24))
        assertThat(model.uiState.value.selection).isEqualTo(PolymarketEventsListConfig(category = 14))
        assertThat(dispatchedActions).isEmpty()
        assertThat(statePerFeed).hasSize(2)
        verify {
            router.push(
                PolymarketRoute.EventDetails(
                    eventId = "soccer-event",
                    userWalletId = USER_WALLET_ID,
                    categoryLabel = "prediction_category_soccer",
                    analyticsOrigin = PredictionsAnalytics.Origin.discovery(PredictionsAnalytics.Category.Unknown),
                    analyticsEvent = PredictionsAnalytics.EventProperties(
                        id = "soccer-event",
                        slug = "soccer-event-slug",
                        type = null,
                    ),
                    kind = PolymarketEventKind.Event,
                ),
            )
        }
    }

    @Test
    fun `GIVEN subcategory selected WHEN visiting category without subcategories THEN row clears and resets on return`() =
        runTest {
            // Arrange
            coEvery { getCategoriesUseCase(any()) } returns sportsCategories().right()
            val model = createModel(this, isPhaseTwoEnabled = true)
            advanceUntilIdle()
            model.uiState.value.subcategories.single { it.id == 14 }.onClick()
            advanceUntilIdle()

            // Act
            model.uiState.value.categories.single { it.id == 2 }.onClick()
            advanceUntilIdle()

            // Assert
            assertThat(model.uiState.value.subcategories).isEmpty()
            assertThat(model.uiState.value.onSeeAllClick).isNull()
            assertThat(model.uiState.value.selection).isEqualTo(PolymarketEventsListConfig(category = 2))
            assertThat(dispatchedActions.last()).isEqualTo(
                BatchAction.Reload(requestParams = PolymarketEventsListConfig(category = 2)),
            )
            model.uiState.value.categories.single { it.id == 6 }.onClick()
            advanceUntilIdle()
            assertThat(model.uiState.value.subcategories.single { it.isSelected }.id).isEqualTo(6)
            assertThat(model.uiState.value.selection).isEqualTo(PolymarketEventsListConfig(category = 6))
            assertThat(statePerFeed).hasSize(3)
        }

    @Test
    fun `GIVEN All selected WHEN See all tapped THEN parent category opens without subcategoryId`() = runTest {
        // Arrange
        val categories = sportsCategories()
        coEvery { getCategoriesUseCase(any()) } returns categories.right()
        val model = createModel(this, isPhaseTwoEnabled = true)
        advanceUntilIdle()

        // Act
        requireNotNull(model.uiState.value.onSeeAllClick).invoke()

        // Assert
        verify { router.push(PolymarketRoute.Category(USER_WALLET_ID, categories.first(), subcategoryId = null)) }
    }

    @Test
    fun `GIVEN a Sports subcategory selected WHEN See all tapped THEN category screen opens on that subcategory`() =
        runTest {
            // Arrange
            val categories = sportsCategories()
            coEvery { getCategoriesUseCase(any()) } returns categories.right()
            val model = createModel(this, isPhaseTwoEnabled = true)
            advanceUntilIdle()
            model.uiState.value.subcategories.single { it.id == 14 }.onClick()
            advanceUntilIdle()

            // Act
            requireNotNull(model.uiState.value.onSeeAllClick).invoke()

            // Assert
            verify { router.push(PolymarketRoute.Category(USER_WALLET_ID, categories.first(), subcategoryId = 14)) }
        }

    @Test
    fun `GIVEN filters without subcategories WHEN loaded THEN no second row See all or filter is sent`() = runTest {
        // Arrange
        val category = sportsCategories().first().copy(
            filters = listOf(PolymarketCategoryFilter.Games, PolymarketCategoryFilter.Props),
            subcategories = emptyList(),
        )
        coEvery { getCategoriesUseCase(any()) } returns listOf(category).right()

        // Act
        val model = createModel(this, isPhaseTwoEnabled = true)
        advanceUntilIdle()

        // Assert
        assertThat(model.uiState.value.subcategories).isEmpty()
        assertThat(model.uiState.value.onSeeAllClick).isNull()
        assertThat(dispatchedActions).containsExactly(
            BatchAction.Reload(requestParams = PolymarketEventsListConfig(category = 6)),
        )
    }

    @ParameterizedTest
    @ValueSource(booleans = [true, false])
    fun `GIVEN the crypto toggle on WHEN Crypto is selected THEN its subcategories are the second row without All`(
        isPhaseTwoEnabled: Boolean,
    ) = runTest {
        // Arrange
        coEvery { getCategoriesUseCase(any()) } returns (sportsCategories() + cryptoCategory()).right()
        val model = createModel(this, isPhaseTwoEnabled = isPhaseTwoEnabled, isCryptoUpDownEnabled = true)
        advanceUntilIdle()

        // Act
        model.uiState.value.categories.single { it.id == 9 }.onClick()
        advanceUntilIdle()

        // Assert
        assertThat(model.uiState.value.subcategories.map { it.id }).containsExactly(27, 28).inOrder()
        assertThat(model.uiState.value.subcategories.map { it.label })
            .containsExactly(stringReference("Up/Down"), stringReference("Above/Below"))
            .inOrder()
        assertThat(model.uiState.value.subcategories.map { it.isSelected }).containsExactly(true, false).inOrder()
        assertThat(model.uiState.value.selection).isEqualTo(PolymarketEventsListConfig(category = 27))
        assertThat(model.uiState.value.onSeeAllClick).isNotNull()
        assertThat(dispatchedActions.last())
            .isEqualTo(BatchAction.Reload(requestParams = PolymarketEventsListConfig(category = 27)))
    }

    @Test
    fun `GIVEN Crypto browsed by subcategories WHEN another one is tapped THEN its feed is asked without a filter`() =
        runTest {
            // Arrange
            coEvery { getCategoriesUseCase(any()) } returns listOf(cryptoCategory()).right()
            val model = createModel(this, isCryptoUpDownEnabled = true)
            advanceUntilIdle()

            // Act
            model.uiState.value.subcategories.single { it.id == 28 }.onClick()
            advanceUntilIdle()

            // Assert
            assertThat(model.uiState.value.subcategories.map { it.isSelected }).containsExactly(false, true).inOrder()
            assertThat(model.uiState.value.selection).isEqualTo(PolymarketEventsListConfig(category = 28))
            assertThat(dispatchedActions).containsExactly(
                BatchAction.Reload(requestParams = PolymarketEventsListConfig(category = 27)),
                BatchAction.Reload(requestParams = PolymarketEventsListConfig(category = 28)),
            ).inOrder()
        }

    @Test
    fun `GIVEN a Crypto subcategory picked WHEN See all is tapped THEN the category screen opens on it`() = runTest {
        // Arrange
        val crypto = cryptoCategory()
        coEvery { getCategoriesUseCase(any()) } returns listOf(crypto).right()
        val model = createModel(this, isCryptoUpDownEnabled = true)
        advanceUntilIdle()
        model.uiState.value.subcategories.single { it.id == 28 }.onClick()
        advanceUntilIdle()

        // Act
        requireNotNull(model.uiState.value.onSeeAllClick).invoke()

        // Assert
        verify { router.push(PolymarketRoute.Category(USER_WALLET_ID, crypto, subcategoryId = 28)) }
    }

    @Test
    fun `GIVEN a Crypto subcategory picked WHEN the category is left and selected again THEN the first one is back`() =
        runTest {
            // Arrange
            coEvery { getCategoriesUseCase(any()) } returns (listOf(cryptoCategory()) + sportsCategories()).right()
            val model = createModel(this, isCryptoUpDownEnabled = true)
            advanceUntilIdle()
            model.uiState.value.subcategories.single { it.id == 28 }.onClick()
            advanceUntilIdle()

            // Act
            model.uiState.value.categories.single { it.id == 6 }.onClick()
            advanceUntilIdle()
            val sportsSelection = model.uiState.value.selection
            val sportsRow = model.uiState.value.subcategories
            model.uiState.value.categories.single { it.id == 9 }.onClick()
            advanceUntilIdle()

            // Assert
            assertThat(sportsSelection).isEqualTo(PolymarketEventsListConfig(category = 6))
            assertThat(sportsRow).isEmpty()
            assertThat(model.uiState.value.selection).isEqualTo(PolymarketEventsListConfig(category = 27))
            assertThat(model.uiState.value.subcategories.map { it.isSelected }).containsExactly(true, false).inOrder()
        }

    @Test
    fun `GIVEN a Crypto subcategory selected WHEN an event is opened THEN the route carries the subcategory label`() =
        runTest {
            // Arrange
            coEvery { getCategoriesUseCase(any()) } returns listOf(cryptoCategory()).right()
            val model = createModel(this, isCryptoUpDownEnabled = true)
            advanceUntilIdle()
            batchState.value = loadedState(eventId = "event-1")
            advanceUntilIdle()

            // Act
            (model.uiState.value.content as PolymarketFeedContentUM.Content).events.single().onClick()

            // Assert
            val route = slot<PolymarketRoute.EventDetails>()
            verify { router.push(capture(route)) }
            assertThat(route.captured.categoryLabel).isEqualTo("Up/Down")
        }

    @ParameterizedTest
    @ValueSource(booleans = [true, false])
    fun `GIVEN the crypto toggle off WHEN Crypto is selected THEN subcategories and See all follow phase two with All`(
        isPhaseTwoEnabled: Boolean,
    ) = runTest {
        // Arrange
        val crypto = cryptoCategory()
        coEvery { getCategoriesUseCase(any()) } returns listOf(crypto).right()

        // Act
        val model = createModel(this, isPhaseTwoEnabled = isPhaseTwoEnabled, isCryptoUpDownEnabled = false)
        advanceUntilIdle()
        model.uiState.value.onSeeAllClick?.invoke()

        // Assert
        val expectedSubcategoryIds = if (isPhaseTwoEnabled) listOf(9, 27, 28) else emptyList()
        assertThat(model.uiState.value.subcategories.map { it.id }).containsExactlyElementsIn(expectedSubcategoryIds)
            .inOrder()
        assertThat(model.uiState.value.selection).isEqualTo(PolymarketEventsListConfig(category = 9))
        assertThat(model.uiState.value.onSeeAllClick != null).isEqualTo(isPhaseTwoEnabled)
        assertThat(dispatchedActions)
            .containsExactly(BatchAction.Reload(requestParams = PolymarketEventsListConfig(category = 9)))
        if (isPhaseTwoEnabled) verify { router.push(PolymarketRoute.Category(USER_WALLET_ID, crypto)) }
    }

    @Test
    fun `GIVEN a Sports subcategory selected WHEN event and outcome tapped THEN parent analytics category is kept`() =
        runTest {
            // Arrange
            val sports = sportsCategories().first().copy(icon = PolymarketCategoryIcon.SPORTS)
            coEvery { getCategoriesUseCase(any()) } returns listOf(sports).right()
            val model = createModel(this, isPhaseTwoEnabled = true)
            advanceUntilIdle()
            model.uiState.value.subcategories.single { it.id == 14 }.onClick()
            advanceUntilIdle()
            statePerFeed[1].value = loadedState(eventId = "soccer-event")
            advanceUntilIdle()
            val card = (model.uiState.value.content as PolymarketFeedContentUM.Content).events.single()
            val event = createEvent(id = "soccer-event")
            val market = event.markets.first()

            // Act
            card.onClick()
            card.rows.first().outcomes.first().onClick()

            // Assert
            val expectedOrigin = PredictionsAnalytics.Origin.discovery(
                PredictionsAnalytics.Category.from(PolymarketCategoryIcon.SPORTS),
            )
            val expectedEvent = PredictionsAnalytics.EventProperties.from(event)
            verify {
                router.push(
                    PolymarketRoute.EventDetails(
                        eventId = "soccer-event",
                        userWalletId = USER_WALLET_ID,
                        categoryLabel = "prediction_category_soccer",
                        analyticsOrigin = expectedOrigin,
                        analyticsEvent = expectedEvent,
                        kind = PolymarketEventKind.Event,
                    ),
                )
                router.push(
                    PolymarketRoute.PlacePrediction(
                        userWalletId = USER_WALLET_ID,
                        eventId = "soccer-event",
                        marketId = market.id,
                        assetId = market.outcomes.first().assetId,
                        orderOrigin = expectedOrigin,
                        analyticsEvent = expectedEvent,
                    ),
                )
            }
        }

    @Test
    fun `GIVEN both toggles on WHEN Sports is selected THEN row shows subcategories and See all opens on All`() =
        runTest {
            // Arrange
            val categories = sportsCategories()
            coEvery { getCategoriesUseCase(any()) } returns (categories + cryptoCategory()).right()

            // Act
            val model = createModel(this, isPhaseTwoEnabled = true, isCryptoUpDownEnabled = true)
            advanceUntilIdle()
            requireNotNull(model.uiState.value.onSeeAllClick).invoke()

            // Assert
            assertThat(model.uiState.value.subcategories.map { it.id }).containsExactly(6, 16, 14).inOrder()
            assertThat(model.uiState.value.selection).isEqualTo(PolymarketEventsListConfig(category = 6))
            verify { router.push(PolymarketRoute.Category(USER_WALLET_ID, categories.first())) }
        }

    @Test
    fun `GIVEN a category advertising crypto periods WHEN loaded THEN the main feed offers and asks none of them`() =
        runTest {
            // Arrange
            val category = PolymarketCategory(
                id = 27,
                label = "Up/Down",
                icon = null,
                filters = listOf(
                    PolymarketCategoryFilter.CryptoPeriod.FiveMinutes,
                    PolymarketCategoryFilter.CryptoPeriod.FifteenMinutes,
                ),
            )
            coEvery { getCategoriesUseCase(any()) } returns listOf(category).right()

            // Act
            val model = createModel(this, isPhaseTwoEnabled = true, isCryptoUpDownEnabled = true)
            advanceUntilIdle()

            // Assert
            assertThat(model.uiState.value.subcategories).isEmpty()
            assertThat(dispatchedActions)
                .containsExactly(BatchAction.Reload(requestParams = PolymarketEventsListConfig(category = 27)))
        }

    @Test
    fun `GIVEN Crypto advertising filters of its own WHEN browsed by subcategories THEN no filter is asked`() = runTest {
        // Arrange
        val crypto = cryptoCategory().copy(filters = listOf(PolymarketCategoryFilter.Games, PolymarketCategoryFilter.Props))
        coEvery { getCategoriesUseCase(any()) } returns listOf(crypto).right()

        // Act
        val model = createModel(this, isPhaseTwoEnabled = true, isCryptoUpDownEnabled = true)
        advanceUntilIdle()
        model.uiState.value.subcategories.single { it.id == 28 }.onClick()
        advanceUntilIdle()

        // Assert
        assertThat(model.uiState.value.subcategories.map { it.id }).containsExactly(27, 28).inOrder()
        assertThat(dispatchedActions).containsExactly(
            BatchAction.Reload(requestParams = PolymarketEventsListConfig(category = 27)),
            BatchAction.Reload(requestParams = PolymarketEventsListConfig(category = 28)),
        ).inOrder()
    }

    private fun cryptoCategory() = PolymarketCategory(
        id = 9,
        label = "Crypto",
        icon = PolymarketCategoryIcon.CRYPTO,
        subcategories = listOf(
            PolymarketCategory(
                id = 27,
                label = "Up/Down",
                icon = null,
                filters = listOf(
                    PolymarketCategoryFilter.CryptoPeriod.FiveMinutes,
                    PolymarketCategoryFilter.CryptoPeriod.FifteenMinutes,
                ),
            ),
            PolymarketCategory(id = 28, label = "Above/Below", icon = null),
        ),
    )

    private fun sportsCategories(): List<PolymarketCategory> = listOf(
        PolymarketCategory(
            id = 6,
            label = "Sports",
            icon = null,
            filters = listOf(PolymarketCategoryFilter.Games, PolymarketCategoryFilter.Props),
            subcategories = listOf(
                PolymarketCategory(id = 16, label = "prediction_category_basketball", icon = null),
                PolymarketCategory(id = 14, label = "prediction_category_soccer", icon = null),
            ),
        ),
        PolymarketCategory(
            id = 10,
            label = "Esports",
            icon = null,
            filters = listOf(PolymarketCategoryFilter.Games, PolymarketCategoryFilter.Props),
            subcategories = listOf(PolymarketCategory(id = 21, label = "prediction_category_cs2", icon = null)),
        ),
        PolymarketCategory(id = 2, label = "Politics", icon = null),
    )

    private fun createModel(
        testScope: TestScope,
        isPhaseTwoEnabled: Boolean = false,
        isSportsEnabled: Boolean = isPhaseTwoEnabled,
        isFastOrdersEnabled: Boolean = false,
        isCryptoUpDownEnabled: Boolean = false,
        entrySourceConsumer: PredictionsEntrySourceConsumer = PredictionsEntrySourceConsumer.None,
    ): PolymarketMainModel {
        val featureToggles = mockk<PolymarketFeatureToggles> {
            every { isPolymarketPhaseTwoEnabled } returns isPhaseTwoEnabled
            every { isPolymarketSportsEnabled } returns isSportsEnabled
            every { isPolymarketFastOrdersEnabled } returns isFastOrdersEnabled
            every { this@mockk.isPolymarketCryptoUpDownEnabled } returns isCryptoUpDownEnabled
        }
        every { predictionAccountStatusSupplier(any<UserWalletId>()) } returns statusFlow

        every { getEventsBatchFlowUseCase(any(), capture(contextSlot), any()) } answers {
            val feedActions = mutableListOf<BatchAction<Int, PolymarketEventsListConfig,
                PolymarketEventsUpdateRequest>>()
            actionsPerFeed += feedActions

            contextSlot.captured.actionsFlow
                .onEach {
                    dispatchedActions += it
                    feedActions += it
                }
                // Unconfined so an action lands in [dispatchedActions] as soon as the model emits it.
                .launchIn(
                    CoroutineScope(
                        testScope.backgroundScope.coroutineContext +
                            UnconfinedTestDispatcher(testScope.testScheduler),
                    ),
                )

            val feedState = if (statePerFeed.isEmpty()) {
                batchState
            } else {
                MutableStateFlow(
                    BatchListState<Int, PolymarketEventsBatch>(
                        data = emptyList(),
                        status = PaginationStatus.InitialLoading,
                    ),
                )
            }
            statePerFeed += feedState

            object : PolymarketEventsBatchFlow {
                override val state: StateFlow<BatchListState<Int, PolymarketEventsBatch>> = feedState
                override val updateResults:
                    SharedFlow<Pair<PolymarketEventsUpdateRequest, BatchUpdateResult<Int, PolymarketEventsBatch>>> =
                    MutableSharedFlow()
            }
        }

        return PolymarketMainModel(
            paramsContainer = MutableParamsContainer(
                value = PolymarketMainParams(
                    userWalletId = USER_WALLET_ID,
                    entrySourceConsumer = entrySourceConsumer,
                ),
            ),
            router = router,
            messageSender = messageSender,
            dispatchers = testScope.createTestingCoroutineDispatcherProvider(),
            getPolymarketEventsBatchFlowUseCase = getEventsBatchFlowUseCase,
            getPolymarketCategoriesUseCase = getCategoriesUseCase,
            predictionAccountStatusSupplier = predictionAccountStatusSupplier,
            refreshPredictionDepositRequisitesInteractor = refreshRequisites,
            checkPredictionWithdrawAvailabilityUseCase = checkWithdrawAvailability,
            regionAccess = PredictionRegionAccess(
                checkPolymarketGeoblockUseCase = checkGeoblock,
                dispatchers = testScope.createTestingCoroutineDispatcherProvider(),
            ),
            predictionAccountStatusFetcher = accountStatusFetcher,
            predictionBalancePoller = balancePoller,
            predictionFundingWindow = fundingWindow,
            observePolymarketCredentialsPresenceUseCase = observeCredentialsPresence,
            getWalletMetaInfoUseCase = getWalletMetaInfoUseCase,
            observePolymarketSportsStateUseCase = observeSports,
            observePolymarketLiveQuotesUseCase = ObservePolymarketLiveQuotesUseCase(quotesRepository),
            receiveSheetFactory = PolymarketReceiveSheetFactory(
                featureToggles = featureToggles,
                collateralCurrencyFactory = mockk(relaxed = true),
            ),
            fastTradingBannerFactory = fakeFastTradingBanner.factory(testScope.createTestingCoroutineDispatcherProvider()),
            remoteOnboardingStory = remoteOnboardingStory,
            analyticsEventHandler = analyticsEventHandler,
            getBalanceHidingSettingsUseCase = getBalanceHidingSettingsUseCase,
            polymarketFeatureToggles = featureToggles,
            walletLinkGate = walletLinkGate,
            serverClock = { duringCryptoWindow(index = 1) + testScope.currentTime },
        ).also { model = it }
    }

    @ParameterizedTest
    @ValueSource(booleans = [true, false])
    fun `GIVEN a crypto window in the feed WHEN loaded THEN it is a window card only with the crypto toggle on`(
        isCryptoUpDownEnabled: Boolean,
    ) = runTest {
        // Arrange
        coEvery { getCategoriesUseCase(any()) } returns categories().right()
        val model = createModel(testScope = this, isCryptoUpDownEnabled = isCryptoUpDownEnabled)
        advanceUntilIdle()

        // Act
        batchState.value = BatchListState(
            data = listOf(Batch(key = 0, data = batchOf(createCryptoEvent(index = 1)))),
            status = PaginationStatus.EndOfPagination,
        )
        advanceUntilIdle()

        // Assert
        val card = (model.uiState.value.content as PolymarketFeedContentUM.Content).events.single()
        assertThat(card.cryptoWindow != null).isEqualTo(isCryptoUpDownEnabled)
        assertThat(card.rows.isEmpty()).isEqualTo(isCryptoUpDownEnabled)
    }

    private fun loadedState(eventId: String) = BatchListState(
        data = listOf(Batch(key = 0, data = batchOf(createEvent(id = eventId)))),
        status = PaginationStatus.EndOfPagination,
    )

    private fun shownEventIds(model: PolymarketMainModel): List<String> =
        (model.uiState.value.content as PolymarketFeedContentUM.Content).events.map { it.id }

    private fun batchOf(vararg events: PolymarketEvent) = PolymarketEventsBatch(
        events = events.toList(),
        requestCursor = null,
    )

    private fun successResult(last: Boolean) = BatchFetchResult.Success(
        data = batchOf(createEvent()),
        isEmpty = false,
        isLast = last,
    )

    private fun categories(): List<PolymarketCategory> = listOf(
        PolymarketCategory(id = 1, label = "Trending", icon = null),
        PolymarketCategory(id = 2, label = "Sport", icon = null),
    )

    private fun createEvent(id: String = "event-1"): PolymarketEvent = createPolymarketEvent(
        id = id,
        slug = "$id-slug",
    )

    @Test
    fun `GIVEN no stored credentials WHEN the screen opens THEN the gate replaces the feed`() = runTest {
        // Arrange
        hasCredentials.value = false

        // Act
        createModel(testScope = this)
        advanceUntilIdle()

        // Assert
        verify(exactly = 1) { router.replaceAll(PolymarketRoute.Onboarding(userWalletId = USER_WALLET_ID)) }
    }

    @Test
    fun `GIVEN the wallet is not linked WHEN the screen opens THEN the stack is unwound to Main and the feature closes`() = runTest {
        // Arrange
        coEvery { walletLinkGate.ensureLinked(USER_WALLET_ID) } returns false
        every { router.popTo(PolymarketRoute.Main(userWalletId = USER_WALLET_ID), any()) } answers { secondArg<(Boolean) -> Unit>()(true) }

        // Act
        createModel(testScope = this)
        advanceUntilIdle()

        // Assert
        verifyOrder {
            router.popTo(PolymarketRoute.Main(userWalletId = USER_WALLET_ID), any())
            router.pop(any())
        }
        coVerify(exactly = 0) { getCategoriesUseCase(any()) }
    }

    @Test
    fun `GIVEN the wallet is linked WHEN the screen opens THEN categories load after the check AND the feature stays`() = runTest {
        // Act
        createModel(testScope = this)
        advanceUntilIdle()

        // Assert
        coVerifyOrder {
            walletLinkGate.ensureLinked(USER_WALLET_ID)
            getCategoriesUseCase(USER_WALLET_ID)
        }
        verify(exactly = 0) { router.popTo(PolymarketRoute.Main(userWalletId = USER_WALLET_ID), any()) }
    }

    @Test
    fun `GIVEN stored credentials WHEN the screen opens THEN the feed stays`() = runTest {
        // Act
        createModel(testScope = this)
        advanceUntilIdle()

        // Assert
        verify(exactly = 0) { router.replaceAll(any()) }
    }

    @Test
    fun `GIVEN a child screen on top WHEN the credentials are dropped THEN the gate replaces the stack`() = runTest {
        // Arrange
        val model = createModel(testScope = this)
        model.onResume()
        runCurrent()
        model.onPause()

        // Act
        hasCredentials.value = false
        runCurrent()
        model.onDestroy()

        // Assert
        verify(exactly = 1) { router.replaceAll(PolymarketRoute.Onboarding(userWalletId = USER_WALLET_ID)) }
    }

    @Test
    fun `GIVEN default entry WHEN main model created and resumed and refreshed THEN sends MainScreenOpened once with Other Source`() =
        runTest {
            // Arrange
            val model = createModel(testScope = this)
            advanceUntilIdle()

            // Act
            model.onResume()
            runCurrent()
            model.uiState.value.pullToRefreshConfig.onRefresh(PullToRefreshConfig.ShowRefreshState())
            runCurrent()

            // Assert
            verify(exactly = 1) {
                analyticsEventHandler.send(
                    PredictionsAnalyticsEvent.MainScreenOpened(source = PredictionsAnalytics.EntrySource.Other),
                )
            }
            verify(exactly = 1) {
                analyticsEventHandler.send(ofType(PredictionsAnalyticsEvent.MainScreenOpened::class))
            }
            model.onDestroy()
        }

    @Test
    fun `GIVEN deeplink entry WHEN main model created THEN sends MainScreenOpened with Deeplink Source`() = runTest {
        // Arrange
        val consumer = object : PredictionsEntrySourceConsumer {
            private var pending: PredictionsAnalytics.EntrySource? = PredictionsAnalytics.EntrySource.Deeplink
            override fun consume(): PredictionsAnalytics.EntrySource =
                (pending ?: PredictionsAnalytics.EntrySource.Other).also { pending = null }
            override fun setNext(source: PredictionsAnalytics.EntrySource) {
                pending = source
            }
        }

        // Act
        val model = createModel(testScope = this, entrySourceConsumer = consumer)
        advanceUntilIdle()

        // Assert
        verify(exactly = 1) {
            analyticsEventHandler.send(
                PredictionsAnalyticsEvent.MainScreenOpened(source = PredictionsAnalytics.EntrySource.Deeplink),
            )
        }
        assertThat(consumer.consume()).isEqualTo(PredictionsAnalytics.EntrySource.Other)
        model.onDestroy()
    }

    @Test
    fun `GIVEN Onboarding queued on consumer WHEN main model created THEN sends Onboarding and clears consumer`() =
        runTest {
            // Arrange
            val consumer = object : PredictionsEntrySourceConsumer {
                private var pending: PredictionsAnalytics.EntrySource? = PredictionsAnalytics.EntrySource.AllServices
                override fun consume(): PredictionsAnalytics.EntrySource =
                    (pending ?: PredictionsAnalytics.EntrySource.Other).also { pending = null }
                override fun setNext(source: PredictionsAnalytics.EntrySource) {
                    pending = source
                }
            }
            consumer.setNext(PredictionsAnalytics.EntrySource.Onboarding)

            // Act
            val model = createModel(
                testScope = this,
                entrySourceConsumer = consumer,
            )
            advanceUntilIdle()

            // Assert
            verify(exactly = 1) {
                analyticsEventHandler.send(
                    PredictionsAnalyticsEvent.MainScreenOpened(source = PredictionsAnalytics.EntrySource.Onboarding),
                )
            }
            assertThat(consumer.consume()).isEqualTo(PredictionsAnalytics.EntrySource.Other)
            model.onDestroy()
        }

    @Test
    fun `GIVEN unlinked wallet WHEN main model created THEN does not send MainScreenOpened`() = runTest {
        // Arrange
        coEvery { walletLinkGate.ensureLinked(USER_WALLET_ID) } returns false

        // Act
        val model = createModel(testScope = this)
        advanceUntilIdle()

        // Assert
        verify(exactly = 0) {
            analyticsEventHandler.send(ofType(PredictionsAnalyticsEvent.MainScreenOpened::class))
        }
        model.onDestroy()
    }

    @Test
    fun `GIVEN main screen WHEN add funds clicked THEN sends ButtonAddFunds`() = runTest {
        // Arrange
        val model = createModel(testScope = this)
        advanceUntilIdle()

        // Act
        model.uiState.value.balance.addFunds.onClick()

        // Assert
        verify(exactly = 1) { analyticsEventHandler.send(PredictionsAnalyticsEvent.ButtonAddFunds()) }
        model.onDestroy()
    }

    @Test
    fun `GIVEN restricted region WHEN add funds clicked THEN sends ButtonAddFunds`() = runTest {
        // Arrange
        coEvery { checkGeoblock() } returns PolymarketGeoblock.BLOCKED.right()
        val model = createModel(testScope = this)
        advanceUntilIdle()

        // Act
        model.uiState.value.balance.addFunds.onClick()

        // Assert
        verify(exactly = 1) { analyticsEventHandler.send(PredictionsAnalyticsEvent.ButtonAddFunds()) }
        model.onDestroy()
    }

    @Test
    fun `GIVEN withdraw availability loading WHEN withdraw clicked THEN does not send ButtonWithdraw`() = runTest {
        // Arrange
        coEvery { checkWithdrawAvailability(any(), any()) } coAnswers { awaitCancellation() }
        statusFlow.value = activeStatus(depositAddress = DEPOSIT_ADDRESS, balance = "10")
        val model = createModel(testScope = this)
        runCurrent()

        // Act
        model.uiState.value.balance.withdraw.onClick()

        // Assert
        verify(exactly = 0) {
            analyticsEventHandler.send(ofType(PredictionsAnalyticsEvent.ButtonWithdraw::class))
        }
        model.onDestroy()
    }

    @Test
    fun `GIVEN active balance and ready requisites WHEN withdraw clicked THEN sends ButtonWithdraw Available`() =
        runTest {
            // Arrange
            statusFlow.value = activeStatus(
                depositAddress = DEPOSIT_ADDRESS,
                balance = "10",
            )
            val model = createModel(testScope = this)
            advanceUntilIdle()

            // Act
            model.uiState.value.balance.withdraw.onClick()

            // Assert
            verify(exactly = 1) {
                analyticsEventHandler.send(
                    PredictionsAnalyticsEvent.ButtonWithdraw(state = PredictionsAnalytics.WithdrawState.Available),
                )
            }
            model.onDestroy()
        }

    @Test
    fun `GIVEN unavailable withdraw WHEN withdraw clicked THEN sends ButtonWithdraw Unavailable AccountUnavailable`() =
        runTest {
            // Arrange
            coEvery { checkWithdrawAvailability(any(), any()) } returns false
            statusFlow.value = activeStatus(depositAddress = DEPOSIT_ADDRESS, balance = "10")
            val model = createModel(testScope = this)
            advanceUntilIdle()

            // Act
            model.uiState.value.balance.withdraw.onClick()

            // Assert
            verify(exactly = 1) {
                analyticsEventHandler.send(
                    PredictionsAnalyticsEvent.ButtonWithdraw(
                        state = PredictionsAnalytics.WithdrawState.Unavailable,
                        reason = PredictionsAnalytics.WithdrawReason.AccountUnavailable,
                    ),
                )
            }
            model.onDestroy()
        }

    private companion object {

        @JvmStatic
        fun bannerActivationActions() = listOf(
            Arguments.of(PolymarketFastTradingBanner.Activate, ActivationAction.Activate),
            Arguments.of(
                PolymarketFastTradingBanner.Reactivate(PolymarketSessionKeyOperationRequest.Reactivate),
                ActivationAction.Reactivate(PolymarketSessionKeyOperationRequest.Reactivate),
            ),
            Arguments.of(
                PolymarketFastTradingBanner.Reactivate(PolymarketSessionKeyOperationRequest.Activate),
                ActivationAction.Reactivate(PolymarketSessionKeyOperationRequest.Activate),
            ),
            Arguments.of(
                PolymarketFastTradingBanner.Extend(daysLeft = 12),
                ActivationAction.Extend,
            ),
        )

        @JvmStatic
        fun dismissibleBanners() = listOf(
            PolymarketFastTradingBanner.Activate,
            PolymarketFastTradingBanner.Reactivate(PolymarketSessionKeyOperationRequest.Reactivate),
            PolymarketFastTradingBanner.Extend(daysLeft = 12),
        )

        const val DEPOSIT_ADDRESS = "0xbridge0000000000000000000000000000000001"
        const val STATUS_FETCH_MS = 1_000L
        const val REQUISITES_ADDRESS = "0xrequisites00000000000000000000000000002"

        val USER_WALLET_ID = UserWalletId("011")

        val COLLATERAL: CryptoCurrency.Token = mockk(relaxed = true)

        val REQUISITES = requisites(
            symbol = "USDC",
            tokenAddress = PolymarketContracts.USDC_TOKEN_ADDRESS,
            minCheckoutUsd = BigDecimal(2),
        )

        val REQUISITES_WITHOUT_DEFAULT =
            requisites(symbol = "pUSD", tokenAddress = PolymarketContracts.COLLATERAL)

        val REQUISITES_WITHOUT_MINIMUM = requisites(
            symbol = "USDC",
            tokenAddress = PolymarketContracts.USDC_TOKEN_ADDRESS,
            minCheckoutUsd = null,
        )

        private fun requisites(
            symbol: String,
            tokenAddress: String,
            minCheckoutUsd: BigDecimal? = BigDecimal.ONE,
        ) = PolymarketDepositRequisites(
            networks = listOf(
                PolymarketDepositNetwork(
                    chainId = PolymarketContracts.CHAIN_ID.toString(),
                    chainName = "Polygon",
                    family = PolymarketChainFamily.EVM,
                    address = REQUISITES_ADDRESS,
                    tokens = listOf(
                        PolymarketDepositToken(
                            symbol = symbol,
                            address = tokenAddress,
                            decimals = 6,
                            minCheckoutUsd = minCheckoutUsd,
                        ),
                    ),
                ),
            ),
        )
    }
}

private fun TextReference.plainText(): String = when (this) {
    is TextReference.Combined -> refs.joinToString(separator = "") { it.plainText() }
    is TextReference.Str -> value
    is TextReference.StyledStr -> value
    else -> error("Unexpected reference $this")
}