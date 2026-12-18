package com.tangem.features.foryou.impl.model

import arrow.core.left
import arrow.core.right
import com.arkivanov.decompose.router.slot.SlotNavigation
import com.google.common.truth.Truth.assertThat
import com.tangem.common.test.domain.wallet.MockUserWalletFactory
import com.tangem.common.ui.userwallet.converter.WalletIconUMConverter
import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.core.decompose.model.MutableParamsContainer
import com.tangem.core.decompose.ui.UiMessageSender
import com.tangem.core.navigation.Router
import com.tangem.core.res.R
import com.tangem.core.ui.ds.row.token.TangemTokenRowUM
import com.tangem.core.ui.ds2.badge.TangemBadge
import com.tangem.core.ui.ds2.badge.TangemBadgeUM
import com.tangem.core.ui.ds2.filter.TangemFilterItemUM
import com.tangem.core.ui.ds2.menu.TangemMenu
import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.stringReference
import com.tangem.core.ui.message.ModalMessage
import com.tangem.domain.account.models.AccountStatusList
import com.tangem.domain.account.status.supplier.MultiAccountStatusListSupplier
import com.tangem.domain.account.status.usecase.IsAccountsModeEnabledUseCase
import com.tangem.domain.appcurrency.GetSelectedAppCurrencyUseCase
import com.tangem.domain.appcurrency.model.AppCurrency
import com.tangem.domain.balancehiding.GetBalanceHidingSettingsUseCase
import com.tangem.domain.common.wallets.UserWalletsListRepository
import com.tangem.domain.earn.EarnErrorResolver
import com.tangem.domain.earn.model.EarnTokensBatchFlow
import com.tangem.domain.earn.model.EarnTokensBatchingContext
import com.tangem.domain.earn.model.EarnTokensListConfig
import com.tangem.domain.earn.usecase.GetEarnTokensBatchFlowUseCase
import com.tangem.domain.markets.CoinIndicators
import com.tangem.domain.markets.CoinIndicators.Reading.Signal
import com.tangem.domain.markets.CoinIndicatorsFetchException
import com.tangem.domain.markets.FetchCoinIndicatorsUseCase
import com.tangem.domain.markets.GetCoinIndicatorsUpdatesUseCase
import com.tangem.domain.models.StatusSource
import com.tangem.domain.models.account.AccountId
import com.tangem.domain.models.account.AccountStatus
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.currency.CryptoCurrencyStatus
import com.tangem.domain.models.currency.yieldSupplyKey
import com.tangem.domain.models.earn.*
import com.tangem.domain.models.network.Network
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.models.wallet.UserWalletIcon
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.staking.model.StakingAvailability
import com.tangem.domain.staking.model.StakingBalance
import com.tangem.domain.staking.model.StakingIntegrationID
import com.tangem.domain.staking.model.StakingOption
import com.tangem.domain.staking.usecase.StakingAvailabilityListUseCase
import com.tangem.domain.wallets.usecase.GetWalletIconUseCase
import com.tangem.domain.yield.supply.usecase.YieldSupplyApyFlowUseCase
import com.tangem.features.commonfeatures.api.addtoportfolio.AddToPortfolioManager
import com.tangem.features.commonfeatures.api.portfolioselector.PortfolioFetcher
import com.tangem.features.commonfeatures.api.portfolioselector.PortfolioSelectorBridge
import com.tangem.features.commonfeatures.api.portfolioselector.PortfolioSelectorController
import com.tangem.features.earn.api.EarnFeatureEntry
import com.tangem.features.earn.api.overview.EarnOverviewSupplier
import com.tangem.features.earn.api.overview.EarnOverviews
import com.tangem.features.foryou.ForYouComponent
import com.tangem.features.foryou.impl.analytics.ForYouAnalyticsEvent
import com.tangem.features.foryou.impl.components.state.MarketChartUM
import com.tangem.features.foryou.impl.createLoadedValue
import com.tangem.features.foryou.impl.entity.EarnOpportunitiesUM
import com.tangem.features.foryou.impl.entity.ForYouBottomSheetConfig
import com.tangem.features.foryou.impl.entity.ForYouUM
import com.tangem.features.foryou.impl.entity.PortfolioReviewUM
import com.tangem.features.foryou.impl.model.converter.ForYouWalletHeaderConverter
import com.tangem.features.foryou.impl.model.converter.TOP_EARN_TOKENS_BATCH_SIZE
import com.tangem.features.foryou.impl.model.converter.earnOpportunities.createEarnOverviews
import com.tangem.features.foryou.impl.model.converter.earnOpportunities.items
import com.tangem.features.foryou.impl.toggles.ForYouFeatureToggles
import com.tangem.features.foryou.model.ForYouPeriod
import com.tangem.features.staking.api.StakingFeatureEntry
import com.tangem.features.yield.supply.api.YieldSupplyFeatureEntry
import com.tangem.pagination.Batch
import com.tangem.pagination.BatchAction
import com.tangem.pagination.BatchListState
import com.tangem.pagination.PaginationStatus
import com.tangem.test.core.createTestingCoroutineDispatcherProvider
import com.tangem.test.mock.MockAccounts
import com.tangem.utils.StringsSigns.THREE_STARS
import io.mockk.*
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.MethodSource
import java.math.BigDecimal

@OptIn(ExperimentalCoroutinesApi::class)
internal class ForYouModelTest {

    private val multiAccountStatusListSupplier: MultiAccountStatusListSupplier = mockk()
    private val getSelectedAppCurrencyUseCase: GetSelectedAppCurrencyUseCase = mockk()
    private val getBalanceHidingSettingsUseCase: GetBalanceHidingSettingsUseCase = mockk()
    private val yieldSupplyApyFlowUseCase: YieldSupplyApyFlowUseCase = mockk()
    private val getEarnTokensBatchFlowUseCase: GetEarnTokensBatchFlowUseCase = mockk()
    private val stakingAvailabilityListUseCase: StakingAvailabilityListUseCase = mockk()
    private val isAccountsModeEnabledUseCase: IsAccountsModeEnabledUseCase = mockk()
    private val fetchCoinIndicatorsUseCase: FetchCoinIndicatorsUseCase = mockk()
    private val getCoinIndicatorsUpdatesUseCase: GetCoinIndicatorsUpdatesUseCase = mockk()
    private val earnErrorResolver: EarnErrorResolver = mockk()
    private val addToPortfolioManagerFactory: AddToPortfolioManager.Factory = mockk()
    private val portfolioFetcherFactory: PortfolioFetcher.Factory = mockk(relaxed = true)
    private val portfolioSelectorBridge: PortfolioSelectorBridge = mockk()
    private val portfolioSelectorBridgeFactory: PortfolioSelectorBridge.Factory = mockk()
    private val router: Router = mockk(relaxUnitFun = true)
    private val analyticsEventHandler: AnalyticsEventHandler = mockk(relaxUnitFun = true)
    private val forYouFeatureToggles: ForYouFeatureToggles = mockk {
        every { isTokenOutlookStatesEnabled } returns false
        every { isPeriodDropdownEnabled } returns false
        every { isTokenSummaryButtonEnabled } returns false
        every { isEarnOpportunitiesChartEnabled } returns true
        every { isSwapTokenFilterEnabled } returns false
    }
    private val earnOverviewSupplier: EarnOverviewSupplier = mockk()

    // A working controller fake: selecting accounts pushes them into the flow the model observes.
    private val selectedAccountsFlow = MutableStateFlow<Set<AccountId>>(emptySet())
    private val portfolioSelectorController: PortfolioSelectorController = mockk(relaxed = true) {
        every { selectedAccounts } returns selectedAccountsFlow
        every { selectedAccountsSync } answers { selectedAccountsFlow.value }
        every { selectAccount(any<Set<AccountId>>()) } answers { selectedAccountsFlow.value = firstArg() }
    }

    private val earnSelectedAccountsFlow = MutableStateFlow<Set<AccountId>>(emptySet())
    private val earnPortfolioSelectorController: PortfolioSelectorController = mockk(relaxed = true) {
        every { selectedAccounts } returns earnSelectedAccountsFlow
        every { selectedAccountsSync } answers { earnSelectedAccountsFlow.value }
        every { selectAccount(any<Set<AccountId>>()) } answers { earnSelectedAccountsFlow.value = firstArg() }
    }
    private val uiMessageSender: UiMessageSender = mockk(relaxUnitFun = true)

    private val selectedUserWalletFlow = MutableStateFlow<UserWallet?>(null)
    private val userWalletsFlow = MutableStateFlow<List<UserWallet>?>(emptyList())
    private val userWalletsListRepository: UserWalletsListRepository = mockk(relaxed = true) {
        every { selectedUserWallet } returns selectedUserWalletFlow
        every { userWallets } returns userWalletsFlow
    }

    private val getWalletIconUseCase: GetWalletIconUseCase = mockk()
    private val walletHeaderConverter = ForYouWalletHeaderConverter(
        getWalletIconUseCase = getWalletIconUseCase,
        walletIconUMConverter = WalletIconUMConverter(),
    )

    private var model: ForYouModel? = null
    private var allEarnTokensClicked = false
    private val tokenClickPeriodIds = mutableListOf<String?>()
    private val tokenClickAccountIds = mutableListOf<Set<AccountId>?>()
    private val tokenClicks = mutableListOf<CryptoCurrency>()
    private val marketDataClicks = mutableListOf<CryptoCurrency>()

    @BeforeEach
    fun setup() {
        clearMocks(analyticsEventHandler, answers = false)
        allEarnTokensClicked = false
        tokenClickAccountIds.clear()
        tokenClickPeriodIds.clear()
        tokenClicks.clear()
        marketDataClicks.clear()
        every { forYouFeatureToggles.isTokenSummaryButtonEnabled } returns false
        // Default: a real, non-empty emission so the model's `getOrElse { Default }` mapping path is
        // actually exercised in every test, not bypassed by an empty flow.
        every { getSelectedAppCurrencyUseCase() } returns flowOf(AppCurrency.Default.right())
        every { getBalanceHidingSettingsUseCase.isBalanceHidden() } returns flowOf(false)
        every { portfolioSelectorBridgeFactory.create(any(), any(), any()) } returns portfolioSelectorBridge
        every { yieldSupplyApyFlowUseCase() } returns flowOf(emptyMap())
        every { earnOverviewSupplier(any()) } returns flowOf(EarnOverviews.Empty)
        coEvery { stakingAvailabilityListUseCase.invokeSync(any(), any()) } returns emptyMap()
        coEvery { isAccountsModeEnabledUseCase.invokeSync() } returns false
        coEvery { fetchCoinIndicatorsUseCase(any(), any()) } returns Unit.right()
        every { getCoinIndicatorsUpdatesUseCase() } returns MutableStateFlow(emptyMap())
        every { getWalletIconUseCase(any()) } returns UserWalletIcon.Stub(cardsCount = 1)
        stubTopEarnTokens(status = PaginationStatus.None)
    }

    @AfterEach
    fun tearDown() {
        model?.onDestroy()
        model = null
    }

    @Nested
    inner class InitialState {

        @Test
        fun `GIVEN model created WHEN not yet advanced THEN uiState is Loading with skeleton rows`() = runTest {
            // Arrange
            every { multiAccountStatusListSupplier.invokeAsMap() } returns flowOf(linkedMapOf())

            // Act
            val model = createModel(testScope = this)

            // Assert — before advancing, the model exposes skeleton placeholder rows
            val loading = model.uiState.value.portfolioReviewUM as PortfolioReviewUM.Loading
            assertThat(loading.tokenList).hasSize(4)
            assertThat(loading.tokenList.all { it.tokenRowUM is TangemTokenRowUM.Loading }).isTrue()
            assertThat(loading.marketChartUM).isInstanceOf(MarketChartUM.NoData::class.java)
        }

        @Test
        fun `GIVEN model created WHEN not yet advanced THEN earn section is Loading with skeleton rows`() = runTest {
            // Arrange
            every { multiAccountStatusListSupplier.invokeAsMap() } returns flowOf(linkedMapOf())

            // Act
            val model = createModel(testScope = this)

            // Assert
            val loading = model.uiState.value.earnOpportunities as EarnOpportunitiesUM.Loading
            assertThat(loading.items).hasSize(5)
            assertThat(loading.items.all { it.tokenRowUM is TangemTokenRowUM.Loading }).isTrue()
        }
        @Test
        fun `GIVEN model created WHEN not yet advanced THEN period filter lists ForYouPeriod with Day selected`() =
            runTest {
                // Arrange
                every { multiAccountStatusListSupplier.invokeAsMap() } returns flowOf(linkedMapOf())

                // Act
                val model = createModel(testScope = this)

                // Assert
                val state = model.uiState.value
                assertThat(state.periodFilter.selected).isEqualTo(ForYouPeriod.Day.title)
                assertThat(state.periodItems().map { it.label })
                    .containsExactlyElementsIn(ForYouPeriod.entries.map { it.title })
                    .inOrder()
                assertThat(state.periodItems().single { it.isSelected }.label).isEqualTo(ForYouPeriod.Day.title)
            }
    }

    @Nested
    inner class ContentState {

        @Test
        fun `GIVEN selected wallet and statuses emitted WHEN advanced THEN uiState becomes Content`() = runTest {
            // Arrange
            val currency = createCoin(rawCurrencyId = "btc", symbol = "BTC")
            stubSelectedWallet(currencies = listOf(createStatus(currency, loadedValue(BigDecimal("100")))))

            // Act
            val model = createModel(testScope = this)
            advanceUntilIdle()

            // Assert
            val content = model.uiState.value.portfolioReviewUM as PortfolioReviewUM.Content
            assertThat(content.tokenList.map { it.tokenRowUM.id }).containsExactly("btc")
            assertThat(content.marketChartUM).isInstanceOf(MarketChartUM.Loaded::class.java)
            assertThat(model.uiState.value.notifications).isEmpty()
        }

        @Test
        fun `GIVEN total balance from outdated source WHEN advanced THEN outdated-data notification is shown`() =
            runTest {
                // Arrange
                val currency = createCoin(rawCurrencyId = "btc", symbol = "BTC")
                stubSelectedWallet(
                    currencies = listOf(
                        createStatus(currency, loadedValue(BigDecimal("100"), source = StatusSource.ONLY_CACHE)),
                    ),
                )

                // Act
                val model = createModel(testScope = this)
                advanceUntilIdle()

                // Assert
                assertThat(model.uiState.value.notifications).containsExactly(ForYouNotification.UsedOutdatedData)
            }

        @Test
        fun `GIVEN nothing earn-eligible and loaded suggestions WHEN advanced THEN earn section suggests them`() =
            runTest {
                // Arrange — the portfolio coin has no earn option; the top-earn batch has one suggestion
                val currency = createCoin(rawCurrencyId = "btc", symbol = "BTC")
                stubSelectedWallet(currencies = listOf(createStatus(currency, loadedValue(BigDecimal("100")))))
                stubTopEarnTokens(
                    status = PaginationStatus.EndOfPagination,
                    suggestions = listOf(createTopEarnSuggestion()),
                )

                // Act
                val model = createModel(testScope = this)
                advanceUntilIdle()

                // Assert
                val earn = model.uiState.value.earnOpportunities as EarnOpportunitiesUM.Content
                assertThat(earn.items.map { it.tokenRowUM.id }).containsExactly("coin-solana")
            }

        @Test
        fun `GIVEN model created WHEN advanced THEN top-earn tokens requested as one full-config reload`() = runTest {
            // Arrange
            val contextSlot: CapturingSlot<EarnTokensBatchingContext> = slot()
            val batchFlow: EarnTokensBatchFlow = mockk {
                every { state } returns MutableStateFlow(
                    BatchListState(data = emptyList(), status = PaginationStatus.None),
                )
            }
            every { getEarnTokensBatchFlowUseCase(capture(contextSlot), any()) } returns batchFlow
            every { multiAccountStatusListSupplier.invokeAsMap() } returns flowOf(linkedMapOf())

            // Act
            createModel(testScope = this)
            advanceUntilIdle()

            // Assert — a single Reload action with the unfiltered config, sized for one batch
            verify { getEarnTokensBatchFlowUseCase(any(), TOP_EARN_TOKENS_BATCH_SIZE) }
            val action = contextSlot.captured.actionsFlow.first() as BatchAction.Reload
            assertThat(action.requestParams).isEqualTo(
                EarnTokensListConfig(type = null, networks = null, isForEarn = false, isVaultsIncluded = false),
            )
        }

        @Test
        fun `GIVEN top-earn batch fails to load WHEN advanced THEN error resolved and no suggestions shown`() =
            runTest {
                // Arrange
                val failure = RuntimeException("network down")
                every { earnErrorResolver.resolve(failure) } returns EarnError.NotHttpError()
                stubTopEarnTokens(status = PaginationStatus.InitialLoadingError(failure))
                every { multiAccountStatusListSupplier.invokeAsMap() } returns flowOf(linkedMapOf())

                // Act
                val model = createModel(testScope = this)
                advanceUntilIdle()

                // Assert
                verify { earnErrorResolver.resolve(failure) }
                val earn = model.uiState.value.earnOpportunities as EarnOpportunitiesUM.Content
                assertThat(earn.tokenList).isEmpty()
            }
    }

    @Nested
    inner class LockedWallets {

        @Test
        fun `GIVEN a locked wallet WHEN advanced THEN only its unlocked sibling is preselected`() = runTest {
            // Arrange
            val (unlockedAccounts, _) = stubUnlockedAndLockedWallets()

            // Act
            createModel(testScope = this)
            advanceUntilIdle()

            // Assert — a locked wallet sits behind the lock screen, so its accounts must not be picked
            assertThat(selectedAccountsFlow.value)
                .containsExactly(unlockedAccounts.accountStatuses.single().accountId)
        }

        @Test
        fun `GIVEN a locked wallet WHEN advanced THEN it is out of the total and the filter stays inactive`() =
            runTest {
                // Arrange
                stubUnlockedAndLockedWallets()

                // Act
                val model = createModel(testScope = this)
                advanceUntilIdle()

                // Assert — the chip is the only window into totalAccountsCount: it stays Inactive only while
                // the selection covers every account the screen counts, so an Active chip here would mean the
                // locked wallet is still counted and the user sees a filter they never applied
                val state = model.uiState.value
                assertThat(state.portfolioFilter).isInstanceOf(TangemFilterItemUM.Inactive::class.java)
                val content = state.portfolioReviewUM as PortfolioReviewUM.Content
                assertThat(content.tokenList.map { it.tokenRowUM.id }).containsExactly("btc")
            }
    }

    @Nested
    inner class ExpandClick {

        @Test
        fun `GIVEN multi-network asset clicked twice THEN isExpanded toggles back to false`() = runTest {
            // Arrange — a single-network row navigates instead of expanding, so use one asset spanning two
            // networks (same symbol, different networks) to exercise the expand/collapse toggle wiring
            val onFirstNetwork = createCoin(
                rawCurrencyId = "btc",
                symbol = "BTC",
                networkRawId = "bitcoin",
                idValue = "coin-btc-bitcoin",
            )
            val onSecondNetwork = createCoin(
                rawCurrencyId = "btc",
                symbol = "BTC",
                networkRawId = "ethereum",
                idValue = "coin-btc-ethereum",
            )
            stubSelectedWallet(
                currencies = listOf(
                    createStatus(onFirstNetwork, loadedValue(BigDecimal("100"))),
                    createStatus(onSecondNetwork, loadedValue(BigDecimal("200"))),
                ),
            )
            val model = createModel(testScope = this)
            advanceUntilIdle()
            val initialContent = model.uiState.value.portfolioReviewUM as PortfolioReviewUM.Content
            assertThat(initialContent.tokenList.single().isExpanded).isFalse()

            // Act — click once to expand
            initialContent.assetRow().onItemClick?.invoke()
            advanceUntilIdle()

            // Assert
            val expandedContent = model.uiState.value.portfolioReviewUM as PortfolioReviewUM.Content
            assertThat(expandedContent.tokenList.single().isExpanded).isTrue()

            // Act — click again to collapse
            expandedContent.assetRow().onItemClick?.invoke()
            advanceUntilIdle()

            // Assert
            val collapsedContent = model.uiState.value.portfolioReviewUM as PortfolioReviewUM.Content
            assertThat(collapsedContent.tokenList.single().isExpanded).isFalse()
        }

        @Test
        fun `GIVEN accounts mode on and earn-eligible account WHEN account row clicked THEN it expands`() = runTest {
            // Arrange — accounts mode makes each earn account an expandable row; a held, stakeable,
            // not-yet-active token lands the earn section in the potential-rewards (account-row) branch
            coEvery { isAccountsModeEnabledUseCase.invokeSync() } returns true
            val currency = createCoin(rawCurrencyId = "eth", symbol = "ETH")
            val option: StakingOption.P2PEthPool = mockk {
                every { apy } returns BigDecimal("0.05")
                every { integrationId } returns StakingIntegrationID.P2PEthPool
            }
            coEvery { stakingAvailabilityListUseCase.invokeSync(any(), any()) } returns
                mapOf(currency to StakingAvailability.Available(option))
            stubSelectedWallet(currencies = listOf(createStatus(currency, loadedValue(BigDecimal("100")))))
            val model = createModel(testScope = this)
            advanceUntilIdle()
            val accountRow = (model.uiState.value.earnOpportunities as EarnOpportunitiesUM.Content).items.first()
            assertThat(accountRow.isExpandable).isTrue()
            assertThat(accountRow.isExpanded).isFalse()

            // Act — click the expandable account row
            (accountRow.tokenRowUM as TangemTokenRowUM.Content).onItemClick?.invoke()
            advanceUntilIdle()

            // Assert — the earn-section expand wiring toggled isExpanded on that row
            val expanded = (model.uiState.value.earnOpportunities as EarnOpportunitiesUM.Content).items.first()
            assertThat(expanded.isExpanded).isTrue()
        }
    }

    @Nested
    inner class PeriodClick {

        @Test
        fun `GIVEN Content state WHEN period clicked THEN selected segment updates without resetting rest`() =
            runTest {
                // Arrange
                val currency = createCoin(rawCurrencyId = "btc", symbol = "BTC")
                stubSelectedWallet(currencies = listOf(createStatus(currency, loadedValue(BigDecimal("100")))))
                val model = createModel(testScope = this)
                advanceUntilIdle()
                val stateBefore = model.uiState.value
                val weekItem = stateBefore.periodItems()[1]

                // Act
                weekItem.onClick()

                // Assert
                val stateAfter = model.uiState.value
                assertThat(stateAfter.periodItems().single { it.isSelected }.label).isEqualTo(weekItem.label)
                assertThat(stateAfter.periodFilter.selected).isEqualTo(weekItem.label)
                assertThat(stateAfter.portfolioReviewUM).isEqualTo(stateBefore.portfolioReviewUM)
            }
    }

    @Nested
    inner class PeriodDropdown {

        @Test
        fun `GIVEN toggle on WHEN model created THEN dropdown has Day selected and picker is kept`() = runTest {
            // Arrange
            every { multiAccountStatusListSupplier.invokeAsMap() } returns flowOf(linkedMapOf())

            // Act
            val model = createModel(testScope = this, isPeriodDropdownEnabled = true)

            // Assert
            val dropdown = model.uiState.value.periodDropdown!!
            assertThat(dropdown.selectedLabel).isEqualTo(resourceReference(R.string.for_you_period_24_hours))
            assertThat(dropdown.menu.isSelectable).isTrue()
            assertThat(dropdown.menu.selectedItems()).containsExactly(resourceReference(R.string.for_you_period_24_hours))
            assertThat(dropdown.menu.items().map { it.label }).containsExactly(
                resourceReference(R.string.for_you_period_24_hours),
                resourceReference(R.string.for_you_period_week),
                resourceReference(R.string.for_you_period_month),
            ).inOrder()
        }

        @Test
        fun `GIVEN toggle off WHEN model created THEN there is no dropdown`() = runTest {
            // Arrange
            every { multiAccountStatusListSupplier.invokeAsMap() } returns flowOf(linkedMapOf())

            // Act
            val model = createModel(testScope = this, isPeriodDropdownEnabled = false)

            // Assert
            assertThat(model.uiState.value.periodDropdown).isNull()
        }

        @Test
        fun `GIVEN toggle on WHEN Week picked THEN dropdown shows Week and analytics carries Week`() = runTest {
            // Arrange
            every { multiAccountStatusListSupplier.invokeAsMap() } returns flowOf(linkedMapOf())
            val model = createModel(testScope = this, isPeriodDropdownEnabled = true)
            advanceUntilIdle()

            // Act
            model.uiState.value.periodDropdown!!.menu.items()[1].onClick()

            // Assert
            val dropdown = model.uiState.value.periodDropdown!!
            assertThat(dropdown.selectedLabel).isEqualTo(resourceReference(R.string.for_you_period_week))
            assertThat(dropdown.menu.selectedItems()).containsExactly(resourceReference(R.string.for_you_period_week))
            verify(exactly = 1) { analyticsEventHandler.send(ForYouAnalyticsEvent.FilterInterval(period = "Week")) }
        }

        @Test
        fun `GIVEN Month selected WHEN accounts selection changes THEN period stays Month`() = runTest {
            // Arrange
            stubSelectedWallet(
                currencies = listOf(createStatus(createCoin("btc", "BTC"), loadedValue(BigDecimal("100")))),
            )
            val model = createModel(testScope = this, isPeriodDropdownEnabled = true)
            advanceUntilIdle()
            model.uiState.value.periodDropdown!!.menu.items()[2].onClick()

            // Act
            selectedAccountsFlow.value = emptySet()
            advanceUntilIdle()

            // Assert
            assertThat(model.uiState.value.periodDropdown!!.selectedLabel)
                .isEqualTo(resourceReference(R.string.for_you_period_month))
        }

        @Test
        fun `GIVEN toggle on and Week selected WHEN token row clicked THEN callback gets the Week id`() = runTest {
            // Arrange
            stubSelectedWallet(
                currencies = listOf(createStatus(createCoin("btc", "BTC"), loadedValue(BigDecimal("100")))),
            )
            val model = createModel(testScope = this, isPeriodDropdownEnabled = true)
            advanceUntilIdle()
            model.uiState.value.periodDropdown!!.menu.items()[1].onClick()
            advanceUntilIdle()

            // Act
            (model.uiState.value.portfolioReviewUM as PortfolioReviewUM.Content).assetRow().onItemClick?.invoke()
            advanceUntilIdle()

            // Assert
            assertThat(tokenClickPeriodIds).containsExactly(ForYouPeriod.Week.id)
        }

        @Test
        fun `GIVEN toggle off WHEN token row clicked THEN callback gets no period`() = runTest {
            // Arrange
            stubSelectedWallet(
                currencies = listOf(createStatus(createCoin("btc", "BTC"), loadedValue(BigDecimal("100")))),
            )
            val model = createModel(testScope = this, isPeriodDropdownEnabled = false)
            advanceUntilIdle()

            // Act
            (model.uiState.value.portfolioReviewUM as PortfolioReviewUM.Content).assetRow().onItemClick?.invoke()
            advanceUntilIdle()

            // Assert
            assertThat(tokenClickPeriodIds).containsExactly(null)
        }
    }

    @Nested
    inner class TokenClickAccounts {

        @Test
        fun `GIVEN filter toggle on and every account selected WHEN token row clicked THEN no account filter is passed`() =
            runTest {
                // Arrange
                stubTwoWalletsHoldingBtc()
                val model = createModel(testScope = this, isSwapTokenFilterEnabled = true)
                advanceUntilIdle()

                // Act
                model.clickAssetRow()
                advanceUntilIdle()

                // Assert
                assertThat(tokenClickAccountIds).containsExactly(null)
            }

        @Test
        fun `GIVEN filter toggle on and one account selected WHEN token row clicked THEN that account is passed`() =
            runTest {
                // Arrange
                val (_, otherAccounts) = stubTwoWalletsHoldingBtc()
                val otherAccountId = otherAccounts.accountStatuses.single().account.accountId
                val model = createModel(testScope = this, isSwapTokenFilterEnabled = true)
                advanceUntilIdle()
                portfolioSelectorController.selectAccount(setOf(otherAccountId))
                advanceUntilIdle()

                // Act
                model.clickAssetRow()
                advanceUntilIdle()

                // Assert
                assertThat(tokenClickAccountIds).containsExactly(setOf(otherAccountId))
            }

        @Test
        fun `GIVEN filter toggle off and one account selected WHEN token row clicked THEN no account filter is passed`() =
            runTest {
                // Arrange
                val (_, otherAccounts) = stubTwoWalletsHoldingBtc()
                val model = createModel(testScope = this, isSwapTokenFilterEnabled = false)
                advanceUntilIdle()
                portfolioSelectorController.selectAccount(
                    setOf(otherAccounts.accountStatuses.single().account.accountId),
                )
                advanceUntilIdle()

                // Act
                model.clickAssetRow()
                advanceUntilIdle()

                // Assert
                assertThat(tokenClickAccountIds).containsExactly(null)
            }

        private fun stubTwoWalletsHoldingBtc(): Pair<AccountStatusList, AccountStatusList> {
            val btc = createCoin("btc", "BTC")
            val accounts = createAccountStatusList(
                currencies = listOf(createStatus(btc, loadedValue(BigDecimal("100")))),
                walletId = WALLET_ID,
            )
            val otherAccounts = createAccountStatusList(
                currencies = listOf(createStatus(btc, loadedValue(BigDecimal("50")))),
                walletId = OTHER_WALLET_ID,
            )
            stubSelectedWalletMap(linkedMapOf(WALLET_ID to accounts, OTHER_WALLET_ID to otherAccounts))
            return accounts to otherAccounts
        }

        private fun ForYouModel.clickAssetRow() {
            (uiState.value.portfolioReviewUM as PortfolioReviewUM.Content).assetRow().onItemClick?.invoke()
        }
    }

    @Nested
    inner class ToggleOff {

        private val allSymbols = (1..12).map { "A$it" }.sorted()

        private fun twelveAssets() = (1..12).map { i ->
            createStatus(
                createCoin(rawCurrencyId = "a$i", symbol = "A$i", idValue = "coin-a$i"),
                loadedValue(BigDecimal(1000 - i * 10)),
            )
        }

        @Test
        fun `GIVEN toggle off and many assets WHEN advanced THEN only the wallet-wide fetch runs and Other is inert`() =
            runTest {
                // Arrange
                stubSelectedWallet(currencies = twelveAssets())

                // Act
                val model = createModel(testScope = this, isPeriodDropdownEnabled = false)
                advanceUntilIdle()

                // Assert
                coVerify(exactly = 1) { fetchCoinIndicatorsUseCase(allSymbols, any()) }
                coVerify(exactly = 1) { fetchCoinIndicatorsUseCase(any(), any()) }
                val other = (model.uiState.value.portfolioReviewUM as PortfolioReviewUM.Content).tokenList.last()
                assertThat(other.isExpandable).isFalse()
                assertThat(other.tokenList).isEmpty()
                assertThat((other.tokenRowUM as TangemTokenRowUM.Content).onItemClick).isNull()
                assertThat(model.uiState.value.periodDropdown).isNull()
            }

        @Test
        fun `GIVEN toggle off and portfolio emptied WHEN same symbols return THEN they are fetched again`() = runTest {
            // Arrange
            val currencies = listOf(createStatus(createCoin("btc", "BTC"), loadedValue(BigDecimal("100"))))
            val mapFlow = stubSelectedWalletMap(map = linkedMapOf(WALLET_ID to createAccountStatusList(currencies)))
            createModel(testScope = this, isPeriodDropdownEnabled = false)
            advanceUntilIdle()

            // Act
            mapFlow.value = linkedMapOf(WALLET_ID to createAccountStatusList(emptyList()))
            advanceUntilIdle()
            mapFlow.value = linkedMapOf(WALLET_ID to createAccountStatusList(currencies))
            advanceUntilIdle()

            // Assert
            coVerify(exactly = 2) { fetchCoinIndicatorsUseCase(listOf("BTC"), any()) }
        }
    }

    @Nested
    inner class OtherAssetsIndicators {

        private val topSymbols = (1..10).map { "A$it" }.sorted()
        private val otherSymbols = listOf("A11", "A12")

        private fun stubTwelveAssets() {
            stubSelectedWallet(
                currencies = (1..12).map { i ->
                    createStatus(
                        createCoin(rawCurrencyId = "a$i", symbol = "A$i", idValue = "coin-a$i"),
                        loadedValue(BigDecimal(1000 - i * 10)),
                    )
                },
            )
        }

        private fun PortfolioReviewUM.otherRow() = tokenList.last()

        @Test
        fun `GIVEN toggle on and Other collapsed WHEN advanced THEN only top asset symbols are fetched`() = runTest {
            // Arrange
            stubTwelveAssets()

            // Act
            createModel(testScope = this, isPeriodDropdownEnabled = true)
            advanceUntilIdle()

            // Assert
            coVerify(exactly = 1) { fetchCoinIndicatorsUseCase(topSymbols, any()) }
            coVerify(exactly = 0) { fetchCoinIndicatorsUseCase(otherSymbols, any()) }
        }

        @Test
        fun `GIVEN toggle on WHEN Other expanded THEN other symbols are fetched once`() = runTest {
            // Arrange
            stubTwelveAssets()
            val model = createModel(testScope = this, isPeriodDropdownEnabled = true)
            advanceUntilIdle()

            // Act — expand, collapse and expand again
            repeat(3) {
                (model.uiState.value.portfolioReviewUM.otherRow().tokenRowUM as TangemTokenRowUM.Content)
                    .onItemClick?.invoke()
                advanceUntilIdle()
            }

            // Assert
            val other = model.uiState.value.portfolioReviewUM.otherRow()
            assertThat(other.isExpanded).isTrue()
            assertThat(other.tokenList).hasSize(2)
            coVerify(exactly = 1) { fetchCoinIndicatorsUseCase(otherSymbols, any()) }
        }

        @Test
        fun `GIVEN other asset shares symbol with top asset WHEN Other expanded THEN symbol is not fetched again`() =
            runTest {
                // Arrange
                stubSelectedWallet(
                    currencies = (1..10).map { i ->
                        createStatus(
                            createCoin(rawCurrencyId = "a$i", symbol = "A$i", idValue = "coin-a$i"),
                            loadedValue(BigDecimal(1000 - i * 10)),
                        )
                    } + createStatus(
                        createCoin(rawCurrencyId = "dup", symbol = "A1", idValue = "coin-dup"),
                        loadedValue(BigDecimal(1)),
                    ),
                )
                val model = createModel(testScope = this, isPeriodDropdownEnabled = true)
                advanceUntilIdle()

                // Act
                (model.uiState.value.portfolioReviewUM.otherRow().tokenRowUM as TangemTokenRowUM.Content)
                    .onItemClick?.invoke()
                advanceUntilIdle()

                // Assert
                coVerify(exactly = 1) { fetchCoinIndicatorsUseCase(any(), any()) }
                coVerify(exactly = 1) { fetchCoinIndicatorsUseCase(topSymbols, any()) }
            }

        @Test
        fun `GIVEN other fetch failed WHEN Other expanded again THEN it is retried`() = runTest {
            // Arrange
            stubTwelveAssets()
            coEvery { fetchCoinIndicatorsUseCase(otherSymbols, any()) } returns RuntimeException("api down").left()
            val model = createModel(testScope = this, isPeriodDropdownEnabled = true)
            advanceUntilIdle()

            // Act — expand (fails), collapse, expand again
            repeat(3) {
                (model.uiState.value.portfolioReviewUM.otherRow().tokenRowUM as TangemTokenRowUM.Content)
                    .onItemClick?.invoke()
                advanceUntilIdle()
            }

            // Assert
            coVerify(exactly = 2) { fetchCoinIndicatorsUseCase(otherSymbols, any()) }
            val titles = model.uiState.value.portfolioReviewUM.otherRow().tokenList
                .map { (it as TangemTokenRowUM.Content).titleUM as TangemTokenRowUM.TitleUM.Content }
            assertThat(titles.map { it.isBadgeLoading }).containsExactly(false, false)
            assertThat(titles.mapNotNull { it.badge }).isEmpty()
        }

        @Test
        fun `GIVEN successful response omits a symbol WHEN Other expanded again THEN it is final and not loading`() =
            runTest {
                // Arrange — the use case returns Right while the store has no reading for the symbols
                stubTwelveAssets()
                val model = createModel(testScope = this, isPeriodDropdownEnabled = true)
                advanceUntilIdle()

                // Act
                repeat(3) {
                    (model.uiState.value.portfolioReviewUM.otherRow().tokenRowUM as TangemTokenRowUM.Content)
                        .onItemClick?.invoke()
                    advanceUntilIdle()
                }

                // Assert
                coVerify(exactly = 1) { fetchCoinIndicatorsUseCase(otherSymbols, any()) }
                val titles = model.uiState.value.portfolioReviewUM.otherRow().tokenList
                    .map { (it as TangemTokenRowUM.Content).titleUM as TangemTokenRowUM.TitleUM.Content }
                assertThat(titles.map { it.isBadgeLoading }).containsExactly(false, false)
            }

        @Test
        fun `GIVEN only one chunk failed WHEN Other expanded again THEN only the failed symbols are retried`() =
            runTest {
                // Arrange — A11 belongs to a succeeded chunk the backend omitted, A12 to the failed one
                stubTwelveAssets()
                coEvery { fetchCoinIndicatorsUseCase(otherSymbols, any()) } returns
                    CoinIndicatorsFetchException(failedSymbols = setOf("A12"), cause = RuntimeException("chunk")).left()
                val model = createModel(testScope = this, isPeriodDropdownEnabled = true)
                advanceUntilIdle()

                // Act — expand (partially fails), collapse, expand again
                repeat(3) {
                    (model.uiState.value.portfolioReviewUM.otherRow().tokenRowUM as TangemTokenRowUM.Content)
                        .onItemClick?.invoke()
                    advanceUntilIdle()
                }

                // Assert
                coVerify(exactly = 1) { fetchCoinIndicatorsUseCase(otherSymbols, any()) }
                coVerify(exactly = 1) { fetchCoinIndicatorsUseCase(listOf("A12"), any()) }
            }

        @Test
        fun `GIVEN top fetch failed WHEN portfolio emptied and restored THEN top symbols are fetched again`() =
            runTest {
                // Arrange
                val currencies = listOf(createStatus(createCoin("btc", "BTC"), loadedValue(BigDecimal("100"))))
                val mapFlow = stubSelectedWalletMap(
                    map = linkedMapOf(WALLET_ID to createAccountStatusList(currencies)),
                )
                coEvery { fetchCoinIndicatorsUseCase(listOf("BTC"), any()) } returns RuntimeException("down").left()
                createModel(testScope = this, isPeriodDropdownEnabled = true)
                advanceUntilIdle()

                // Act
                mapFlow.value = linkedMapOf(WALLET_ID to createAccountStatusList(emptyList()))
                advanceUntilIdle()
                mapFlow.value = linkedMapOf(WALLET_ID to createAccountStatusList(currencies))
                advanceUntilIdle()

                // Assert
                coVerify(exactly = 2) { fetchCoinIndicatorsUseCase(listOf("BTC"), any()) }
            }

        @Test
        fun `GIVEN only zero balances and toggle on WHEN advanced THEN displayed asset symbols are fetched`() =
            runTest {
                // Arrange — the empty state lists the held assets with badges, so their indicators are needed
                stubSelectedWallet(
                    currencies = listOf(
                        createStatus(createCoin("eth", "ETH"), loadedValue(BigDecimal.ZERO)),
                        createStatus(createCoin("btc", "BTC"), loadedValue(BigDecimal.ZERO)),
                    ),
                )

                // Act
                createModel(testScope = this, isPeriodDropdownEnabled = true)
                advanceUntilIdle()

                // Assert
                coVerify(exactly = 1) { fetchCoinIndicatorsUseCase(listOf("BTC", "ETH"), any()) }
            }

        @Test
        fun `GIVEN toggle flips on after creation WHEN portfolio re-emits THEN dropdown and top fetch appear`() =
            runTest {
                // Arrange
                val currencies = listOf(createStatus(createCoin("btc", "BTC"), loadedValue(BigDecimal("100"))))
                val mapFlow = stubSelectedWalletMap(
                    map = linkedMapOf(WALLET_ID to createAccountStatusList(currencies)),
                )
                val model = createModel(testScope = this, isPeriodDropdownEnabled = false)
                advanceUntilIdle()
                assertThat(model.uiState.value.periodDropdown).isNull()

                // Act
                every { forYouFeatureToggles.isPeriodDropdownEnabled } returns true
                val more = currencies + createStatus(createCoin("eth", "ETH"), loadedValue(BigDecimal("50")))
                mapFlow.value = linkedMapOf(WALLET_ID to createAccountStatusList(more))
                advanceUntilIdle()

                // Assert
                assertThat(model.uiState.value.periodDropdown).isNotNull()
                val other = (model.uiState.value.portfolioReviewUM as PortfolioReviewUM.Content).tokenList
                assertThat(other.map { it.tokenRowUM.id }).doesNotContain("for_you_other_assets")
                coVerify(exactly = 1) { fetchCoinIndicatorsUseCase(listOf("BTC", "ETH"), any()) }
            }

        @Test
        fun `GIVEN toggle off WHEN advanced THEN Other stays flat and all symbols are fetched at once`() = runTest {
            // Arrange
            stubTwelveAssets()

            // Act
            val model = createModel(testScope = this, isPeriodDropdownEnabled = false)
            advanceUntilIdle()

            // Assert
            val other = model.uiState.value.portfolioReviewUM.otherRow()
            assertThat(other.isExpandable).isFalse()
            coVerify(exactly = 1) { fetchCoinIndicatorsUseCase((topSymbols + otherSymbols).sorted(), any()) }
        }
    }

    @Nested
    inner class CoinIndicatorsBadge {

        @Test
        fun `GIVEN wallet with tokens WHEN advanced THEN indicators fetched once with normalized symbols`() =
            runTest {
                // Arrange — two assets plus a duplicate symbol on another network; the request must
                // carry each symbol once, uppercased and sorted
                stubSelectedWallet(
                    currencies = listOf(
                        createStatus(createCoin(rawCurrencyId = "eth", symbol = "eth"), loadedValue(BigDecimal("50"))),
                        createStatus(createCoin(rawCurrencyId = "btc", symbol = "BTC"), loadedValue(BigDecimal("100"))),
                        createStatus(
                            createCoin(
                                rawCurrencyId = "btc",
                                symbol = "BTC",
                                networkRawId = "bitcoin-2",
                                idValue = "coin-btc-2",
                            ),
                            loadedValue(BigDecimal("10")),
                        ),
                    ),
                )

                // Act
                createModel(testScope = this)
                advanceUntilIdle()

                // Assert
                coVerify(exactly = 1) { fetchCoinIndicatorsUseCase(listOf("BTC", "ETH"), any()) }
            }

        @Test
        fun `GIVEN selected wallet with no tokens WHEN advanced THEN indicators are not fetched`() = runTest {
            // Arrange — a wallet is selected but its portfolio is empty
            stubSelectedWallet(currencies = emptyList())

            // Act
            createModel(testScope = this)
            advanceUntilIdle()

            // Assert — empty symbol set is skipped, so no request is made
            coVerify(exactly = 0) { fetchCoinIndicatorsUseCase(any(), any()) }
        }

        @Test
        fun `GIVEN portfolio balances reorder WHEN advanced THEN indicators are not refetched`() = runTest {
            // Arrange — the same two symbols, first as [ETH, BTC] then reordered to [BTC, ETH]
            val ethFirst = listOf(
                createStatus(createCoin(rawCurrencyId = "eth", symbol = "ETH"), loadedValue(BigDecimal("50"))),
                createStatus(createCoin(rawCurrencyId = "btc", symbol = "BTC"), loadedValue(BigDecimal("100"))),
            )
            val mapFlow = stubSelectedWalletMap(
                map = linkedMapOf(WALLET_ID to createAccountStatusList(ethFirst)),
            )

            // Act — advance so the first fetch fires before re-emitting (MutableStateFlow conflates,
            // so without this the initial emission is swallowed and the assertion is meaningless)
            createModel(testScope = this)
            advanceUntilIdle()
            mapFlow.value = linkedMapOf(WALLET_ID to createAccountStatusList(ethFirst.reversed()))
            advanceUntilIdle()

            // Assert — the normalized+sorted symbol set is unchanged, so distinctUntilChanged suppresses it
            coVerify(exactly = 1) { fetchCoinIndicatorsUseCase(listOf("BTC", "ETH"), any()) }
        }

        @Test
        fun `GIVEN selected wallet switches WHEN advanced THEN indicators refetched for the new wallet symbols`() =
            runTest {
                // Arrange — two wallets, each holding a different coin
                val btc = createStatus(createCoin(rawCurrencyId = "btc", symbol = "BTC"), loadedValue(BigDecimal.TEN))
                val eth = createStatus(createCoin(rawCurrencyId = "eth", symbol = "ETH"), loadedValue(BigDecimal.ONE))
                // UserWalletId parses its value as hex, so the ids must be valid hex strings
                val walletA = MockUserWalletFactory.create().copy(walletId = UserWalletId("0a"))
                val walletB = MockUserWalletFactory.create().copy(walletId = UserWalletId("0b"))
                val map = linkedMapOf(
                    walletA.walletId to createAccountStatusList(listOf(btc), walletId = walletA.walletId),
                    walletB.walletId to createAccountStatusList(listOf(eth), walletId = walletB.walletId),
                )
                every { multiAccountStatusListSupplier.invokeAsMap() } returns flowOf(map)
                userWalletsFlow.value = listOf(walletA, walletB)
                selectedUserWalletFlow.value = walletA

                // Act
                createModel(testScope = this)
                advanceUntilIdle()
                selectedUserWalletFlow.value = walletB
                advanceUntilIdle()

                // Assert — one fetch per wallet, each carrying only that wallet's symbols (per-argument
                // verify catches an accidental refetch with the wrong symbol set that exactly=2 would miss)
                coVerify(exactly = 1) { fetchCoinIndicatorsUseCase(listOf("BTC"), any()) }
                coVerify(exactly = 1) { fetchCoinIndicatorsUseCase(listOf("ETH"), any()) }
            }

        @Test
        fun `GIVEN indicators for held symbol WHEN advanced THEN asset row carries the sentiment badge`() =
            runTest {
                // Arrange
                val currency = createCoin(rawCurrencyId = "btc", symbol = "BTC")
                stubSelectedWallet(currencies = listOf(createStatus(currency, loadedValue(BigDecimal("100")))))
                stubIndicators(createIndicators("BTC", daySignal = Signal.POSITIVE, weekSignal = Signal.POSITIVE))

                // Act
                val model = createModel(testScope = this)
                advanceUntilIdle()

                // Assert
                val badge = model.assetBadge()
                assertThat(badge?.text).isEqualTo(resourceReference(R.string.common_positive))
                assertThat(badge?.status).isEqualTo(TangemBadge.Status.Success)
            }

        @Test
        fun `GIVEN Week period clicked WHEN advanced THEN badge reflects the WEEK reading`() = runTest {
            // Arrange — positive for DAY, negative for WEEK
            val currency = createCoin(rawCurrencyId = "btc", symbol = "BTC")
            stubSelectedWallet(currencies = listOf(createStatus(currency, loadedValue(BigDecimal("100")))))
            stubIndicators(createIndicators("BTC", daySignal = Signal.POSITIVE, weekSignal = Signal.NEGATIVE))
            val model = createModel(testScope = this)
            advanceUntilIdle()
            assertThat(model.assetBadge()?.text).isEqualTo(resourceReference(R.string.common_positive))

            // Act
            val state = model.uiState.value
            state.periodItems()[1].onClick()
            advanceUntilIdle()

            // Assert
            val badge = model.assetBadge()
            assertThat(badge?.text).isEqualTo(resourceReference(R.string.common_negative))
            assertThat(badge?.status).isEqualTo(TangemBadge.Status.Error)
        }

        @Test
        fun `GIVEN Day already selected WHEN Day clicked again THEN state is untouched`() = runTest {
            // Arrange
            val currency = createCoin(rawCurrencyId = "btc", symbol = "BTC")
            stubSelectedWallet(currencies = listOf(createStatus(currency, loadedValue(BigDecimal("100")))))
            val model = createModel(testScope = this)
            advanceUntilIdle()
            val stateBefore = model.uiState.value

            // Act — the initially selected Day segment is clicked again
            stateBefore.periodItems().first().onClick()
            advanceUntilIdle()

            // Assert — the early return leaves the state instance as-is
            assertThat(model.uiState.value).isSameInstanceAs(stateBefore)
        }

        @Test
        fun `GIVEN empty store and failing fetch WHEN advanced THEN rows render without a badge`() = runTest {
            // Arrange — the session store has nothing and the refresh fails
            val currency = createCoin(rawCurrencyId = "btc", symbol = "BTC")
            stubSelectedWallet(currencies = listOf(createStatus(currency, loadedValue(BigDecimal("100")))))
            coEvery { fetchCoinIndicatorsUseCase(any(), any()) } returns RuntimeException("api down").left()

            // Act
            val model = createModel(testScope = this)
            advanceUntilIdle()

            // Assert — content still renders, just badge-less
            val content = model.uiState.value.portfolioReviewUM as PortfolioReviewUM.Content
            assertThat(content.tokenList).isNotEmpty()
            assertThat(model.assetBadge()).isNull()
        }

        @Test
        fun `GIVEN store already holds readings WHEN fetch fails THEN badge renders from the session cache`() =
            runTest {
                // Arrange — a previous screen's fetch populated the session store; this refresh fails
                val currency = createCoin(rawCurrencyId = "btc", symbol = "BTC")
                stubSelectedWallet(currencies = listOf(createStatus(currency, loadedValue(BigDecimal("100")))))
                stubIndicators(createIndicators("BTC", daySignal = Signal.POSITIVE, weekSignal = Signal.POSITIVE))
                coEvery { fetchCoinIndicatorsUseCase(any(), any()) } returns RuntimeException("api down").left()

                // Act
                val model = createModel(testScope = this)
                advanceUntilIdle()

                // Assert — stored readings survive the failed refresh
                assertThat(model.assetBadge()?.text).isEqualTo(resourceReference(R.string.common_positive))
            }

        /** Simulates the session store already holding [indicators] (keyed by uppercase symbol). */
        private fun stubIndicators(vararg indicators: CoinIndicators) {
            every { getCoinIndicatorsUpdatesUseCase() } returns
                MutableStateFlow(indicators.associateBy { it.symbol.uppercase() })
        }

        private fun ForYouModel.assetBadge(): TangemBadgeUM? {
            val content = uiState.value.portfolioReviewUM as PortfolioReviewUM.Content
            return (content.assetRow().titleUM as TangemTokenRowUM.TitleUM.Content).badge
        }

        private fun createIndicators(symbol: String, daySignal: Signal, weekSignal: Signal): CoinIndicators =
            CoinIndicators(
                symbol = symbol,
                readings = listOf(
                    createReading(signal = daySignal, timeframe = CoinIndicators.Reading.Timeframe.DAY),
                    createReading(signal = weekSignal, timeframe = CoinIndicators.Reading.Timeframe.WEEK),
                ),
            )

        private fun createReading(signal: Signal, timeframe: CoinIndicators.Reading.Timeframe) =
            CoinIndicators.Reading(
                type = CoinIndicators.Reading.Type.RSI,
                name = "RSI",
                timeframe = timeframe,
                value = null,
                signal = signal,
                updatedAt = null,
            )
    }

    @Nested
    inner class TokenClick {

        @Test
        fun `GIVEN button toggle off and token without outlook WHEN token clicked THEN outlook screen opens`() = runTest {
            // Arrange
            val currency = stubHeldToken(readings = allNotAvailable())

            // Act
            val model = createModel(testScope = this)
            advanceUntilIdle()
            model.clickAssetRow()
            advanceUntilIdle()

            // Assert
            assertThat(tokenClicks).containsExactly(currency)
            assertThat(marketDataClicks).isEmpty()
        }

        @Test
        fun `GIVEN button toggle on and token without outlook WHEN token clicked THEN market data opens`() = runTest {
            // Arrange
            every { forYouFeatureToggles.isTokenSummaryButtonEnabled } returns true
            val currency = stubHeldToken(readings = allNotAvailable())

            // Act
            val model = createModel(testScope = this)
            advanceUntilIdle()
            model.clickAssetRow()
            advanceUntilIdle()

            // Assert
            assertThat(marketDataClicks).containsExactly(currency)
            assertThat(tokenClicks).isEmpty()
        }

        @Test
        fun `GIVEN button toggle on and custom token without outlook WHEN token clicked THEN outlook screen opens`() =
            runTest {
                // Arrange
                every { forYouFeatureToggles.isTokenSummaryButtonEnabled } returns true
                val currency = stubHeldToken(readings = allNotAvailable(), rawCurrencyId = null)

                // Act
                val model = createModel(testScope = this)
                advanceUntilIdle()
                model.clickAssetRow()
                advanceUntilIdle()

                // Assert
                assertThat(tokenClicks).containsExactly(currency)
                assertThat(marketDataClicks).isEmpty()
            }

        @Test
        fun `GIVEN button toggle on and two loaded indicators WHEN token clicked THEN outlook screen opens`() = runTest {
            // Arrange
            every { forYouFeatureToggles.isTokenSummaryButtonEnabled } returns true
            val currency = stubHeldToken(
                readings = listOf(
                    reading(CoinIndicators.Reading.Type.RSI, Signal.POSITIVE),
                    reading(CoinIndicators.Reading.Type.MACD, Signal.NEUTRAL),
                ),
            )

            // Act
            val model = createModel(testScope = this)
            advanceUntilIdle()
            model.clickAssetRow()
            advanceUntilIdle()

            // Assert
            assertThat(tokenClicks).containsExactly(currency)
            assertThat(marketDataClicks).isEmpty()
        }

        @Test
        fun `GIVEN button toggle on and indicators not loaded WHEN token clicked THEN outlook screen opens`() = runTest {
            // Arrange
            every { forYouFeatureToggles.isTokenSummaryButtonEnabled } returns true
            val currency = stubHeldToken(readings = null)

            // Act
            val model = createModel(testScope = this)
            advanceUntilIdle()
            model.clickAssetRow()
            advanceUntilIdle()

            // Assert
            assertThat(tokenClicks).containsExactly(currency)
            assertThat(marketDataClicks).isEmpty()
        }

        @Test
        fun `GIVEN button toggle on and no indicator readings WHEN token clicked THEN outlook screen opens`() = runTest {
            // Arrange
            every { forYouFeatureToggles.isTokenSummaryButtonEnabled } returns true
            val currency = stubHeldToken(readings = emptyList())

            // Act
            val model = createModel(testScope = this)
            advanceUntilIdle()
            model.clickAssetRow()
            advanceUntilIdle()

            // Assert
            assertThat(tokenClicks).containsExactly(currency)
            assertThat(marketDataClicks).isEmpty()
        }

        @Test
        fun `GIVEN button toggle on and response omits the symbol WHEN token clicked THEN outlook screen opens`() =
            runTest {
                // Arrange
                every { forYouFeatureToggles.isTokenSummaryButtonEnabled } returns true
                val currency = stubHeldToken(readings = allNotAvailable())
                val otherSymbolOnly = CoinIndicators(symbol = "BTC", readings = allNotAvailable())
                every { getCoinIndicatorsUpdatesUseCase() } returns MutableStateFlow(mapOf("BTC" to otherSymbolOnly))

                // Act
                val model = createModel(testScope = this)
                advanceUntilIdle()
                model.clickAssetRow()
                advanceUntilIdle()

                // Assert
                assertThat(tokenClicks).containsExactly(currency)
                assertThat(marketDataClicks).isEmpty()
            }

        @Test
        fun `GIVEN button toggle on and token without outlook WHEN token clicked THEN opened directly event sent`() =
            runTest {
                // Arrange
                every { forYouFeatureToggles.isTokenSummaryButtonEnabled } returns true
                val currency = stubHeldToken(readings = allNotAvailable())

                // Act
                val model = createModel(testScope = this)
                advanceUntilIdle()
                model.clickAssetRow()
                advanceUntilIdle()

                // Assert
                val expected = ForYouAnalyticsEvent.TokenPageOpenedDirectly(
                    token = currency.symbol,
                    blockchain = currency.network.name,
                )
                verify(exactly = 1) { analyticsEventHandler.send(expected) }
            }

        @Test
        fun `GIVEN button toggle on and two loaded indicators WHEN token clicked THEN opened directly not sent`() =
            runTest {
                // Arrange
                every { forYouFeatureToggles.isTokenSummaryButtonEnabled } returns true
                stubHeldToken(
                    readings = listOf(
                        reading(CoinIndicators.Reading.Type.RSI, Signal.POSITIVE),
                        reading(CoinIndicators.Reading.Type.MACD, Signal.NEUTRAL),
                    ),
                )

                // Act
                val model = createModel(testScope = this)
                advanceUntilIdle()
                model.clickAssetRow()
                advanceUntilIdle()

                // Assert
                verify(exactly = 0) {
                    analyticsEventHandler.send(ofType<ForYouAnalyticsEvent.TokenPageOpenedDirectly>())
                }
            }

        @Test
        fun `GIVEN button toggle off and token without outlook WHEN token clicked THEN opened directly not sent`() =
            runTest {
                // Arrange
                stubHeldToken(readings = allNotAvailable())

                // Act
                val model = createModel(testScope = this)
                advanceUntilIdle()
                model.clickAssetRow()
                advanceUntilIdle()

                // Assert
                verify(exactly = 0) {
                    analyticsEventHandler.send(ofType<ForYouAnalyticsEvent.TokenPageOpenedDirectly>())
                }
            }

        private fun stubHeldToken(
            readings: List<CoinIndicators.Reading>?,
            rawCurrencyId: String? = "usdt",
        ): CryptoCurrency {
            val currency = createCoin(rawCurrencyId = rawCurrencyId, symbol = "USDT")
            stubSelectedWallet(currencies = listOf(createStatus(currency, loadedValue(BigDecimal("100")))))
            val indicators = readings?.let { listOf(CoinIndicators(symbol = "USDT", readings = it)) }.orEmpty()
            every { getCoinIndicatorsUpdatesUseCase() } returns
                MutableStateFlow(indicators.associateBy { it.symbol.uppercase() })
            return currency
        }

        private fun allNotAvailable() = CoinIndicators.Reading.Type.entries.map { reading(it, Signal.NOT_AVAILABLE) }

        private fun reading(type: CoinIndicators.Reading.Type, signal: Signal) = CoinIndicators.Reading(
            type = type,
            name = type.name,
            timeframe = CoinIndicators.Reading.Timeframe.DAY,
            value = null,
            signal = signal,
            updatedAt = null,
        )

        private fun ForYouModel.clickAssetRow() {
            val content = uiState.value.portfolioReviewUM as PortfolioReviewUM.Content
            (content.assetRow().onItemClick)?.invoke()
        }
    }

    @Nested
    inner class EarnNavigation {

        @Test
        fun `GIVEN held yield-eligible token WHEN earn row clicked THEN yield-supply entry route is pushed`() =
            runTest {
                // Arrange — the token's backend rate is 5.5%
                val token = createYieldToken()
                every { yieldSupplyApyFlowUseCase() } returns flowOf(mapOf(token.yieldSupplyKey() to BigDecimal("5.5")))
                stubSelectedWallet(currencies = listOf(createStatus(token, loadedValue(BigDecimal("100")))))
                val model = createModel(testScope = this)
                advanceUntilIdle()

                // Act
                model.clickFirstEarnRow()

                // Assert — the raw percent string travels into the route
                val expected = YieldSupplyFeatureEntry(
                    userWalletId = WALLET_ID,
                    cryptoCurrency = token,
                    apy = "5.5",
                )
                verify { router.push(route = expected, onComplete = any()) }
            }

        @Test
        fun `GIVEN held stakeable token WHEN earn row clicked THEN staking route is pushed`() = runTest {
            // Arrange
            val currency = createCoin(rawCurrencyId = "eth", symbol = "ETH")
            val option: StakingOption.P2PEthPool = mockk {
                every { apy } returns BigDecimal("0.05")
                every { integrationId } returns StakingIntegrationID.P2PEthPool
            }
            coEvery { stakingAvailabilityListUseCase.invokeSync(any(), any()) } returns
                mapOf(currency to StakingAvailability.Available(option))
            stubSelectedWallet(currencies = listOf(createStatus(currency, loadedValue(BigDecimal("100")))))
            val model = createModel(testScope = this)
            advanceUntilIdle()

            // Act
            model.clickFirstEarnRow()

            // Assert
            val expected = StakingFeatureEntry(
                userWalletId = WALLET_ID,
                cryptoCurrency = currency,
                integrationId = StakingIntegrationID.P2PEthPool,
            )
            verify { router.push(route = expected, onComplete = any()) }
        }

        @ParameterizedTest
        @MethodSource("com.tangem.features.foryou.impl.model.ForYouModelTest#earnProductNavigationModels")
        fun `GIVEN Earn owns ETH WHEN earn row clicked THEN the active product screen or Earn entry opens`(
            navigation: EarnProductNavigationModel,
        ) = runTest {
            // Arrange — a token that is not earning yet keeps the rows on screen: with every token active the
            // section shows suggestions instead
            val currency = createCoin(rawCurrencyId = "eth", symbol = "ETH")
            val winnerRoute = stakingRoute(currency)
            every { earnOverviewSupplier(WALLET_ID) } returns flowOf(
                createEarnOverviews(
                    currency = currency,
                    isActive = navigation.isActive,
                    route = winnerRoute.takeIf { navigation.hasOwnScreen },
                ),
            )
            val idleToken = createYieldToken()
            every { yieldSupplyApyFlowUseCase() } returns flowOf(mapOf(idleToken.yieldSupplyKey() to BigDecimal("5.5")))
            stubSelectedWallet(
                currencies = listOf(
                    createStatus(currency, loadedValue(BigDecimal("100"))),
                    createStatus(idleToken, loadedValue(BigDecimal("100"))),
                ),
            )
            val model = createModel(testScope = this)
            advanceUntilIdle()
            val expected = if (navigation.isOwnScreenExpected) {
                winnerRoute
            } else {
                EarnFeatureEntry(
                    userWalletId = WALLET_ID,
                    cryptoCurrency = currency,
                    source = EarnFeatureEntry.Source.ForYou,
                    start = EarnFeatureEntry.Start.Auto,
                )
            }

            // Act
            model.clickEarnRow(currency.id.value)

            // Assert
            verify(exactly = 1) { router.push(route = expected, onComplete = any()) }
        }

        @Test
        fun `GIVEN active Earn product among several WHEN earn row clicked THEN the yield sheet opens`() = runTest {
            // Arrange — a token that is not earning yet keeps the rows on screen
            val currency = createCoin(rawCurrencyId = "eth", symbol = "ETH")
            every { earnOverviewSupplier(WALLET_ID) } returns flowOf(
                createEarnOverviews(
                    currency = currency,
                    isActive = true,
                    route = stakingRoute(currency),
                    productCount = 3,
                ),
            )
            val idleToken = createYieldToken()
            every { yieldSupplyApyFlowUseCase() } returns flowOf(mapOf(idleToken.yieldSupplyKey() to BigDecimal("5.5")))
            stubSelectedWallet(
                currencies = listOf(
                    createStatus(currency, loadedValue(BigDecimal("100"))),
                    createStatus(idleToken, loadedValue(BigDecimal("100"))),
                ),
            )
            val model = createModel(testScope = this)
            val slotHost = FakeSlotHost(model.bottomSheetNavigation)
            advanceUntilIdle()

            // Act
            model.clickEarnRow(currency.id.value)

            // Assert
            assertThat(slotHost.configuration).isEqualTo(ForYouBottomSheetConfig.EarnYieldSheet(WALLET_ID, currency))
            verify(exactly = 0) { router.push(route = any(), onComplete = any()) }
        }

        @Test
        fun `GIVEN unheld suggestion WHEN earn row clicked THEN add sheet loads multi-currency wallets without joint`() =
            runTest {
                // Arrange
                every { addToPortfolioManagerFactory.create(any(), any(), any(), any()) } returns mockk(relaxed = true)
                val currency = createCoin(rawCurrencyId = "btc", symbol = "BTC")
                stubSelectedWallet(currencies = listOf(createStatus(currency, loadedValue(BigDecimal("100")))))
                stubTopEarnTokens(
                    status = PaginationStatus.EndOfPagination,
                    suggestions = listOf(createTopEarnSuggestion()),
                )
                val model = createModel(testScope = this)
                advanceUntilIdle()

                // Act
                model.clickFirstEarnRow()
                advanceUntilIdle()

                // Assert
                verify(exactly = 1) {
                    portfolioSelectorBridgeFactory.create(
                        mode = PortfolioFetcher.Mode.All(isOnlyMultiCurrency = true),
                        scope = any(),
                        isJointAccountsIncluded = false,
                    )
                }
                verify(exactly = 1) {
                    addToPortfolioManagerFactory.create(
                        scope = any(),
                        settings = AddToPortfolioManager.Settings(shouldSkipTokenActionsScreen = true),
                        analyticsParams = any(),
                        portfolioSelectorBridge = portfolioSelectorBridge,
                    )
                }
            }
    }

    @Nested
    inner class BalanceHiding {

        @Test
        fun `GIVEN balance hidden WHEN advanced THEN monetary amounts masked and percentages visible`() = runTest {
            // Arrange
            every { getBalanceHidingSettingsUseCase.isBalanceHidden() } returns flowOf(true)
            val currency = createCoin(rawCurrencyId = "btc", symbol = "BTC")
            stubSelectedWallet(currencies = listOf(createStatus(currency, loadedValue(BigDecimal("100")))))

            // Act
            val model = createModel(testScope = this)
            advanceUntilIdle()

            // Assert — the fiat balance is masked, the percentage share stays visible
            val content = model.uiState.value.portfolioReviewUM as PortfolioReviewUM.Content
            val assetRow = content.assetRow()
            assertThat(assetRow.topEndText()).isEqualTo(stringReference(THREE_STARS))
            assertThat(assetRow.bottomEndText()).isNotEqualTo(stringReference(THREE_STARS))

            // Assert — the donut total is masked, its top-holding percentage stays visible
            val chart = content.marketChartUM as MarketChartUM.Loaded
            assertThat(chart.donutChart.totalAmount).isEqualTo(stringReference(THREE_STARS))
            assertThat(chart.topHoldingPercent).isNotEqualTo(stringReference(THREE_STARS))
        }

        @Test
        fun `GIVEN balance not hidden WHEN advanced THEN monetary amounts are shown`() = runTest {
            // Arrange — the default stub already emits false
            val currency = createCoin(rawCurrencyId = "btc", symbol = "BTC")
            stubSelectedWallet(currencies = listOf(createStatus(currency, loadedValue(BigDecimal("100")))))

            // Act
            val model = createModel(testScope = this)
            advanceUntilIdle()

            // Assert — no masking is applied
            val content = model.uiState.value.portfolioReviewUM as PortfolioReviewUM.Content
            assertThat(content.assetRow().topEndText()).isNotEqualTo(stringReference(THREE_STARS))
            assertThat((content.marketChartUM as MarketChartUM.Loaded).donutChart.totalAmount)
                .isNotEqualTo(stringReference(THREE_STARS))
        }

        private fun TangemTokenRowUM.Content.topEndText(): TextReference =
            (topEndContentUM as TangemTokenRowUM.EndContentUM.Content).text

        private fun TangemTokenRowUM.Content.bottomEndText(): TextReference =
            (bottomEndContentUM as TangemTokenRowUM.EndContentUM.Content).text
    }

    @Nested
    inner class Analytics {

        @Test
        fun `GIVEN nothing WHEN model created THEN screen opened event is sent`() = runTest {
            // Arrange
            every { multiAccountStatusListSupplier.invokeAsMap() } returns flowOf(linkedMapOf())

            // Act
            createModel(testScope = this)

            // Assert
            verify(exactly = 1) { analyticsEventHandler.send(ForYouAnalyticsEvent.ScreenOpened) }
        }

        @Test
        fun `GIVEN model created WHEN portfolio filter clicked THEN account filter opened event is sent`() = runTest {
            // Arrange
            val currency = createCoin(rawCurrencyId = "btc", symbol = "BTC")
            stubSelectedWallet(currencies = listOf(createStatus(currency, loadedValue(BigDecimal("100")))))
            val model = createModel(testScope = this)
            advanceUntilIdle()

            // Act
            model.uiState.value.clickPortfolioFilter()

            // Assert
            verify(exactly = 1) { analyticsEventHandler.send(ForYouAnalyticsEvent.AccountFilterOpened) }
        }

        @Test
        fun `GIVEN selector sheet open WHEN accounts applied THEN apply selected event is sent`() = runTest {
            // Arrange — a slot host is required: DefaultSlotNavigation only relays events, so without one
            // the dismiss completion callback the model keys off never runs.
            val currency = createCoin(rawCurrencyId = "btc", symbol = "BTC")
            stubSelectedWallet(currencies = listOf(createStatus(currency, loadedValue(BigDecimal("100")))))
            val model = createModel(testScope = this)
            FakeSlotHost(model.bottomSheetNavigation)
            // Lets the programmatic default selection land first — it must not be taken for an Apply.
            advanceUntilIdle()
            model.uiState.value.clickPortfolioFilter()

            // Act — this is what the selector's Apply button does
            portfolioSelectorController.selectAccount(
                setOf(MockAccounts.createAccount(derivationIndex = 2, userWalletId = WALLET_ID).accountId),
            )
            advanceUntilIdle()

            // Assert
            verify(exactly = 1) { analyticsEventHandler.send(ForYouAnalyticsEvent.ApplySelected) }
        }

        @Test
        fun `GIVEN no sheet open WHEN default selection is applied THEN apply selected event is not sent`() = runTest {
            // Arrange — the model programmatically selects the default portfolio on init
            val currency = createCoin(rawCurrencyId = "btc", symbol = "BTC")
            stubSelectedWallet(currencies = listOf(createStatus(currency, loadedValue(BigDecimal("100")))))
            val model = createModel(testScope = this)
            FakeSlotHost(model.bottomSheetNavigation)

            // Act
            advanceUntilIdle()

            // Assert
            verify(exactly = 0) { analyticsEventHandler.send(ForYouAnalyticsEvent.ApplySelected) }
        }

        @Test
        fun `GIVEN Day selected WHEN Week period clicked THEN filter interval event carries Week`() = runTest {
            // Arrange
            every { multiAccountStatusListSupplier.invokeAsMap() } returns flowOf(linkedMapOf())
            val model = createModel(testScope = this)
            advanceUntilIdle()
            val state = model.uiState.value

            // Act
            state.periodItems()[1].onClick()

            // Assert
            verify(exactly = 1) {
                analyticsEventHandler.send(ForYouAnalyticsEvent.FilterInterval(period = "Week"))
            }
        }

        @Test
        fun `GIVEN Day selected WHEN Day period clicked again THEN no filter interval event is sent`() = runTest {
            // Arrange
            every { multiAccountStatusListSupplier.invokeAsMap() } returns flowOf(linkedMapOf())
            val model = createModel(testScope = this)
            advanceUntilIdle()
            val state = model.uiState.value

            // Act
            state.periodItems()[0].onClick()

            // Assert
            verify(exactly = 0) { analyticsEventHandler.send(ofType<ForYouAnalyticsEvent.FilterInterval>()) }
        }

        @Test
        fun `GIVEN loaded chart WHEN the donut is tapped twice THEN a diagram tap event is sent per tap`() = runTest {
            // Arrange
            val currency = createCoin(rawCurrencyId = "btc", symbol = "BTC")
            stubSelectedWallet(currencies = listOf(createStatus(currency, loadedValue(BigDecimal("100")))))
            val model = createModel(testScope = this)
            advanceUntilIdle()
            val content = model.uiState.value.portfolioReviewUM as PortfolioReviewUM.Content
            val donutChart = (content.marketChartUM as MarketChartUM.Loaded).donutChart

            // Act
            donutChart.onSegmentTap()
            donutChart.onSegmentTap()

            // Assert — every tap is reported, repeats are not collapsed
            verify(exactly = 2) { analyticsEventHandler.send(ForYouAnalyticsEvent.DiagramTap) }
        }

        @Test
        fun `GIVEN earn section WHEN explore all tokens clicked THEN event is sent and callback is invoked`() =
            runTest {
                // Arrange
                val currency = createCoin(rawCurrencyId = "btc", symbol = "BTC")
                stubSelectedWallet(currencies = listOf(createStatus(currency, loadedValue(BigDecimal("100")))))
                stubTopEarnTokens(
                    status = PaginationStatus.EndOfPagination,
                    suggestions = listOf(createTopEarnSuggestion()),
                )
                val model = createModel(testScope = this)
                advanceUntilIdle()

                // Act
                (model.uiState.value.earnOpportunities as EarnOpportunitiesUM.Content).onAllEarnTokensClick()

                // Assert
                verify(exactly = 1) { analyticsEventHandler.send(ForYouAnalyticsEvent.ExploreAllTokens) }
                assertThat(allEarnTokensClicked).isTrue()
            }

        @Test
        fun `GIVEN held stakeable token WHEN earn row clicked THEN earn token opened event reports Staking`() =
            runTest {
                // Arrange
                val currency = createCoin(rawCurrencyId = "eth", symbol = "ETH")
                val option: StakingOption.P2PEthPool = mockk {
                    every { apy } returns BigDecimal("0.05")
                    every { integrationId } returns StakingIntegrationID.P2PEthPool
                }
                coEvery { stakingAvailabilityListUseCase.invokeSync(any(), any()) } returns
                    mapOf(currency to StakingAvailability.Available(option))
                stubSelectedWallet(currencies = listOf(createStatus(currency, loadedValue(BigDecimal("100")))))
                val model = createModel(testScope = this)
                advanceUntilIdle()
                // Built outside verify: the event reads the currency's fields, which inside a verify block
                // would be recorded as matchers instead of plain calls.
                val expected = ForYouAnalyticsEvent.EarnTokenOpened(
                    token = currency.symbol,
                    blockchain = currency.network.name,
                    type = "Staking",
                )

                // Act
                model.clickFirstEarnRow()

                // Assert
                verify(exactly = 1) { analyticsEventHandler.send(expected) }
            }

        @Test
        fun `GIVEN Earn owns ETH without staking offer WHEN earn row clicked THEN event still reports Staking`() =
            runTest {
                // Arrange — no staking offer, only Earn
                val currency = createCoin(rawCurrencyId = "eth", symbol = "ETH")
                every { earnOverviewSupplier(WALLET_ID) } returns flowOf(createEarnOverviews(currency))
                stubSelectedWallet(currencies = listOf(createStatus(currency, loadedValue(BigDecimal("100")))))
                val model = createModel(testScope = this)
                advanceUntilIdle()
                val expected = ForYouAnalyticsEvent.EarnTokenOpened(
                    token = currency.symbol,
                    blockchain = currency.network.name,
                    type = "Staking",
                )

                // Act
                model.clickFirstEarnRow()

                // Assert
                verify(exactly = 1) { analyticsEventHandler.send(expected) }
            }

        @Test
        fun `GIVEN held yield-eligible token WHEN earn row clicked THEN earn token opened event reports Yield`() =
            runTest {
                // Arrange
                val token = createYieldToken()
                every { yieldSupplyApyFlowUseCase() } returns flowOf(mapOf(token.yieldSupplyKey() to BigDecimal("5.5")))
                stubSelectedWallet(currencies = listOf(createStatus(token, loadedValue(BigDecimal("100")))))
                val model = createModel(testScope = this)
                advanceUntilIdle()
                val expected = ForYouAnalyticsEvent.EarnTokenOpened(
                    token = token.symbol,
                    blockchain = token.network.name,
                    type = "Yield",
                )

                // Act
                model.clickFirstEarnRow()

                // Assert
                verify(exactly = 1) { analyticsEventHandler.send(expected) }
            }
    }

    /** Taps the portfolio-filter chip, whose click handler only exists once the chip has loaded. */
    private fun ForYouUM.clickPortfolioFilter() {
        when (val filter = portfolioFilter) {
            is TangemFilterItemUM.Inactive -> filter.onClick()
            is TangemFilterItemUM.Active -> filter.onClick()
            is TangemFilterItemUM.Loading -> error("Portfolio filter is still loading")
        }
    }

    /**
     * Minimal stand-in for `childSlot`: tracks the active configuration and invokes each navigation
     * event's completion callback, which `DefaultSlotNavigation` leaves to its host.
     */
    @Nested
    inner class IndependentSelections {

        @Test
        fun `GIVEN default selections WHEN earn selection changed THEN portfolio review and its chip are untouched`() =
            runTest {
                // Arrange
                val currency = createCoin(rawCurrencyId = "btc", symbol = "BTC")
                stubSelectedWallet(currencies = listOf(createStatus(currency, loadedValue(BigDecimal("100")))))
                val model = createModel(testScope = this)
                advanceUntilIdle()
                val before = model.uiState.value

                // Act
                earnPortfolioSelectorController.selectAccount(emptySet())
                advanceUntilIdle()

                // Assert
                val after = model.uiState.value
                assertThat(after.portfolioReviewUM).isSameInstanceAs(before.portfolioReviewUM)
                assertThat(after.portfolioFilter).isSameInstanceAs(before.portfolioFilter)
                assertThat((after.earnPortfolioFilter as TangemFilterItemUM.Inactive).label)
                    .isEqualTo(resourceReference(R.string.common_select_account))
            }

        @Test
        fun `GIVEN default selections WHEN review selection changed THEN earn section and its chip are untouched`() =
            runTest {
                // Arrange
                val currency = createCoin(rawCurrencyId = "btc", symbol = "BTC")
                stubSelectedWallet(currencies = listOf(createStatus(currency, loadedValue(BigDecimal("100")))))
                val model = createModel(testScope = this)
                advanceUntilIdle()
                val before = model.uiState.value

                // Act
                portfolioSelectorController.selectAccount(emptySet())
                advanceUntilIdle()

                // Assert
                val after = model.uiState.value
                assertThat(after.earnOpportunities).isSameInstanceAs(before.earnOpportunities)
                assertThat(after.earnPortfolioFilter).isSameInstanceAs(before.earnPortfolioFilter)
                assertThat((after.portfolioFilter as TangemFilterItemUM.Inactive).label)
                    .isEqualTo(resourceReference(R.string.common_select_account))
            }

        @Test
        fun `GIVEN earn chip WHEN clicked THEN earn selector opens without the portfolio filter event`() = runTest {
            // Arrange
            val idleToken = createYieldToken()
            every { yieldSupplyApyFlowUseCase() } returns flowOf(mapOf(idleToken.yieldSupplyKey() to BigDecimal("5.5")))
            stubSelectedWallet(currencies = listOf(createStatus(idleToken, loadedValue(BigDecimal("100")))))
            val model = createModel(testScope = this)
            val slotHost = FakeSlotHost(model.bottomSheetNavigation)
            advanceUntilIdle()

            // Act
            (model.uiState.value.earnPortfolioFilter as TangemFilterItemUM.Inactive).onClick()

            // Assert
            assertThat(slotHost.configuration).isEqualTo(ForYouBottomSheetConfig.EarnPortfolioSelector)
            verify(exactly = 0) { analyticsEventHandler.send(ForYouAnalyticsEvent.AccountFilterOpened) }
        }

        @Test
        fun `GIVEN no rewards chart and all accounts selected WHEN converted THEN earn chip is hidden`() = runTest {
            // Arrange
            val currency = createCoin(rawCurrencyId = "btc", symbol = "BTC")
            stubSelectedWallet(currencies = listOf(createStatus(currency, loadedValue(BigDecimal("100")))))

            // Act
            val model = createModel(testScope = this)
            advanceUntilIdle()

            // Assert
            val state = model.uiState.value
            assertThat((state.earnOpportunities as EarnOpportunitiesUM.Content).rewardsChart).isNull()
            assertThat(state.earnPortfolioFilter).isNull()
        }

        @Test
        fun `GIVEN rewards chart WHEN narrowed to an account without rewards THEN earn chip stays to reset it`() =
            runTest {
                // Arrange
                val idleToken = createYieldToken()
                every { yieldSupplyApyFlowUseCase() } returns
                    flowOf(mapOf(idleToken.yieldSupplyKey() to BigDecimal("5.5")))
                stubSelectedWallet(currencies = listOf(createStatus(idleToken, loadedValue(BigDecimal("100")))))
                val model = createModel(testScope = this)
                advanceUntilIdle()

                // Act
                earnPortfolioSelectorController.selectAccount(emptySet())
                advanceUntilIdle()

                // Assert
                val state = model.uiState.value
                assertThat((state.earnOpportunities as EarnOpportunitiesUM.Content).rewardsChart).isNull()
                assertThat(state.earnPortfolioFilter).isNotNull()
            }

        @Test
        fun `GIVEN potential rewards WHEN info clicked THEN info modal is sent`() = runTest {
            // Arrange
            val idleToken = createYieldToken()
            every { yieldSupplyApyFlowUseCase() } returns flowOf(mapOf(idleToken.yieldSupplyKey() to BigDecimal("5.5")))
            stubSelectedWallet(currencies = listOf(createStatus(idleToken, loadedValue(BigDecimal("100")))))
            val model = createModel(testScope = this)
            advanceUntilIdle()
            val rewardsChart = (model.uiState.value.earnOpportunities as EarnOpportunitiesUM.Content).rewardsChart

            // Act
            checkNotNull(rewardsChart).onInfoClick()

            // Assert
            verify(exactly = 1) { uiMessageSender.send(ofType<ModalMessage>()) }
        }
    }

    @Nested
    inner class EarnOpportunitiesChartToggleOff {

        @BeforeEach
        fun disableToggle() {
            every { forYouFeatureToggles.isEarnOpportunitiesChartEnabled } returns false
        }

        @Test
        fun `GIVEN toggle off WHEN model created THEN legacy layout flag is set`() = runTest {
            // Arrange
            every { multiAccountStatusListSupplier.invokeAsMap() } returns flowOf(linkedMapOf())

            // Act
            val model = createModel(testScope = this)

            // Assert
            assertThat(model.uiState.value.isRedesignEnabled).isFalse()
        }

        @Test
        fun `GIVEN toggle off WHEN review selection changed THEN earn section follows it`() = runTest {
            // Arrange
            val idleToken = createYieldToken()
            every { yieldSupplyApyFlowUseCase() } returns flowOf(mapOf(idleToken.yieldSupplyKey() to BigDecimal("5.5")))
            stubSelectedWallet(currencies = listOf(createStatus(idleToken, loadedValue(BigDecimal("100")))))
            val model = createModel(testScope = this)
            advanceUntilIdle()
            val before = model.uiState.value

            // Act
            portfolioSelectorController.selectAccount(emptySet())
            advanceUntilIdle()

            // Assert
            assertThat(model.uiState.value.earnOpportunities).isNotEqualTo(before.earnOpportunities)
            verify(exactly = 0) { earnPortfolioSelectorController.selectAccount(any<Set<AccountId>>()) }
        }

        @Test
        fun `GIVEN toggle off and potential rewards WHEN converted THEN rewards chart is absent`() = runTest {
            // Arrange
            val idleToken = createYieldToken()
            every { yieldSupplyApyFlowUseCase() } returns flowOf(mapOf(idleToken.yieldSupplyKey() to BigDecimal("5.5")))
            stubSelectedWallet(currencies = listOf(createStatus(idleToken, loadedValue(BigDecimal("100")))))

            // Act
            val model = createModel(testScope = this)
            advanceUntilIdle()

            // Assert
            val content = model.uiState.value.earnOpportunities as EarnOpportunitiesUM.Content
            assertThat(content.rewardsChart).isNull()
            assertThat(content.potentialReward).isNotNull()
        }

        @Test
        fun `GIVEN toggle off WHEN period clicked THEN segmented picker selection follows`() = runTest {
            // Arrange
            every { multiAccountStatusListSupplier.invokeAsMap() } returns flowOf(linkedMapOf())
            val model = createModel(testScope = this)
            advanceUntilIdle()
            val weekItem = model.uiState.value.periodPickerUM[1]

            // Act
            weekItem.onClick()

            // Assert
            assertThat(model.uiState.value.periodPickerUM.single { it.isSelected }.id).isEqualTo(weekItem.id)
        }
    }

    private class FakeSlotHost<C : Any>(navigation: SlotNavigation<C>) {

        var configuration: C? = null
            private set

        init {
            navigation.subscribe { event ->
                val oldConfiguration = configuration
                configuration = event.transformer(oldConfiguration)
                event.onComplete(configuration, oldConfiguration)
            }
        }
    }

    private fun PortfolioReviewUM.Content.assetRow(): TangemTokenRowUM.Content =
        tokenList.single().tokenRowUM as TangemTokenRowUM.Content

    private fun stakingRoute(currency: CryptoCurrency) = StakingFeatureEntry(
        userWalletId = WALLET_ID,
        cryptoCurrency = currency,
        integrationId = StakingIntegrationID.P2PEthPool,
    )

    private fun ForYouModel.clickEarnRow(id: String) {
        val earn = uiState.value.earnOpportunities as EarnOpportunitiesUM.Content
        val row = earn.items.first { it.tokenRowUM.id == id }.tokenRowUM as TangemTokenRowUM.Content
        row.onItemClick?.invoke()
    }

    private fun ForYouModel.clickFirstEarnRow() {
        val earn = uiState.value.earnOpportunities as EarnOpportunitiesUM.Content
        val row = earn.items.first().tokenRowUM as TangemTokenRowUM.Content
        row.onItemClick?.invoke()
    }

    /** Wires the supplier so the model derives Content from a single wallet's accounts (all selected). */
    private fun TangemMenu.UiState.items() = entries.filterIsInstance<TangemMenu.UiState.Item>()

    private fun TangemMenu.UiState.selectedItems() = items().filter { it.isSelected }.map { it.label }

    private fun stubSelectedWallet(currencies: List<CryptoCurrencyStatus>) {
        val wallet = MockUserWalletFactory.create().copy(walletId = WALLET_ID)
        // The coin-indicators fetch flow keys the portfolio off the globally selected wallet, so this
        // must be set too — otherwise `accountList[null]` is empty and the fetch never fires.
        selectedUserWalletFlow.value = wallet
        // The model drops accounts of wallets that aren't in the wallets list (or are locked), so the
        // wallet backing the account map has to be present there as well.
        userWalletsFlow.value = listOf(wallet)
        every { multiAccountStatusListSupplier.invokeAsMap() } returns flowOf(
            linkedMapOf(
                wallet.walletId to createAccountStatusList(currencies),
            ),
        )
    }

    /**
     * Like [stubSelectedWallet] but backs the account map with a [MutableStateFlow] the test can
     * re-emit into (balance reorder, membership change). Sets [selectedWalletId] as the globally
     * selected wallet and returns the flow so the test controls subsequent emissions.
     */
    private fun stubSelectedWalletMap(
        map: LinkedHashMap<UserWalletId, AccountStatusList>,
        selectedWalletId: UserWalletId = WALLET_ID,
    ): MutableStateFlow<LinkedHashMap<UserWalletId, AccountStatusList>> {
        selectedUserWalletFlow.value = MockUserWalletFactory.create().copy(walletId = selectedWalletId)
        userWalletsFlow.value = map.keys.map { walletId ->
            MockUserWalletFactory.create().copy(walletId = walletId)
        }
        val flow = MutableStateFlow(map)
        every { multiAccountStatusListSupplier.invokeAsMap() } returns flow
        return flow
    }

    /**
     * Wires two wallets holding one coin each — [WALLET_ID] unlocked and holding BTC, [LOCKED_WALLET_ID]
     * locked and holding ETH — and returns their account lists in that order.
     *
     * [MockUserWalletFactory] produces unlocked wallets, so the locked one is derived by emptying the
     * card's wallets: `UserWallet.Cold.isLocked` is `scanResponse.card.wallets.isEmpty()`.
     */
    private fun stubUnlockedAndLockedWallets(): Pair<AccountStatusList, AccountStatusList> {
        val unlockedWallet = MockUserWalletFactory.create().copy(walletId = WALLET_ID)
        val lockedWallet = MockUserWalletFactory.create().copy(walletId = LOCKED_WALLET_ID).let { wallet ->
            wallet.copy(
                scanResponse = wallet.scanResponse.copy(
                    card = wallet.scanResponse.card.copy(wallets = emptyList()),
                ),
            )
        }
        val unlockedAccounts = createAccountStatusList(
            currencies = listOf(createStatus(createCoin("btc", "BTC"), loadedValue(BigDecimal("100")))),
            walletId = WALLET_ID,
        )
        val lockedAccounts = createAccountStatusList(
            currencies = listOf(createStatus(createCoin("eth", "ETH"), loadedValue(BigDecimal("50")))),
            walletId = LOCKED_WALLET_ID,
        )

        selectedUserWalletFlow.value = unlockedWallet
        userWalletsFlow.value = listOf(unlockedWallet, lockedWallet)
        every { multiAccountStatusListSupplier.invokeAsMap() } returns flowOf(
            linkedMapOf(
                unlockedWallet.walletId to unlockedAccounts,
                lockedWallet.walletId to lockedAccounts,
            ),
        )

        return unlockedAccounts to lockedAccounts
    }

    private fun stubTopEarnTokens(
        status: PaginationStatus<List<EarnTokenWithCurrency>>,
        suggestions: List<EarnTokenWithCurrency> = emptyList(),
    ) {
        val batches = if (suggestions.isEmpty()) emptyList() else listOf(Batch(key = 0, data = suggestions))
        val batchFlow: EarnTokensBatchFlow = mockk {
            every { state } returns MutableStateFlow(BatchListState(data = batches, status = status))
        }
        every { getEarnTokensBatchFlowUseCase(any(), any()) } returns batchFlow
    }

    /** A yield-type suggestion (7.5% on Solana) the user does not hold yet. */
    private fun createTopEarnSuggestion(): EarnTokenWithCurrency = EarnTokenWithCurrency(
        networkName = "Solana",
        earnToken = EarnToken(
            apy = "7.5",
            networkId = "solana",
            rewardType = EarnRewardType.APY,
            type = EarnType.YIELD,
            tokenId = "solana",
            tokenSymbol = "SOL",
            tokenName = "Solana",
            tokenAddress = null,
            decimalCount = null,
        ),
        cryptoCurrency = createCoin(
            rawCurrencyId = "solana",
            symbol = "SOL",
            name = "Solana",
            networkRawId = "solana",
            decimals = 9,
        ),
    )

    private fun createModel(
        testScope: TestScope,
        isPeriodDropdownEnabled: Boolean = false,
        isSwapTokenFilterEnabled: Boolean = false,
    ): ForYouModel {
        every { forYouFeatureToggles.isPeriodDropdownEnabled } returns isPeriodDropdownEnabled
        every { forYouFeatureToggles.isSwapTokenFilterEnabled } returns isSwapTokenFilterEnabled
        return ForYouModel(
            paramsContainer = MutableParamsContainer(
                ForYouComponent.Params(
                    callbacks = object : ForYouComponent.ForYouModelCallbacks {
                        override fun onTokenClick(
                            userWalletId: UserWalletId,
                            currency: CryptoCurrency,
                            selectedPeriodId: String?,
                            selectedAccountIds: Set<AccountId>?,
                        ) {
                            tokenClickPeriodIds += selectedPeriodId
                            tokenClickAccountIds += selectedAccountIds
                            tokenClicks += currency
                        }
                        override fun onTokenMarketDataClick(userWalletId: UserWalletId, currency: CryptoCurrency) {
                            marketDataClicks += currency
                        }
                        override fun onAllEarnTokensClick() {
                            allEarnTokensClicked = true
                        }
                    },
                ),
            ),
            multiAccountStatusListSupplier = multiAccountStatusListSupplier,
            yieldSupplyApyFlowUseCase = yieldSupplyApyFlowUseCase,
            router = router,
            dispatchers = testScope.createTestingCoroutineDispatcherProvider(),
            getSelectedAppCurrencyUseCase = getSelectedAppCurrencyUseCase,
            getBalanceHidingSettingsUseCase = getBalanceHidingSettingsUseCase,
            userWalletsListRepository = userWalletsListRepository,
            fetchCoinIndicatorsUseCase = fetchCoinIndicatorsUseCase,
            getCoinIndicatorsUpdatesUseCase = getCoinIndicatorsUpdatesUseCase,
            getEarnTokensBatchFlowUseCase = getEarnTokensBatchFlowUseCase,
            stakingAvailabilityListUseCase = stakingAvailabilityListUseCase,
            isAccountsModeEnabledUseCase = isAccountsModeEnabledUseCase,
            earnErrorResolver = earnErrorResolver,
            addToPortfolioManagerFactory = addToPortfolioManagerFactory,
            portfolioFetcherFactory = portfolioFetcherFactory,
            portfolioSelectorBridgeFactory = portfolioSelectorBridgeFactory,
            portfolioSelectorController = portfolioSelectorController,
            earnPortfolioSelectorController = earnPortfolioSelectorController,
            uiMessageSender = uiMessageSender,
            walletHeaderConverter = walletHeaderConverter,
            analyticsEventHandler = analyticsEventHandler,
            earnOverviewSupplier = earnOverviewSupplier,
            forYouFeatureToggles = forYouFeatureToggles,
        ).also { model = it }
    }

    private fun createAccountStatusList(
        currencies: List<CryptoCurrencyStatus>,
        walletId: UserWalletId = WALLET_ID,
    ): AccountStatusList {
        val portfolioAccount = MockAccounts.createAccount(
            derivationIndex = 1,
            userWalletId = walletId,
            cryptoCurrencies = currencies.map { it.currency },
        )
        val cryptoPortfolioStatus = mockk<AccountStatus.Personal> {
            every { flattenCurrencies() } returns currencies
            every { account } returns portfolioAccount
            every { accountId } returns portfolioAccount.accountId
        }
        return mockk {
            every { flattenCurrencies() } returns currencies
            every { flattenPersonalCurrencies() } returns currencies
            every { userWalletId } returns walletId
            every { accountStatuses } returns listOf(cryptoPortfolioStatus)
        }
    }

    private fun createStatus(currency: CryptoCurrency, value: CryptoCurrencyStatus.Value) = CryptoCurrencyStatus(
        currency = currency,
        value = value,
    )

    private fun loadedValue(
        fiatAmount: BigDecimal,
        source: StatusSource = StatusSource.ACTUAL,
        staking: StakingBalance? = null,
    ): CryptoCurrencyStatus.Loaded = createLoadedValue(
        amount = BigDecimal.ONE,
        fiatAmount = fiatAmount,
        staking = staking,
        source = source,
    )

    /**
     * A real [CryptoCurrency.Coin] rather than a mock: the portfolio-review converter rebuilds the asset
     * row's head icon with `copy(iconUrl = ...)`, and a mock answers no generated member it was not
     * stubbed with.
     */
    private fun createCoin(
        rawCurrencyId: String?,
        symbol: String,
        name: String = symbol,
        networkRawId: String = rawCurrencyId.orEmpty(),
        decimals: Int = 8,
        idValue: String = "coin-$rawCurrencyId",
    ): CryptoCurrency.Coin = CryptoCurrency.Coin(
        id = createCurrencyId(idValue = idValue, rawCurrencyId = rawCurrencyId),
        network = createNetwork(networkRawId),
        name = name,
        symbol = symbol,
        decimals = decimals,
        iconUrl = null,
        isCustom = false,
    )

    /** A token whose `yieldSupplyKey()` resolves to `"ethereum_0xabc"`. */
    private fun createYieldToken(): CryptoCurrency.Token = CryptoCurrency.Token(
        id = createCurrencyId(idValue = "token-usdc", rawCurrencyId = "usd-coin"),
        network = createNetwork(networkRawId = "ethereum"),
        name = "USD Coin",
        symbol = "USDC",
        decimals = 6,
        iconUrl = null,
        isCustom = false,
        contractAddress = "0xabc",
    )

    private fun createCurrencyId(idValue: String, rawCurrencyId: String?): CryptoCurrency.ID = mockk {
        every { value } returns idValue
        every { this@mockk.rawCurrencyId } returns rawCurrencyId?.let(CryptoCurrency::RawID)
    }

    private fun createNetwork(networkRawId: String): Network {
        val networkId: Network.ID = mockk {
            every { rawId } returns Network.RawID(networkRawId)
        }
        val networkStandardType: Network.StandardType = mockk {
            every { name } returns "ERC20"
        }
        return mockk {
            every { name } returns "Network"
            every { isTestnet } returns false
            every { rawId } returns networkRawId
            every { id } returns networkId
            every { standardType } returns networkStandardType
        }
    }

    internal data class EarnProductNavigationModel(
        val isActive: Boolean,
        val hasOwnScreen: Boolean,
        val isOwnScreenExpected: Boolean,
    )

    private companion object {
        val WALLET_ID = UserWalletId("01")

        @JvmStatic
        fun earnProductNavigationModels() = listOf(
            EarnProductNavigationModel(isActive = false, hasOwnScreen = true, isOwnScreenExpected = false),
            EarnProductNavigationModel(isActive = true, hasOwnScreen = true, isOwnScreenExpected = true),
            EarnProductNavigationModel(isActive = true, hasOwnScreen = false, isOwnScreenExpected = false),
        )

        /** UserWalletId parses its value as hex, so the id must be a valid hex string. */
        val LOCKED_WALLET_ID = UserWalletId("02")
        val OTHER_WALLET_ID = UserWalletId("03")
    }

    private fun ForYouUM.periodItems(): List<TangemMenu.UiState.Item> =
        periodFilter.options.entries.filterIsInstance<TangemMenu.UiState.Item>()
}