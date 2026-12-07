package com.tangem.features.polymarket.impl.main.model

import com.tangem.domain.balancehiding.GetBalanceHidingSettingsUseCase
import com.tangem.domain.polymarket.model.PolymarketEvent
import com.tangem.core.decompose.di.ModelScoped
import com.tangem.core.decompose.model.Model
import com.tangem.core.decompose.model.ParamsContainer
import com.tangem.core.navigation.Router
import com.tangem.core.decompose.ui.UiMessageSender
import com.tangem.core.res.R
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.stringReference
import com.tangem.core.ui.ds2.tabnavigation.TangemTabItemUM
import com.tangem.core.ui.message.DialogMessage
import com.tangem.core.ui.message.SnackbarMessage
import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.core.analytics.models.AnalyticsParam
import com.tangem.domain.feedback.GetWalletMetaInfoUseCase
import com.tangem.domain.models.account.PredictionAccountStatusValue
import com.tangem.domain.polymarket.interactor.RefreshPredictionDepositRequisitesInteractor
import com.tangem.domain.polymarket.usecase.CheckPredictionWithdrawAvailabilityUseCase
import com.tangem.domain.polymarket.model.PolymarketCategory
import com.tangem.domain.polymarket.PolymarketServerClock
import com.tangem.domain.polymarket.model.PolymarketCategoryFilter
import com.tangem.domain.polymarket.model.PolymarketEventsListConfig
import com.tangem.domain.polymarket.flow.PredictionAccountStatusSupplier
import com.tangem.domain.polymarket.flow.PredictionBalancePoller
import com.tangem.domain.polymarket.flow.PredictionFundingWindow
import com.tangem.feature.usedesk.api.UsedeskFeatureEntry
import com.tangem.features.polymarket.api.PolymarketFeatureToggles
import com.tangem.domain.polymarket.usecase.ObservePolymarketLiveQuotesUseCase
import com.tangem.domain.polymarket.usecase.ObservePolymarketSportsStateUseCase
import com.tangem.domain.polymarket.usecase.GetPolymarketCategoriesUseCase
import com.tangem.domain.polymarket.usecase.GetPolymarketEventsBatchFlowUseCase
import com.tangem.domain.polymarket.usecase.ObservePolymarketCredentialsPresenceUseCase
import com.arkivanov.decompose.router.slot.SlotNavigation
import com.arkivanov.decompose.router.slot.activate
import com.arkivanov.decompose.router.slot.dismiss
import com.tangem.features.polymarket.impl.common.analytics.PredictionsAnalytics
import com.tangem.features.polymarket.impl.common.analytics.PredictionsAnalyticsEvent
import com.tangem.features.polymarket.impl.common.analytics.toAnalyticsCategory
import com.tangem.features.polymarket.impl.common.analytics.toWithdrawAnalyticsEvent
import com.tangem.features.polymarket.impl.common.funding.PredictionFundingRequisites
import com.tangem.features.polymarket.impl.common.funding.RequisitesState
import com.tangem.features.polymarket.impl.common.region.PredictionRegionAccess
import com.tangem.features.polymarket.impl.common.region.PredictionRegionStatus
import com.tangem.features.polymarket.impl.common.region.regionRestrictionsMessage
import com.tangem.features.polymarket.impl.common.walletlink.PolymarketWalletLinkGate
import com.tangem.features.polymarket.impl.fasttrading.banner.PolymarketFastTradingBannerController
import com.tangem.features.polymarket.impl.main.addfunds.PolymarketAddFundsComponent
import com.tangem.features.polymarket.impl.main.addfunds.PolymarketFundingSheetConfig
import com.tangem.features.polymarket.impl.main.addfunds.PolymarketReceiveSheetFactory
import com.tangem.features.polymarket.impl.main.addfunds.dismissIfShown
import com.tangem.features.polymarket.impl.common.feed.model.converter.PolymarketCategoryTabUMConverter
import com.tangem.features.polymarket.impl.common.feed.model.converter.isBrowsedBySubcategories
import com.tangem.features.polymarket.impl.common.feed.model.converter.PolymarketCategoryFilterUMConverter
import com.tangem.features.polymarket.impl.main.model.converter.PredictionBalanceUMConverter
import com.tangem.features.polymarket.impl.common.feed.model.PolymarketFeedOrders
import com.tangem.features.polymarket.impl.common.feed.model.converter.PolymarketEventUMConverter
import com.tangem.core.ui.components.containers.pullToRefresh.PullToRefreshConfig
import com.tangem.features.polymarket.impl.main.ui.state.PolymarketMainUM
import com.tangem.features.polymarket.impl.navigation.PolymarketRoute
import com.tangem.features.polymarket.impl.navigation.kind
import com.tangem.features.polymarket.impl.onboarding.story.PolymarketRemoteOnboardingStory
import com.tangem.domain.polymarket.flow.PredictionAccountStatusFetcher
import com.tangem.features.swap.SwapFeatureEntry
import com.tangem.utils.coroutines.CoroutineDispatcherProvider
import com.tangem.utils.coroutines.JobHolder
import com.tangem.utils.coroutines.runSuspendCatching
import com.tangem.utils.coroutines.saveIn
import com.tangem.utils.logging.TangemLogger
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject
import com.tangem.features.polymarket.impl.common.feed.model.PolymarketFeedController
import com.tangem.features.polymarket.impl.common.feed.model.PolymarketStaleDataReporter
import com.tangem.features.polymarket.impl.common.feed.ui.state.PolymarketFeedContentUM

/** Model of the Discovery feed screen. */
@OptIn(ExperimentalCoroutinesApi::class)
@ModelScoped
@Suppress("LongParameterList", "LargeClass")
internal class PolymarketMainModel @Inject constructor(
    paramsContainer: ParamsContainer,
    private val router: Router,
    private val messageSender: UiMessageSender,
    override val dispatchers: CoroutineDispatcherProvider,
    private val getPolymarketEventsBatchFlowUseCase: GetPolymarketEventsBatchFlowUseCase,
    private val getPolymarketCategoriesUseCase: GetPolymarketCategoriesUseCase,
    private val predictionAccountStatusSupplier: PredictionAccountStatusSupplier,
    private val refreshPredictionDepositRequisitesInteractor: RefreshPredictionDepositRequisitesInteractor,
    checkPredictionWithdrawAvailabilityUseCase: CheckPredictionWithdrawAvailabilityUseCase,
    private val regionAccess: PredictionRegionAccess,
    private val predictionAccountStatusFetcher: PredictionAccountStatusFetcher,
    private val predictionBalancePoller: PredictionBalancePoller,
    private val predictionFundingWindow: PredictionFundingWindow,
    private val observePolymarketCredentialsPresenceUseCase: ObservePolymarketCredentialsPresenceUseCase,
    private val getWalletMetaInfoUseCase: GetWalletMetaInfoUseCase,
    private val receiveSheetFactory: PolymarketReceiveSheetFactory,
    private val walletLinkGate: PolymarketWalletLinkGate,
    fastTradingBannerFactory: PolymarketFastTradingBannerController.Factory,
    private val remoteOnboardingStory: PolymarketRemoteOnboardingStory,
    private val analyticsEventHandler: AnalyticsEventHandler,
    private val getBalanceHidingSettingsUseCase: GetBalanceHidingSettingsUseCase,
    observePolymarketSportsStateUseCase: ObservePolymarketSportsStateUseCase,
    observePolymarketLiveQuotesUseCase: ObservePolymarketLiveQuotesUseCase,
    polymarketFeatureToggles: PolymarketFeatureToggles,
    serverClock: PolymarketServerClock,
) : Model(), PolymarketAddFundsComponent.ModelCallback {

    private val params = paramsContainer.require<PolymarketMainParams>()

    private val balanceConverter = PredictionBalanceUMConverter(
        onAddFundsClick = ::onAddFundsClick,
        onWithdrawClick = ::onWithdrawClick,
        onBalanceModeClick = ::onBalanceModeClick,
    )

    private val accountStatus = MutableStateFlow<PredictionAccountStatusValue>(PredictionAccountStatusValue.Loading)

    private val activeStatus: PredictionAccountStatusValue.Active?
        get() = accountStatus.value as? PredictionAccountStatusValue.Active

    private val balanceMode = MutableStateFlow(PredictionBalanceMode.AVAILABLE)

    private val fundingRequisites = PredictionFundingRequisites(
        refreshInteractor = refreshPredictionDepositRequisitesInteractor,
        userWalletId = params.userWalletId,
        scope = modelScope,
    )

    private val withdrawAvailability = PredictionWithdrawAvailability(
        checkAvailability = checkPredictionWithdrawAvailabilityUseCase,
        userWalletId = params.userWalletId,
        accountStatus = accountStatus,
        scope = modelScope,
    )

    private val refreshJobHolder = JobHolder()

    val blocksRefresh = PolymarketMainBlocksRefresh()

    val fundingSheetNavigation = SlotNavigation<PolymarketFundingSheetConfig>()

    val uiState: StateFlow<PolymarketMainUM>
        field = MutableStateFlow(
            PolymarketMainUM(
                balance = balanceConverter.convert(
                    PredictionBalanceUMConverter.Input(
                        status = PredictionAccountStatusValue.Loading,
                        requisites = RequisitesState.Loading,
                        withdraw = PredictionWithdrawAvailability.State.LOADING,
                        regionStatus = PredictionRegionStatus.UNKNOWN,
                        mode = PredictionBalanceMode.AVAILABLE,
                    ),
                ),
                isBalanceHidden = false,
                categories = persistentListOf(),
                content = PolymarketFeedContentUM.Loading,
                pullToRefreshConfig = PullToRefreshConfig(isRefreshing = false, onRefresh = { onRefresh() }),
                isFastTradingSettingsAvailable = polymarketFeatureToggles.isPolymarketFastOrdersEnabled,
            ),
        )

    private val isPhaseTwoEnabled = polymarketFeatureToggles.isPolymarketPhaseTwoEnabled
    private val isSportsEnabled = polymarketFeatureToggles.isPolymarketSportsEnabled
    private val isCryptoUpDownEnabled = polymarketFeatureToggles.isPolymarketCryptoUpDownEnabled

    private val feedOrders = PolymarketFeedOrders(
        userWalletId = params.userWalletId,
        router = router,
        messageSender = messageSender,
        regionAccess = regionAccess,
        toggles = polymarketFeatureToggles,
        orderOrigin = { PredictionsAnalytics.OrderOrigin.feed(selectedFeedCategory().toAnalyticsCategory()) },
    )

    val quickOrderNavigation = feedOrders.quickOrderNavigation

    private val eventUMConverter = PolymarketEventUMConverter(
        onEventClick = ::onEventClick,
        onOutcomeClick = feedOrders::buy,
        isPhaseTwoEnabled = polymarketFeatureToggles.isPolymarketPhaseTwoEnabled,
        isSportsEnabled = isSportsEnabled,
        cryptoWindowClock = serverClock.takeIf { isCryptoUpDownEnabled },
        onGameOutcomeClick = feedOrders::buyInGame,
        onCryptoOutcomeClick = feedOrders::buyInCryptoWindow,
    )

    private val categoryTabConverter = PolymarketCategoryTabUMConverter(onCategoryClick = ::onCategorySelected)

    private val staleDataReporter = PolymarketStaleDataReporter(onReport = ::reportStaleData)

    init {
        combine(
            flow = predictionAccountStatusSupplier(userWalletId = params.userWalletId),
            flow2 = fundingRequisites.state,
            flow3 = withdrawAvailability.state,
            flow4 = regionAccess.status,
            flow5 = balanceMode,
            transform = { status, requisites, withdraw, regionStatus, mode ->
                accountStatus.value = status

                balanceConverter.convert(
                    PredictionBalanceUMConverter.Input(
                        status = status,
                        requisites = requisites,
                        withdraw = withdraw,
                        regionStatus = regionStatus,
                        mode = mode,
                    ),
                )
            },
        )
            .onEach { balance -> uiState.update { it.copy(balance = balance) } }
            .flowOn(dispatchers.default)
            .launchIn(modelScope)

        getBalanceHidingSettingsUseCase.isBalanceHidden()
            .onEach { isBalanceHidden -> uiState.update { it.copy(isBalanceHidden = isBalanceHidden) } }
            .launchIn(modelScope)

        regionAccess.status
            .onEach { status ->
                uiState.update { it.copy(isRegionRestricted = status == PredictionRegionStatus.RESTRICTED) }
            }
            .launchIn(modelScope)

        predictionFundingWindow.isAwaitingFunds(userWalletId = params.userWalletId)
            .onEach { isAwaitingFunds -> uiState.update { it.copy(isAwaitingFunds = isAwaitingFunds) } }
            .flowOn(dispatchers.default)
            .launchIn(modelScope)

        predictionAccountStatusSupplier(userWalletId = params.userWalletId)
            .filterIsInstance<PredictionAccountStatusValue.Active>()
            .take(count = 1)
            .onEach { fundingRequisites.prefetchOnce() }
            .launchIn(modelScope)

        observePolymarketCredentialsPresenceUseCase(userWalletId = params.userWalletId)
            .filter { hasCredentials -> !hasCredentials }
            .take(count = 1)
            .onEach { returnToGate() }
            .launchIn(modelScope)
    }

    private var categories: List<PolymarketCategory> = emptyList()
    private var selectedCategoryId: Int? = null
    private var selectedSubcategoryId: Int? = null
    private var selectedFilter: PolymarketCategoryFilter? = null
    private val feedController = PolymarketFeedController(
        scope = modelScope,
        dispatchers = dispatchers,
        userWalletId = params.userWalletId,
        getEvents = getPolymarketEventsBatchFlowUseCase,
        observeSports = observePolymarketSportsStateUseCase,
        observeQuotes = observePolymarketLiveQuotesUseCase,
        isSportsEnabled = isSportsEnabled,
        eventConverter = eventUMConverter,
        onStaleData = staleDataReporter::report,
    )

    private val categoriesJob = JobHolder()

    private val balancePollJobHolder = JobHolder()

    private val fastTradingBanner = fastTradingBannerFactory.create(
        scope = modelScope,
        userWalletId = params.userWalletId,
        router = router,
        onUnknownSignersReview = ::onFastTradingSettingsClick,
    )

    private var isWalletLinked = false

    init {
        feedController.content.onEach { content -> uiState.update { it.copy(content = content) } }.launchIn(modelScope)
        fastTradingBanner.banner.onEach { banner -> uiState.update { it.copy(fastTradingBanner = banner) } }
            .launchIn(modelScope)
        modelScope.launch { regionAccess.refresh() }
        modelScope.launch {
            if (remoteOnboardingStory.load()) uiState.update { it.copy(isHowItWorksAvailable = true) }
        }
        loadCategoriesOnceLinked()
    }

    fun onBackClick() {
        router.pop()
    }

    fun onSearchClick() {
        router.push(PolymarketRoute.Search(userWalletId = params.userWalletId))
    }

    fun onHistoryClick() {
        router.push(PolymarketRoute.History(userWalletId = params.userWalletId))
    }

    fun onHowItWorksClick() {
        modelScope.launch {
            remoteOnboardingStory.markLegacyStoryShown()
            router.push(PolymarketRoute.OnboardingStory)
        }
    }

    fun onFastTradingSettingsClick() {
        router.push(PolymarketRoute.FastTradingSettings(userWalletId = params.userWalletId))
    }

    fun onSupportChatClick() {
        modelScope.launch {
            getWalletMetaInfoUseCase(params.userWalletId)
                .onRight { metaInfo ->
                    router.push(
                        UsedeskFeatureEntry(
                            walletMetaInfo = metaInfo,
                            source = AnalyticsParam.ScreensSources.Predictions,
                        ),
                    )
                }
                .onLeft { TangemLogger.e("Failed to open the support chat from Predictions", it) }
        }
    }

    fun onLoadMore() = feedController.loadMore()

    fun onVisibleEventsChange(eventIds: Set<String>) = feedController.setVisibleEvents(eventIds)

    fun onScrollIdle(index: Int, offset: Int) = feedController.onScrollIdle(index, offset)

    fun onScrollPositionRestore() {
        uiState.update { it.copy(pendingScrollPosition = null) }
    }

    fun onResume() {
        if (isWalletLinked) fastTradingBanner.resume()
        feedController.resume()
        fundingRequisites.retryIfFailed()
        withdrawAvailability.recheck()
        predictionBalancePoller.subscribe(userWalletId = params.userWalletId)
            .launchIn(modelScope)
            .saveIn(balancePollJobHolder)
    }

    private fun loadCategoriesOnceLinked() {
        uiState.update { it.copy(isCategoriesLoading = true) }
        modelScope.launch {
            if (walletLinkGate.ensureLinked(params.userWalletId)) {
                isWalletLinked = true
                analyticsEventHandler.send(
                    PredictionsAnalyticsEvent.MainScreenOpened(source = params.entrySourceConsumer.consume()),
                )
                fastTradingBanner.subscribe()
                loadCategories()
            } else {
                TangemLogger.i("Main: wallet ${params.userWalletId} not linked; closing the feature")
                router.popTo(PolymarketRoute.Main(userWalletId = params.userWalletId)) { router.pop() }
            }
        }
    }

    private suspend fun refreshFastTradingBannerIfLinked() {
        if (isWalletLinked) fastTradingBanner.refresh()
    }

    private fun returnToGate() {
        TangemLogger.i("Main: no credentials to sign with, returning to the gate")
        router.replaceAll(PolymarketRoute.Onboarding(userWalletId = params.userWalletId))
    }

    fun onPause() {
        feedController.pause()
        balancePollJobHolder.cancel()
        fastTradingBanner.pause()
    }

    private fun loadCategories() {
        uiState.update { it.copy(isCategoriesLoading = true) }
        modelScope.launch {
            val result = withContext(
                dispatchers.default,
            ) { getPolymarketCategoriesUseCase(userWalletId = params.userWalletId) }
            val loadedCategories = result.getOrNull().orEmpty()

            categories = loadedCategories
            selectedCategoryId = loadedCategories.firstOrNull()?.id
            selectedSubcategoryId = defaultSubcategoryId()
            selectedFilter = availableFilters().firstOrNull()
            updateCategoryTabs()
            uiState.update { it.copy(isCategoriesLoading = false) }

            val categoryId = selectedCategoryId
            if (categoryId == null) {
                TangemLogger.e("Main: no category to request the feed for, categories answered $result")
                uiState.update { it.copy(content = PolymarketFeedContentUM.Error(onReloadClick = ::reload)) }
            } else {
                selectFeed(categoryId = categoryId, reloadVisited = true)
            }
        }.saveIn(categoriesJob)
    }

    private fun onCategorySelected(categoryId: Int) {
        if (categoryId == selectedCategoryId) return
        selectedCategoryId = categoryId
        selectedSubcategoryId = defaultSubcategoryId()
        selectedFilter = availableFilters().firstOrNull()
        updateCategoryTabs()
        selectFeed(categoryId = categoryId)
    }

    private fun onSubcategorySelected(categoryId: Int, subcategoryId: Int) {
        if (categoryId != selectedCategoryId || subcategoryId == selectedSubcategoryId) return
        if (selectedFeedCategory()?.subcategories.orEmpty().none { it.id == subcategoryId }) return
        selectedSubcategoryId = subcategoryId
        updateCategoryTabs()
        selectFeed(categoryId = categoryId)
    }

    private fun defaultSubcategoryId(): Int? = selectedFeedCategory()
        ?.takeIf { it.isBrowsedBySubcategories(isCryptoUpDownEnabled) }
        ?.subcategories
        ?.firstOrNull()
        ?.id

    private fun availableFilters() = selectedFeedCategory()
        ?.takeIf { isPhaseTwoEnabled && selectedSubcategoryId == null }
        ?.selectableFilters(areCryptoPeriodsOffered = false)
        .orEmpty()

    private fun onFilterSelected(categoryId: Int, filter: PolymarketCategoryFilter) {
        if (!isPhaseTwoEnabled || categoryId != selectedCategoryId || filter == selectedFilter) return
        if (filter !in availableFilters()) return
        selectedFilter = filter
        updateCategoryTabs()
        selectFeed(categoryId = categoryId)
    }

    private fun updateCategoryTabs() {
        val category = selectedFeedCategory()
        val isBySubcategories = category?.isBrowsedBySubcategories(isCryptoUpDownEnabled) == true
        val hasCategoryScreen = (isPhaseTwoEnabled || isBySubcategories) && !category?.subcategories.isNullOrEmpty()
        uiState.update { state ->
            state.copy(
                categories = buildTabs(),
                filters = secondRowTabs(category, isBySubcategories),
                onSeeAllClick = if (hasCategoryScreen) ::openCategory else null,
            )
        }
    }

    private fun secondRowTabs(
        category: PolymarketCategory?,
        isBySubcategories: Boolean,
    ): ImmutableList<TangemTabItemUM.Content> {
        if (category == null || !isBySubcategories) {
            return PolymarketCategoryFilterUMConverter.convert(availableFilters(), selectedFilter) { filter ->
                category?.let { onFilterSelected(it.id, filter) }
            }
        }
        return category.subcategories
            .map { subcategory ->
                TangemTabItemUM.Content(
                    id = subcategory.id.toString(),
                    label = stringReference(subcategory.label),
                    isSelected = subcategory.id == selectedSubcategoryId,
                    onClick = { onSubcategorySelected(categoryId = category.id, subcategoryId = subcategory.id) },
                )
            }
            .toImmutableList()
    }

    private fun openCategory() {
        val category = selectedFeedCategory() ?: return
        router.push(
            PolymarketRoute.Category(
                userWalletId = params.userWalletId,
                category = category,
                subcategoryId = selectedSubcategoryId,
            ),
        )
    }

    private fun selectFeed(categoryId: Int, reloadVisited: Boolean = false) {
        val selection = PolymarketEventsListConfig(
            category = selectedSubcategoryId ?: categoryId,
            filter = selectedFilter,
        )
        val scrollPosition = feedController.select(selection, reloadVisited)
        uiState.update { it.copy(selection = selection, pendingScrollPosition = scrollPosition) }
    }

    private fun reload() {
        uiState.update { it.copy(content = PolymarketFeedContentUM.Loading) }
        if (categories.isEmpty()) loadCategories() else feedController.reload()
    }

    private fun buildTabs() = categoryTabConverter.convert(
        value = PolymarketCategoryTabUMConverter.Input(
            categories = categories,
            selectedCategoryId = selectedCategoryId,
        ),
    )

    private fun selectedFeedCategory(): PolymarketCategory? = categories.firstOrNull { it.id == selectedCategoryId }

    private fun selectedSubcategory(): PolymarketCategory? =
        selectedFeedCategory()?.subcategories?.firstOrNull { it.id == selectedSubcategoryId }

    private fun reportStaleData() {
        messageSender.send(SnackbarMessage(message = resourceReference(R.string.prediction_main_data_outdated)))
    }

    private fun onEventClick(event: PolymarketEvent) {
        router.push(
            PolymarketRoute.EventDetails(
                eventId = event.id,
                kind = event.kind,
                isCryptoUpDown = event.cryptoWindow != null,
                userWalletId = params.userWalletId,
                categoryLabel = (selectedSubcategory() ?: selectedFeedCategory())?.label,
                analyticsCategory = selectedFeedCategory().toAnalyticsCategory(),
            ),
        )
    }

    private fun onRefresh() {
        if (uiState.value.pullToRefreshConfig.isRefreshing) return
        setRefreshing(isRefreshing = true)
        withdrawAvailability.recheck()

        modelScope.launch {
            runSuspendCatching {
                coroutineScope {
                    launch { refreshFeed() }
                    listOf(
                        async { regionAccess.refresh() },
                        async { blocksRefresh.refreshAll() },
                        async { refreshFastTradingBannerIfLinked() },
                        async {
                            predictionAccountStatusFetcher(
                                PredictionAccountStatusFetcher.Params(userWalletId = params.userWalletId),
                            )
                        },
                    ).awaitAll()
                    fundingRequisites.refresh()
                }
            }.onFailure { error ->
                TangemLogger.e("Failed to refresh Polymarket main screen", error)
            }
        }.saveIn(refreshJobHolder).invokeOnCompletion {
            setRefreshing(isRefreshing = false)
        }
    }

    private suspend fun refreshFeed() {
        when {
            categories.isEmpty() -> if (isWalletLinked && !categoriesJob.isActive) {
                loadCategories()
                categoriesJob.join()
            }
            feedController.content.value is PolymarketFeedContentUM.Loading -> Unit
            else -> feedController.refresh()
        }
    }

    private fun setRefreshing(isRefreshing: Boolean) {
        uiState.update {
            it.copy(pullToRefreshConfig = it.pullToRefreshConfig.copy(isRefreshing = isRefreshing))
        }
    }

    private fun onBalanceModeClick() {
        balanceMode.update { it.toggled() }
    }

    private fun onAddFundsClick() {
        analyticsEventHandler.send(PredictionsAnalyticsEvent.ButtonAddFunds())
        if (regionAccess.isRestricted) return messageSender.send(regionRestrictionsMessage())

        whenRequisitesReady(::openAddFunds)
    }

    private fun whenRequisitesReady(action: () -> Unit) {
        when (fundingRequisites.state.value) {
            is RequisitesState.Loading -> Unit
            is RequisitesState.Failed -> sendFundingError(onDismiss = fundingRequisites::retryIfFailed)
            is RequisitesState.Ready -> action()
        }
    }

    private fun sendFundingError(onDismiss: () -> Unit) {
        messageSender.send(
            DialogMessage(
                message = resourceReference(R.string.prediction_add_funds_error_description),
                onDismissRequest = onDismiss,
            ),
        )
    }

    private fun openAddFunds() {
        if (activeStatus?.cryptoCurrencyStatus == null) return reportUnknownError()

        fundingSheetNavigation.activate(PolymarketFundingSheetConfig.AddFunds)
    }

    private fun onWithdrawClick() {
        toWithdrawAnalyticsEvent(
            status = activeStatus,
            withdraw = withdrawAvailability.state.value,
        )?.let(analyticsEventHandler::send)
        when (withdrawAvailability.state.value) {
            PredictionWithdrawAvailability.State.LOADING -> Unit
            PredictionWithdrawAvailability.State.UNAVAILABLE -> sendFundingError {
                fundingRequisites.retryIfFailed()
                withdrawAvailability.recheck()
            }
            PredictionWithdrawAvailability.State.AVAILABLE -> openWithdraw()
        }
    }

    private fun openWithdraw() {
        val collateral = activeStatus?.depositCurrency ?: return reportUnknownError()
        router.push(
            SwapFeatureEntry(
                userWalletId = params.userWalletId,
                fromCryptoCurrency = collateral,
                fromCurrencyPosition = SwapFeatureEntry.CurrencyPosition.FROM,
                screenSource = AnalyticsParam.ScreensSources.Predictions.value,
                accountFlow = SwapFeatureEntry.AccountFlow.PredictionWithdraw,
            ),
        )
    }

    private fun reportUnknownError() {
        messageSender.send(SnackbarMessage(message = resourceReference(R.string.common_unknown_error)))
    }

    override fun onSwapClick() {
        val collateral = activeStatus?.cryptoCurrencyStatus?.currency ?: return
        fundingSheetNavigation.dismiss()
        router.push(
            SwapFeatureEntry(
                userWalletId = params.userWalletId,
                fromCryptoCurrency = collateral,
                fromCurrencyPosition = SwapFeatureEntry.CurrencyPosition.TO,
                screenSource = AnalyticsParam.ScreensSources.Predictions.value,
                accountFlow = SwapFeatureEntry.AccountFlow.PredictionTopUp,
            ),
        )
    }

    override fun onReceiveClick() {
        val collateral = activeStatus?.cryptoCurrencyStatus?.currency ?: return
        val requisites = fundingRequisites.ready ?: return
        fundingSheetNavigation.activate(
            receiveSheetFactory.create(
                collateral = collateral,
                userWalletId = params.userWalletId,
                requisites = requisites,
            ),
        )
    }

    override fun onDismissAddFunds() {
        fundingSheetNavigation.dismissIfShown(PolymarketFundingSheetConfig.AddFunds)
    }
}