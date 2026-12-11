package com.tangem.features.polymarket.impl.main

import arrow.core.right
import com.arkivanov.decompose.DefaultComponentContext
import com.arkivanov.essenty.lifecycle.LifecycleRegistry
import com.arkivanov.essenty.backhandler.BackDispatcher
import com.google.common.truth.Truth.assertThat
import com.tangem.core.decompose.context.AppComponentContext
import com.tangem.core.decompose.context.DefaultAppComponentContext
import com.tangem.core.decompose.di.ModelComponent
import com.tangem.core.decompose.model.Model
import com.tangem.core.decompose.model.ModelsEntryPoint
import com.tangem.core.decompose.model.ParamsContainer
import com.tangem.core.navigation.Router
import com.tangem.core.decompose.ui.UiMessageSender
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.polymarket.model.PolymarketCategory
import com.tangem.domain.polymarket.model.PolymarketEvent
import com.tangem.domain.polymarket.model.PolymarketEventsBatch
import com.tangem.domain.polymarket.model.PolymarketGeoblock
import com.tangem.domain.polymarket.model.PolymarketEventsBatchFlow
import com.tangem.domain.polymarket.model.PolymarketEventsUpdateRequest
import com.tangem.domain.polymarket.flow.PredictionAccountStatusSupplier
import com.tangem.domain.polymarket.flow.PredictionFundingWindow
import com.tangem.domain.polymarket.interactor.RefreshPredictionDepositRequisitesInteractor
import com.tangem.domain.polymarket.usecase.CheckPredictionWithdrawAvailabilityUseCase
import com.tangem.domain.polymarket.usecase.CheckPolymarketGeoblockUseCase
import com.tangem.domain.polymarket.usecase.ObservePolymarketCredentialsPresenceUseCase
import com.tangem.domain.polymarket.usecase.GetPolymarketCategoriesUseCase
import com.tangem.domain.polymarket.usecase.GetPolymarketEventsBatchFlowUseCase
import com.tangem.features.polymarket.impl.fasttrading.banner.FakeFastTradingBanner
import com.tangem.features.polymarket.impl.common.region.PredictionRegionAccess
import com.tangem.features.polymarket.impl.main.model.PolymarketMainModel
import com.tangem.features.polymarket.impl.main.model.PolymarketMainParams
import com.tangem.features.polymarket.impl.main.model.PolymarketMyPredictionsLoader
import com.tangem.features.polymarket.impl.main.model.PolymarketPositionsPreviewLoader
import com.tangem.features.polymarket.impl.main.model.PolymarketPositionsPreviewModel
import com.tangem.features.polymarket.impl.main.ui.state.PolymarketMyPredictionsRowUM
import com.tangem.features.polymarket.impl.main.ui.state.PolymarketPositionsPreviewUM
import com.tangem.pagination.BatchListState
import com.tangem.pagination.BatchUpdateResult
import com.tangem.pagination.PaginationStatus
import com.tangem.utils.coroutines.TestingCoroutineDispatcherProvider
import dagger.hilt.EntryPoints
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import javax.inject.Provider
import com.tangem.domain.models.account.PredictionAccountStatusValue
import kotlinx.coroutines.flow.flowOf

/**
 * The feed is reached only after the gate resolves an access mode, so a model it cannot construct crashes the
 * feature on open. Its model reads [PolymarketMainParams] out of the params container, which only reaches it if
 * the component hands the params to `getOrCreateModel`.
 */
internal class PolymarketMainComponentTest {

    private val router: Router = mockk(relaxed = true)
    private val messageSender: UiMessageSender = mockk(relaxed = true)
    private val getPolymarketEventsBatchFlowUseCase: GetPolymarketEventsBatchFlowUseCase = mockk()
    private val getPolymarketCategoriesUseCase: GetPolymarketCategoriesUseCase = mockk()
    private val predictionAccountStatusSupplier: PredictionAccountStatusSupplier = mockk(relaxed = true)
    private val refreshRequisites: RefreshPredictionDepositRequisitesInteractor = mockk(relaxed = true)
    private val checkWithdrawAvailability: CheckPredictionWithdrawAvailabilityUseCase = mockk {
        coEvery { this@mockk.invoke(any(), any()) } returns true
    }
    private val checkGeoblock: CheckPolymarketGeoblockUseCase = mockk<CheckPolymarketGeoblockUseCase>().also {
        coEvery { it() } returns PolymarketGeoblock.ALLOWED.right()
    }
    private val positionsPreviewLoader: PolymarketPositionsPreviewLoader = mockk(relaxed = true)
    private val fundingWindow: PredictionFundingWindow = mockk(relaxed = true)
    private val observeCredentialsPresence: ObservePolymarketCredentialsPresenceUseCase = mockk()

    private val userWalletId = UserWalletId("011")

    init {
        every { positionsPreviewLoader.state } returns MutableStateFlow(PolymarketPositionsPreviewUM.Loading)
        // The model starts loading on construction; empty stubs keep this wiring test off the feed logic.
        coEvery { getPolymarketCategoriesUseCase(any()) } returns emptyList<PolymarketCategory>().right()
        every { observeCredentialsPresence(any()) } returns flowOf(true)
        every { predictionAccountStatusSupplier(any<UserWalletId>()) } returns
            flowOf(PredictionAccountStatusValue.Loading)
        every { fundingWindow.isAwaitingFunds(any()) } returns MutableStateFlow(false)
        every { getPolymarketEventsBatchFlowUseCase(any(), any(), any()) } returns object : PolymarketEventsBatchFlow {
            override val state = MutableStateFlow(
                BatchListState<Int, PolymarketEventsBatch>(
                    data = emptyList(),
                    status = PaginationStatus.InitialLoading,
                ),
            )
            override val updateResults =
                MutableSharedFlow<Pair<PolymarketEventsUpdateRequest, BatchUpdateResult<Int, PolymarketEventsBatch>>>()
        }
    }

    @AfterEach
    fun unmockEntryPoints() {
        unmockkStatic(EntryPoints::class)
    }

    @Test
    fun `GIVEN the feed is created WHEN its model is resolved THEN the params are handed over`() {
        // Arrange
        val paramsContainers = mutableListOf<ParamsContainer>()
        val appComponentContext = createAppComponentContext(paramsContainers = paramsContainers)

        // Act
        PolymarketMainComponent(
            appComponentContext = appComponentContext,
            userWalletId = userWalletId,
            tokenReceiveComponentFactory = mockk(relaxed = true),
        )

        // Assert
        assertThat(paramsContainers.first().require<PolymarketMainParams>())
            .isEqualTo(PolymarketMainParams(userWalletId = userWalletId))
        assertThat(paramsContainers.last().require<PolymarketPositionsPreviewComponent.Params>().userWalletId)
            .isEqualTo(userWalletId)
    }

    private fun createAppComponentContext(paramsContainers: MutableList<ParamsContainer>): AppComponentContext {
        val hiltComponentBuilder: ModelComponent.Builder = mockk()
        every { hiltComponentBuilder.router(any()) } returns hiltComponentBuilder
        every { hiltComponentBuilder.uiMessageSender(any()) } returns hiltComponentBuilder
        every { hiltComponentBuilder.paramsContainer(capture(paramsContainers)) } returns hiltComponentBuilder
        every { hiltComponentBuilder.build() } returns mockk()

        val entryPoint: ModelsEntryPoint = mockk()
        every { entryPoint.models() } returns mapOf(
            PolymarketMainModel::class.java to Provider<Model> { createModel(paramsContainers.last()) },
            PolymarketPositionsPreviewModel::class.java to Provider<Model> {
                PolymarketPositionsPreviewModel(
                    paramsContainer = paramsContainers.last(),
                    router = router,
                    dispatchers = TestingCoroutineDispatcherProvider(),
                    loader = positionsPreviewLoader,
                    myPredictionsLoader = mockk<PolymarketMyPredictionsLoader>(relaxed = true).also {
                        every { it.state } returns MutableStateFlow(PolymarketMyPredictionsRowUM())
                    },
                    toggles = mockk(relaxed = true),
                    getBalanceHidingSettingsUseCase = mockk { every { isBalanceHidden() } returns flowOf(false) },
                )
            },
        )
        mockkStatic(EntryPoints::class)
        every { EntryPoints.get(any(), ModelsEntryPoint::class.java) } returns entryPoint

        return DefaultAppComponentContext(
            componentContext = DefaultComponentContext(lifecycle = LifecycleRegistry(), backHandler = BackDispatcher()),
            dispatchers = TestingCoroutineDispatcherProvider(),
            hiltComponentBuilder = hiltComponentBuilder,
            messageSender = messageSender,
            activity = mockk(relaxed = true),
            router = router,
        )
    }

    private fun createModel(paramsContainer: ParamsContainer) = PolymarketMainModel(
        paramsContainer = paramsContainer,
        router = router,
        messageSender = messageSender,
        dispatchers = TestingCoroutineDispatcherProvider(),
        getPolymarketEventsBatchFlowUseCase = getPolymarketEventsBatchFlowUseCase,
        getPolymarketCategoriesUseCase = getPolymarketCategoriesUseCase,
        predictionAccountStatusSupplier = predictionAccountStatusSupplier,
        refreshPredictionDepositRequisitesInteractor = refreshRequisites,
        checkPredictionWithdrawAvailabilityUseCase = checkWithdrawAvailability,
        regionAccess = PredictionRegionAccess(
            checkPolymarketGeoblockUseCase = checkGeoblock,
            dispatchers = TestingCoroutineDispatcherProvider(),
        ),
        predictionAccountStatusFetcher = mockk(relaxed = true),
        predictionBalancePoller = mockk(relaxed = true),
        predictionFundingWindow = fundingWindow,
        observePolymarketCredentialsPresenceUseCase = observeCredentialsPresence,
        getWalletMetaInfoUseCase = mockk(),
        observePolymarketSportsStateUseCase = mockk(),
            observePolymarketLiveQuotesUseCase = mockk(),
        receiveSheetFactory = mockk(),
        walletLinkGate = mockk { coEvery { ensureLinked(any()) } returns true },
        fastTradingBannerFactory = FakeFastTradingBanner().factory(TestingCoroutineDispatcherProvider()),
        remoteOnboardingStory = mockk { coEvery { load() } returns false },
        analyticsEventHandler = mockk(relaxed = true),
        getBalanceHidingSettingsUseCase = mockk { every { isBalanceHidden() } returns flowOf(false) },
        polymarketFeatureToggles = mockk {
            every { isPolymarketPhaseTwoEnabled } returns false
            every { isPolymarketSportsEnabled } returns false
            every { isPolymarketFastOrdersEnabled } returns false
            every { isPolymarketCryptoUpDownEnabled } returns false
        },
        serverClock = mockk(),
    )
}