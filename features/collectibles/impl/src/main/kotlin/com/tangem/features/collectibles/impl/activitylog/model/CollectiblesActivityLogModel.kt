package com.tangem.features.collectibles.impl.activitylog.model

import com.arkivanov.decompose.router.slot.SlotNavigation
import com.arkivanov.decompose.router.slot.activate
import com.arkivanov.decompose.router.slot.dismiss
import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.core.decompose.di.ModelScoped
import com.tangem.core.decompose.model.Model
import com.tangem.core.decompose.model.ParamsContainer
import com.tangem.core.navigation.Router
import com.tangem.core.decompose.ui.UiMessageSender
import com.tangem.core.res.R
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.message.SnackbarMessage
import com.tangem.domain.balancehiding.GetBalanceHidingSettingsUseCase
import com.tangem.domain.collectibles.activitylog.CollectiblesActivityLogManager
import com.tangem.domain.collectibles.models.CollectibleActivityEvent
import com.tangem.domain.collectibles.models.CollectiblesActivityLogState
import com.tangem.domain.collectibles.models.CollectiblesActivityLogState.NextPage
import com.tangem.domain.collectibles.usecase.ClearShownCollectibleActivityEventsUseCase
import com.tangem.features.collectibles.impl.common.analytics.CollectiblesAnalyticsEvent
import com.tangem.features.collectibles.impl.common.analytics.toAnalyticsType
import com.tangem.features.collectibles.impl.activitylog.CollectiblesActivityLogComponent
import com.tangem.features.collectibles.impl.activitylog.details.CollectiblesActivityDetailsComponent
import com.tangem.features.collectibles.impl.activitylog.model.converter.CollectiblesActivityItemsConverter
import com.tangem.features.collectibles.impl.activitylog.ui.state.CollectiblesActivityLogUM
import com.tangem.features.collectibles.impl.activitylog.ui.state.CollectiblesActivityLogUM.ContentUM
import com.tangem.features.collectibles.impl.activitylog.ui.state.CollectiblesActivityLogUM.NextPageUM
import com.tangem.utils.coroutines.CoroutineDispatcherProvider
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@Suppress("LongParameterList")
@ModelScoped
internal class CollectiblesActivityLogModel @Inject constructor(
    paramsContainer: ParamsContainer,
    private val router: Router,
    private val messageSender: UiMessageSender,
    activityLogManagerFactory: CollectiblesActivityLogManager.Factory,
    private val clearShownActivityEventsUseCase: ClearShownCollectibleActivityEventsUseCase,
    getBalanceHidingSettingsUseCase: GetBalanceHidingSettingsUseCase,
    private val analyticsEventHandler: AnalyticsEventHandler,
    override val dispatchers: CoroutineDispatcherProvider,
) : Model(), CollectiblesActivityDetailsComponent.ModelCallback {

    private val params = paramsContainer.require<CollectiblesActivityLogComponent.Params>()
    private val itemsConverter = CollectiblesActivityItemsConverter(onEventClick = ::onEventClick)
    private val activityLog = activityLogManagerFactory.create(userWalletId = params.userWalletId, scope = modelScope)

    private val logState: StateFlow<CollectiblesActivityLogState> = activityLog.state
        .stateIn(
            scope = modelScope,
            started = SharingStarted.Eagerly,
            initialValue = CollectiblesActivityLogState.Loading,
        )

    val uiState: StateFlow<CollectiblesActivityLogUM> = combine(
        flow = logState,
        flow2 = getBalanceHidingSettingsUseCase.isBalanceHidden(),
    ) { state, isBalanceHidden ->
        createUiState(
            content = toContentUM(state),
            isBalanceHidden = isBalanceHidden,
            isRefreshing = state is CollectiblesActivityLogState.Content && state.isRefreshing,
        )
    }.stateIn(
        scope = modelScope,
        started = SharingStarted.Eagerly,
        initialValue = createUiState(content = ContentUM.Loading, isBalanceHidden = false, isRefreshing = false),
    )

    val bottomSheetNavigation = SlotNavigation<CollectiblesActivityLogBottomSheetConfig>()

    init {
        analyticsEventHandler.send(CollectiblesAnalyticsEvent.ActivityLogScreenOpened())
        notifyRefreshFailures()
        refresh()
    }

    override fun onDestroy() {
        clearShownActivityEventsUseCase(params.userWalletId)
        super.onDestroy()
    }

    override fun onDetailsDismissRequest() {
        bottomSheetNavigation.dismiss()
    }

    private fun refresh() {
        modelScope.launch { activityLog.refresh() }
    }

    private fun loadMore() {
        modelScope.launch { activityLog.loadMore() }
    }

    private fun notifyRefreshFailures() {
        logState
            .map { state -> state is CollectiblesActivityLogState.Content && state.isRefreshFailed }
            .distinctUntilChanged()
            .filter { isRefreshFailed -> isRefreshFailed }
            .onEach {
                messageSender.send(SnackbarMessage(message = resourceReference(R.string.common_something_went_wrong)))
            }
            .launchIn(modelScope)
    }

    private fun toContentUM(state: CollectiblesActivityLogState): ContentUM = when (state) {
        CollectiblesActivityLogState.Loading -> ContentUM.Loading
        is CollectiblesActivityLogState.Error -> ContentUM.Error(onReloadClick = ::refresh)
        is CollectiblesActivityLogState.Content -> toContentUM(state)
    }

    private fun toContentUM(state: CollectiblesActivityLogState.Content): ContentUM {
        if (state.events.isEmpty()) return ContentUM.Empty
        return ContentUM.Content(
            items = itemsConverter.convert(state.events),
            nextPage = when {
                state.isRefreshing -> NextPageUM.Loading
                else -> toNextPageUM(state.nextPage)
            },
        )
    }

    private fun toNextPageUM(nextPage: NextPage): NextPageUM = when (nextPage) {
        NextPage.Idle -> NextPageUM.Idle
        NextPage.Loading -> NextPageUM.Loading
        NextPage.Failed -> NextPageUM.Error(onRetryClick = ::loadMore)
    }

    private fun createUiState(content: ContentUM, isBalanceHidden: Boolean, isRefreshing: Boolean) =
        CollectiblesActivityLogUM(
            content = content,
            isBalanceHidden = isBalanceHidden,
            isRefreshing = isRefreshing,
            onRefresh = ::refresh,
            onLoadMore = ::loadMore,
            onCloseClick = ::onCloseClick,
        )

    private fun onEventClick(event: CollectibleActivityEvent) {
        analyticsEventHandler.send(CollectiblesAnalyticsEvent.ActivityLogItemOpened(event.toAnalyticsType()))
        bottomSheetNavigation.activate(CollectiblesActivityLogBottomSheetConfig.Details(eventId = event.id))
    }

    private fun onCloseClick() {
        router.pop()
    }
}