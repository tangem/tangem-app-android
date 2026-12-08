package com.tangem.features.foryou.impl.model

import androidx.compose.runtime.Stable
import arrow.core.getOrElse
import arrow.core.left
import arrow.core.right
import com.arkivanov.decompose.router.slot.SlotNavigation
import com.arkivanov.decompose.router.slot.activate
import com.arkivanov.decompose.router.slot.dismiss
import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.core.analytics.models.AnalyticsParam
import com.tangem.core.decompose.di.ModelScoped
import com.tangem.core.decompose.model.Model
import com.tangem.core.decompose.model.ParamsContainer
import com.tangem.core.navigation.Router
import com.tangem.core.ui.ds.row.token.TangemTokenRowUM
import com.tangem.core.ui.ds2.filter.TangemFilterItemUM
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.domain.account.models.AccountStatusList
import com.tangem.domain.account.status.model.AccountCryptoCurrencyStatus
import com.tangem.domain.account.status.supplier.MultiAccountStatusListSupplier
import com.tangem.domain.account.status.usecase.IsAccountsModeEnabledUseCase
import com.tangem.domain.appcurrency.GetSelectedAppCurrencyUseCase
import com.tangem.domain.appcurrency.model.AppCurrency
import com.tangem.domain.balancehiding.GetBalanceHidingSettingsUseCase
import com.tangem.domain.common.wallets.UserWalletsListRepository
import com.tangem.domain.earn.EarnErrorResolver
import com.tangem.domain.earn.model.EarnTokensBatchingContext
import com.tangem.domain.earn.model.EarnTokensListConfig
import com.tangem.domain.earn.usecase.GetEarnTokensBatchFlowUseCase
import com.tangem.domain.markets.CoinIndicatorsFetchException
import com.tangem.domain.markets.FetchCoinIndicatorsUseCase
import com.tangem.domain.markets.GetCoinIndicatorsUpdatesUseCase
import com.tangem.domain.markets.RawMarketToken
import com.tangem.domain.markets.TokenMarketInfo
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.earn.EarnTopToken
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.models.wallet.isLocked
import com.tangem.domain.staking.usecase.StakingAvailabilityListUseCase
import com.tangem.domain.yield.supply.usecase.YieldSupplyApyFlowUseCase
import com.tangem.features.commonfeatures.api.addtoportfolio.AddToPortfolioManager
import com.tangem.features.commonfeatures.api.portfolioselector.PortfolioFetcher
import com.tangem.features.commonfeatures.api.portfolioselector.PortfolioSelectorBridge
import com.tangem.features.commonfeatures.api.portfolioselector.PortfolioSelectorComponent
import com.tangem.features.commonfeatures.api.portfolioselector.PortfolioSelectorController
import com.tangem.features.earn.api.EarnFeatureEntry
import com.tangem.features.earn.api.overview.EarnOverviewSupplier
import com.tangem.features.earn.api.overview.EarnOverviews
import com.tangem.features.foryou.ForYouComponent
import com.tangem.features.foryou.TokenSummaryComponent
import com.tangem.features.foryou.impl.R
import com.tangem.features.foryou.impl.analytics.ForYouAnalyticsEvent
import com.tangem.features.foryou.impl.analytics.toAnalyticsTokenAndNetwork
import com.tangem.features.foryou.impl.components.state.MarketChartUM
import com.tangem.features.foryou.impl.entity.*
import com.tangem.features.foryou.impl.model.converter.FOR_YOU_OTHER_ROW_ID
import com.tangem.features.foryou.impl.model.converter.FOR_YOU_TOP_HOLDINGS_COUNT
import com.tangem.features.foryou.impl.model.converter.displayedAssetSymbols
import com.tangem.features.foryou.impl.model.converter.ForYouWalletHeaderConverter
import com.tangem.features.foryou.impl.model.converter.TOP_EARN_TOKENS_BATCH_SIZE
import com.tangem.features.foryou.impl.model.converter.availableAccountIds
import com.tangem.features.foryou.impl.model.converter.earnOpportunities.ForYouEarnOpportunitiesConverter
import com.tangem.features.foryou.impl.model.converter.rankForYouAssets
import com.tangem.features.foryou.impl.model.converter.portfolioReview.ForYouPortfolioFilterConverter
import com.tangem.features.foryou.impl.model.converter.portfolioReview.ForYouPortfolioReviewConverter
import com.tangem.features.foryou.impl.model.converter.portfolioReview.ForYouSelectedPortfolioConverter
import com.tangem.features.foryou.impl.model.transformer.ApplyExpandedAssetsTransformer
import com.tangem.features.foryou.impl.model.transformer.ApplyExpandedAssetsTransformer.Section.EarnOpportunities
import com.tangem.features.foryou.impl.model.transformer.ApplyExpandedAssetsTransformer.Section.PortfolioReview
import com.tangem.features.foryou.impl.model.transformer.SetPortfolioReviewTransformer
import com.tangem.features.foryou.impl.toggles.ForYouFeatureToggles
import com.tangem.features.foryou.model.ForYouPeriod
import com.tangem.features.staking.api.StakingFeatureEntry
import com.tangem.features.tokendetails.TokenDetailsFeatureEntry
import com.tangem.features.yield.supply.api.YieldSupplyFeatureEntry
import com.tangem.pagination.BatchAction
import com.tangem.pagination.PaginationStatus
import com.tangem.utils.annotations.RemoveWithToggle
import com.tangem.utils.coroutines.CoroutineDispatcherProvider
import com.tangem.utils.coroutines.combine7
import com.tangem.utils.transformer.Transformer
import com.tangem.utils.transformer.update
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toPersistentList
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject

@Stable
@ModelScoped
@Suppress("LongParameterList", "LargeClass")
internal class ForYouModel @Inject constructor(
    paramsContainer: ParamsContainer,
    private val multiAccountStatusListSupplier: MultiAccountStatusListSupplier,
    yieldSupplyApyFlowUseCase: YieldSupplyApyFlowUseCase,
    private val getCoinIndicatorsUpdatesUseCase: GetCoinIndicatorsUpdatesUseCase,
    private val router: Router,
    override val dispatchers: CoroutineDispatcherProvider,
    private val getSelectedAppCurrencyUseCase: GetSelectedAppCurrencyUseCase,
    private val getBalanceHidingSettingsUseCase: GetBalanceHidingSettingsUseCase,
    private val fetchCoinIndicatorsUseCase: FetchCoinIndicatorsUseCase,
    private val getEarnTokensBatchFlowUseCase: GetEarnTokensBatchFlowUseCase,
    private val stakingAvailabilityListUseCase: StakingAvailabilityListUseCase,
    private val isAccountsModeEnabledUseCase: IsAccountsModeEnabledUseCase,
    private val earnErrorResolver: EarnErrorResolver,
    private val addToPortfolioManagerFactory: AddToPortfolioManager.Factory,
    private val portfolioFetcherFactory: PortfolioFetcher.Factory,
    private val portfolioSelectorBridgeFactory: PortfolioSelectorBridge.Factory,
    val portfolioSelectorController: PortfolioSelectorController,
    private val userWalletsListRepository: UserWalletsListRepository,
    private val walletHeaderConverter: ForYouWalletHeaderConverter,
    private val analyticsEventHandler: AnalyticsEventHandler,
    private val earnOverviewSupplier: EarnOverviewSupplier,
    private val forYouFeatureToggles: ForYouFeatureToggles,
) : Model() {

    private val params = paramsContainer.require<ForYouComponent.Params>()

    val bottomSheetNavigation: SlotNavigation<ForYouBottomSheetConfig> = SlotNavigation()

    val portfolioFetcher: PortfolioFetcher by lazy {
        portfolioFetcherFactory.create(
            mode = PortfolioFetcher.Mode.All(isOnlyMultiCurrency = false),
            scope = modelScope,
        )
    }

    val portfolioSelectorCallback = object : PortfolioSelectorComponent.BottomSheetCallback {
        override val onDismiss: () -> Unit = { bottomSheetNavigation.dismiss() }
        override val onBack: () -> Unit = { bottomSheetNavigation.dismiss() }
    }

    private val availableAccountStatuses: SharedFlow<Map<UserWalletId, AccountStatusList>> = combine(
        multiAccountStatusListSupplier.invokeAsMap(),
        userWalletsListRepository.userWallets,
    ) { accountLists, wallets ->
        val unlockedWalletIds = wallets.orEmpty()
            .filterNot { it.isLocked }
            .mapTo(mutableSetOf()) { it.walletId }

        accountLists.filterKeys { walletId -> walletId in unlockedWalletIds }
    }
        .distinctUntilChanged()
        .shareIn(
            scope = modelScope,
            started = SharingStarted.Eagerly,
            replay = 1,
        )

    @OptIn(ExperimentalCoroutinesApi::class)
    private val selectedPortfolio: Flow<ForYouSelectedPortfolio> =
        portfolioSelectorController
            .selectedAccounts
            .distinctUntilChanged()
            .flatMapLatest { selectedAccounts ->
                val converter = ForYouSelectedPortfolioConverter(selectedAccounts)
                availableAccountStatuses.map(converter::convert)
            }

    private val portfolioFilterConverter = ForYouPortfolioFilterConverter(
        onClick = ::onSelectPortfolioClick,
        onClearClick = ::onClearPortfolioSelectionClick,
    )

    private val expandedPortfolioReviewAssetIds = MutableStateFlow<Set<String>>(value = emptySet())
    private val expandedEarnOpportunitiesAssetIds = MutableStateFlow<Set<String>>(value = emptySet())
    private val selectedPeriod = MutableStateFlow(value = ForYouPeriod.Day)
    private val selectedAppCurrencyFlow: StateFlow<AppCurrency> = createSelectedAppCurrencyFlow()

    private val isPeriodDropdownEnabled: Boolean
        get() = forYouFeatureToggles.isPeriodDropdownEnabled

    private val otherAssetSymbols = MutableStateFlow<Set<String>>(value = emptySet())
    private val loadingIndicatorSymbols = MutableStateFlow<Set<String>>(value = emptySet())
    private val requestedIndicatorSymbols: MutableSet<String> = ConcurrentHashMap.newKeySet()

    var addToPortfolioManager: AddToPortfolioManager? = null
        private set

    private var addToPortfolioManagerScope: CoroutineScope? = null

    val uiState: StateFlow<ForYouUM>
        field = MutableStateFlow<ForYouUM>(
            ForYouUM(
                notifications = persistentListOf(),
                periodPickerUM = forYouPeriodPickerItems(selected = ForYouPeriod.Day, onClick = ::onPeriodClick),
                periodDropdown = periodDropdownOrNull(selected = ForYouPeriod.Day),
                earnOpportunities = EarnOpportunitiesUM.Loading(
                    tokenList = buildList<ForYouTokenListItemUM> {
                        repeat(5) { index ->
                            add(
                                ForYouTokenListItemUM(
                                    tokenRowUM = TangemTokenRowUM.Loading(
                                        id = index.toString(),
                                    ),
                                    tokenList = persistentListOf(),
                                    isExpanded = false,
                                    isExpandable = false,
                                    segmentColor = null,
                                ),
                            )
                        }
                    }.toPersistentList().asSingleForYouGroup(),
                ),
                portfolioFilter = TangemFilterItemUM.Loading(id = ForYouPortfolioFilterConverter.ID),
                portfolioReviewUM = PortfolioReviewUM.Loading(
                    marketChartUM = MarketChartUM.NoData(
                        title = resourceReference(R.string.market_chart_can_not_load_data),
                        donutText = resourceReference(R.string.markets_loading_no_data_title),
                    ),
                    tokenList = buildList<ForYouTokenListItemUM> {
                        repeat(4) { index ->
                            add(
                                ForYouTokenListItemUM(
                                    tokenRowUM = TangemTokenRowUM.Loading(
                                        id = index.toString(),
                                    ),
                                    tokenList = persistentListOf(),
                                    isExpanded = false,
                                    isExpandable = false,
                                    segmentColor = null,
                                ),
                            )
                        }
                    }.toPersistentList(),
                ),
            ),
        )

    init {
        analyticsEventHandler.send(ForYouAnalyticsEvent.ScreenOpened)

        initDefaultPortfolioSelection()
        closeSelectorOnSelectionApplied()
        createCoinIndicatorsFetchFlow().launchIn(modelScope)
        createTopAssetsIndicatorsFetchFlow().launchIn(modelScope)
        createOtherAssetsIndicatorsFetchFlow().launchIn(modelScope)

        // Expand/collapse clicks bypass the conversion pipeline below: they only patch isExpanded on the
        // affected item in the current state, so unaffected rows keep their instances and skip recomposition.
        expandedPortfolioReviewAssetIds.updateStateOnEach { ApplyExpandedAssetsTransformer(it, PortfolioReview) }
        expandedEarnOpportunitiesAssetIds.updateStateOnEach { ApplyExpandedAssetsTransformer(it, EarnOpportunities) }

        combine7(
            flow1 = selectedPortfolio,
            flow2 = combine(yieldSupplyApyFlowUseCase(), createEarnOverviewsFlow(), ::Pair),
            flow3 = createTopEarnTokensFlow(),
            flow4 = getBalanceHidingSettingsUseCase.isBalanceHidden(),
            flow5 = combine(
                userWalletsListRepository.userWallets,
                userWalletsListRepository.selectedUserWallet,
            ) { allWallets, selectedUserWallet ->
                val wallets = allWallets.orEmpty()
                // Build headers here, not in the combine below: they only depend on the wallets list, and
                // GetWalletIconUseCase does a runBlocking repo read — don't run it on every unrelated emission.
                val walletHeaders = wallets.associate { it.walletId to walletHeaderConverter.convert(it) }
                selectedUserWallet to walletHeaders
            },
            flow6 = combine(getCoinIndicatorsUpdatesUseCase(), loadingIndicatorSymbols, ::Pair),
            flow7 = selectedPeriod,
        ) { selectedPortfolio, yieldAndEarn, topEarnTokens, isBalanceHidden, wallets, indicatorsState, selectedPeriod ->
            val (selectedUserWallet, walletHeaders) = wallets
            val (yieldAvailability, earnOverviews) = yieldAndEarn
            val (indicators, loadingSymbols) = indicatorsState

            val stakingAvailability = selectedPortfolio.accountCryptoCurrencyStatuses
                .groupBy { it.account.userWalletId }
                .flatMap { (userWalletId, statuses) ->
                    stakingAvailabilityListUseCase.invokeSync(
                        userWalletId = userWalletId,
                        cryptoCurrencyList = statuses.map { it.status.currency },
                    ).entries
                }
                .associate { it.key to it.value }

            val isDropdownEnabled = isPeriodDropdownEnabled
            val portfolioReviewUM = ForYouPortfolioReviewConverter(
                appCurrency = selectedAppCurrencyFlow.value,
                expandClick = ::onExpandPortfolioReviewClick,
                onTokenClick = ::onPortfolioReviewTokenClick,
                onAddFundsClick = ::onAddFundsClick,
                onDiagramTap = ::onDiagramTap,
                selectedWalletId = selectedUserWallet?.walletId,
                coinIndicators = indicators,
                timeframe = selectedPeriod.timeframe,
                isBalanceHidden = isBalanceHidden,
                isOutlookStatesEnabled = forYouFeatureToggles.isTokenOutlookStatesEnabled,
                isOtherExpandable = isDropdownEnabled,
                loadingIndicatorSymbols = loadingSymbols,
            ).convert(selectedPortfolio)

            otherAssetSymbols.value = if (isDropdownEnabled) {
                selectedPortfolio.accountCryptoCurrencyStatuses.otherAssetSymbols()
            } else {
                emptySet()
            }

            val earnOpportunitiesUM = ForYouEarnOpportunitiesConverter(
                appCurrency = selectedAppCurrencyFlow.value,
                isAccountsModeEnabled = isAccountsModeEnabledUseCase.invokeSync(),
                yieldSupplyAvailability = yieldAvailability,
                yieldStakingAvailability = stakingAvailability,
                earnOverviews = earnOverviews,
                topEarnTokens = topEarnTokens,
                expandClick = ::onExpandEarnOpportunitiesClick,
                onTokenClick = ::onEarnOpportunitiesTokenClick,
                onAllEarnTokensClick = ::onAllEarnTokensClick,
                walletHeaders = walletHeaders,
                isBalanceHidden = isBalanceHidden,
            ).convert(selectedPortfolio)

            val setPortfolioReview = SetPortfolioReviewTransformer(
                selectedPortfolio = selectedPortfolio,
                portfolioReviewUM = portfolioReviewUM,
                earnOpportunitiesUM = earnOpportunitiesUM,
                portfolioFilter = portfolioFilterConverter.convert(selectedPortfolio),
                expandedPortfolioReviewAssetIds = expandedPortfolioReviewAssetIds::value,
                expandedEarnOpportunitiesAssetIds = expandedEarnOpportunitiesAssetIds::value,
            )
            uiState.update { state ->
                setPortfolioReview.transform(state)
                    .copy(periodDropdown = periodDropdownOrNull(selected = selectedPeriod))
            }
        }
            .flowOn(dispatchers.default)
            .launchIn(modelScope)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    private fun createEarnOverviewsFlow(): Flow<Map<UserWalletId, EarnOverviews>> = portfolioSelectorController
        .selectedAccounts
        .map { accountIds -> accountIds.mapTo(mutableSetOf()) { it.userWalletId } }
        .distinctUntilChanged()
        .flatMapLatest { walletIds ->
            if (walletIds.isEmpty()) return@flatMapLatest flowOf(emptyMap())

            combine(
                walletIds.map { walletId -> earnOverviewSupplier(walletId).map { walletId to it } },
            ) { overviews -> overviews.toMap() }
        }

    private fun closeSelectorOnSelectionApplied() {
        portfolioSelectorController.selectedAccounts
            .onEach {
                bottomSheetNavigation.dismiss { isSuccess ->
                    if (isSuccess) analyticsEventHandler.send(ForYouAnalyticsEvent.ApplySelected)
                }
            }
            .launchIn(modelScope)
    }

    private fun initDefaultPortfolioSelection() {
        modelScope.launch {
            val accountList = availableAccountStatuses
                .firstOrNull { it.availableAccountIds().isNotEmpty() }
                ?: return@launch

            if (portfolioSelectorController.selectedAccountsSync.isEmpty()) {
                portfolioSelectorController.selectAccount(accountList.availableAccountIds())
            }
        }
    }

    private fun onSelectPortfolioClick() {
        analyticsEventHandler.send(ForYouAnalyticsEvent.AccountFilterOpened)
        bottomSheetNavigation.activate(ForYouBottomSheetConfig.PortfolioSelector)
    }

    private fun onAllEarnTokensClick() {
        analyticsEventHandler.send(ForYouAnalyticsEvent.ExploreAllTokens)
        params.callbacks.onAllEarnTokensClick()
    }

    private fun onDiagramTap() {
        analyticsEventHandler.send(ForYouAnalyticsEvent.DiagramTap)
    }

    /**
     * Clears the portfolio filter by re-selecting every available account — the same selection
     * [initDefaultPortfolioSelection] applies on the first launch.
     */
    private fun onClearPortfolioSelectionClick() {
        modelScope.launch {
            val accountList = availableAccountStatuses
                .firstOrNull { it.availableAccountIds().isNotEmpty() }
                ?: return@launch

            portfolioSelectorController.selectAccount(accountList.availableAccountIds())
        }
    }

    /**
     * Triggers a coin-indicators fetch for all distinct symbols of the selected wallet's portfolio.
     * The results land in the session store observed via [GetCoinIndicatorsUpdatesUseCase], so
     * already-stored readings render instantly while the fetch refreshes them in the background.
     * The symbol set is normalized (uppercase, distinct, sorted) and deduplicated so balance-driven
     * reorders don't refetch, while wallet switches and portfolio membership changes do. A failed
     * fetch keeps whatever readings the session store already holds.
     */
    @RemoveWithToggle("AND_19861_FOR_YOU_PERIOD_DROPDOWN_ENABLED", "Delete together with the old wallet-wide fetch")
    private fun createCoinIndicatorsFetchFlow(): Flow<List<String>> {
        return combine(
            userWalletsListRepository.selectedUserWallet,
            multiAccountStatusListSupplier.invokeAsMap(),
        ) { globalSelectedWallet, accountList ->
            if (isPeriodDropdownEnabled) {
                emptyList()
            } else {
                accountList[globalSelectedWallet?.walletId]?.flattenCurrencies().orEmpty()
                    .map { it.currency.symbol.uppercase() }
                    .distinct()
                    .sorted()
            }
        }
            .distinctUntilChanged()
            .onEach { symbols ->
                if (symbols.isNotEmpty()) {
                    fetchCoinIndicatorsUseCase(symbols = symbols)
                }
            }
            .flowOn(dispatchers.default)
    }

    /**
     * Fetches indicators for the symbols of the selected portfolio's displayed assets — the rows visible without
     * expanding "Other". Unlike [createCoinIndicatorsFetchFlow] it follows the selected accounts (which may
     * span wallets), and leaves the rest to [createOtherAssetsIndicatorsFetchFlow].
     */
    private fun createTopAssetsIndicatorsFetchFlow(): Flow<Set<String>> {
        return selectedPortfolio
            .map { portfolio ->
                if (isPeriodDropdownEnabled) {
                    portfolio.accountCryptoCurrencyStatuses.displayedAssetSymbols()
                } else {
                    emptySet()
                }
            }
            .distinctUntilChanged()
            .map { symbols -> claimIndicatorSymbols(symbols) }
            .filter { it.isNotEmpty() }
            .onEach { symbols -> fetchClaimedIndicators(symbols) }
            .flowOn(dispatchers.default)
    }

    /**
     * Fetches indicators of the "Other" assets once the row is expanded, and only for symbols no flow has
     * requested yet — indicators are keyed by symbol, so a symbol shared with a top asset is not fetched
     * again — which also covers assets that appear while it stays expanded. Symbols are marked as loading
     * until the request ends; a failed request releases them so a later expand retries.
     */
    private fun createOtherAssetsIndicatorsFetchFlow(): Flow<Set<String>> {
        val isOtherExpanded = expandedPortfolioReviewAssetIds
            .map { FOR_YOU_OTHER_ROW_ID in it }
            .distinctUntilChanged()

        return combine(otherAssetSymbols, isOtherExpanded) { symbols, isExpanded ->
            if (isExpanded && isPeriodDropdownEnabled) claimIndicatorSymbols(symbols) else emptySet()
        }
            .filter { it.isNotEmpty() }
            .onEach { symbols ->
                loadingIndicatorSymbols.update { it + symbols }
                fetchClaimedIndicators(symbols)
                loadingIndicatorSymbols.update { it - symbols }
            }
            .flowOn(dispatchers.default)
    }

    private fun claimIndicatorSymbols(symbols: Set<String>): Set<String> =
        symbols.filterTo(mutableSetOf()) { requestedIndicatorSymbols.add(it) }

    /**
     * A successful response is final even when it omits a symbol (the backend has no indicators for it). When a
     * request fails, only the symbols of the failed requests are released for retry.
     */
    private suspend fun fetchClaimedIndicators(symbols: Set<String>) {
        fetchCoinIndicatorsUseCase(symbols = symbols.sorted()).onLeft { failure ->
            val failedSymbols = (failure as? CoinIndicatorsFetchException)?.failedSymbols ?: symbols
            requestedIndicatorSymbols -= failedSymbols
        }
    }

    private fun List<AccountCryptoCurrencyStatus>.otherAssetSymbols(): Set<String> = rankForYouAssets()
        .drop(FOR_YOU_TOP_HOLDINGS_COUNT)
        .flatMapTo(mutableSetOf()) { (holdings, _) -> holdings.map { it.status.currency.symbol.uppercase() } }

    /**
     * Fetches the top-earn suggestions as a single batch of [TOP_EARN_TOKENS_BATCH_SIZE] tokens (a
     * one-shot [BatchAction.Reload]; no further paging). Emits `null` while the initial load is in
     * flight, a resolved error on failure, and the flattened token list on success — so the earn
     * section can distinguish "not loaded yet" from "loaded empty".
     */
    private fun createTopEarnTokensFlow(): Flow<EarnTopToken?> {
        val actionsFlow = MutableSharedFlow<BatchAction<Int, EarnTokensListConfig, Nothing>>(replay = 1)

        val batchFlow = getEarnTokensBatchFlowUseCase(
            context = EarnTokensBatchingContext(
                actionsFlow = actionsFlow,
                coroutineScope = modelScope,
            ),
            batchSize = TOP_EARN_TOKENS_BATCH_SIZE,
        )

        actionsFlow.tryEmit(
            BatchAction.Reload(
                requestParams = EarnTokensListConfig(
                    type = null,
                    networks = null,
                    isForEarn = false,
                    isVaultsIncluded = false,
                ),
            ),
        )

        return batchFlow.state.map { state ->
            when (val status = state.status) {
                is PaginationStatus.None,
                is PaginationStatus.InitialLoading,
                -> null
                is PaginationStatus.InitialLoadingError -> earnErrorResolver.resolve(status.throwable).left()
                else -> state.data.flatMap { batch -> batch.data }.right()
            }
        }
    }

    private fun createSelectedAppCurrencyFlow(): StateFlow<AppCurrency> {
        return getSelectedAppCurrencyUseCase().map { maybeAppCurrency ->
            maybeAppCurrency.getOrElse { AppCurrency.Default }
        }.stateIn(
            scope = modelScope,
            started = SharingStarted.Eagerly,
            initialValue = AppCurrency.Default,
        )
    }

    private fun onPortfolioReviewTokenClick(selectedWalletId: UserWalletId?, currency: CryptoCurrency) {
        val walletId = selectedWalletId ?: return
        val selectedPeriodId = selectedPeriod.value.id.takeIf { isPeriodDropdownEnabled }
        if (!forYouFeatureToggles.isTokenSummaryButtonEnabled) {
            params.callbacks.onTokenClick(walletId, currency, selectedPeriodId)
            return
        }

        modelScope.launch {
            if (hasNoOutlook(currency)) {
                val (token, network) = TokenSummaryComponent.Token.Portfolio(currency).toAnalyticsTokenAndNetwork()
                analyticsEventHandler.send(
                    ForYouAnalyticsEvent.TokenPageOpenedDirectly(token = token, blockchain = network),
                )
                params.callbacks.onTokenMarketDataClick(walletId, currency)
            } else {
                params.callbacks.onTokenClick(walletId, currency, selectedPeriodId)
            }
        }
    }

    /**
     * The backend calculates no outlook for the token (a stablecoin, say) when every reading is not available.
     * Readings that are not loaded yet (none at all) or not enough are not "no outlook": the outlook screen explains
     * them. A custom token has no market id, so Market data cannot open for it and the outlook screen stays.
     */
    private suspend fun hasNoOutlook(currency: CryptoCurrency): Boolean {
        if (currency.id.rawCurrencyId == null) return false
        val indicators = getCoinIndicatorsUpdatesUseCase().first()[currency.symbol.uppercase()] ?: return false
        return indicators.readings.isNotEmpty() && indicators.shouldHideBadge()
    }

    private fun onEarnOpportunitiesTokenClick(
        selectedWalletId: UserWalletId?,
        currency: CryptoCurrency,
        type: ForYouEarnOpportunitiesType,
    ) {
        if (selectedWalletId != null) {
            openEarnScreen(userWalletId = selectedWalletId, currency = currency, type = type)
        } else {
            openSuggestedEarnToken(currency)
        }
    }

    private fun openSuggestedEarnToken(currency: CryptoCurrency) {
        val rawCurrencyId = currency.id.rawCurrencyId ?: return

        modelScope.launch {
            if (isCurrencyInPortfolio(rawCurrencyId)) {
                openManageFunds(rawCurrencyId)
            } else {
                openAddToPortfolio(currency)
            }
        }
    }

    private suspend fun isCurrencyInPortfolio(rawCurrencyId: CryptoCurrency.RawID): Boolean {
        return availableAccountStatuses.first().values.any { accountStatusList ->
            accountStatusList.flattenPersonalCurrencies().any { status ->
                status.currency.id.rawCurrencyId == rawCurrencyId
            }
        }
    }

    private fun openManageFunds(rawCurrencyId: CryptoCurrency.RawID) {
        bottomSheetNavigation.dismiss()
        bottomSheetNavigation.activate(ForYouBottomSheetConfig.ManageFunds(rawCurrencyId))
    }

    private fun openAddToPortfolio(currency: CryptoCurrency) {
        val token = RawMarketToken(
            id = currency.id.rawCurrencyId ?: return,
            name = currency.name,
            symbol = currency.symbol,
        )
        val network = TokenMarketInfo.Network(
            networkId = currency.network.rawId,
            isExchangeable = false,
            contractAddress = (currency as? CryptoCurrency.Token)?.contractAddress,
            decimalCount = currency.decimals,
        )

        addToPortfolioManager = createAddToPortfolioManager().apply {
            setTokenParams(token)
            setTokenNetworks(listOf(network))
        }

        bottomSheetNavigation.dismiss()
        bottomSheetNavigation.activate(ForYouBottomSheetConfig.AddToPortfolio)
    }

    private fun <T> StateFlow<T>.updateStateOnEach(transformer: (T) -> Transformer<ForYouUM>) {
        onEach { uiState.update(transformer(it)) }.launchIn(modelScope)
    }

    private fun onExpandPortfolioReviewClick(assetId: String) {
        expandedPortfolioReviewAssetIds.update { ids ->
            if (assetId in ids) ids - assetId else ids + assetId
        }
    }

    private fun onExpandEarnOpportunitiesClick(assetId: String) {
        expandedEarnOpportunitiesAssetIds.update { ids ->
            if (assetId in ids) ids - assetId else ids + assetId
        }
    }

    private fun periodDropdownOrNull(selected: ForYouPeriod): ForYouPeriodDropdownUM? {
        return if (isPeriodDropdownEnabled) {
            forYouPeriodDropdown(
                selected = selected,
                onClick = ::onPeriodClick,
            )
        } else {
            null
        }
    }

    private fun onPeriodClick(period: ForYouPeriod) {
        if (period == selectedPeriod.value) return

        analyticsEventHandler.send(ForYouAnalyticsEvent.FilterInterval(period = period.analyticsValue))

        uiState.update { state ->
            state.copy(
                periodPickerUM = state.periodPickerUM.withSelected(period),
                periodDropdown = periodDropdownOrNull(selected = period),
            )
        }
        selectedPeriod.value = period
    }

    private fun createAddToPortfolioManager(): AddToPortfolioManager {
        addToPortfolioManagerScope?.cancel()
        val managerScope = CoroutineScope(
            modelScope.coroutineContext + SupervisorJob(modelScope.coroutineContext.job),
        )
        addToPortfolioManagerScope = managerScope

        val manager = addToPortfolioManagerFactory.create(
            scope = managerScope,
            settings = AddToPortfolioManager.Settings.Earn,
            analyticsParams = AddToPortfolioManager.AnalyticsParams(
                source = AnalyticsParam.ScreensSources.Markets.value,
            ),
            portfolioSelectorBridge = portfolioSelectorBridgeFactory.create(
                mode = PortfolioFetcher.Mode.All(isOnlyMultiCurrency = true),
                scope = managerScope,
                isJointAccountsIncluded = false,
            ),
        ).apply {
            updateLaunchMode(AddToPortfolioManager.LaunchMode.ViaUserPortfolio())
        }

        manager.onDismiss.receiveAsFlow()
            .onEach { bottomSheetNavigation.dismiss() }
            .launchIn(managerScope)
        manager.onSuccessAdded.receiveAsFlow()
            .onEach { bottomSheetNavigation.dismiss() }
            .onEach { result ->
                router.push(
                    TokenDetailsFeatureEntry(
                        userWalletId = result.wallet.walletId,
                        currency = result.addedCurrency.currency,
                    ),
                )
            }
            .launchIn(managerScope)
        manager.onAddedTokenClick.receiveAsFlow()
            .onEach { bottomSheetNavigation.dismiss() }
            .onEach { result ->
                router.push(
                    TokenDetailsFeatureEntry(
                        userWalletId = result.wallet.walletId,
                        currency = result.addedCurrency.currency,
                    ),
                )
            }
            .launchIn(managerScope)

        return manager
    }

    private fun openEarnScreen(
        userWalletId: UserWalletId,
        currency: CryptoCurrency,
        type: ForYouEarnOpportunitiesType,
    ) {
        analyticsEventHandler.send(
            ForYouAnalyticsEvent.EarnTokenOpened(
                token = currency.symbol,
                blockchain = currency.network.name,
                type = type.analyticsValue,
            ),
        )

        router.push(
            when (type) {
                is ForYouEarnOpportunitiesType.Staking -> {
                    StakingFeatureEntry(
                        userWalletId = userWalletId,
                        cryptoCurrency = currency,
                        integrationId = type.integrationID,
                    )
                }
                is ForYouEarnOpportunitiesType.YieldSupply -> {
                    YieldSupplyFeatureEntry(
                        userWalletId = userWalletId,
                        cryptoCurrency = currency,
                        apy = type.apy,
                    )
                }
                is ForYouEarnOpportunitiesType.Earn -> {
                    type.activeRoute ?: EarnFeatureEntry(
                        userWalletId = userWalletId,
                        cryptoCurrency = currency,
                        source = EarnFeatureEntry.Source.ForYou,
                        start = EarnFeatureEntry.Start.Auto,
                    )
                }
            },
        )
    }

    private fun onAddFundsClick(userWalletId: UserWalletId) {
        bottomSheetNavigation.activate(ForYouBottomSheetConfig.AddFunds(userWalletId))
    }
}