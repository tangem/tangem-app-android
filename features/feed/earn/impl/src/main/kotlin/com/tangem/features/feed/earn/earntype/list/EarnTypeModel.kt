package com.tangem.features.feed.earn.earntype.list

import androidx.compose.runtime.Stable
import com.arkivanov.decompose.router.slot.SlotNavigation
import com.arkivanov.decompose.router.slot.activate
import com.arkivanov.decompose.router.slot.dismiss
import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.core.decompose.di.ModelScoped
import com.tangem.core.decompose.model.Model
import com.tangem.core.decompose.model.ParamsContainer
import com.tangem.core.decompose.navigation.Router
import com.tangem.domain.earn.model.EarnFilter
import com.tangem.domain.earn.model.EarnFilterNetwork
import com.tangem.domain.earn.model.EarnFilterType
import com.tangem.domain.earn.usecase.FetchEarnNetworksUseCase
import com.tangem.domain.earn.usecase.FetchTopEarnTokensUseCase
import com.tangem.domain.earn.usecase.GetEarnNetworksUseCase
import com.tangem.domain.earn.usecase.GetEarnTokensBatchFlowUseCase
import com.tangem.domain.earn.usecase.GetTopEarnTokensUseCase
import com.tangem.domain.models.earn.EarnNetworks
import com.tangem.domain.models.earn.EarnTopToken
import com.tangem.domain.models.earn.EarnType
import com.tangem.domain.models.earn.PreselectedEarnType
import com.tangem.domain.staking.GetStakingAvailabilityUseCase
import com.tangem.domain.yield.supply.usecase.YieldSupplyGetAvailabilityUseCase
import com.tangem.features.commonfeatures.api.addtoportfolio.AddToPortfolioManager
import com.tangem.features.commonfeatures.api.portfolioselector.PortfolioSelectorBridge
import com.tangem.features.earn.api.EarnFeatureToggles
import com.tangem.features.feed.earn.EarnTypeComponent
import com.tangem.features.feed.earn.components.EarnBottomSheetRoute
import com.tangem.features.feed.earn.components.EarnNetworkFilterComponent
import com.tangem.features.feed.earn.model.analytics.EarnAnalyticsEvent
import com.tangem.features.feed.earn.model.createEarnTokensListConfig
import com.tangem.features.feed.earn.model.filters.state.EarnFilterChipsFactory
import com.tangem.features.feed.earn.model.portfolio.EarnAddToPortfolioLauncher
import com.tangem.features.feed.earn.model.state.EarnStateController
import com.tangem.features.feed.earn.model.state.transformers.UpdateBestOpportunitiesStateTransformer
import com.tangem.features.feed.earn.model.state.transformers.UpdateEarnFiltersTransformer
import com.tangem.features.feed.earn.model.state.transformers.UpdateOpportunitiesStateLoadingTransformer
import com.tangem.features.feed.earn.model.state.transformers.UpdateOpportunitiesStateTransformer
import com.tangem.features.feed.earn.model.statemanager.EarnListBatchFlowManager
import com.tangem.features.feed.earn.model.statemanager.EarnListStateManager
import com.tangem.features.feed.earn.ui.state.EarnFeedTabUM
import com.tangem.features.feed.earn.ui.state.EarnListUM
import com.tangem.utils.Provider
import com.tangem.utils.coroutines.CoroutineDispatcherProvider
import com.tangem.utils.transformer.Transformer
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Earn locked to one type. The network filter lives only in this model: writing it to the stored Earn
 * filter would change what the Earn tab shows next time.
 */
@Stable
@ModelScoped
@Suppress("LongParameterList")
internal class EarnTypeModel @Inject constructor(
    override val dispatchers: CoroutineDispatcherProvider,
    paramsContainer: ParamsContainer,
    private val fetchEarnNetworksUseCase: FetchEarnNetworksUseCase,
    private val getEarnNetworksUseCase: GetEarnNetworksUseCase,
    getEarnTokensBatchFlowUseCase: GetEarnTokensBatchFlowUseCase,
    private val getTopEarnTokensUseCase: GetTopEarnTokensUseCase,
    private val fetchTopEarnTokensUseCase: FetchTopEarnTokensUseCase,
    private val router: Router,
    private val stateController: EarnStateController,
    private val analyticsEventHandler: AnalyticsEventHandler,
    addToPortfolioManagerFactory: AddToPortfolioManager.Factory,
    portfolioSelectorBridgeFactory: PortfolioSelectorBridge.Factory,
    private val earnFeatureToggles: EarnFeatureToggles,
    getStakingAvailabilityUseCase: GetStakingAvailabilityUseCase,
    yieldSupplyGetAvailabilityUseCase: YieldSupplyGetAvailabilityUseCase,
) : Model() {

    private val params = paramsContainer.require<EarnTypeComponent.Params>()

    private val filterType = when (params.type) {
        PreselectedEarnType.Staking -> EarnFilterType.STAKING
        PreselectedEarnType.Yield -> EarnFilterType.YIELD
    }

    private val earnType = when (params.type) {
        PreselectedEarnType.Staking -> EarnType.STAKING
        PreselectedEarnType.Yield -> EarnType.YIELD
    }

    private val earnNetworks = MutableStateFlow<EarnNetworks?>(null)

    private val networkFilter = MutableStateFlow<EarnFilterNetwork>(ALL_NETWORKS)

    private val currentFilter: EarnFilter
        get() = EarnFilter(earnFilterNetwork = networkFilter.value, earnFilterType = filterType)

    private val filterChipsFactory = EarnFilterChipsFactory(
        onNetworkClick = ::onNetworkFilterClick,
        onNetworkClear = { networkFilter.value = ALL_NETWORKS },
        typeCallbacks = null,
    )

    val bottomSheetNavigation: SlotNavigation<EarnBottomSheetRoute> = SlotNavigation()

    private val addToPortfolioLauncher = EarnAddToPortfolioLauncher(
        addToPortfolioManagerFactory = addToPortfolioManagerFactory,
        portfolioSelectorBridgeFactory = portfolioSelectorBridgeFactory,
        earnFeatureToggles = earnFeatureToggles,
        getStakingAvailabilityUseCase = getStakingAvailabilityUseCase,
        yieldSupplyGetAvailabilityUseCase = yieldSupplyGetAvailabilityUseCase,
        analyticsEventHandler = analyticsEventHandler,
        router = router,
        modelScope = modelScope,
        screenSource = params.source,
        showSheet = { source, manager ->
            bottomSheetNavigation.activate(
                EarnBottomSheetRoute.AddToPortfolio(source = source.value, manager = manager),
            )
        },
        dismissSheet = { bottomSheetNavigation.dismiss() },
    )

    private val batchFlowManager = EarnListBatchFlowManager(
        getEarnTokensBatchFlowUseCase = getEarnTokensBatchFlowUseCase,
        configProvider = Provider {
            createEarnTokensListConfig(
                filter = currentFilter,
                earnNetworks = earnNetworks.value,
                isVaultsIncluded = earnFeatureToggles.isEarnEnabled,
            )
        },
        onItemClick = addToPortfolioLauncher::launch,
        modelScope = modelScope,
        dispatchers = dispatchers,
    )

    val state: StateFlow<EarnFeedTabUM>
        get() = stateController.uiState

    init {
        analyticsEventHandler.send(EarnAnalyticsEvent.EarnOpened())
        stateController.update(UpdateEarnFiltersTransformer(EarnFilterChipsFactory.LOADING_NETWORK_ONLY))
        fetchEarnNetworks()
        fetchTopEarnTokens()
        subscribeOnNetworks()
        subscribeOnFilter()
        subscribeOnBatchFlow()
        subscribeOnFeatured()
    }

    fun onCloseClick() {
        router.pop()
    }

    private fun subscribeOnNetworks() {
        modelScope.launch(dispatchers.default) {
            getEarnNetworksUseCase().collect(earnNetworks)
        }
    }

    /** Like the Earn tab, the list reloads only when the request it will send actually changes. */
    private fun subscribeOnFilter() {
        modelScope.launch(dispatchers.default) {
            combine(networkFilter, earnNetworks) { network, networks ->
                val filter = currentFilter.copy(earnFilterNetwork = network)
                stateController.update(
                    UpdateEarnFiltersTransformer(
                        filters = filterChipsFactory.create(filter = filter, networks = networks),
                    ),
                )
                createEarnTokensListConfig(
                    filter = filter,
                    earnNetworks = networks,
                    isVaultsIncluded = earnFeatureToggles.isEarnEnabled,
                )
            }
                .distinctUntilChanged()
                .collect { batchFlowManager.reload() }
        }
    }

    private fun subscribeOnBatchFlow() {
        combine(
            batchFlowManager.uiItems,
            batchFlowManager.initialLoadingError,
            batchFlowManager.paginationStatus,
        ) { items, error, paginationStatus ->
            EarnListStateManager.calculateState(
                items = items,
                error = error,
                paginationStatus = paginationStatus,
                hasActiveFilters = networkFilter.value !is EarnFilterNetwork.AllNetworks,
                onRetryClick = {
                    batchFlowManager.reload()
                    reloadEarnNetworks()
                },
                onLoadMore = { batchFlowManager.loadMore() },
                onClearFiltersClick = { networkFilter.value = ALL_NETWORKS },
            )
        }.onEach { stateController.update(UpdateBestOpportunitiesStateTransformer(it)) }
            .launchIn(modelScope)
    }

    private fun subscribeOnFeatured() {
        modelScope.launch(dispatchers.default) {
            getTopEarnTokensUseCase(isVaultsIncluded = earnFeatureToggles.isEarnEnabled).collect { earnResult ->
                val ofType = earnResult?.ofType()
                if (ofType?.getOrNull()?.isEmpty() == true) {
                    stateController.update(FeaturedEmptyTransformer)
                } else {
                    stateController.update(
                        UpdateOpportunitiesStateTransformer(
                            earnResult = ofType,
                            onItemClick = addToPortfolioLauncher::launch,
                            onRetryClick = ::fetchTopEarnTokens,
                        ),
                    )
                }
            }
        }
    }

    private fun EarnTopToken.ofType(): EarnTopToken = map { tokens -> tokens.filter { it.earnToken.type == earnType } }

    private fun onNetworkFilterClick() {
        bottomSheetNavigation.activate(
            EarnBottomSheetRoute.NetworkFilter(
                params = EarnNetworkFilterComponent.Params(
                    networks = earnNetworks.value?.getOrNull().orEmpty(),
                    selectedFilter = networkFilter.value,
                    onFilterSelected = { filter ->
                        networkFilter.value = filter
                        bottomSheetNavigation.dismiss()
                    },
                    onDismiss = { bottomSheetNavigation.dismiss() },
                ),
            ),
        )
    }

    /** Loading is set before the fetch starts, so it can't land after cached tokens already showed. */
    private fun fetchTopEarnTokens() {
        stateController.update(UpdateOpportunitiesStateLoadingTransformer())
        modelScope.launch(dispatchers.default) {
            fetchTopEarnTokensUseCase()
        }
    }

    private fun fetchEarnNetworks() {
        modelScope.launch(dispatchers.default) {
            fetchEarnNetworksUseCase()
        }
    }

    private fun reloadEarnNetworks() {
        if (earnNetworks.value?.isLeft() != false) fetchEarnNetworks()
    }

    /** The Earn tab never filters the carousel, so only here can it end up empty: hide it, header included. */
    private object FeaturedEmptyTransformer : Transformer<EarnFeedTabUM> {
        override fun transform(prevState: EarnFeedTabUM): EarnFeedTabUM = prevState.copy(mostlyUsed = EarnListUM.Empty)
    }

    private companion object {
        val ALL_NETWORKS = EarnFilterNetwork.AllNetworks(isSelected = true)
    }
}