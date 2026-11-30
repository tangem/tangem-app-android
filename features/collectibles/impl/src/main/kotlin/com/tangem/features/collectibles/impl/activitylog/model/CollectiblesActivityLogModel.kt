package com.tangem.features.collectibles.impl.activitylog.model

import com.arkivanov.decompose.router.slot.SlotNavigation
import com.arkivanov.decompose.router.slot.activate
import com.arkivanov.decompose.router.slot.dismiss
import com.tangem.core.decompose.di.ModelScoped
import com.tangem.core.decompose.model.Model
import com.tangem.core.decompose.model.ParamsContainer
import com.tangem.core.decompose.navigation.Router
import com.tangem.domain.balancehiding.GetBalanceHidingSettingsUseCase
import com.tangem.domain.collectibles.activitylog.CollectiblesActivityLogManager
import com.tangem.domain.collectibles.models.CollectibleActivityEvent
import com.tangem.domain.collectibles.models.CollectiblesActivityLogState
import com.tangem.domain.collectibles.models.CollectiblesActivityLogState.NextPage
import com.tangem.domain.collectibles.usecase.ClearShownCollectibleActivityEventsUseCase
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
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@ModelScoped
internal class CollectiblesActivityLogModel @Inject constructor(
    paramsContainer: ParamsContainer,
    private val router: Router,
    activityLogManagerFactory: CollectiblesActivityLogManager.Factory,
    private val clearShownActivityEventsUseCase: ClearShownCollectibleActivityEventsUseCase,
    getBalanceHidingSettingsUseCase: GetBalanceHidingSettingsUseCase,
    override val dispatchers: CoroutineDispatcherProvider,
) : Model(), CollectiblesActivityDetailsComponent.ModelCallback {

    private val params = paramsContainer.require<CollectiblesActivityLogComponent.Params>()

    private val itemsConverter = CollectiblesActivityItemsConverter(onEventClick = ::onEventClick)

    private val activityLog = activityLogManagerFactory.create(userWalletId = params.userWalletId, scope = modelScope)

    val uiState: StateFlow<CollectiblesActivityLogUM> = combine(
        flow = activityLog.state,
        flow2 = getBalanceHidingSettingsUseCase.isBalanceHidden(),
    ) { state, isBalanceHidden ->
        createUiState(content = toContentUM(state), isBalanceHidden = isBalanceHidden)
    }.stateIn(
        scope = modelScope,
        started = SharingStarted.Eagerly,
        initialValue = createUiState(content = ContentUM.Loading, isBalanceHidden = false),
    )

    val bottomSheetNavigation = SlotNavigation<CollectiblesActivityLogBottomSheetConfig>()

    init {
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

    private fun toContentUM(state: CollectiblesActivityLogState): ContentUM = when (state) {
        CollectiblesActivityLogState.Loading -> ContentUM.Loading
        is CollectiblesActivityLogState.Error -> ContentUM.Error(onReloadClick = ::refresh)
        is CollectiblesActivityLogState.Content -> ContentUM.Content(
            items = itemsConverter.convert(state.events),
            nextPage = toNextPageUM(state.nextPage),
        )
    }

    private fun toNextPageUM(nextPage: NextPage): NextPageUM = when (nextPage) {
        NextPage.Idle -> NextPageUM.Idle
        NextPage.Loading -> NextPageUM.Loading
        NextPage.Failed -> NextPageUM.Error(onRetryClick = ::loadMore)
    }

    private fun createUiState(content: ContentUM, isBalanceHidden: Boolean) = CollectiblesActivityLogUM(
        content = content,
        isBalanceHidden = isBalanceHidden,
        onLoadMore = ::loadMore,
        onCloseClick = ::onCloseClick,
    )

    private fun onEventClick(event: CollectibleActivityEvent) {
        bottomSheetNavigation.activate(CollectiblesActivityLogBottomSheetConfig.Details(eventId = event.id))
    }

    private fun onCloseClick() {
        router.pop()
    }
}