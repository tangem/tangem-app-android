package com.tangem.features.collectibles.impl.machinedetails.model

import arrow.core.right
import com.arkivanov.decompose.router.slot.SlotNavigation
import com.arkivanov.decompose.router.slot.activate
import com.arkivanov.decompose.router.slot.dismiss
import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.core.decompose.di.ModelScoped
import com.tangem.core.decompose.model.Model
import com.tangem.core.decompose.model.ParamsContainer
import com.tangem.core.navigation.Router
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.domain.collectibles.CollectibleGachaMachineNftsBatchAction
import com.tangem.domain.collectibles.CollectibleGachaMachineNftsBatchListState
import com.tangem.domain.collectibles.CollectibleGachaMachineNftsBatchingContext
import com.tangem.domain.collectibles.account.flow.CollectiblesAccountStatusSupplier
import com.tangem.domain.collectibles.models.CollectibleGachaMachine
import com.tangem.domain.collectibles.models.CollectibleGachaMachineNftsListConfig
import com.tangem.domain.collectibles.models.CollectibleRecentOpening
import com.tangem.domain.collectibles.models.CollectibleNftOwnership
import com.tangem.domain.collectibles.usecase.GetCollectibleGachaMachineNftsBatchFlowUseCase
import com.tangem.domain.collectibles.usecase.GetCollectibleGachaMachineUseCase
import com.tangem.domain.collectibles.usecase.GetCollectibleRecentOpeningsUseCase
import com.tangem.features.collectibles.api.CollectiblesFeatureToggles
import com.tangem.domain.models.account.CollectiblesAccountStatusValue
import com.tangem.domain.collectibles.usecase.GetCollectiblesRegionStatusUseCase
import com.tangem.features.collectibles.impl.common.analytics.CollectiblesAnalyticsEvent
import com.tangem.features.collectibles.impl.common.analytics.CollectiblesAnalyticsEvent.RegionRestrictionSource
import com.tangem.features.collectibles.impl.common.ui.handleRegionStatus
import com.tangem.features.collectibles.impl.CollectiblesRoute
import com.tangem.features.collectibles.impl.R
import com.tangem.features.collectibles.impl.machinedetails.CollectiblesMachineDetailsBottomSheetConfig
import com.tangem.features.collectibles.impl.machinedetails.CollectiblesMachineDetailsComponent
import com.tangem.features.collectibles.impl.machinedetails.model.state.CollectiblesBuyButtonState
import com.tangem.features.collectibles.impl.machinedetails.model.transformer.CollectiblesPrizePoolTransformer
import com.tangem.features.collectibles.impl.machinedetails.model.transformer.CollectiblesUpdateBuyButtonTransformer
import com.tangem.features.collectibles.impl.machinedetails.model.transformer.CollectiblesUpdateBuyButtonTransformer.Update
import com.tangem.features.collectibles.impl.machinedetails.model.transformer.CollectiblesUpdateExpectedValueTransformer
import com.tangem.features.collectibles.impl.machinedetails.model.transformer.CollectiblesUpdateMachineDetailsTransformer
import com.tangem.features.collectibles.impl.machinedetails.model.transformer.CollectiblesRecentOpeningsTransformer
import com.tangem.features.collectibles.impl.machinedetails.ui.state.CollectiblesMachineDetailsUM
import com.tangem.pagination.BatchAction
import com.tangem.pagination.BatchFetchResult
import com.tangem.pagination.PaginationStatus
import com.tangem.utils.coroutines.CoroutineDispatcherProvider
import com.tangem.utils.coroutines.JobHolder
import com.tangem.utils.coroutines.PeriodicTask
import com.tangem.utils.coroutines.SingleTaskScheduler
import com.tangem.utils.coroutines.saveIn
import com.tangem.utils.logging.TangemLogger
import com.tangem.utils.transformer.update
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import javax.inject.Inject

@Suppress("LongParameterList")
@ModelScoped
internal class CollectiblesMachineDetailsModel @Inject constructor(
    override val dispatchers: CoroutineDispatcherProvider,
    private val getMachineUseCase: GetCollectibleGachaMachineUseCase,
    private val router: Router,
    private val getRegionStatusUseCase: GetCollectiblesRegionStatusUseCase,
    private val accountStatusSupplier: CollectiblesAccountStatusSupplier,
    private val getRecentOpeningsUseCase: GetCollectibleRecentOpeningsUseCase,
    private val collectiblesFeatureToggles: CollectiblesFeatureToggles,
    private val analyticsEventHandler: AnalyticsEventHandler,
    paramsContainer: ParamsContainer,
    getPrizePoolBatchFlowUseCase: GetCollectibleGachaMachineNftsBatchFlowUseCase,
) : Model() {

    private val params = paramsContainer.require<CollectiblesMachineDetailsComponent.Params>()

    val uiState: StateFlow<CollectiblesMachineDetailsUM>
        field = MutableStateFlow<CollectiblesMachineDetailsUM>(
            CollectiblesMachineDetailsUM.Loading(onCloseClick = ::onCloseClick),
        )

    val bottomSheetNavigation = SlotNavigation<CollectiblesMachineDetailsBottomSheetConfig>()

    private val actionsFlow = MutableSharedFlow<CollectibleGachaMachineNftsBatchAction>(replay = 1)

    private val prizePoolBatchFlow = getPrizePoolBatchFlowUseCase(
        context = CollectibleGachaMachineNftsBatchingContext(
            actionsFlow = actionsFlow,
            coroutineScope = modelScope,
        ),
    )

    private val machineJob = JobHolder()
    private val buyJob = JobHolder()
    private val recentOpeningsJob = JobHolder()
    private val expectedValuePolling = SingleTaskScheduler<CollectibleGachaMachine>()
    private val recentOpeningsPolling = SingleTaskScheduler<List<CollectibleRecentOpening>>()
    private val isResumed = MutableStateFlow(false)
    private var machine: CollectibleGachaMachine? = null

    init {
        observePrizePool()
        observeExpectedValuePolling()
        observeRecentOpeningsPolling()
        loadMachine()
        reloadPrizePool()
        reloadRecentOpenings()
    }

    fun onResume() {
        isResumed.value = true
    }

    fun onPause() {
        isResumed.value = false
    }

    fun onLoadMore() {
        modelScope.launch {
            val status = prizePoolBatchFlow.state.value.status
            if (status !is PaginationStatus.Paginating) return@launch

            val lastResult = status.lastResult
            val canLoadMore = lastResult !is BatchFetchResult.Success || !lastResult.isLast
            if (canLoadMore) actionsFlow.emit(BatchAction.LoadMore())
        }
    }

    private fun onNextPageRetryClick() {
        modelScope.launch { actionsFlow.emit(BatchAction.LoadMore()) }
    }

    private fun observePrizePool() {
        prizePoolBatchFlow.state
            .onEach(::applyPrizePool)
            .launchIn(modelScope)
    }

    private fun applyPrizePool(batchListState: CollectibleGachaMachineNftsBatchListState) {
        uiState.update { prev ->
            CollectiblesPrizePoolTransformer(
                batchListState = batchListState,
                onReloadClick = ::reloadPrizePool,
                onNextPageRetryClick = ::onNextPageRetryClick,
                onPrizeClick = ::onPrizeClick,
            ).transform(prev)
        }
    }

    private fun loadMachine(skipCache: Boolean = false) {
        modelScope.launch {
            getMachineUseCase(externalId = params.externalId, skipCache = skipCache)
                .fold(
                    ifLeft = {
                        uiState.value = CollectiblesMachineDetailsUM.Error(
                            onCloseClick = ::onCloseClick,
                            message = resourceReference(R.string.collectibles_machine_load_error),
                            onReloadClick = ::reloadMachine,
                        )
                    },
                    ifRight = { machine ->
                        if (this@CollectiblesMachineDetailsModel.machine == null) {
                            analyticsEventHandler.send(CollectiblesAnalyticsEvent.MachineScreenOpened(machine))
                        }
                        this@CollectiblesMachineDetailsModel.machine = machine
                        uiState.update(
                            CollectiblesUpdateMachineDetailsTransformer(
                                machine = machine,
                                onCloseClick = ::onCloseClick,
                                onBuyClick = ::onBuyClick,
                                onTurboCheckedChange = ::onTurboCheckedChange,
                                onTurboInfoClick = ::onTurboInfoClick,
                            ),
                        )
                        observeRelink(machine)
                        // A pool that settled before the machine was shown was dropped, and its StateFlow won't replay
                        applyPrizePool(prizePoolBatchFlow.state.value)
                    },
                )
        }.saveIn(machineJob)
    }

    private fun observeRelink(machine: CollectibleGachaMachine) {
        accountStatusSupplier(params.userWalletId)
            .map { status ->
                if (status is CollectiblesAccountStatusValue.UpdateRequired) {
                    CollectiblesBuyButtonState.RelinkRequired
                } else {
                    CollectiblesBuyButtonState.Ready
                }
            }
            .distinctUntilChanged()
            .onEach { state -> uiState.update(CollectiblesUpdateBuyButtonTransformer(Update.Status(machine, state))) }
            .launchIn(modelScope)
    }

    private fun reloadMachine() {
        val error = uiState.value as? CollectiblesMachineDetailsUM.Error ?: return
        if (error.isReloading) return

        uiState.value = error.copy(isReloading = true)
        loadMachine(skipCache = true)
    }

    // Driven by state, not by the load: a load landing after onPause must not poll behind a stopped screen
    private fun shouldPoll(): Flow<Boolean> =
        combine(uiState.map { it is CollectiblesMachineDetailsUM.Content }, isResumed) { isLoaded, isResumed ->
            isLoaded && isResumed
        }.distinctUntilChanged()

    private fun observeExpectedValuePolling() {
        shouldPoll()
            .onEach { shouldPoll ->
                if (shouldPoll) startExpectedValuePolling() else expectedValuePolling.cancelTask()
            }
            .launchIn(modelScope)
    }

    private fun observeRecentOpeningsPolling() {
        if (!collectiblesFeatureToggles.isRecentOpeningsEnabled) return
        shouldPoll()
            .onEach { shouldPoll ->
                if (shouldPoll) startRecentOpeningsPolling() else recentOpeningsPolling.cancelTask()
            }
            .launchIn(modelScope)
    }

    // A failed or empty refresh keeps what is on screen: only the first load and a manual reload show the error
    private fun startRecentOpeningsPolling() {
        recentOpeningsPolling.scheduleTask(
            scope = modelScope,
            task = PeriodicTask(
                delay = RECENT_OPENINGS_POLLING_DELAY_MS,
                initialDelay = RECENT_OPENINGS_POLLING_DELAY_MS,
                task = {
                    getRecentOpeningsUseCase(externalId = params.externalId)
                        .fold(ifLeft = { Result.failure(it.cause) }, ifRight = { Result.success(it) })
                },
                onSuccess = { openings ->
                    if (openings.isEmpty() || recentOpeningsJob.isActive) return@PeriodicTask
                    uiState.update(
                        CollectiblesRecentOpeningsTransformer(
                            result = openings.right(),
                            onReloadClick = ::reloadRecentOpenings,
                            onOpeningClick = ::onPrizeClick,
                        ),
                    )
                },
                onError = { error -> TangemLogger.e("Unable to refresh the recent openings", error) },
            ),
        )
    }

    // The machine endpoint is the only source of the expected value, so it is polled whole and the rest is dropped
    private fun startExpectedValuePolling() {
        expectedValuePolling.scheduleTask(
            scope = modelScope,
            task = PeriodicTask(
                delay = EXPECTED_VALUE_POLLING_DELAY_MS,
                initialDelay = EXPECTED_VALUE_POLLING_DELAY_MS,
                task = {
                    getMachineUseCase(externalId = params.externalId, skipCache = true)
                        .fold(ifLeft = { Result.failure(it.cause) }, ifRight = { Result.success(it) })
                },
                onSuccess = { machine -> uiState.update(CollectiblesUpdateExpectedValueTransformer(machine)) },
                onError = { error -> TangemLogger.e("Unable to refresh the machine expected value", error) },
            ),
        )
    }

    private fun reloadRecentOpenings() {
        if (!collectiblesFeatureToggles.isRecentOpeningsEnabled) return
        val recentOpenings = (uiState.value as? CollectiblesMachineDetailsUM.Content)?.recentOpenings
        if (recentOpenings is CollectiblesMachineDetailsUM.RecentOpeningsUM.Loading) return

        modelScope.launch {
            val result = async { getRecentOpeningsUseCase(externalId = params.externalId) }
            // wait for main content loading
            uiState.first { it is CollectiblesMachineDetailsUM.Content }
            uiState.update { prev ->
                if (prev !is CollectiblesMachineDetailsUM.Content) return@update prev
                prev.copy(recentOpenings = CollectiblesMachineDetailsUM.RecentOpeningsUM.Loading)
            }

            uiState.update(
                CollectiblesRecentOpeningsTransformer(
                    result = result.await(),
                    onReloadClick = ::reloadRecentOpenings,
                    onOpeningClick = ::onPrizeClick,
                ),
            )
        }.saveIn(recentOpeningsJob)
    }

    private fun reloadPrizePool() {
        val prizePool = (uiState.value as? CollectiblesMachineDetailsUM.Content)?.prizePool
        if (prizePool is CollectiblesMachineDetailsUM.PrizePoolUM.Error && prizePool.isReloading) return

        modelScope.launch {
            actionsFlow.emit(
                BatchAction.Reload(
                    requestParams = CollectibleGachaMachineNftsListConfig(externalId = params.externalId),
                ),
            )
        }
    }

    private fun onTurboCheckedChange(isEnabled: Boolean) {
        machine?.let { analyticsEventHandler.send(CollectiblesAnalyticsEvent.TurboModeToggled(it, isEnabled)) }
        updateFooter { it.copy(isTurboEnabled = isEnabled) }
    }

    fun onDismissBottomSheet() {
        bottomSheetNavigation.dismiss()
    }

    private fun onTurboInfoClick() {
        analyticsEventHandler.send(CollectiblesAnalyticsEvent.TurboModeInfoOpened())
        bottomSheetNavigation.activate(CollectiblesMachineDetailsBottomSheetConfig.TurboInfo)
    }

    private fun onBuyClick() {
        if (buyJob.isActive) return

        machine?.let { analyticsEventHandler.send(CollectiblesAnalyticsEvent.OpenForClicked(it)) }
        modelScope.launch {
            uiState.update(CollectiblesUpdateBuyButtonTransformer(Update.Loading(isLoading = true)))
            val status = getRegionStatusUseCase(params.userWalletId)
            uiState.update(CollectiblesUpdateBuyButtonTransformer(Update.Loading(isLoading = false)))
            val isAllowed = handleRegionStatus(status) { countryCode ->
                analyticsEventHandler.send(
                    CollectiblesAnalyticsEvent.RegionRestrictionsShown(countryCode, RegionRestrictionSource.OpenPack),
                )
                bottomSheetNavigation.activate(
                    CollectiblesMachineDetailsBottomSheetConfig.RegionRestricted(countryCode),
                )
            }
            if (!isAllowed) return@launch

            val content = uiState.value as? CollectiblesMachineDetailsUM.Content
            val isTurboEnabled = content?.footer?.isTurboEnabled == true
            router.push(CollectiblesRoute.ConfirmOrder(machineId = params.externalId, isTurboEnabled = isTurboEnabled))
        }.saveIn(buyJob)
    }

    private fun updateFooter(
        transform: (CollectiblesMachineDetailsUM.FooterUM) -> CollectiblesMachineDetailsUM.FooterUM,
    ) {
        uiState.update { prev ->
            if (prev !is CollectiblesMachineDetailsUM.Content) return@update prev

            prev.copy(footer = transform(prev.footer))
        }
    }

    private fun onCloseClick() {
        router.pop()
    }

    private fun onPrizeClick(nftAddress: String) {
        router.push(
            CollectiblesRoute.NftDetails(
                nftAddress = nftAddress,
                ownership = CollectibleNftOwnership.NotOwned,
            ),
        )
    }

    private companion object {

        const val EXPECTED_VALUE_POLLING_DELAY_MS = 10_000L
        const val RECENT_OPENINGS_POLLING_DELAY_MS = 5_000L
    }
}